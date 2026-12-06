package com.blackice.bc1.engine.bc;

import android.content.Context;
import android.content.SharedPreferences;
import android.opengl.GLES30;
import android.os.SystemClock;
import com.blackice.bc1.ActionTrace;
import com.blackice.bc1.CrashLogs;
import com.blackice.bc1.core.ExportEngine;
import com.blackice.bc1.core.RenderPlan;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ExportService;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Initializes ICE Lite once when the process launches. The real compositor and base layer shader
 * render a tiny offscreen frame on a background thread, without media access or a retained decoder.
 * All temporary GL resources are released afterward: the home screen has no idle render loop.
 * Preview and export continue to own their GL contexts and allocate their project targets on demand.
 */
public final class IceLiteRuntime {
    public enum State { NOT_STARTED, INITIALIZING, READY, FAILED }
    private static final AtomicBoolean started = new AtomicBoolean();
    private static final CountDownLatch completed = new CountDownLatch(1);
    private static volatile State state = State.NOT_STARTED;
    private static volatile long elapsedMs;
    private static volatile String failureClass;
    private IceLiteRuntime() {}

    /** Does not block launch. Valid explicit Media3 preferences are kept for compatibility. */
    public static void initialize(Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences(ExportService.PREFS, Context.MODE_PRIVATE);
        if (!prefs.contains(ExportEngine.PREF_KEY))
            prefs.edit().putString(ExportEngine.PREF_KEY, ExportEngine.BC_CORE.name()).apply();
        if (!started.compareAndSet(false, true)) return;
        state = State.INITIALIZING;
        Thread worker = new Thread(() -> initializeRenderer(app), "black-ice-engine-startup");
        worker.start();
    }

    private static void initializeRenderer(Context context) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        long start = SystemClock.elapsedRealtime();
        EglCore egl = null;
        Compositor compositor = null;
        GlKit.Target source = null;
        Throwable failed = null;
        try {
            egl = EglCore.offscreen();
            compositor = new Compositor(context, 16, 16, true);
            source = new GlKit.Target(16, 16);
            source.bind();
            GLES30.glClearColor(.25f, .5f, .75f, 1f);
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);

            // An in-memory frame graph only; this is never inserted into the user's project store.
            EditProject project = new EditProject();
            EditProject.Clip clip = new EditProject.Clip();
            clip.uri = "icelite:startup"; clip.name = "Initialization"; clip.image = true;
            clip.width = clip.height = 16; clip.sourceDurationMs = clip.outMs = 1000;
            project.clips.add(clip);
            RenderPlan plan = new RenderPlan(project, true);
            compositor.beginPreviewFrame(false);
            compositor.drawLayer(plan.layersAt(0).get(0), source.texture);
            compositor.endLayers();

            // Reading one pixel also waits for the actual GLES work, so READY means more than shader text loaded.
            ByteBuffer pixel = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
            GLES30.glReadPixels(8, 8, 1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixel);
            GlKit.check("ICE Lite startup frame");
            int[] expected = {64, 128, 191, 255};
            for (int i = 0; i < expected.length; i++)
                if (Math.abs((pixel.get(i) & 255) - expected[i]) > 4)
                    throw new IllegalStateException("ICE Lite initialization frame did not render correctly");
        } catch (Exception | LinkageError error) {
            failed = error;
        } finally {
            try {
                if (source != null) source.release();
                if (compositor != null) compositor.release();
            } catch (RuntimeException cleanup) {
                if (failed == null) failed = cleanup;
            } finally {
                try { if (egl != null) egl.close(); }
                catch (RuntimeException cleanup) { if (failed == null) failed = cleanup; }
            }
            elapsedMs = SystemClock.elapsedRealtime() - start;
            failureClass = failed == null ? null : failed.getClass().getSimpleName();
            state = failed == null ? State.READY : State.FAILED;
            if (failed != null) CrashLogs.record("ICE Lite initialization check", failed);
            ActionTrace.event("engine", "startup", "", "engine", "ICE Lite", "outcome", state.name(), "elapsed_ms", elapsedMs);
            completed.countDown();
        }
    }

    public static State state() { return state; }
    public static long elapsedMs() { return elapsedMs; }
    /** A failed startup check does not disable the real renderer; its next project frame can retry. */
    public static String status() {
        switch (state) {
            case READY: return "ICE Lite initialized";
            case INITIALIZING: return "ICE Lite initializing";
            case FAILED: return "ICE Lite initialization check failed (" + failureClass + "); the renderer retries on use";
            default: return "ICE Lite awaiting initialization";
        }
    }
    /** Background-only diagnostic/test wait. Application UI never waits for startup GL work. */
    public static boolean awaitInitialization(long timeoutMs) throws InterruptedException {
        return completed.await(timeoutMs, TimeUnit.MILLISECONDS);
    }
}
