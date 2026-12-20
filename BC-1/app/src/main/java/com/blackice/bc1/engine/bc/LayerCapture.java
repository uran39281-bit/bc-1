package com.blackice.bc1.engine.bc;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.HandlerThread;
import com.blackice.bc1.core.OutputSpec;
import com.blackice.bc1.core.RenderPlan;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.OverlayPainter;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Renders ONE layer of a project at one instant into a transparent premultiplied bitmap at the project's canvas
 * resolution, through the same RenderPlan, transform, effect and opacity rules as the live preview and export.
 * Other layers, the backdrop and every editor overlay (handles, guides, outlines) are never drawn. Blend modes
 * are not applied: they need a backdrop, so callers keep them as metadata on the new layer.
 *
 * Blocks until done; never call it on the UI thread. The project must be a private copy.
 */
public final class LayerCapture {
    /** The layer cannot be rendered right now (not on screen, hidden, or outside its time range). */
    public static final class Unavailable extends Exception { public Unavailable(String message) { super(message); } }

    private static final long TIMEOUT_MS = 30_000;
    /** Frames larger than this many pixels are refused rather than risking an out-of-memory failure. */
    private static final long MAX_PIXELS = 3840L * 2160L;

    private LayerCapture() { }

    public static Bitmap render(Context context, EditProject project, String layerId, long timeMs, int shortEdge) throws Exception {
        OutputSpec spec = OutputSpec.of(project, shortEdge);
        if ((long) spec.width * spec.height > MAX_PIXELS) throw new IllegalArgumentException("The canvas is too large to capture.");
        RenderPlan plan = new RenderPlan(project, true);
        long time = Math.max(0, Math.min(timeMs, Math.max(0, project.durationMs() - 1)));
        for (EditProject.Overlay o : plan.overlaysAt(time)) if (o.id.equals(layerId)) {
            if (o.adjustment) throw new Unavailable("An adjustment affects the layers beneath it. Capture a visible layer instead.");
            if (!o.hasEffects()) return renderOverlay(context, spec, o, time, plan.overlayPose(o, time),project);
            // Capture receives a private project. A blend needs a backdrop, so temporarily
            // composite the selected overlay normally, retaining its id for linked transforms.
            int blend=o.blend;
            try { o.blend=0;return renderGl(context,spec,null,o,time,plan); }
            finally { o.blend=blend; }
        }
        for (RenderPlan.LayerDraw d : plan.layersAt(time)) if (d.clip.id.equals(layerId)) return renderGl(context,spec,d,null,time,plan);
        throw new Unavailable("The selected layer is not visible at the playhead.");
    }

    /**
     * Reads the selected effect's input, or the color selection mask on a private snapshot.
     * Earlier effects stay in place. Nothing computed here is written to the user's edit.
     */
    public static Bitmap effectInput(Context context, EditProject snapshot, String layerId,
                                     String effectId, boolean mask, int shortEdge) throws Exception {
        EditProject.EffectLayer layer = null;
        for (EditProject.Clip c : snapshot.clips) if (layerId.equals(c.id)) layer = c;
        for (EditProject.Overlay o : snapshot.overlays) if (layerId.equals(o.id)) layer = o;
        if (layer == null || layer.effect(effectId) == null) throw new Unavailable("Select an effect first.");
        List<com.blackice.bc1.editor.EffectInstance> stack = layer.effects();
        for (int i = stack.size() - 1; i >= 0; i--) {
            com.blackice.bc1.editor.EffectInstance e = stack.get(i);
            if (effectId.equals(e.id)) {
                if (mask) {
                    if (!com.blackice.bc1.editor.PickerShader.active(e)) throw new Unavailable("Pick a color first.");
                    e.settings.put("_maskReadback",true);
                    e.enabled = true;
                    e.mix = 1;
                    layer.updateEffect(e);
                } else layer.removeEffect(e.id);
                break;
            }
            layer.removeEffect(e.id);
        }
        if (layer instanceof EditProject.Clip) {
            EditProject.Clip c = (EditProject.Clip)layer;
            c.chroma = false; // Clip-level keying follows the entire effect stack.
            c.blend = 0;
        }
        if (layer instanceof EditProject.Overlay && ((EditProject.Overlay)layer).adjustment) {
            EditProject.Overlay adjustment = (EditProject.Overlay)layer;
            adjustment.opacity = 1;
            adjustment.motion.curves.get(com.blackice.bc1.editor.Motion.OPACITY).clear();
            RenderPlan plan = new RenderPlan(snapshot,true);
            long time = Math.max(0,Math.min(snapshot.playheadMs,snapshot.durationMs()-1));
            if (!plan.overlaysAt(time).contains(adjustment)) throw new Unavailable("Move inside this adjustment layer.");
            OutputSpec spec = OutputSpec.of(snapshot,shortEdge);
            if ((long)spec.width*spec.height > MAX_PIXELS) throw new Unavailable("Frame too large to sample.");
            return renderGl(context,spec,null,adjustment,time,plan);
        }
        return render(context,snapshot,layerId,snapshot.playheadMs,shortEdge);
    }

    /** Reuse one decoder at a time to keep sampling a many-layer adjustment affordable. */
    private static void drawThrough(Context context, Compositor compositor, OverlayLayer overlays, RenderPlan plan,
                                    long time, EditProject.Overlay selected) throws Exception {
        List<RenderPlan.LayerDraw> layers = plan.layersAt(time);
        boolean blend = false;
        for (RenderPlan.LayerDraw d : layers) blend |= d.blend != 0;
        compositor.setTransparentBackground(false);
        compositor.beginPreviewFrame(blend);
        for (RenderPlan.LayerDraw d : layers) {
            EditProject.Clip c = d.clip;
            FrameSource source = c.image ? new ImageSource(context,c.uri,compositor) :
                    new VideoSource(context,c.uri,d.sourceTimeMs,Math.max(c.outMs,d.sourceTimeMs+1),compositor,true);
            try {
                source.prepare(d.sourceTimeMs*1000);
                source.latch();
                compositor.resumeLayerTarget();
                source.draw(compositor,d);
            } finally { source.release(); }
        }
        compositor.endLayers();
        List<EditProject.Overlay> active = plan.overlaysAt(time);
        overlays.draw(compositor,active.subList(0,active.indexOf(selected)+1),time,plan);
    }

    private static Bitmap renderOverlay(Context context, OutputSpec spec, EditProject.Overlay source, long time, com.blackice.bc1.editor.TransformMath.Transform world,EditProject project) throws Exception {
        EditProject.Overlay layer = source.copy();
        layer.blend = 0; // the blend belongs to compositing with other layers, not to this layer's own pixels
        OverlayPainter painter = new OverlayPainter(context,project);
        Bitmap bitmap = Bitmap.createBitmap(spec.width, spec.height, Bitmap.Config.ARGB_8888);
        try {
            bitmap.eraseColor(Color.TRANSPARENT);
            painter.draw(new Canvas(bitmap), spec.width, spec.height, layer, Math.max(0, time - source.startMs), world);
            return bitmap;
        } catch (Exception | Error failure) {
            bitmap.recycle();
            throw failure;
        } finally {
            painter.release();
        }
    }

    private static Bitmap renderGl(Context context, OutputSpec spec, RenderPlan.LayerDraw draw,
                                   EditProject.Overlay overlay, long time, RenderPlan plan) throws Exception {
        HandlerThread thread = new HandlerThread("bc1-layer-capture");
        thread.start();
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Bitmap> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        new Handler(thread.getLooper()).post(() -> {
            EglCore egl = null; Compositor compositor = null; FrameSource source = null;OverlayLayer overlays=null;
            try {
                egl = EglCore.offscreen();
                compositor = new Compositor(context, spec.width, spec.height, true);
                compositor.setTransparentBackground(true);
                if (overlay!=null) {
                    overlays=new OverlayLayer(context,spec.width,spec.height);
                    if (overlay.adjustment) drawThrough(context,compositor,overlays,plan,time,overlay);
                    else {
                        compositor.beginPreviewFrame(false);
                        overlays.draw(compositor,java.util.Collections.singletonList(overlay),time,plan);
                    }
                } else {
                    EditProject.Clip c = draw.clip;
                    long sourceUs = draw.sourceTimeMs * 1000;
                    source = c.image ? new ImageSource(context, c.uri, compositor)
                            : new VideoSource(context, c.uri, draw.sourceTimeMs, Math.max(c.outMs, draw.sourceTimeMs + 1), compositor, true);
                    source.prepare(sourceUs);
                    source.latch();
                    compositor.beginPreviewFrame(false);
                    source.draw(compositor, draw);
                    compositor.endLayers();
                }
                GLES30.glFinish();
                result.set(compositor.readPreview());
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                try { if (overlays != null) overlays.release(); } catch (Throwable ignored) { }
                try { if (source != null) source.release(); } catch (Throwable ignored) { }
                try { if (compositor != null) compositor.release(); } catch (Throwable ignored) { }
                try { if (egl != null) egl.close(); } catch (Throwable ignored) { }
                done.countDown();
            }
        });
        try {
            if (!done.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)) throw new IllegalStateException("Capturing the frame took too long.");
            if (failure.get() instanceof Exception) throw (Exception) failure.get();
            if (failure.get() != null) throw new IllegalStateException(failure.get());
            return result.get();
        } finally {
            thread.quitSafely();
        }
    }
}
