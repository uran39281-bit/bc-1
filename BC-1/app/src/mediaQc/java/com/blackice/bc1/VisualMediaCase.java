package com.blackice.bc1;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Typeface;
import android.graphics.Rect;
import android.media.MediaMetadataRetriever;
import androidx.media3.exoplayer.ExoPlayer;
import android.os.Build;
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
import com.blackice.bc1.editor.EffectInstance;
import com.blackice.bc1.editor.Motion;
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
    private static final int W = 160, H = 90;
    private static final int[] START = {300, 1500, 3120}, LIMIT = {880, 2060, 3820};
    private final long[] times = new long[3], before = new long[3], after = new long[3];
    private final Bitmap[] played = new Bitmap[3];
    private final long[] frameIndex = new long[3], frameTimeUs = new long[3];
    private final Bitmap[] displayed = new Bitmap[3];
    private File playedProxy;
    private boolean exactCompletionIdentity;
    private double visualizerRms;
    private ExoPlayer observedPlayer;
    private PlayFrameReceipt queued;
    private final long[] releasedUs = {-1, -1, -1};
    private final long[] presentationUs = {-1, -1, -1};
    // Main-thread polls at 4 ms rarely land inside the 12 ms copy budget after a
    // release while the emulator is busy just after Play (run 377 window-0
    // misses). Each decoder queue callback also schedules the current attempt's
    // check three milliseconds later. The receipt still applies a display-latch
    // guard, so an early callback only wakes the poller and cannot label a buffer
    // before SurfaceFlinger has had one display period to present it.
    private static HandlerThread armThread;
    private static Handler armHandler;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile Runnable armedCheck;
    private final Runnable runArmedCheck = () -> {
        Runnable check = armedCheck;
        if (check != null) check.run();
    };
    private final Runnable postArmedCheck = () -> mainHandler.postAtFrontOfQueue(runArmedCheck);

    private static synchronized Handler armHandler() {
        if (armHandler == null) {
            armThread = new HandlerThread("MediaQC-release-arm");
            armThread.start();
            armHandler = new Handler(armThread.getLooper());
        }
        return armHandler;
    }

    private void armAtQueue() {
        if (armedCheck == null) return;
        armHandler().postDelayed(postArmedCheck, 3);
    }

    // Measure a prepared player's submitted frame independently of all image
    // comparisons. Each player gets its own counter so a released player cannot
    // publish an old timestamp after a seek and resume.
    private PlayFrameReceipt observePlayer(androidx.media3.common.Player active) {
        if (!(active instanceof ExoPlayer)) return null;
        ExoPlayer player = (ExoPlayer)active;
        if (observedPlayer != player) {
            PlayFrameReceipt current = new PlayFrameReceipt();
            player.setVideoFrameMetadataListener((pts, releaseNs, format, codecFormat) -> {
                long nowNs = System.nanoTime();
                current.record(pts, releaseNs, nowNs);
                armAtQueue();
            });
            queued = current;
            observedPlayer = player;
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
        if (waitFor(ready, timeout, pollMs)) return;
        String[] error = new String[1];
        inst.runOnMainSync(() -> error[0] = captureDebug(editor));
        fail(message + " " + error[0]);
    }

    private boolean waitFor(Predicate<EditorActivity> ready, long timeout, int pollMs) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + timeout;
        AtomicBoolean ok = new AtomicBoolean();
        do {
            inst.runOnMainSync(() -> ok.set(ready.test(editor)));
            if (ok.get()) return true;
            Thread.sleep(pollMs);
        } while (SystemClock.elapsedRealtime() < deadline);
        return false;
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
        PlayFocusRecovery recovery = new PlayFocusRecovery();
        Predicate<EditorActivity> focused = a -> recovery.ready(a.hasWindowFocus(),
                a.getWindow().getDecorView().isShown());
        if (waitFor(focused, 10000, 20)) return;

        boolean[] promote = new boolean[1];
        inst.runOnMainSync(() -> promote[0] = recovery.promoteAfterTimeout(editor.hasWindowFocus(),
                editor.getWindow().getDecorView().isShown()));
        if (promote[0]) promoteExistingEditor(inst, editor);
        await(focused, 10000, "Editor window not focused before Play after one foreground promotion");
    }

    static void promoteExistingEditor(Instrumentation inst, EditorActivity editor) {
        promoteExistingTask(inst, editor);
    }

    // Promote only the scenario's task. Starting a new activity could make
    // the screenshot refer to a different editor or patch-notes dialog.
    static void promoteExistingTask(Instrumentation inst, Activity activity) {
        AtomicInteger taskId = new AtomicInteger(-1);
        inst.runOnMainSync(() -> {
            if (!activity.isFinishing() && !activity.isDestroyed()) taskId.set(activity.getTaskId());
        });
        if (taskId.get() < 0) fail("Cannot promote a retired activity");
        ActivityManager manager = activity.getSystemService(ActivityManager.class);
        for (ActivityManager.AppTask task : manager.getAppTasks()) {
            ActivityManager.RecentTaskInfo info = task.getTaskInfo();
            int id = Build.VERSION.SDK_INT >= 29 ? info.taskId : info.id;
            if (id == taskId.get()) {
                task.moveToFront();
                return;
            }
        }
        fail("Cannot promote missing app task " + taskId.get());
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

    private void capture(int index) throws Exception {
        java.util.Arrays.fill(readinessRejects, 0);
        for (int attempt = 0; attempt < 32; attempt++) {
            // Allocate first, then check the receipt and submit the copy in one
            // main-thread dispatch. A second dispatch can consume the release budget.
            if (captureOnce(index, attempt)) return;
            Thread.sleep(4);
        }
        fail("No unambiguous running frame within the original sample window " + index);
    }

    private boolean captureOnce(int index, int attempt) throws Exception {
        int[] point = new int[2];
        Rect crop = new Rect();
        // PixelCopy reads the buffer actually queued on the visible SurfaceView.
        // Keep a separate compositor screenshot including the overlaid timecode.
        // Never substitute an offscreen render or the cached video for a Play capture.
        Bitmap buffer = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        played[index] = buffer;
        // Do not use -1 as the pending marker. Run #399's API 35 emulator
        // returned -1 from a completed native readback request, so the old
        // sentinel collision skipped the enclosing clock read and made all
        // 46 cases on that shard fail without the bounded transient retry.
        AtomicInteger status = new AtomicInteger(PlayCaptureRetry.PENDING);
        AtomicBoolean timingRejected = new AtomicBoolean(false);
        CountDownLatch copied = new CountDownLatch(1);
        androidx.media3.common.Player[] copyPlayer = new androidx.media3.common.Player[1];
        PlayFrameReceipt[] copyReceipt = new PlayFrameReceipt[1];
        PlayCaptureHold hold = new PlayCaptureHold();
        PlayCaptureResume resume = new PlayCaptureResume();
        before[index] = after[index] = -1;
        String[] missedWindow = new String[1];
        Predicate<EditorActivity> step = a -> {
            androidx.media3.common.Player activePlayer = a.player;
            if (activePlayer == null) return false;
            long clock = activePlayer.getCurrentPosition();
            PlayCaptureWindow.State window = PlayCaptureWindow.evaluate(
                    activePlayer.getPlayWhenReady(),
                    activePlayer.getPlaybackState() == androidx.media3.common.Player.STATE_ENDED,
                    playing(a), clock, START[index], LIMIT[index]);
            if (window == PlayCaptureWindow.State.MISSED) {
                missedWindow[0] = "Missed playback window " + index + " at " + clock + "ms "
                        + captureDebug(a) + readinessSummary();
                copied.countDown();
                return true;
            }
            // Attach the listener before the sample starts, but never accept an
            // unfocused/hidden surface or a frame outside the original window.
            PlayFrameReceipt receipt = observePlayer(activePlayer);
            if (window != PlayCaptureWindow.State.READY) return false;
            // Do not consume the timed window with a second main-thread round trip.
            a.surface.getLocationOnScreen(point);
            crop.set(point[0], point[1], point[0] + a.surface.getWidth(), point[1] + a.surface.getHeight());
            clock = activePlayer.getCurrentPosition();
            if (clock < START[index] || clock > LIMIT[index]) return false;
            long requestNs = System.nanoTime();
            long pts = receipt != null ? receipt.captureReadyResult(
                    clock, START[index], LIMIT[index], requestNs, exactCompletionIdentity) : -1;
            if (receipt != null && pts < 0) {
                readinessRejects[(int)-pts]++;
                return false;
            }
            if (receipt != null) {
                long released = receipt.releasedAt(requestNs);
                if (!PlayFrameReceipt.inWindow(released, clock, START[index], LIMIT[index])) {
                    readinessRejects[-PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW]++;
                    return false;
                }
                releasedUs[index] = released;
            }
            before[index] = clock;
            presentationUs[index] = pts;
            copyPlayer[0] = activePlayer;
            copyReceipt[0] = receipt;
            IntConsumer complete = result -> {
                // API 34+ invokes this directly at copy completion, not after
                // unrelated main-looper work. For exact captures we separately
                // corroborate the running copy on the held Surface; completion
                // time alone cannot identify the source of the native readback.
                long completedNs = System.nanoTime();
                if (receipt != null && !exactCompletionIdentity && !receipt.sameFrameForReadback(
                        presentationUs[index], requestNs, completedNs, false)) {
                    timingRejected.set(true);
                }
                status.set(result);
                // Keep the selected frame held while the slow UI screenshot is
                // collected. Run #472 resumed here; evidence work then advanced
                // window 1 to 2592 ms before its first check. The actual Surface
                // copy still starts only from running Play and every original
                // clock/receipt/pixel assertion remains unchanged.
                resume.defer(hold.complete());
                mainHandler.postAtFrontOfQueue(copied::countDown);
            };
            // The request is accepted only from a real running Play surface.
            // Hold after submission so a slow emulator readback cannot replace
            // that named Surface buffer with later frames. No window, receipt,
            // pixel, or decoded-export assertion changes.
            boolean pauseAfterSubmit = hold.begin(activePlayer.isPlaying());
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                PixelCopy.Request request = PixelCopy.Request.Builder.ofSurface(editor.surface)
                        .setDestinationBitmap(buffer).build();
                PixelCopy.request(request, Runnable::run, result -> complete.accept(result.getStatus()));
            } else {
                PixelCopy.request(editor.surface, buffer, complete::accept, new Handler(Looper.getMainLooper()));
            }
            if (pauseAfterSubmit) activePlayer.pause();
            // Preserve the exact synthetic proxy on failures, so we can distinguish
            // a render/encode error from the visible decoder/compositor path.
            androidx.media3.common.MediaItem item = editor.player.getCurrentMediaItem();
            if (item != null && item.localConfiguration != null) {
                android.net.Uri uri = item.localConfiguration.uri;
                if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                    File candidate = new File(uri.getPath());
                    if (candidate.getParentFile() != null
                            && candidate.getParentFile().equals(new File(context.getCacheDir(), "bc1-preview-v12")))
                        playedProxy = candidate;
                }
            }
            return true;
        };
        // Main thread only: whichever of the poll or a release-armed check
        // first sees a decision submits it; the other then only observes it.
        boolean[] decided = new boolean[1];
        Predicate<EditorActivity> once = a -> decided[0] || (decided[0] = step.test(a));
        Throwable[] armedFailure = new Throwable[1];
        armedCheck = () -> {
            if (editor == null || decided[0]) return;
            try {
                once.test(editor);
            } catch (RuntimeException | Error e) {
                // Never let a scheduled check fail outside the test thread.
                armedFailure[0] = e;
                decided[0] = true;
                copied.countDown();
            }
        };
        try {
            await(once, index == 0 && attempt == 0 ? 90000 : 20000, "Missing playback window " + index, 4);
        } finally {
            armedCheck = null;
        }
        if (armedFailure[0] != null)
            throw new AssertionError("Release-armed capture check failed " + index, armedFailure[0]);
        assertTrue("Play surface capture timeout", copied.await(4, TimeUnit.SECONDS));
        try {
            assertNull(missedWindow[0], missedWindow[0]);
            if (PlayCaptureRetry.completed(status.get())) {
                // The player is intentionally paused at the selected Surface
                // buffer, so read its enclosing clock without requiring isPlaying.
                inst.runOnMainSync(() -> {
                    if (editor.player == copyPlayer[0])
                        after[index] = editor.player.getCurrentPosition();
                });
            }
            if (status.get() == PixelCopy.SUCCESS && exactCompletionIdentity && copyReceipt[0] != null) {
                long confirmed = confirmPlayReceipt(copyPlayer[0], copyReceipt[0],
                        buffer, presentationUs[index]);
                if (confirmed < 0) timingRejected.set(true);
                else presentationUs[index] = confirmed;
            }
            // Retry only a missing buffer or a timing ambiguity. The identical
            // native-copy check is independent of every reference/export score.
            if (PlayCaptureRetry.shouldRetry(timingRejected.get(), status.get(), PixelCopy.SUCCESS,
                    PixelCopy.ERROR_SOURCE_NO_DATA, attempt, before[index], after[index],
                    presentationUs[index], START[index], LIMIT[index])) {
                android.util.Log.i("MediaQC", "Retry timing/readback status=" + status.get() + " at "
                        + before[index] + ".." + after[index] + ", pts=" + presentationUs[index]);
                buffer.recycle();
                played[index] = null;
                return false;
            }
            assertFalse("Ambiguous decoder frame at " + before[index] + ".." + after[index]
                    + ", pts=" + presentationUs[index], timingRejected.get());
            assertEquals("Play surface read failed", PixelCopy.SUCCESS, status.get());
            Bitmap screen = inst.getUiAutomation().takeScreenshot();
            assertNotNull("No compositor capture", screen);
            try {
                assertTrue("Missing visible playback at " + before[index] + ".." + after[index]
                                + ", pts=" + presentationUs[index] + ", released=" + releasedUs[index],
                        PlayCaptureRetry.validCompletedWindow(before[index], after[index],
                                presentationUs[index], START[index], LIMIT[index]));
                assertTrue("Unusable surface bounds " + crop, crop.width() >= W && crop.height() >= H &&
                        new Rect(0, 0, screen.getWidth(), screen.getHeight()).contains(crop));
                android.util.Log.i("MediaQC", "Play " + crop + " at " + before[index] + ".." + after[index]
                        + readinessSummary());
                times[index] = (before[index] + after[index]) / 2;
                displayed[index] = Bitmap.createBitmap(screen, crop.left, crop.top, crop.width(), crop.height());
                if (displayed[index] == screen)
                    displayed[index] = screen.copy(Bitmap.Config.ARGB_8888, false);

                // Resume only after every slow screenshot/crop operation. Then
                // retain the existing requirement that Play is visibly running.
                resumeCapturePlayer(resume, copyPlayer);
                AtomicBoolean visible = new AtomicBoolean();
                inst.runOnMainSync(() -> visible.set(editor.player == copyPlayer[0] && playing(editor)));
                assertTrue("Playback stopped while checking screen", visible.get());
            } finally { screen.recycle(); }
            return true;
        } finally {
            // Also restore Play on every assertion/error/retry exit.
            resumeCapturePlayer(resume, copyPlayer);
        }
    }

    private long confirmPlayReceipt(androidx.media3.common.Player player, PlayFrameReceipt receipt,
                                    Bitmap running, long requestedPts) throws Exception {
        Bitmap held = Bitmap.createBitmap(running.getWidth(), running.getHeight(), Bitmap.Config.ARGB_8888);
        CountDownLatch copied = new CountDownLatch(1);
        AtomicInteger status = new AtomicInteger(PlayCaptureRetry.PENDING);
        long[] interval = new long[2];
        boolean[] submitted = new boolean[1];
        try {
            // The original copy has already started in running Play and the
            // existing hold is in effect. Wait only on the paused player, so
            // a continuous stream of future callbacks cannot starve the gate.
            boolean settled = waitFor(a -> {
                if (a.player != player || player.getPlayWhenReady()
                        || !a.surface.isShown() || !a.surface.getHolder().getSurface().isValid()) return false;
                long now = System.nanoTime();
                if (receipt.settledReadbackPts(requestedPts, now, now) < 0) return false;
                interval[0] = now;
                IntConsumer complete = result -> {
                    interval[1] = System.nanoTime();
                    status.set(result);
                    copied.countDown();
                };
                if (Build.VERSION.SDK_INT >= 34) {
                    PixelCopy.Request request = PixelCopy.Request.Builder.ofSurface(a.surface)
                            .setDestinationBitmap(held).build();
                    PixelCopy.request(request, Runnable::run, result -> complete.accept(result.getStatus()));
                } else {
                    PixelCopy.request(a.surface, held, complete::accept, mainHandler);
                }
                submitted[0] = true;
                return true;
            }, 250, 4);
            if (!settled) return -1;
            assertTrue("Held Surface confirmation timeout", copied.await(4, TimeUnit.SECONDS));
            if (status.get() != PixelCopy.SUCCESS) return -1;
            AtomicBoolean samePlayer = new AtomicBoolean();
            inst.runOnMainSync(() -> samePlayer.set(editor.player == player && !player.getPlayWhenReady()));
            if (!samePlayer.get()) return -1;
            return receipt.confirmedReadbackPts(requestedPts, interval[0], interval[1], running.sameAs(held));
        } finally {
            // A timed-out native request may still own the destination.
            if (!submitted[0] || copied.getCount() == 0) held.recycle();
        }
    }

    private void resumeCapturePlayer(PlayCaptureResume resume,
                                     androidx.media3.common.Player[] copyPlayer) {
        if (!resume.consume()) return;
        inst.runOnMainSync(() -> {
            androidx.media3.common.Player player = copyPlayer[0];
            if (player != null && editor.player == player
                    && player.getPlaybackState() != androidx.media3.common.Player.STATE_ENDED)
                player.play();
        });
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
            // Prepare at the origin while paused so proxy generation and decoder
            // startup cannot consume most of window 0. Runs #411 and #413 both
            // reached effect/24's first native copy after 730 ms, leaving no room
            // to retry an ambiguous readback before the unchanged 880 ms limit.
            inst.runOnMainSync(() -> {
                editor.selected = -1;
                editor.previewControls.invalidate();
                editor.seek(0);
                editor.preparePreview(false);
            });
            await(a -> PlayCaptureWindow.preRollReady(a.player != null, a.previewPending,
                    a.player != null && a.player.getPlayWhenReady(),
                    a.player != null && a.player.getPlaybackState() == androidx.media3.common.Player.STATE_READY,
                    a.player == null ? -1 : a.player.getCurrentPosition()),
                    30000, "Paused Play pre-roll did not settle at the timeline origin");
            awaitFocusedWindow();
            inst.runOnMainSync(() -> editor.player.play());
            capture(0);
            if (seek) {
                inst.runOnMainSync(() -> { editor.pausePlayback(); editor.seek(1150); });
                await(a -> a.player == null && a.live.lastFrameMs() == 1150 && a.live.lastError() == null,
                        20000, "Paused seek did not settle");
                awaitFocusedWindow();
                inst.runOnMainSync(() -> editor.togglePlay());
            }
            capture(1);
            capture(2);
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

    private EditProject splitProject(String id, File dir) throws Exception {
        EditProject p=new EditProject();p.name=id;p.previewHeight=360;p.frameRate=30;p.setCanvasRatio("16:9");
        boolean still=id.contains("/image/");int count=MediaFixtures.splitCount(id);
        String[] sources={"warm.mp4","cool.mp4","red.mp4","blue.mp4"};
        for(int i=0;i<count;i++){
            File video=new File(dir,"panel-"+i+".mp4");
            try(java.io.InputStream asset=inst.getContext().getAssets().open(sources[i])){
                Files.copy(asset,video.toPath());
            }
            File input=video;
            if(still){
                input=new File(dir,"panel-"+i+".png");
                try(MediaMetadataRetriever reader=new MediaMetadataRetriever()){
                    reader.setDataSource(video.getPath());
                    Bitmap frame=reader.getFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST);
                    assertNotNull("Panel source could not be decoded",frame);
                    try{save(frame,input,new JSONArray());}finally{frame.recycle();}
                }
                assertTrue(video.delete());
            }
            EditProject.Clip clip=new com.blackice.bc1.editor.MediaImporter(context).importClip(
                    android.net.Uri.fromFile(input),false);
            assertEquals(still,clip.image);assertEquals(320,clip.width);assertEquals(180,clip.height);
            clip.track=i;clip.startMs=0;clip.volume=0;
            // Existing red/blue sources are three seconds. Use their first two
            // seconds at half speed to test independent timing for four seconds.
            clip.speed=(!still&&i>=2)?.5f:1f;
            clip.inMs=0;clip.outMs=(!still&&i>=2)?2000:4000;
            assertTrue(clip.sourceDurationMs>=clip.outMs);
            p.clips.add(clip);
        }
        java.util.List<Integer> selected=new java.util.ArrayList<>();
        for(int i=0;i<count;i++)selected.add(i);
        com.blackice.bc1.editor.SplitScreenLayout.Layout layout=id.contains("/stacked/")?
            com.blackice.bc1.editor.SplitScreenLayout.Layout.STACKED:id.contains("/three-top/")?
            com.blackice.bc1.editor.SplitScreenLayout.Layout.THREE_TOP:count==2?
            com.blackice.bc1.editor.SplitScreenLayout.Layout.SIDE_BY_SIDE:count==3?
            com.blackice.bc1.editor.SplitScreenLayout.Layout.THREE_LEFT:
            com.blackice.bc1.editor.SplitScreenLayout.Layout.GRID;
        com.blackice.bc1.editor.SplitScreenLayout.apply(p,selected,layout);
        p.validate();return p;
    }

    // Independent oracle: decode each distinct source at the requested time,
    // place it in a fixed reference rectangle; never read the applied transform.
    private int[] splitReference(EditProject p,long ms,File file,JSONArray evidence) throws Exception {
        int count=p.clips.size();
        int[][] cells=splitCells(p.name,count);
        boolean bypass=p.name.endsWith("/bypass");
        Bitmap composite=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        try{
            composite.eraseColor(Color.BLACK);Canvas canvas=new Canvas(composite);
            for(int i=bypass?count-1:0;i<count;i++){
                EditProject.Clip clip=p.clips.get(i);
                // Read the original test file independently of the imported copy.
                String path=new File(file.getParentFile(),"panel-"+i+(clip.image?".png":".mp4")).getPath();
                Bitmap source;
                if(clip.image)source=android.graphics.BitmapFactory.decodeFile(path);
                else try(MediaMetadataRetriever reader=new MediaMetadataRetriever()){
                    reader.setDataSource(path);
                    source=reader.getFrameAtTime(Math.round(ms*clip.speed*1000),MediaMetadataRetriever.OPTION_CLOSEST);
                }
                assertNotNull("Missing independent decoded panel "+i,source);
                try{
                    int[] c=bypass?new int[]{0,0,W,H}:cells[i];
                    android.graphics.RectF box=new android.graphics.RectF(c[0],c[1],c[2],c[3]);
                    float scale=Math.min(box.width()/source.getWidth(),box.height()/source.getHeight());
                    float w=source.getWidth()*scale,h=source.getHeight()*scale;
                    canvas.drawBitmap(source,null,new android.graphics.RectF(box.centerX()-w/2,box.centerY()-h/2,
                            box.centerX()+w/2,box.centerY()+h/2),new Paint(Paint.FILTER_BITMAP_FLAG));
                }finally{source.recycle();}
            }
            save(composite,file,evidence);return pixels(composite);
        }finally{composite.recycle();}
    }

    private int[] reference(EditProject fixed, long ms, File path, JSONArray files) throws Exception {
        if(MediaFixtures.splitScreenCase(fixed.name))return splitReference(fixed,ms,path,files);
        Bitmap frame = LayerCapture.render(context, fixed, fixed.clips.get(0).id, ms, 360);
        try {
            if (MediaFixtures.visualizerCase(fixed.name) && !fixed.overlays.isEmpty()) {
                Bitmap composite = frame.copy(Bitmap.Config.ARGB_8888, true);
                try {
                    drawFixtureVisualizer(composite, ms >= 1100 && ms < 2600);
                    save(composite, path, files);
                    return pixels(composite);
                } finally { composite.recycle(); }
            }
            if (MotionFixtures.labDolly(fixed.name) && !fixed.overlays.isEmpty()) {
                Bitmap composite=frame.copy(Bitmap.Config.ARGB_8888,true);
                try {
                    drawFixtureTitle(composite,false);
                    save(composite,path,files);
                    return pixels(composite);
                } finally { composite.recycle(); }
            }
            if (MediaFixtures.textPathCase(fixed.name) && !fixed.overlays.isEmpty()) {
                // LayerCapture intentionally returns only the selected source layer.
                // The title fixture is a two-layer composition, not a clip effect.
                // Draw a separate expected title over the source, independent of
                // the production OverlayPainter, TextPath and TextPathLayout.
                assertEquals(1, fixed.overlays.size());
                Bitmap composite = frame.copy(Bitmap.Config.ARGB_8888, true);
                try {
                    drawFixtureTitle(composite, fixed.overlays.get(0).textPath != null);
                    save(composite, path, files);
                    return pixels(composite);
                } finally { composite.recycle(); }
            }
            save(frame, path, files);
            return pixels(frame);
        } finally { frame.recycle(); }
    }

    // The existing red.mp4 fixture is a constant-amplitude sine. In the
    // interior of its decoded audio, peak = RMS * sqrt(2); all 32 bars
    // should have this height. Outside the placed trim only quiet bars
    // remain. Do not call AudioWaveform, AudioVisualizer or OverlayPainter.
    private void drawFixtureVisualizer(Bitmap frame, boolean active) {
        float unit = Math.min(frame.getWidth(), frame.getHeight());
        float width = .72f * unit;
        float height = Math.max(.008f * unit,
                active ? .28f * unit * (float)(visualizerRms * Math.sqrt(2)) : 0);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xFFFF00FF);
        paint.setStrokeWidth(width / 32 * .55f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        Canvas canvas = new Canvas(frame);
        canvas.translate(frame.getWidth() / 2f, frame.getHeight() / 2f);
        canvas.scale(1.5f, 4f);
        for (int i = 0; i < 32; i++) {
            float x = width * ((i + .5f) / 32 - .5f);
            canvas.drawLine(x, -height, x, height, paint);
        }
    }

    private void checkVisualizer(JSONObject sample, int index, int[] observed, int[][] expected) throws Exception {
        boolean active = index == 1;
        int[] opposite = expected[active ? 0 : 1];
        double other = distance(observed, opposite), signal = distance(expected[index], opposite);
        assertTrue("Audio Visualizer: quiet and active references must differ", signal > 1);
        assertTrue("Audio Visualizer: wrong source-time window",
                sample.getDouble("actual") + .015 * signal < other);
        assertTrue("Audio Visualizer: visible bars required", sample.getDouble("reference_signal") > 1);
        sample.put("reference_audio_active", active).put("source_rms", visualizerRms)
                .put("other_window_error", other).put("window_signal", signal);
    }

    // Independent oracle for the deliberately fixed, centered, single-line
    // CURVED TITLE fixture: 210% scale, 95% upward bend, +20% path offset.
    // Do not read the authored style or run the shared production path layout,
    // so a broken project reload, renderer, or path parameter is observable.
    private static void drawFixtureTitle(Bitmap frame, boolean curved) {
        final String title = "CURVED TITLE";
        final float scale = 2.1f;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        paint.setColor(0xFFFFD020);
        float width = frame.getWidth(), height = frame.getHeight();
        float nominal = Math.min(width, height) * .065f * scale;
        paint.setTextSize(nominal);
        float measured = paint.measureText(title);
        paint.setTextSize(Math.min(nominal, nominal * width * .9f / measured) / scale);
        paint.setShadowLayer(3 / scale, 0, 2 / scale, Color.BLACK);
        Canvas canvas = new Canvas(frame);
        canvas.translate(width / 2, height / 2);
        canvas.scale(scale, scale);
        if (curved) {
            float advance = paint.measureText(title);
            float span = Math.max(advance * 1.5f, paint.getTextSize() * 4);
            Path curve = new Path();
            curve.moveTo(-span / 2, 0);
            curve.quadTo(0, -.475f * span, span / 2, 0);
            float start = Math.max(0, new PathMeasure(curve, false).getLength() - advance) * .6f;
            paint.setTextAlign(Paint.Align.LEFT);
            canvas.drawTextOnPath(title, curve, start, 0, paint);
        } else {
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(title, 0, 0, paint);
        }
    }

    private static void checkDollySubject(JSONObject sample,int[] observed,int[] expected,int[] background)
            throws Exception {
        double signal=distance(expected,background),error=distance(observed,background);
        assertTrue("Dolly Zoom requires a visible fixed subject",signal>1 &&
                error>sample.getDouble("actual")+.015*signal);
        sample.put("foreground_signal",signal).put("background_error",error);
    }

    private static void checkTitle(JSONObject sample, int[] observed, int[] curved,
                                   int[] straight, int[] bare) throws Exception {
        double noTitleSignal = distance(curved, bare), straightSignal = distance(straight, bare);
        double noTitleError = distance(observed, bare);
        assertTrue("Text Along Path: both title controls must be visibly present and distinct",
                noTitleSignal > 1 && straightSignal > 1 && distance(curved, straight) > 1);
        assertTrue("Text Along Path: missing title matches better than the expected curve",
                noTitleError - sample.getDouble("actual") > .015 * noTitleSignal);
        sample.put("no_title_signal", noTitleSignal).put("straight_title_signal", straightSignal)
                .put("no_title_error", noTitleError);
    }

    // Dark Mask has a simple independent oracle: scale the opaque fixture's
    // bypass RGB directly, not a second render through the shader under test.
    private static int[] darkReference(int[] control, String id, long ms, File path, JSONArray files)
            throws Exception {
        double factor = 1 - MediaFixtures.darkStrength(id, ms) * MediaFixtures.darkDim(id, ms);
        int[] result = new int[control.length];
        for (int n = 0; n < control.length; n++) {
            int c = control[n];
            result[n] = Color.rgb((int)Math.round(Color.red(c)*factor),
                    (int)Math.round(Color.green(c)*factor), (int)Math.round(Color.blue(c)*factor));
        }
        Bitmap reference = Bitmap.createBitmap(result, W, H, Bitmap.Config.ARGB_8888);
        try { save(reference, path, files); } finally { reference.recycle(); }
        return result;
    }

    // Compare two-pixel RGB blocks. Keep the perimeter separate so the large
    // interior cannot hide an incorrect black strip along a video edge.
    static double distance(int[] a, int[] b) {
        return distance(a, b, false);
    }

    static double distance(int[] a, int[] b, boolean border) {
        double sum = 0;
        int count = 0;
        for (int y = 0; y < H; y += 2) for (int x = 0; x < W; x += 2) {
            boolean edge = x == 0 || y == 0 || x == W - 2 || y == H - 2;
            if (edge != border) continue;
            int i = y * W + x;
            for (int k = 0; k < 24; k += 8) {
                int delta = 0;
                for (int p = 0; p < 4; p++) {
                    int offset = i + (p / 2) * W + p % 2;
                    delta += ((a[offset] >>> k) & 255) - ((b[offset] >>> k) & 255);
                }
                sum += delta * delta / 16.0;
                count++;
            }
        }
        return Math.sqrt(sum / count);
    }

    private static JSONObject phase(String method, JSONArray samples, JSONArray evidence) throws Exception {
        return new JSONObject().put("method", method)
                .put("test_id", "com.blackice.bc1.FullMediaTest#actualPlaybackAndExport")
                .put("metric", "RGB block RMS error against fixed-parameter reference")
                .put("samples", samples).put("evidence", evidence);
    }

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

    void probeFrameIdentity(File source, File dir) throws Exception {
        probeFrameIdentity(source,dir,100);
    }

    void probeFrameIdentity(File source, File dir, int ratePercent) throws Exception {
        EditProject p=new EditProject();
        p.name="Synthetic frame identity";
        p.frameRate=30; p.previewHeight=360; p.setCanvasRatio("16:9");
        EditProject.Clip clip=new com.blackice.bc1.editor.MediaImporter(context)
                .importClip(android.net.Uri.fromFile(source),false);
        assertFalse(clip.image);
        assertEquals(320,clip.width); assertEquals(180,clip.height);
        assertTrue(clip.sourceDurationMs>=4000);
        clip.outMs=40L*ratePercent; clip.speed=ratePercent/100f; clip.volume=0;
        // Nonconstant opacity forces the same prepared playback route as the baseline.
        clip.motion.put(com.blackice.bc1.editor.Motion.OPACITY,new com.blackice.bc1.editor.Motion.Key(0,.90f));
        clip.motion.put(com.blackice.bc1.editor.Motion.OPACITY,new com.blackice.bc1.editor.Motion.Key(3000,1f));
        p.clips.add(clip); p.validate(); new ProjectStore(context).save(p);
        JSONArray rows=new JSONArray(), files=new JSONArray();
        JSONObject report=new JSONObject().put("samples",rows).put("evidence",files).put("rate_percent",ratePercent);
        try {
            exactCompletionIdentity = true;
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
                        int sourceIndex=expected*ratePercent/100;
                        matches &= actual==sourceIndex && proxyId==sourceIndex && exportId==sourceIndex;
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

    void run(String id, File image, File video, File dir) throws Exception {
        // Fast-changing geometry and stochastic effects must corroborate the
        // original running native copy, not infer its PTS from request time.
        boolean part2Parameters = MediaFixtures.part2ParameterCase(id);
        boolean visualizer = MediaFixtures.visualizerCase(id);
        boolean splitScreen = MediaFixtures.splitScreenCase(id);
        exactCompletionIdentity = PlayFrameReceipt.requiresHeldConfirmation(id) || part2Parameters || MediaFixtures.textPathCase(id) || visualizer || splitScreen;
        boolean lab = MotionFixtures.labCase(id);
        boolean pulse = MotionFixtures.labPulse(id);
        boolean motion = id.startsWith("keyframe/") || lab;
        EditProject p = splitScreen ? splitProject(id,dir) : motion ? MotionFixtures.create(context, id, image, video)
                : MediaFixtures.create(context, id, image, video);
        File visualizerSource = null;
        if (visualizer) {
            visualizerSource = new File(dir, "visualizer-source.mp4");
            try (java.io.InputStream source = inst.getContext().getAssets().open("red.mp4")) {
                Files.copy(source, visualizerSource.toPath());
            }
            visualizerRms = AudioCases.fixtureRms(visualizerSource);
            assertTrue("Unexpected decoded fixture RMS", visualizerRms > .078 && visualizerRms < .099);
            EditProject.Clip audio = new com.blackice.bc1.editor.MediaImporter(context)
                    .importClip(android.net.Uri.fromFile(visualizerSource), true);
            audio.audioOnly = true;
            audio.track = EditProject.AUDIO_FIRST;
            audio.startMs = 1100; audio.inMs = 500; audio.outMs = 2000;
            p.clips.add(audio);
            EditProject.Overlay layer = com.blackice.bc1.editor.AudioVisualizer.create(audio.id, 0, 4000, 0xFFFF00FF);
            layer.scale = 1.5f; layer.heightScale = 4f;
            p.overlays.add(layer);
            p.validate();
        }
        assertEquals(4000, p.durationMs());
        ProjectStore store = new ProjectStore(context);
        store.save(p);
        if(splitScreen){
            p=store.load(p.id);assertEquals(MediaFixtures.splitCount(id),p.clips.size());
            java.util.Set<String> uris=new java.util.HashSet<>();
            for(EditProject.Clip clip:p.clips)assertTrue("Split Screen source repeated",uris.add(clip.uri));
        }
        if(MediaFixtures.textPathCase(id)){
            p=store.load(p.id);assertEquals(1,p.overlays.size());
            assertEquals("CURVED TITLE",p.overlays.get(0).text);
            assertEquals(.95f,p.overlays.get(0).textPath.bend,.00001f);
            assertEquals(.2f,p.overlays.get(0).textPath.offset,.00001f);
        }
        if (visualizer) {
            p = store.load(p.id);
            assertEquals(2, p.clips.size());
            assertEquals(1, p.overlays.size());
            EditProject.Clip audio = p.clips.get(1);
            assertTrue(audio.audioOnly);
            assertEquals(1100, audio.startMs);
            assertEquals(500, audio.inMs); assertEquals(2000, audio.outMs);
            assertEquals(audio.id, p.overlays.get(0).visualizerClipId);
            assertEquals(0, p.overlays.get(0).visualizerStyle);
            assertEquals(4f, p.overlays.get(0).heightScale, .00001f);
            assertEquals(evidence(visualizerSource).getString("sha256"),
                    evidence(new File(android.net.Uri.parse(audio.uri).getPath())).getString("sha256"));
        }
        boolean grain = MediaFixtures.grainCase(id);
        if (grain) {
            p = store.load(p.id);
            assertEquals(id, p.name);
            assertEquals(1, p.clips.get(0).effects().size());
            assertEquals(42, p.clips.get(0).effects().get(0).type);
            float[] values = p.clips.get(0).effects().get(0).resolved();
            assertEquals(MediaFixtures.grainSize(id), values[0], .00001f);
            assertEquals(.5f, values[1], .00001f);
            assertEquals(.92f, p.clips.get(0).effects().get(0).intensity, .00001f);
        }
        boolean darkMask = MediaFixtures.darkMaskCase(id);
        if (darkMask) {
            p = store.load(p.id);
            assertEquals(id, p.name);
            assertEquals(1, p.clips.get(0).effects().size());
            EffectInstance dark = p.clips.get(0).effects().get(0);
            assertEquals(87, dark.type);
            assertEquals(.5f, dark.resolved()[0], .00001f);
            assertEquals(.92f, dark.intensity, .00001f);
            if (id.endsWith("/intensity-keys") || MediaFixtures.darkParameterCase(id)) {
                boolean dim = MediaFixtures.darkParameterCase(id);
                java.util.List<Motion.Key> keys = dim ? dark.parameterMotion().keys(0)
                        : dark.motion.curves.get(Motion.INTENSITY);
                assertEquals(2, keys.size());
                assertEquals(MediaFixtures.START_MS, keys.get(0).timeMs);
                assertEquals(MediaFixtures.END_MS, keys.get(1).timeMs);
                assertEquals(dim ? .1f : 0f, keys.get(0).value, .00001f);
                assertEquals(dim ? .9f : .92f, keys.get(1).value, .00001f);
            }
        }
        boolean bwLevels = MediaFixtures.bwLevelsCase(id);
        if (bwLevels) {
            p = store.load(p.id);
            assertEquals(id, p.name);
            assertEquals(1,p.clips.get(0).effects().size());
            EffectInstance levels=p.clips.get(0).effects().get(0);
            assertEquals(86,levels.type);
            float[] values=levels.resolved();
            assertEquals(.25f,values[0],.00001f);assertEquals(.75f,values[1],.00001f);assertEquals(.7f,values[2],.00001f);
            if (id.endsWith("/intensity-keys")) assertEquals(2,levels.motion.curves.get(Motion.INTENSITY).size());
            if (MediaFixtures.bwParameterCase(id)) {
                assertEquals(.92f, levels.intensity, .00001f);
                java.util.List<Motion.Key> keys=levels.parameterMotion().keys(2);
                assertEquals(2, keys.size());
                assertEquals(MediaFixtures.START_MS, keys.get(0).timeMs);
                assertEquals(MediaFixtures.END_MS, keys.get(1).timeMs);
                assertEquals(.15f, keys.get(0).value, .00001f);
                assertEquals(.9f, keys.get(1).value, .00001f);
            }
        }
        if (part2Parameters) {
            p = store.load(p.id);
            assertEquals(id, p.name);
            assertEquals(1, p.clips.get(0).effects().size());
            EffectInstance creative = p.clips.get(0).effects().get(0);
            int type = MediaFixtures.part2Type(id), control = MediaFixtures.part2Control(type);
            long trim = MediaFixtures.part2Trim(id);
            assertEquals(trim, p.clips.get(0).inMs);
            assertEquals(trim + MediaFixtures.DURATION_MS, p.clips.get(0).outMs);
            assertEquals(type, creative.type);
            assertEquals(.92f, creative.intensity, .00001f);
            assertFalse("No strength animation in a named-control test", creative.motion.animated());
            assertArrayEquals(MediaFixtures.part2Params(type, .5f), creative.resolved(), .00001f);
            for (int c = 0; c < 4; c++) {
                java.util.List<Motion.Key> keys = creative.parameterMotion().keys(c);
                if (c != control) {
                    assertTrue("Unexpected additional parameter curve", keys.isEmpty());
                    continue;
                }
                assertEquals(2, keys.size());
                assertEquals(trim + MediaFixtures.START_MS, keys.get(0).timeMs);
                assertEquals(trim + MediaFixtures.END_MS, keys.get(1).timeMs);
                assertEquals(MediaFixtures.part2Start(type), keys.get(0).value, .00001f);
                assertEquals(MediaFixtures.part2End(type), keys.get(1).value, .00001f);
            }
        }
        boolean rgbSplit = MediaFixtures.rgbSplitCase(id);
        boolean parameterCase = rgbSplit || MediaFixtures.exposureCase(id);
        if (parameterCase) {
            // Both the editor and the exported snapshot must use the persisted curve.
            p = store.load(p.id);
            assertEquals(id, p.name);
            assertEquals(2, p.clips.get(0).effectType(rgbSplit ? 46 : 66).parameterMotion().keys(0).size());
            if (MediaFixtures.presetCase(id)) {
                java.util.List<Motion.Key> strength = p.clips.get(0).motion.curves.get(Motion.INTENSITY);
                assertEquals(2, strength.size());
                assertEquals(-500, strength.get(0).timeMs);
                assertEquals(1, strength.get(0).easingToNext);
                assertEquals(2800, strength.get(1).timeMs);
            }
        }
        if(lab){
            p=store.load(p.id);
            assertEquals(id,p.name);
            if(MotionFixtures.labDolly(id)){
                assertEquals(1,p.overlays.size());
                EditProject.Overlay subject=p.overlays.get(0);
                assertFalse(subject.motion.animated());
                assertEquals(2.1f,subject.scale,1e-6);
                assertEquals(4000L,subject.endMs);
            }
            assertTrue("Motion Lab keys did not survive reload",p.clips.get(0).motion.animated());
        }
        try {
            play(p, id.endsWith("/trim-seek-resume"));
            assertEquals("The media fixtures use a 30 fps timebase", 30, p.frameRate);
            for (int i = 0; i < 3; i++) {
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
            if (visualizer) { playFiles.put(evidence(visualizerSource)); exportFiles.put(evidence(visualizerSource)); }
            if(splitScreen)for(int i=0;i<p.clips.size();i++){
                File source=new File(dir,"panel-"+i+(p.clips.get(i).image?".png":".mp4"));
                playFiles.put(evidence(source));exportFiles.put(evidence(source));
            }
            for (int i = 0; i < 3; i++) {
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
                int[] noTitle = null;
                if (MediaFixtures.textPathCase(id)) {
                    EditProject bare = MediaFixtures.bypass(p);
                    bare.overlays.clear();
                    noTitle = reference(bare, 0, new File(dir, "no-title.png"), playFiles);
                    exportFiles.put(playFiles.getJSONObject(playFiles.length() - 1));
                }
                int[][] expected = new int[3][], actual = new int[3][], decoded = new int[3][];
                float[] parameter = new float[3], strength = new float[3];
                int[][] backgrounds = MotionFixtures.labDolly(id) ? new int[3][] : null;
                int[][] alternateGrain = grain ? new int[3][] : null;
                int[][] neutralLevels = bwLevels ? new int[3][] : null;
                for (int i = 0; i < 3; i++) {
                    // Freeze at the actual export frame, never at an in-between time.
                    // An 8 ms offset can move every dot in an animated halftone grid.
                    long ms = frameTimeUs[i] / 1000;
                    File referenceFile = new File(dir, "reference-" + i + ".png");
                    if (darkMask) {
                        expected[i] = darkReference(control, id, ms, referenceFile, playFiles);
                    } else {
                        EditProject frozen = motion ? MotionFixtures.freeze(p, ms) : MediaFixtures.freeze(p, ms);
                        if (parameterCase) {
                            parameter[i] = frozen.clips.get(0).fx[0];
                            strength[i] = frozen.clips.get(0).intensity;
                        }
                        if(backgrounds!=null){
                            EditProject bare=frozen.copy();
                            bare.overlays.clear();
                            backgrounds[i]=reference(bare,ms,new File(dir,"background-"+i+".png"),playFiles);
                            exportFiles.put(playFiles.getJSONObject(playFiles.length()-1));
                        }
                        expected[i] = reference(frozen, ms, referenceFile, playFiles);
                    }
                    exportFiles.put(playFiles.getJSONObject(playFiles.length() - 1));
                    if (grain) {
                        alternateGrain[i] = reference(MediaFixtures.otherGrain(p), ms,
                                new File(dir, "alternate-grain-" + i + ".png"), playFiles);
                        exportFiles.put(playFiles.getJSONObject(playFiles.length() - 1));
                    }
                    if (bwLevels) {
                        neutralLevels[i] = reference(MediaFixtures.neutralLevels(p, ms), ms,
                                new File(dir, "neutral-levels-" + i + ".png"), playFiles);
                        exportFiles.put(playFiles.getJSONObject(playFiles.length() - 1));
                    }
                    actual[i] = pixels(played[i]);
                    Bitmap frame = retriever.getFrameAtTime(frameTimeUs[i], MediaMetadataRetriever.OPTION_CLOSEST);
                    assertNotNull("Missing decoded frame " + ms, frame);
                    try { decoded[i] = pixels(frame); } finally { frame.recycle(); }
                }
                // PixelCopy measures the video buffer before the display compositor
                // applies its transfer curve. Keep the independent controls in the
                // same space for the player surface and decoded file.
                for (int i = 0; i < 3; i++) {
                    live.put(sample(id, i, actual[i], expected, control, true));
                    encoded.put(sample(id, i, decoded[i], expected, control, false));
                    if(splitScreen){
                        checkPanels(live.getJSONObject(i),actual[i],expected[i],id,p.clips.size());
                        checkPanels(encoded.getJSONObject(i),decoded[i],expected[i],id,p.clips.size());
                    }
                    if (visualizer) {
                        checkVisualizer(live.getJSONObject(i), i, actual[i], expected);
                        checkVisualizer(encoded.getJSONObject(i), i, decoded[i], expected);
                    }
                    if (noTitle != null) {
                        checkTitle(live.getJSONObject(i), actual[i], expected[i], control, noTitle);
                        checkTitle(encoded.getJSONObject(i), decoded[i], expected[i], control, noTitle);
                    }
                    if(backgrounds!=null){
                        checkDollySubject(live.getJSONObject(i),actual[i],expected[i],backgrounds[i]);
                        checkDollySubject(encoded.getJSONObject(i),decoded[i],expected[i],backgrounds[i]);
                    }
                    if(lab){
                        double v=MotionFixtures.labValue(id,frameTimeUs[i]/1000);
                        live.getJSONObject(i).put("motion_lab_value",v);
                        encoded.getJSONObject(i).put("motion_lab_value",v);
                    }
                    if (grain) {
                        checkGrain(live.getJSONObject(i), id, actual[i], expected[i], alternateGrain[i]);
                        checkGrain(encoded.getJSONObject(i), id, decoded[i], expected[i], alternateGrain[i]);
                    }
                    if (darkMask) {
                        double mix = MediaFixtures.darkStrength(id, frameTimeUs[i]/1000);
                        double dim = MediaFixtures.darkDim(id, frameTimeUs[i]/1000);
                        for (JSONObject row : new JSONObject[]{live.getJSONObject(i), encoded.getJSONObject(i)}) {
                            row.put("reference_dark_strength", mix).put("reference_dark_dim", dim)
                                    .put("reference_dark_factor", 1-mix*dim);
                        }
                        if (MediaFixtures.darkParameterCase(id)) {
                            checkParameter(live.getJSONObject(i), "reference_dark_dim", (float)dim, i, actual[i], expected);
                            checkParameter(encoded.getJSONObject(i), "reference_dark_dim", (float)dim, i, decoded[i], expected);
                        }
                    }
                    if (bwLevels) {
                        double mix=MediaFixtures.bwStrength(id,frameTimeUs[i]/1000);
                        double midtone=MediaFixtures.bwMidtone(id,frameTimeUs[i]/1000);
                        checkLevels(live.getJSONObject(i),mix,midtone,actual[i],expected[i],neutralLevels[i]);
                        checkLevels(encoded.getJSONObject(i),mix,midtone,decoded[i],expected[i],neutralLevels[i]);
                        if (MediaFixtures.bwParameterCase(id)) {
                            checkParameter(live.getJSONObject(i),"reference_bw_midtone",(float)midtone,i,actual[i],expected);
                            checkParameter(encoded.getJSONObject(i),"reference_bw_midtone",(float)midtone,i,decoded[i],expected);
                        }
                    }
                    if (part2Parameters) {
                        int type = MediaFixtures.part2Type(id);
                        float value = MediaFixtures.part2Value(type, frameTimeUs[i]/1000);
                        checkParameter(live.getJSONObject(i), "reference_part2_value", value, i, actual[i], expected);
                        checkParameter(encoded.getJSONObject(i), "reference_part2_value", value, i, decoded[i], expected);
                        for (JSONObject sample : new JSONObject[]{live.getJSONObject(i), encoded.getJSONObject(i)}) {
                            sample.put("reference_part2_control", MediaFixtures.part2Control(type))
                                    .put("reference_part2_strength", .92)
                                    .put("reference_part2_trim_ms", MediaFixtures.part2Trim(id));
                        }
                    }
                    if (parameterCase) {
                        String field = rgbSplit ? "reference_angle" : "reference_exposure";
                        checkParameter(live.getJSONObject(i), field, parameter[i], i, actual[i], expected);
                        checkParameter(encoded.getJSONObject(i), field, parameter[i], i, decoded[i], expected);
                        if (MediaFixtures.presetCase(id)) {
                            live.getJSONObject(i).put("reference_strength", strength[i]);
                            encoded.getJSONObject(i).put("reference_strength", strength[i]);
                        }
                    }
                }
                // A pulse intentionally returns to the initial image. Require the
                // middle frame to differ from both held endpoints on both routes,
                // rather than applying the monotonic-ramp assertion to a pulse.
                if (visualizer) {
                    // The source is placed only in the middle window, not a ramp.
                    double change = distance(expected[1], expected[0]);
                    for (int[][] frames : new int[][][]{actual,decoded})
                        assertTrue("Frozen Audio Visualizer", distance(frames[1], frames[0]) > .30 * change
                                && distance(frames[1], frames[2]) > .30 * change);
                } else if(pulse){
                    double change=distance(expected[1],control);
                    assertTrue("Pulse did not return to its original state",distance(expected[2],control)<=1.0);
                    assertTrue("Pulse reference has no visible peak",change>12);
                    for(int[][] frames:new int[][][]{actual,decoded}){
                        assertTrue("Frozen pulse",distance(frames[1],frames[0])>.30*change
                                && distance(frames[1],frames[2])>.30*change);
                        assertTrue("Pulse did not return to the original size",
                                distance(frames[0],expected[0])<distance(frames[0],expected[1])
                                && distance(frames[2],expected[2])<distance(frames[2],expected[1]));
                        assertTrue("Pulse middle closer to bypass than peak",
                                distance(frames[1],expected[1])<distance(frames[1],control));
                    }
                }else{
                    double response = distance(expected[2], control);
                    assertTrue("Fixture lacks a visible endpoint vs bypass: " + response, response > 1.0);
                    if (!id.endsWith("/static")) {
                        for (int[][] frames : new int[][][]{actual, decoded}) {
                            double change = distance(expected[0], expected[2]);
                            assertTrue("Reference ramp has no signal " + change, change > 1);
                            double observed = distance(frames[0], frames[2]);
                            assertTrue("Frozen or inverted animation: actual change " + observed + ", expected " + change,
                                    observed > .30 * change && distance(frames[0], expected[0]) < distance(frames[0], expected[2]) &&
                                    distance(frames[2], expected[2]) < distance(frames[2], expected[0]));
                        }
                    }
                }
            }
            JSONObject row = new JSONObject().put("id", id).put("status", "PASS")
                    .put("playback", phase("running-surface-or-audio-capture", live, playFiles))
                    .put("export", phase("decoded-export", encoded, exportFiles));
            Files.write(new File(dir, "case.json").toPath(), row.toString(2).getBytes(StandardCharsets.UTF_8));
        } catch (Exception | AssertionError failure) {
            preservePartialCaptures(dir);
            if (playedProxy != null && playedProxy.isFile()) {
                try {
                    Files.copy(playedProxy.toPath(), new File(dir, "diagnostic-playback-proxy.mp4").toPath());
                } catch (Exception diagnosticFailure) {
                    android.util.Log.w("MediaQC", "Could not preserve failed synthetic proxy", diagnosticFailure);
                }
            }
            throw failure;
        } finally {
            for (Bitmap b : played) if (b != null) b.recycle();
            for (Bitmap b : displayed) if (b != null) b.recycle();
        }
    }

    // Explicit oracle geometry; deliberately not read from SplitScreenLayout or the project transform.
    private static int[][] splitCells(String id,int count){
        if(id.contains("/stacked/"))return new int[][]{{0,0,160,45},{0,45,160,90}};
        if(id.contains("/three-top/"))return new int[][]{{0,0,160,45},{0,45,80,90},{80,45,160,90}};
        return count==2?new int[][]{{0,0,80,90},{80,0,160,90}}:
               count==3?new int[][]{{0,0,80,90},{80,0,160,45},{80,45,160,90}}:
               new int[][]{{0,0,80,45},{80,0,160,45},{0,45,80,90},{80,45,160,90}};
    }

    private static void checkPanels(JSONObject row,int[] observed,int[] expected,String id,int count)throws Exception{
        int[][] cells=splitCells(id,count);
        assertEquals(count,cells.length);
        JSONArray errors=new JSONArray();
        for(int[] cell:cells){
            int cx=(cell[0]+cell[2])/2,cy=(cell[1]+cell[3])/2;
            double error=0;
            for(int y=cy-5;y<=cy+5;y++)for(int x=cx-5;x<=cx+5;x++){
                int a=observed[y*W+x],b=expected[y*W+x];
                error+=Math.abs(Color.red(a)-Color.red(b))+Math.abs(Color.green(a)-Color.green(b))
                        +Math.abs(Color.blue(a)-Color.blue(b));
            }
            error/=363;
            assertTrue("Missing or incorrect independent Split Screen panel: "+error,error<=15);
            errors.put(error);
        }
        row.put("panel_errors",errors);
    }

    // Distinguish levels from neutral grayscale, not only from the original color source.
    private static void checkLevels(JSONObject sample,double mix,double midtone,int[] observed,int[] intended,int[] neutral)throws Exception{
        double other=distance(observed,neutral),signal=distance(intended,neutral);
        if(mix>=.6){
            assertTrue("Non-default levels must visibly differ from neutral grayscale",signal>1);
            assertTrue("Frame must match the selected levels better than neutral grayscale",sample.getDouble("actual")<other);
        }
        sample.put("reference_bw_black",.25).put("reference_bw_white",.75).put("reference_bw_midtone",midtone)
            .put("reference_bw_strength",mix).put("neutral_levels_error",other).put("levels_control_signal",signal);
    }

    // Every sampled frame must distinguish the selected grain size from the other preset.
    private static void checkGrain(JSONObject sample, String id, int[] observed,
                                   int[] expected, int[] alternate) throws Exception {
        double alternateError = distance(observed, alternate);
        double error = distance(observed, expected);
        assertTrue("Selected grain must match its own reference better than the other variant",
                error < alternateError);
        assertTrue("Grain variants must be visually distinct", distance(expected, alternate) > 1);
        sample.put("reference_grain_size", MediaFixtures.grainSize(id))
                .put("reference_grain_speed", .5)
                .put("other_grain_error", alternateError)
                .put("grain_variant_signal", distance(expected, alternate));
    }

    private static void checkParameter(JSONObject sample, String field, float value, int index,
                                       int[] observed, int[][] expected) throws Exception {
        double other = Math.min(distance(observed, expected[(index + 1) % 3]),
                                distance(observed, expected[(index + 2) % 3]));
        assertTrue("Ambiguous " + field + " at sample " + index, sample.getDouble("actual") < other);
        sample.put(field, value).put("other_reference_error", other);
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
        if (MediaFixtures.visualizerCase(id) || (MotionFixtures.labPulse(id) ? i == 1 : i == 2) || id.endsWith("/static") || signal > 12) {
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
