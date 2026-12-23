package com.blackice.bc1;

import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.MediaMetadataRetriever;
import androidx.media3.exoplayer.ExoPlayer;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;
import androidx.test.core.app.ActivityScenario;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectStore;
import com.blackice.bc1.engine.bc.BcExporter;
import com.blackice.bc1.engine.bc.LayerCapture;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import org.json.JSONArray;
import org.json.JSONObject;
import static org.junit.Assert.*;

/** Time-bracket a visible Play surface, then independently encode and decode the saved project. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class VisualMediaCase {
    private final Instrumentation inst;
    private final Context context;
    private EditorActivity editor;
    private static final int W = VisualFrameMetrics.WIDTH, H = VisualFrameMetrics.HEIGHT;
    private static final int[] START = {300, 1500, 3120}, LIMIT = {880, 2060, 3820};
    private final long[] times = new long[3], before = new long[3], after = new long[3];
    private final Bitmap[] played = new Bitmap[3];
    private final long[] frameIndex = new long[3], frameTimeUs = new long[3];
    private final Bitmap[] displayed = new Bitmap[3];
    private File playedProxy;
    private ExoPlayer observedPlayer;
    private volatile PlayFrameReceipt queued;
    private final long[] presentationUs = {-1, -1, -1};
    // Diagnostic only: the frame whose release time had passed when the copy started.
    private final long[] releasedUs = {-1, -1, -1};
    // Main-thread polls at 4 ms rarely land inside the 12 ms copy budget after a
    // release while the emulator is busy just after Play (run 377 window-0
    // misses). Each decoder release also schedules the current attempt's check
    // at its release time, ahead of queued UI work. Only the moment of looking
    // changes: the same predicate and receipt checks decide every capture.
    private static HandlerThread armThread;
    private static Handler armHandler;
    // Initialize before registering the playback-thread listener.
    private final Handler releaseHandler = armHandler();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile PlayArmWindow armedSample;

    private static synchronized Handler armHandler() {
        if (armHandler == null) {
            armThread = new HandlerThread("MediaQC-release-arm");
            armThread.start();
            armHandler = new Handler(armThread.getLooper());
        }
        return armHandler;
    }

    private void armAtRelease(PlayFrameReceipt receipt, long pts, long releaseNs, long nowNs) {
        java.util.function.Supplier<PlayArmWindow> active =
                PlayArmWindow.receiptScope(() -> armedSample, () -> queued, receipt);
        PlayArmWindow sample = active.get();
        if (sample == null) return;
        // The metadata callback is on Media3's playback thread, before codec
        // submission. Only enqueue one planner there; never run timer planning
        // inline and delay the very buffer whose queue-settlement we measure.
        sample.deferLatestPlan(receipt, pts, nowNs, active, releaseHandler::post, () -> {
            for (long delay : receipt.captureCheckDelaysWithRecoveryMs(releaseNs, nowNs)) {
                // Preserve the original callback-relative deadline even if the
                // planner starts late. Every live request gate still applies.
                sample.deadlines.schedule(receipt, nowNs, delay, () -> active.get() == sample,
                        System::nanoTime, releaseHandler::postDelayed,
                        () -> sample.requestPriority(receipt, active, mainHandler::postAtFrontOfQueue));
            }
        });
    }

    // Measure a prepared player's submitted frame independently of all image
    // comparisons. Each player gets its own counter so a released player cannot
    // publish an old timestamp after a seek and resume.
    private PlayFrameReceipt observePlayer(androidx.media3.common.Player active) {
        if (!(active instanceof ExoPlayer)) {
            queued = null;
            observedPlayer = null;
            return null;
        }
        ExoPlayer player = (ExoPlayer)active;
        if (observedPlayer != player) {
            PlayFrameReceipt current = new PlayFrameReceipt();
            // Publish the replacement before registering a callback that may run immediately.
            queued = current;
            observedPlayer = player;
            player.setVideoFrameMetadataListener((pts, releaseNs, format, codecFormat) -> {
                long nowNs = System.nanoTime();
                current.record(pts, releaseNs, nowNs);
                // Check both release and any safe prior-release opportunity once
                // the new queued buffer has settled. All receipt gates remain mandatory.
                armAtRelease(current, pts, releaseNs, nowNs);
            });
        }
        return queued;
    }

    VisualMediaCase(Instrumentation inst) {
        this.inst = inst;
        context = inst.getTargetContext();
    }

    private void await(Predicate<EditorActivity> ready, long timeout, String message) throws Exception {
        await(ready, timeout, message, 20);
    }

    private void await(Predicate<EditorActivity> ready, long timeout, String message, int pollMs) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + timeout;
        AtomicBoolean ok = new AtomicBoolean();
        do {
            inst.runOnMainSync(() -> ok.set(ready.test(editor)));
            if (ok.get()) return;
            Thread.sleep(pollMs);
        } while (SystemClock.elapsedRealtime() < deadline);
        String[] error = new String[1];
        inst.runOnMainSync(() -> error[0] = captureDebug(editor));
        fail(message + " " + error[0]);
    }

    private static String captureDebug(EditorActivity a) {
        return a.previewDebug() + " focused=" + a.hasWindowFocus()
                + " decorShown=" + a.getWindow().getDecorView().isShown()
                + " surfaceShown=" + a.surface.isShown()
                + " surfaceValid=" + a.surface.getHolder().getSurface().isValid()
                + " emptyShown=" + a.emptyPreview.isShown()
                + (a.player == null ? "" : " suppression=" + a.player.getPlaybackSuppressionReason());
    }

    private void awaitFocusedWindow() throws Exception {
        await(a -> a.hasWindowFocus() && a.getWindow().getDecorView().isShown(),
                10000, "Editor window not focused before Play");
    }

    private boolean playing(EditorActivity a) {
        return a.player != null && a.player.isPlaying() && a.surface.isShown()
                && a.surface.getHolder().getSurface().isValid() && a.hasWindowFocus()
                && !a.liveView.isShown() && !a.emptyPreview.isShown();
    }

    // Counters are reset for each original sample window and updated only on the
    // application thread. Report the first blocking predicate, not a guessed cause.
    private final int[] readinessRejects = new int[6];

    private String readinessSummary() {
        return " readinessRejects{noReleased=" + readinessRejects[-PlayFrameReceipt.NO_RELEASED_FRAME]
                + ",clockWindow=" + readinessRejects[-PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW]
                + ",releaseAge=" + readinessRejects[-PlayFrameReceipt.RELEASE_TOO_OLD]
                + ",queuedAhead=" + readinessRejects[-PlayFrameReceipt.QUEUED_AHEAD]
                + ",queueIdentity=" + readinessRejects[-PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH] + "}";
    }

    private void capture(int index, Runnable startPlayback) throws Exception {
        java.util.Arrays.fill(readinessRejects, 0);
        // A retry is allowed only after the preceding native copy and clock
        // read have completed. Each request overwrites the full destination.
        // Never expose an in-flight destination to failure cleanup on timeout.
        Bitmap buffer = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        PlayProxyArtifact<androidx.media3.common.MediaItem> proxyArtifact =
                new PlayProxyArtifact<>(item -> {
                    if (item.localConfiguration == null) return null;
                    android.net.Uri uri = item.localConfiguration.uri;
                    return PlayProxyArtifact.proxyFile(uri.getScheme(), uri.getPath(), context.getCacheDir());
                });
        if (proxyArtifact.capture(
                (attempt, diagnostic) -> captureOnce(index, attempt, buffer, diagnostic, proxyArtifact,
                        attempt == 0 ? startPlayback : null),
                message -> android.util.Log.i("MediaQC", message),
                candidate -> playedProxy = candidate)) {
            played[index] = buffer;
            return;
        }
        fail("No unambiguous running frame within the original sample window " + index);
    }

    // Published to the test thread by the copied latch. Keep formatting and
    // logging out of both the request and the completion timing interval.
    private static final class CopyTrace {
        PlayFrameReceipt.CopyState state;
        long callbackNs, requestNs, clockNs;

        boolean ambiguous() {
            return state != null && state != PlayFrameReceipt.CopyState.STABLE;
        }

        String summary(int status) {
            return " copyStatus=" + status + " frame=" + (state == null ? "untracked" : state)
                    + " requestToCallbackUs=" + (callbackNs - requestNs) / 1000
                    + " callbackToClockUs=" + (clockNs - callbackNs) / 1000;
        }
    }

    private boolean captureOnce(int index, int attempt, Bitmap buffer,
            java.util.function.Consumer<String> diagnostic,
            PlayProxyArtifact<androidx.media3.common.MediaItem> proxyArtifact,
            Runnable startPlayback) throws Exception {
        int[] point = new int[2];
        Rect crop = new Rect();
        // PixelCopy reads the buffer actually queued on the visible SurfaceView.
        // Keep a separate compositor screenshot including the overlaid timecode.
        // Never substitute an offscreen render or the cached video for a Play capture.
        AtomicInteger status = new AtomicInteger(-1);
        CopyTrace trace = new CopyTrace();
        CountDownLatch copied = new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<Throwable> completionFailure =
                new java.util.concurrent.atomic.AtomicReference<>();
        androidx.media3.common.Player[] copyPlayer = new androidx.media3.common.Player[1];
        before[index] = after[index] = -1;
        String[] missedWindow = new String[1];
        // One unused request per attempt. Building it does not copy any pixels;
        // only the live request gate below can submit it.
        PlayCaptureRequest<android.view.Surface, PixelCopy.Request> requestSlot =
                new PlayCaptureRequest<>();
        java.util.function.Function<android.view.Surface, PixelCopy.Request> buildRequest =
                source -> PixelCopy.Request.Builder.ofSurface(source).setDestinationBitmap(buffer).build();
        Predicate<EditorActivity> step = a -> {
            androidx.media3.common.Player activePlayer = a.player;
            if (activePlayer == null) {
                requestSlot.clear();
                return false;
            }
            long clock = activePlayer.getCurrentPosition();
            boolean visiblePlaying = playing(a);
            PlayCaptureWindow.State window = PlayCaptureWindow.evaluate(
                    activePlayer.getPlayWhenReady(),
                    activePlayer.getPlaybackState() == androidx.media3.common.Player.STATE_ENDED,
                    visiblePlaying, clock, START[index], LIMIT[index]);
            if (window == PlayCaptureWindow.State.MISSED) {
                missedWindow[0] = "Missed playback window " + index + " at " + clock + "ms "
                        + captureDebug(a) + readinessSummary();
                copied.countDown();
                return true;
            }
            // Attach the listener before the sample starts, but never accept an
            // unfocused/hidden surface or a frame outside the original window.
            PlayFrameReceipt receipt = observePlayer(activePlayer);
            if (window != PlayCaptureWindow.State.READY) {
                if (android.os.Build.VERSION.SDK_INT >= 34 && visiblePlaying) {
                    // Prepare during the wait rather than spending the short release-age
                    // budget on repeated construction. A changed/invalid surface or player
                    // discards the unused request. Do not turn early preparation into a
                    // new failure when the surface is being recreated.
                    android.view.Surface source = a.surface.getHolder().getSurface();
                    if (source.isValid()) {
                        try {
                            requestSlot.prepare(source, activePlayer, buildRequest);
                        } catch (IllegalArgumentException invalidSurface) {
                            requestSlot.clear();
                        }
                    } else requestSlot.clear();
                } else requestSlot.clear();
                return false;
            }
            // Reject stale receipt checks before touching surface geometry.
            // The preliminary timestamp is sampled under the receipt monitor.
            clock = activePlayer.getCurrentPosition();
            if (clock < START[index] || clock > LIMIT[index]) return false;
            final long preliminaryClock = clock;
            return PlayCapturePreflight.capture(receipt,
                    () -> receipt.captureReadyResult(preliminaryClock, START[index], LIMIT[index], System.nanoTime()),
                    pts -> readinessRejects[(int)-pts]++, () -> {
                    // The callback and API-34 request must be prepared before taking the
                    // final receipt; construction can spend the remaining release-age budget.
                    java.util.concurrent.atomic.AtomicReference<PlayFrameReceipt.CopyStart> stamp =
                            new java.util.concurrent.atomic.AtomicReference<>();
                    IntConsumer complete = result -> {
                        // API 34+ invokes this directly at copy completion, not after
                        // unrelated main-looper work. Still reject any intervening release.
                        long completedNs = System.nanoTime();
                        PlayFrameReceipt.CopyStart completedStart = stamp.get();
                        trace.requestNs = completedStart.requestNs;
                        trace.callbackNs = completedNs;
                        status.set(result);
                        // Enclose the actual native completion with a real player-clock read.
                        // Do not wait for the test thread to poll and enqueue a second normal UI task.
                        PlayCopyCompletion.finish(Looper.myLooper() == Looper.getMainLooper(),
                                mainHandler::postAtFrontOfQueue, () -> {
                                    if (editor.player == activePlayer && playing(editor))
                                        after[index] = activePlayer.getCurrentPosition();
                                    trace.clockNs = System.nanoTime();
                                }, () -> {
                                    // Retain the native request/completion interval; moving validation
                                    // after the real clock read cannot accept an ambiguous copy.
                                    if (receipt != null) trace.state = receipt.copyState(completedStart, completedNs);
                                }, completionFailure::set, copied::countDown);
                    };
                    PixelCopy.Request request = android.os.Build.VERSION.SDK_INT >= 34
                            ? requestSlot.prepare(a.surface.getHolder().getSurface(), activePlayer, buildRequest)
                            : null;
                    // Re-read the actual player clock and both frame identities after all
                    // request preparation; do not reuse the preliminary eligibility result.
                    long requestClock = activePlayer.getCurrentPosition();
                    if (requestClock < START[index] || requestClock > LIMIT[index]) return false;
                    PlayFrameReceipt.CopyStart start = receipt != null
                            ? receipt.captureStart(requestClock, START[index], LIMIT[index], System::nanoTime)
                            : new PlayFrameReceipt.CopyStart(System.nanoTime(), -1, -1);
                    if (receipt != null && start.pts < 0) {
                        readinessRejects[(int)-start.pts]++;
                        return false;
                    }
                    before[index] = requestClock;
                    presentationUs[index] = start.pts;
                    releasedUs[index] = start.releasedPts;
                    copyPlayer[0] = activePlayer;
                    stamp.set(start);
                    if (android.os.Build.VERSION.SDK_INT >= 34) {
                        PixelCopy.request(request, Runnable::run, result -> complete.accept(result.getStatus()));
                    } else {
                        PixelCopy.request(a.surface, buffer, complete::accept, mainHandler);
                    }
                    // Preserve the exact synthetic proxy on failures, so we can distinguish
                    // a render/encode error from the visible decoder/compositor path.
                    // Snapshot the immutable item here, but resolve artifact paths only
                    // after all retries for this sample have finished.
                    proxyArtifact.remember(activePlayer.getCurrentMediaItem());
                    return true;
                    }, () -> {
                        // The native copy uses the whole surface, not this screen crop.
                        // Read geometry in the same UI dispatch before publishing the decision.
                        a.surface.getLocationOnScreen(point);
                        crop.set(point[0], point[1], point[0] + a.surface.getWidth(),
                                point[1] + a.surface.getHeight());
                    });
        };
        // Main thread only: whichever of the poll or a release-armed check
        // first sees a decision submits it; the other then only observes it.
        boolean[] decided = new boolean[1];
        CountDownLatch decisionReady = new CountDownLatch(1);
        Predicate<EditorActivity> once = a -> {
            if (decided[0]) return true;
            if (!step.test(a)) return false;
            decided[0] = true;
            decisionReady.countDown();
            return true;
        };
        Throwable[] armedFailure = new Throwable[1];
        PlayArmWindow sample = new PlayArmWindow(START[index], LIMIT[index], () -> {
            if (editor == null || decided[0]) return;
            try {
                once.test(editor);
            } catch (RuntimeException | Error e) {
                // Never let either scheduled or ordinary UI checks fail outside the test thread.
                armedFailure[0] = e;
                decided[0] = true;
                copied.countDown();
                decisionReady.countDown();
            }
        });
        // A callback may have arrived during the preceding native copy, while
        // its retry was being prepared, or before this sample was published.
        // Replay the latest eligible callback with its ORIGINAL deadline.
        Runnable arm = () -> {
            armedSample = sample;
            PlayFrameReceipt existing = queued;
            if (existing != null) {
                PlayFrameReceipt.Frame candidate = existing.latestArmCandidate(
                        System.nanoTime(), START[index], LIMIT[index]);
                if (candidate != null)
                    armAtRelease(existing, candidate.pts, candidate.releaseNs, candidate.queuedNs);
            }
        };
        // A priority decision must not wait for an ordinary synchronous UI poll
        // already queued behind it. Both routes still run the identical check.
        Runnable poll = PlayCaptureDecision.coalescedPoll(mainHandler::post,
                () -> armedSample == sample, sample.check);
        try {
            if (startPlayback != null) {
                // Allocate the destination and install the sample before starting
                // actual Play (also after a paused seek). A retry never starts it again.
                inst.runOnMainSync(() -> PlayCaptureDecision.startArmed(
                        arm, startPlayback, sample.check));
            } else {
                arm.run();
            }
            boolean decidedInTime = PlayCaptureDecision.await(
                    index == 0 && attempt == 0 ? 90000 : 20000,
                    SystemClock::elapsedRealtime, () -> decisionReady.getCount() == 0,
                    poll,
                    millis -> decisionReady.await(millis, TimeUnit.MILLISECONDS));
            if (!decidedInTime) {
                String[] error = new String[1];
                inst.runOnMainSync(() -> error[0] = captureDebug(editor));
                fail("Missing playback window " + index + " " + error[0]);
            }
        } finally {
            armedSample = null;
        }
        if (armedFailure[0] != null)
            throw new AssertionError("Playback capture check failed " + index, armedFailure[0]);
        boolean copyCompleted = copied.await(4, TimeUnit.SECONDS);
        assertTrue("Play surface capture timeout", copyCompleted);
        assertNull(missedWindow[0], missedWindow[0]);
        if (completionFailure.get() != null)
            throw new AssertionError("Play completion clock read failed " + index, completionFailure.get());
        // Retry only a missing buffer or a timing ambiguity, before inspecting
        // any pixels. Never select a sample based on its comparison score.
        String copySummary = trace.summary(status.get());
        boolean retryTiming = trace.ambiguous() && (status.get() == -1 || status.get() == PixelCopy.SUCCESS);
        if ((retryTiming && attempt < 31 || status.get() == PixelCopy.ERROR_SOURCE_NO_DATA && attempt < 2) &&
                before[index] >= START[index] && after[index] >= before[index] && after[index] + 4 < LIMIT[index]) {
            diagnostic.accept("Retry timing/missing buffer at " + before[index] + ".."
                    + after[index] + ", pts=" + presentationUs[index] + copySummary);
            return false;
        }
        assertFalse("Ambiguous decoder frame at " + before[index] + ".." + after[index]
                + ", pts=" + presentationUs[index] + copySummary, trace.ambiguous());
        assertEquals("Play surface read failed" + copySummary, PixelCopy.SUCCESS, status.get());
        Bitmap screen = inst.getUiAutomation().takeScreenshot();
        assertNotNull("No compositor capture", screen);
        try {
            AtomicBoolean visible = new AtomicBoolean();
            inst.runOnMainSync(() -> visible.set(editor.player == copyPlayer[0] && playing(editor)));
            assertTrue("Playback stopped while checking screen", visible.get());
            assertTrue("Missing visible playback at " + before[index] + ".." + after[index],
                    before[index] >= START[index] && before[index] <= after[index] && after[index] <= LIMIT[index]);
            assertTrue("Unusable surface bounds " + crop, crop.width() >= W && crop.height() >= H &&
                    new Rect(0, 0, screen.getWidth(), screen.getHeight()).contains(crop));
            android.util.Log.i("MediaQC", "Play " + crop + " at " + before[index] + ".." + after[index]
                    + readinessSummary() + copySummary);
            times[index] = (before[index] + after[index]) / 2;
            displayed[index] = Bitmap.createBitmap(screen, crop.left, crop.top, crop.width(), crop.height());
            if (displayed[index] == screen) displayed[index] = screen.copy(Bitmap.Config.ARGB_8888, false);
        } finally { screen.recycle(); }
        return true;
    }

    private void play(EditProject p, boolean seek) throws Exception {
        assertTrue(context.getSharedPreferences(EditorActivity.PREFS, 0).edit().putString("last-project", p.id)
                .putString("mode", "PHONE").putBoolean("ui-locked", false).commit());
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(EditorActivity.class)) {
            scenario.onActivity(a -> editor = a);
            await(a -> !a.loading && a.project.id.equals(p.id) && a.live != null &&
                    a.live.lastFrameMs() >= 0 && a.live.lastError() == null, 30000, "Cannot open fixture");
            // Reject an undersized display before attempting any timed samples.
            await(a -> a.surface.getWidth() >= W && a.surface.getHeight() >= H ||
                    a.liveView.getWidth() >= W && a.liveView.getHeight() >= H, 5000,
                    "Preview smaller than the comparison grid");
            // Do not start the four-second clock while the emulator is still
            // showing a different window. The original focus check during Play remains.
            awaitFocusedWindow();
            // Deselect to keep selection handles out of the displayed canvas.
            capture(0, () -> {
                editor.selected = -1;
                editor.previewControls.invalidate();
                editor.seek(0);
                editor.togglePlay();
            });
            if (seek) {
                inst.runOnMainSync(() -> { editor.pausePlayback(); editor.seek(1150); });
                await(a -> a.player == null && a.live.lastFrameMs() == 1150 && a.live.lastError() == null,
                        20000, "Paused seek did not settle");
                awaitFocusedWindow();
            }
            capture(1, seek ? () -> editor.togglePlay() : null);
            capture(2, null);
            inst.runOnMainSync(() -> editor.pausePlayback());
        } finally {
            context.getSharedPreferences(EditorActivity.PREFS, 0).edit().putString("mode", "AUTO").commit();
        }
    }

    private static JSONObject evidence(File f) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(f.toPath()));
        StringBuilder hash = new StringBuilder();
        for (byte b : digest) hash.append(Integer.toHexString((b & 255) + 256).substring(1));
        return new JSONObject().put("path", f.getName()).put("sha256", hash.toString());
    }

    private static void save(Bitmap frame, File file, JSONArray evidence) throws Exception {
        try (FileOutputStream out = new FileOutputStream(file)) {
            assertTrue(frame.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
        evidence.put(evidence(file));
    }

    private static int[] pixels(Bitmap source) {
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        try {
            out.eraseColor(Color.BLACK);
            Canvas canvas = new Canvas(out);
            canvas.drawBitmap(source, null, new Rect(0, 0, W, H), new Paint(Paint.FILTER_BITMAP_FLAG));
            int[] data = new int[W * H];
            out.getPixels(data, 0, W, 0, 0, W, H);
            return data;
        } finally { out.recycle(); }
    }

    private int[] reference(EditProject fixed, long ms, File path, JSONArray files) throws Exception {
        Bitmap frame = LayerCapture.render(context, fixed, fixed.clips.get(0).id, ms, 360);
        try {
            save(frame, path, files);
            return pixels(frame);
        } finally { frame.recycle(); }
    }

    // Compare two-pixel RGB blocks. Keep the perimeter separate so the large
    // interior cannot hide an incorrect black strip along a video edge.
    static double distance(int[] a, int[] b) {
        return distance(a, b, false);
    }

    static double distance(int[] a, int[] b, boolean border) {
        return VisualFrameMetrics.distance(a, b, border);
    }

    // Diagnostic files are deliberately separate from case.json and never
    // count as a passing case. Preserve the exact synthetic proxy before any
    // later export or reference rendering can evict it from the preview cache.
    private File preserveProxy(File dir) {
        File saved = new File(dir, "diagnostic-playback-proxy.mp4");
        if (saved.isFile()) return saved;
        if (playedProxy == null || !playedProxy.isFile()) return null;
        try {
            Files.copy(playedProxy.toPath(), saved.toPath());
            return saved;
        } catch (Exception e) {
            android.util.Log.w("MediaQC", "Could not preserve synthetic proxy", e);
            return null;
        }
    }

    private void preservePartialCaptures(File dir) {
        try {
            JSONArray receipts = new JSONArray();
            JSONArray files = new JSONArray();
            for (int i = 0; i < 3; i++) {
                // displayed is set only after the original copy, window,
                // visibility and bounds checks have succeeded. Never read a
                // bitmap whose native copy may still be in flight.
                if (played[i] == null || displayed[i] == null) continue;
                save(played[i], new File(dir, "diagnostic-partial-play-" + i + ".png"), files);
                save(displayed[i], new File(dir, "diagnostic-partial-screen-" + i + ".png"), files);
                receipts.put(new JSONObject().put("index", i).put("before_ms", before[i])
                        .put("after_ms", after[i]).put("presentation_us", presentationUs[i]));
            }
            if (receipts.length() > 0)
                Files.write(new File(dir, "diagnostic-partial-captures.json").toPath(),
                        new JSONObject().put("samples", receipts).put("evidence", files)
                                .toString(2).getBytes(StandardCharsets.UTF_8));
        } catch (Exception | AssertionError e) {
            android.util.Log.w("MediaQC", "Could not preserve partial capture evidence", e);
        }
    }

    private static JSONObject compareDiagnostic(int[] observed, int[] reference, int[] bypass)
            throws Exception {
        return new JSONObject().put("reference_rms", distance(observed, reference))
                .put("reference_border_rms", distance(observed, reference, true))
                .put("bypass_rms", distance(observed, bypass));
    }

    // A failing Play assertion used to prevent all subsequent export metrics
    // from being recorded. Measure each already-collected frame independently.
    // The optional proxy decode is diagnostic, not a substitute for screen pixels.
    private void diagnosePixelFailure(File dir, int[][] actual, int[][] expected,
                                      int[][] decoded, int[] bypass) {
        try {
            JSONArray samples = new JSONArray();
            JSONObject report = new JSONObject().put("samples", samples);
            File proxy = preserveProxy(dir);
            for (int i = 0; i < 3; i++) {
                JSONObject row = new JSONObject().put("index", i)
                        .put("frame_index", frameIndex[i]).put("frame_time_us", frameTimeUs[i])
                        .put("presentation_us", presentationUs[i]).put("released_us", releasedUs[i])
                        .put("before_ms", before[i]).put("after_ms", after[i])
                        .put("play", compareDiagnostic(actual[i], expected[i], bypass))
                        .put("export", compareDiagnostic(decoded[i], expected[i], bypass))
                        .put("play_export_rms", distance(actual[i], decoded[i]));
                samples.put(row);
            }
            if (proxy != null && android.os.Build.VERSION.SDK_INT >= 28) {
                try (MediaMetadataRetriever reader = new MediaMetadataRetriever()) {
                    reader.setDataSource(proxy.getAbsolutePath());
                    for (int i = 0; i < 3; i++) {
                        Bitmap frame = reader.getFrameAtIndex((int)frameIndex[i]);
                        if (frame == null) throw new IllegalStateException("Missing proxy frame " + frameIndex[i]);
                        try {
                            int[] proxyPixels = pixels(frame);
                            JSONObject row = samples.getJSONObject(i);
                            row.put("proxy", compareDiagnostic(proxyPixels, expected[i], bypass))
                                    .put("play_proxy_rms", distance(actual[i], proxyPixels))
                                    .put("export_proxy_rms", distance(decoded[i], proxyPixels));
                            save(frame, new File(dir, "diagnostic-proxy-" + i + ".png"), new JSONArray());
                        } finally { frame.recycle(); }
                        // Which proxy frame did Play show? Diagnostic only: never selects a sample.
                        JSONObject neighbours = new JSONObject();
                        for (int d = -2; d <= 2; d++) {
                            Bitmap near = d == 0 || frameIndex[i] + d < 0 ? null
                                    : reader.getFrameAtIndex((int)frameIndex[i] + d);
                            if (near == null) continue;
                            try { neighbours.put(String.valueOf(d), distance(actual[i], pixels(near))); }
                            finally { near.recycle(); }
                        }
                        samples.getJSONObject(i).put("play_proxy_neighbour_rms", neighbours);
                    }
                    report.put("proxy_method", "MediaMetadataRetriever.getFrameAtIndex; diagnostic only");
                } catch (Exception | AssertionError e) {
                    report.put("proxy_error", e.toString());
                }
            } else report.put("proxy_error", "No preserved proxy or indexed decoder unavailable");
            Files.write(new File(dir, "diagnostic-pixel-metrics.json").toPath(),
                    report.toString(2).getBytes(StandardCharsets.UTF_8));
            android.util.Log.i("MediaQC", "Independent failure comparisons " + report);
        } catch (Exception | AssertionError e) {
            android.util.Log.w("MediaQC", "Could not record pixel failure comparisons", e);
        }
    }

    private static JSONObject phase(String method, JSONArray samples, JSONArray evidence) throws Exception {
        return new JSONObject().put("method", method)
                .put("test_id", "com.blackice.bc1.FullMediaTest#actualPlaybackAndExport")
                .put("metric", "RGB block RMS error against fixed-parameter reference")
                .put("samples", samples).put("evidence", evidence);
    }

    void run(String id, File image, File video, File dir) throws Exception {
        run(id, image, video, dir, false);
    }

    // PRIME manually verified playback and waived its automated qualification.
    // Use fixed, predeclared frame indices rather than choosing frames from Play.
    void runExportOnly(String id, File image, File video, File dir) throws Exception {
        run(id, image, video, dir, true);
    }

    private void run(String id, File image, File video, File dir, boolean exportOnly) throws Exception {
        boolean motion = id.startsWith("keyframe/");
        EditProject p = motion ? MotionFixtures.create(context, id, image, video)
                : MediaFixtures.create(context, id, image, video);
        assertEquals(4000, p.durationMs());
        new ProjectStore(context).save(p);
        try {
            assertEquals("The media fixtures use a 30 fps timebase", 30, p.frameRate);
            if (!exportOnly) {
                play(p, id.endsWith("/trim-seek-resume"));
                preserveProxy(dir);
            }
            for (int i = 0; i < 3; i++) {
                if (exportOnly) {
                    // 400, 1800 and 3400 ms: held start, animated middle, held end.
                    frameIndex[i] = new int[]{12, 54, 102}[i];
                    frameTimeUs[i] = frameIndex[i] * 1_000_000L / p.frameRate;
                    continue;
                }
                long pts = presentationUs[i];
                if (pts >= 0) {
                    assertTrue("Queued timestamp outside Play window " + pts,
                            pts >= START[i] * 1000L && pts <= LIMIT[i] * 1000L);
                    assertTrue("Frame out of sync with Play clock " + pts + " at " + before[i],
                            Math.abs(pts - before[i] * 1000L) <= 100000);
                    frameIndex[i] = (pts * p.frameRate + 500000) / 1000000;
                } else {
                    assertNull("No queued frame timestamp on a prepared preview", playedProxy);
                    assertTrue("Only a static video may use the direct clock", id.endsWith("/video/static"));
                    frameIndex[i] = (times[i] * p.frameRate + 500) / 1000;
                }
                frameTimeUs[i] = frameIndex[i] * 1_000_000L / p.frameRate;
                if (pts >= 0) assertTrue("Off-grid video timestamp " + pts, Math.abs(pts - frameTimeUs[i]) <= 1000);
            }
            JSONArray playFiles = new JSONArray(), exportFiles = new JSONArray();
            for (int i = 0; !exportOnly && i < 3; i++) {
                save(played[i], new File(dir, "play-" + i + ".png"), playFiles);
                save(displayed[i], new File(dir, "screen-" + i + ".png"), playFiles);
            }
            File mp4 = new File(dir, "export.mp4");
            new BcExporter(context, ProjectStore.snapshot(p), 360, new AtomicBoolean(), n -> {}).export(mp4);
            assertTrue("No fresh encode", mp4.length() > 1000);
            exportFiles.put(evidence(mp4));
            JSONArray live = new JSONArray(), encoded = new JSONArray();
            try (MediaMetadataRetriever retriever = new MediaMetadataRetriever()) {
                retriever.setDataSource(mp4.getPath());
                long duration = Long.parseLong(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                assertEquals("Wrong export length", 4000, duration, 145);
                // The fixture has constant source pixels. Only authored effects and motion can change them.
                int[] control = reference(motion ? MotionFixtures.bypass(p) : MediaFixtures.bypass(p),
                        0, new File(dir, "bypass.png"), playFiles);
                exportFiles.put(playFiles.getJSONObject(playFiles.length() - 1));
                int[][] expected = new int[3][], actual = new int[3][], decoded = new int[3][];
                for (int i = 0; i < 3; i++) {
                    // Freeze at the actual export frame, never at an in-between time.
                    // An 8 ms offset can move every dot in an animated halftone grid.
                    long ms = frameTimeUs[i] / 1000;
                    EditProject frozen = motion ? MotionFixtures.freeze(p, ms) : MediaFixtures.freeze(p, ms);
                    expected[i] = reference(frozen, ms, new File(dir, "reference-" + i + ".png"), playFiles);
                    exportFiles.put(playFiles.getJSONObject(playFiles.length() - 1));
                    if (!exportOnly) actual[i] = pixels(played[i]);
                    Bitmap frame = retriever.getFrameAtTime(frameTimeUs[i], MediaMetadataRetriever.OPTION_CLOSEST);
                    assertNotNull("Missing decoded frame " + ms, frame);
                    try { decoded[i] = pixels(frame); } finally { frame.recycle(); }
                }
                // PixelCopy measures the video buffer before the display compositor
                // applies its transfer curve. Keep the independent controls in the
                // same space for the player surface and decoded file.
                try {
                for (int i = 0; i < 3; i++) {
                    if (!exportOnly) live.put(sample(id, i, actual[i], expected, control, true));
                    encoded.put(sample(id, i, decoded[i], expected, control, false));
                }
                double response = distance(expected[2], control);
                assertTrue("Fixture lacks a visible endpoint vs bypass: " + response, response > 1.0);
                if (!id.endsWith("/static")) {
                    for (int[][] frames : exportOnly ? new int[][][]{decoded} : new int[][][]{actual, decoded}) {
                        double change = distance(expected[0], expected[2]);
                        assertTrue("Reference ramp has no signal " + change, change > 1);
                        double observed = distance(frames[0], frames[2]);
                        assertTrue("Frozen or inverted animation: actual change " + observed + ", expected " + change,
                                observed > .30 * change && distance(frames[0], expected[0]) < distance(frames[0], expected[2]) &&
                                distance(frames[2], expected[2]) < distance(frames[2], expected[0]));
                    }
                }
                } catch (AssertionError mismatch) {
                    if (!exportOnly) diagnosePixelFailure(dir, actual, expected, decoded, control);
                    throw mismatch;
                }
            }
            JSONObject row = new JSONObject().put("id", id).put("status", "PASS")
                    .put("playback", exportOnly ? new JSONObject()
                            .put("status", "WAIVED_BY_USER").put("method", "user-tested; automated playback waived")
                            : phase("running-surface-or-audio-capture", live, playFiles))
                    .put("export", phase("decoded-export", encoded, exportFiles));
            Files.write(new File(dir, "case.json").toPath(), row.toString(2).getBytes(StandardCharsets.UTF_8));
            // Successful cases retain their normal qualification evidence only.
            new File(dir, "diagnostic-playback-proxy.mp4").delete();
        } catch (Exception | AssertionError failure) {
            if (!exportOnly) {
                preserveProxy(dir);
                preservePartialCaptures(dir);
            }
            throw failure;
        } finally {
            for (Bitmap b : played) if (b != null) b.recycle();
            for (Bitmap b : displayed) if (b != null) b.recycle();
        }
    }

    /** Supplemental test: read encoded IDs instead of inferring identity from effect similarity. */
    void probeFrameIdentity(File source, File dir) throws Exception {
        EditProject p=new EditProject();
        p.name="Synthetic frame identity";
        p.frameRate=30; p.previewHeight=360; p.setCanvasRatio("16:9");
        EditProject.Clip clip=new com.blackice.bc1.editor.MediaImporter(context)
                .importClip(android.net.Uri.fromFile(source),false);
        assertFalse(clip.image);
        assertEquals(320,clip.width); assertEquals(180,clip.height);
        assertTrue(clip.sourceDurationMs>=4000);
        clip.outMs=4000; clip.volume=0;
        // Nonconstant opacity forces the same prepared playback route as the baseline.
        clip.motion.put(com.blackice.bc1.editor.Motion.OPACITY,new com.blackice.bc1.editor.Motion.Key(0,.90f));
        clip.motion.put(com.blackice.bc1.editor.Motion.OPACITY,new com.blackice.bc1.editor.Motion.Key(3000,1f));
        p.clips.add(clip); p.validate(); new ProjectStore(context).save(p);
        JSONArray rows=new JSONArray(), files=new JSONArray();
        JSONObject report=new JSONObject().put("samples",rows).put("evidence",files);
        try {
            play(p,true);
            File proxy=preserveProxy(dir);
            assertNotNull("Expected prepared playback proxy",proxy);
            files.put(evidence(proxy));
            for(int i=0;i<3;i++){
                save(played[i],new File(dir,"play-"+i+".png"),files);
                save(displayed[i],new File(dir,"screen-"+i+".png"),files);
            }
            File export=new File(dir,"export.mp4");
            new BcExporter(context,ProjectStore.snapshot(p),360,new AtomicBoolean(),n->{}).export(export);
            files.put(evidence(export));
            boolean matches=true;
            try(MediaMetadataRetriever cached=new MediaMetadataRetriever();
                MediaMetadataRetriever encoded=new MediaMetadataRetriever()){
                cached.setDataSource(proxy.getPath());
                encoded.setDataSource(export.getPath());
                for(int i=0;i<3;i++){
                    assertTrue("Prepared playback timestamp required",presentationUs[i]>=0);
                    int expected=(int)((presentationUs[i]*30+500000)/1000000);
                    JSONObject row=new JSONObject().put("sample",i).put("receipt_us",presentationUs[i]).put("released_us",releasedUs[i])
                            .put("receipt_index",expected).put("before_ms",before[i]).put("after_ms",after[i]);
                    rows.put(row);
                    int actual=FrameIdentity.decode(pixels(played[i]),W,H);
                    row.put("play_index",actual);
                    // The compositor screenshot is taken after PixelCopy: record its independent
                    // identity but do not pretend these two capture instants are identical.
                    row.put("screen_index",FrameIdentity.decode(pixels(displayed[i]),W,H));
                    Bitmap a=cached.getFrameAtIndex(expected), b=encoded.getFrameAtIndex(expected);
                    try{
                        assertNotNull("Missing proxy frame",a); assertNotNull("Missing export frame",b);
                        int proxyId=FrameIdentity.decode(pixels(a),W,H);
                        int exportId=FrameIdentity.decode(pixels(b),W,H);
                        row.put("proxy_index",proxyId).put("export_index",exportId);
                        save(a,new File(dir,"proxy-"+i+".png"),files);
                        save(b,new File(dir,"export-"+i+".png"),files);
                        matches &= actual==expected && proxyId==expected && exportId==expected;
                    } finally {if(a!=null)a.recycle();if(b!=null)b.recycle();}
                }
            }
            assertTrue("Encoded frame ID does not match the independently recorded presentation receipt",matches);
            report.put("status","PASS");
            android.util.Log.i("MediaQC","Frame identity "+rows);
        } catch(Exception | AssertionError failure){
            report.put("status","FAIL").put("error",failure.toString());
            android.util.Log.e("MediaQC","Frame identity "+rows);
            preserveProxy(dir); preservePartialCaptures(dir);
            throw failure;
        } finally {
            Files.write(new File(dir,"frame-identity.json").toPath(),report.toString(2).getBytes(StandardCharsets.UTF_8));
            for(Bitmap b:played)if(b!=null)b.recycle();
            for(Bitmap b:displayed)if(b!=null)b.recycle();
        }
    }

    private JSONObject sample(String id, int i, int[] observed, int[][] expected, int[] negative,
                              boolean play) throws Exception {
        double error = distance(observed, expected[i]);
        double borderError = distance(observed, expected[i], true);
        double bypassError = distance(observed, negative);
        double signal = distance(expected[i], negative);
        // The middle of a fast transform can shift during capture. Endpoints are held still.
        double limit = (play ? 14 : 10) + (i == 1 && play ? Math.min(22, .22 * signal) : 0);
        String where = id + (play ? " Play " : " export ") + times[i];
        assertTrue(where + " reference error " + error + " > " + limit, error <= limit);
        assertTrue(where + " border error " + borderError + " > " + limit, borderError <= limit);
        if (i == 2 || id.endsWith("/static") || signal > 12) {
            assertTrue(where + " no visible improvement over bypass: error " + error + ", bypass " + bypassError,
                    error < bypassError && bypassError - error > .015 * signal);
        }
        JSONObject result = new JSONObject().put("time_ms", play ? times[i] : frameTimeUs[i] / 1000)
                .put("frame_index", frameIndex[i]).put("frame_time_us", frameTimeUs[i])
                .put("expected", 0).put("actual", error).put("border_error", borderError)
                .put("tolerance", limit).put("bypass_error", bypassError).put("reference_signal", signal);
        if (play) result.put("capture", "PixelCopy.SurfaceView")
                .put("reference_transfer", "unchanged")
                .put("frame_source", presentationUs[i] >= 0 ? "ExoPlayer.metadata" : "direct-clock")
                .put("presentation_us", presentationUs[i])
                .put("before_ms", before[i]).put("after_ms", after[i]);
        return result;
    }
}
