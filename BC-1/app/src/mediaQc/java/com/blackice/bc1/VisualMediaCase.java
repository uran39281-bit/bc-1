package com.blackice.bc1;

import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.MediaMetadataRetriever;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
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
    private static final int W = 160, H = 90;
    private static final int[] START = {300, 1500, 3120}, LIMIT = {880, 2060, 3820};
    private final long[] times = new long[3], before = new long[3], after = new long[3];
    private final Bitmap[] played = new Bitmap[3];
    private final long[] frameIndex = new long[3], frameTimeUs = new long[3];
    private final Bitmap[] displayed = new Bitmap[3];
    private File playedProxy;
    private boolean proxySdrTransfer;

    private boolean hasSdrTransfer() throws Exception {
        if (playedProxy == null) return false;
        MediaExtractor reader = new MediaExtractor();
        try {
            reader.setDataSource(playedProxy.getPath());
            for (int i = 0; i < reader.getTrackCount(); i++) {
                MediaFormat f = reader.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/"))
                    return f.containsKey(MediaFormat.KEY_COLOR_TRANSFER) &&
                            f.getInteger(MediaFormat.KEY_COLOR_TRANSFER) == MediaFormat.COLOR_TRANSFER_SDR_VIDEO;
            }
            throw new AssertionError("No video track in playback proxy");
        } finally { reader.release(); }
    }

    // The encoded SDR preview carries the BT.709 transfer curve. The Android
    // display capture is sRGB. Transform both fixed and bypass references, never
    // the observed player pixels. Export comparisons stay in encoded space.
    private static int[] displayReference(int[] source) {
        int[] lut = new int[256];
        for (int v = 0; v < 256; v++) {
            double x = v / 255d;
            double linear = x < .081 ? x / 4.5 : Math.pow((x + .099) / 1.099, 1 / .45);
            double srgb = linear < .0031308 ? 12.92 * linear : 1.055 * Math.pow(linear, 1 / 2.4) - .055;
            lut[v] = (int)Math.round(srgb * 255);
        }
        int[] result = new int[source.length];
        for (int i = 0; i < source.length; i++) {
            int p = source[i];
            result[i] = Color.rgb(lut[Color.red(p)], lut[Color.green(p)], lut[Color.blue(p)]);
        }
        return result;
    }

    VisualMediaCase(Instrumentation inst) {
        this.inst = inst;
        context = inst.getTargetContext();
    }

    private void await(Predicate<EditorActivity> ready, long timeout, String message) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + timeout;
        AtomicBoolean ok = new AtomicBoolean();
        do {
            inst.runOnMainSync(() -> ok.set(ready.test(editor)));
            if (ok.get()) return;
            Thread.sleep(20);
        } while (SystemClock.elapsedRealtime() < deadline);
        String[] error = new String[1];
        inst.runOnMainSync(() -> error[0] = editor.previewDebug());
        fail(message + " " + error[0]);
    }

    private boolean playing(EditorActivity a) {
        return a.player != null && a.player.isPlaying() && a.surface.isShown()
                && a.surface.getHolder().getSurface().isValid() && a.hasWindowFocus()
                && !a.liveView.isShown() && !a.emptyPreview.isShown();
    }

    private void capture(int index) throws Exception {
        await(a -> playing(a) && a.player.getCurrentPosition() >= START[index],
                index == 0 ? 90000 : 20000, "Missing playback window " + index);
        int[] point = new int[2];
        Rect crop = new Rect();
        // PixelCopy reads the buffer actually queued on the visible SurfaceView.
        // Keep a separate compositor screenshot including the overlaid timecode.
        // Never substitute an offscreen render or the cached video for a Play capture.
        Bitmap buffer = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        played[index] = buffer;
        AtomicInteger status = new AtomicInteger(-1);
        CountDownLatch copied = new CountDownLatch(1);
        before[index] = after[index] = -1;
        inst.runOnMainSync(() -> {
            if (!playing(editor)) { copied.countDown(); return; }
            editor.surface.getLocationOnScreen(point);
            crop.set(point[0], point[1], point[0] + editor.surface.getWidth(), point[1] + editor.surface.getHeight());
            androidx.media3.common.Player activePlayer = editor.player;
            before[index] = activePlayer.getCurrentPosition();
            PixelCopy.request(editor.surface, buffer, result -> {
                status.set(result);
                if (editor.player == activePlayer && playing(editor))
                    after[index] = activePlayer.getCurrentPosition();
                copied.countDown();
            }, new Handler(Looper.getMainLooper()));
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
        });
        assertTrue("Play surface capture timeout", copied.await(4, TimeUnit.SECONDS));
        assertEquals("Play surface read failed", PixelCopy.SUCCESS, status.get());
        Bitmap screen = inst.getUiAutomation().takeScreenshot();
        assertNotNull("No compositor capture", screen);
        try {
            AtomicBoolean visible = new AtomicBoolean();
            inst.runOnMainSync(() -> visible.set(playing(editor)));
            assertTrue("Playback stopped while checking screen", visible.get());
            assertTrue("Missing visible playback at " + before[index] + ".." + after[index],
                    before[index] >= START[index] && before[index] <= after[index] && after[index] <= LIMIT[index]);
            assertTrue("Unusable surface bounds " + crop, crop.width() >= W && crop.height() >= H &&
                    new Rect(0, 0, screen.getWidth(), screen.getHeight()).contains(crop));
            android.util.Log.i("MediaQC", "Play " + crop + " at " + before[index] + ".." + after[index]);
            times[index] = (before[index] + after[index]) / 2;
            displayed[index] = Bitmap.createBitmap(screen, crop.left, crop.top, crop.width(), crop.height());
            if (displayed[index] == screen) displayed[index] = screen.copy(Bitmap.Config.ARGB_8888, false);
        } finally { screen.recycle(); }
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
            // Deselect to keep selection handles out of the displayed canvas.
            inst.runOnMainSync(() -> {
                editor.selected = -1;
                editor.previewControls.invalidate();
                editor.seek(0);
                editor.togglePlay();
            });
            capture(0);
            if (seek) {
                inst.runOnMainSync(() -> { editor.pausePlayback(); editor.seek(1150); });
                await(a -> a.player == null && a.live.lastFrameMs() == 1150 && a.live.lastError() == null,
                        20000, "Paused seek did not settle");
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

    private int[] reference(EditProject fixed, long ms, File path, JSONArray files) throws Exception {
        Bitmap frame = LayerCapture.render(context, fixed, fixed.clips.get(0).id, ms, 360);
        try {
            save(frame, path, files);
            return pixels(frame);
        } finally { frame.recycle(); }
    }

    // Compare spatial RGB signatures in two-pixel blocks, ignoring the outside canvas border.
    // Block averaging reduces codec and chroma-subsampling noise without discarding layout.
    static double distance(int[] a, int[] b) {
        double sum = 0;
        int count = 0;
        for (int y = 2; y < H - 2; y += 2) for (int x = 2; x < W - 2; x += 2) {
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

    void run(String id, File image, File video, File dir) throws Exception {
        boolean motion = id.startsWith("keyframe/");
        EditProject p = motion ? MotionFixtures.create(context, id, image, video)
                : MediaFixtures.create(context, id, image, video);
        assertEquals(4000, p.durationMs());
        new ProjectStore(context).save(p);
        try {
            play(p, id.endsWith("/trim-seek-resume"));
            proxySdrTransfer = hasSdrTransfer();
            JSONArray playFiles = new JSONArray(), exportFiles = new JSONArray();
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
                int[][] expected = new int[3][], actual = new int[3][], decoded = new int[3][];
                for (int i = 0; i < 3; i++) {
                    // Freeze at the actual export frame, never at an in-between time.
                    // An 8 ms offset can move every dot in an animated halftone grid.
                    assertEquals("The media fixtures use a 30 fps timebase", 30, p.frameRate);
                    frameIndex[i] = (times[i] * p.frameRate + 500) / 1000;
                    frameTimeUs[i] = frameIndex[i] * 1_000_000L / p.frameRate;
                    long ms = frameTimeUs[i] / 1000;
                    EditProject frozen = motion ? MotionFixtures.freeze(p, ms) : MediaFixtures.freeze(p, ms);
                    expected[i] = reference(frozen, ms, new File(dir, "reference-" + i + ".png"), playFiles);
                    exportFiles.put(playFiles.getJSONObject(playFiles.length() - 1));
                    actual[i] = pixels(played[i]);
                    Bitmap frame = retriever.getFrameAtTime(frameTimeUs[i], MediaMetadataRetriever.OPTION_CLOSEST);
                    assertNotNull("Missing decoded frame " + ms, frame);
                    try { decoded[i] = pixels(frame); } finally { frame.recycle(); }
                }
                int[][] displayExpected = new int[3][];
                int[] displayControl = proxySdrTransfer ? displayReference(control) : control;
                for (int i = 0; i < 3; i++) {
                    displayExpected[i] = proxySdrTransfer ? displayReference(expected[i]) : expected[i];
                    live.put(sample(id, i, actual[i], displayExpected, displayControl, true));
                    encoded.put(sample(id, i, decoded[i], expected, control, false));
                }
                double response = distance(expected[2], control);
                assertTrue("Fixture lacks a visible endpoint vs bypass: " + response, response > 1.0);
                if (!id.endsWith("/static")) {
                    for (int[][] frames : new int[][][]{actual, decoded}) {
                        int[][] ref = frames == actual ? displayExpected : expected;
                        double change = distance(ref[0], ref[2]);
                        assertTrue("Reference ramp has no signal " + change, change > 1);
                        double observed = distance(frames[0], frames[2]);
                        assertTrue("Frozen or inverted animation: actual change " + observed + ", expected " + change,
                                observed > .30 * change && distance(frames[0], ref[0]) < distance(frames[0], ref[2]) &&
                                distance(frames[2], ref[2]) < distance(frames[2], ref[0]));
                    }
                }
            }
            JSONObject row = new JSONObject().put("id", id).put("status", "PASS")
                    .put("playback", phase("running-surface-or-audio-capture", live, playFiles))
                    .put("export", phase("decoded-export", encoded, exportFiles));
            Files.write(new File(dir, "case.json").toPath(), row.toString(2).getBytes(StandardCharsets.UTF_8));
        } catch (Exception | AssertionError failure) {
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

    private JSONObject sample(String id, int i, int[] observed, int[][] expected, int[] negative,
                              boolean play) throws Exception {
        double error = distance(observed, expected[i]);
        double bypassError = distance(observed, negative);
        double signal = distance(expected[i], negative);
        // The middle of a fast transform can shift during capture. Endpoints are held still.
        double limit = (play ? 14 : 10) + (i == 1 && play ? Math.min(22, .22 * signal) : 0);
        String where = id + (play ? " Play " : " export ") + times[i];
        assertTrue(where + " reference error " + error + " > " + limit, error <= limit);
        if (i == 2 || id.endsWith("/static") || signal > 12) {
            assertTrue(where + " no visible improvement over bypass: error " + error + ", bypass " + bypassError,
                    error < bypassError && bypassError - error > .015 * signal);
        }
        JSONObject result = new JSONObject().put("time_ms", play ? times[i] : frameTimeUs[i] / 1000)
                .put("frame_index", frameIndex[i]).put("frame_time_us", frameTimeUs[i])
                .put("expected", 0).put("actual", error)
                .put("tolerance", limit).put("bypass_error", bypassError).put("reference_signal", signal);
        if (play) result.put("capture", "PixelCopy.SurfaceView")
                .put("reference_transfer", proxySdrTransfer ? "BT709-to-sRGB" : "unchanged").put("before_ms", before[i]).put("after_ms", after[i]);
        return result;
    }
}
