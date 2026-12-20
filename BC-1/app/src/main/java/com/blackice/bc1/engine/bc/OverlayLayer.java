package com.blackice.bc1.engine.bc;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.opengl.GLES30;
import android.opengl.GLUtils;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.OverlayPainter;
import java.util.List;

/** Overlay bitmap texture, repainted only when the visible set changes or something is animated. GL thread only. */
final class OverlayLayer {
    private final OverlayPainter painter;
    private final Bitmap bitmap;
    private final int texture;
    private List<EditProject.Overlay> shown;
    private boolean shownIsolated;
    OverlayLayer(Context context, int width, int height) {
        painter = new OverlayPainter(context);
        bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        texture = GlKit.texture2d();
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0);
    }
    /** Unfiltered scenes keep the existing single cached upload. Only isolate layers
     * that need a GL pass, preserving the z-order of consecutive unfiltered runs. */
    void draw(Compositor compositor, List<EditProject.Overlay> active, long timeMs,
              com.blackice.bc1.core.RenderPlan plan) throws Exception {
        painter.project(plan.project());
        int start=0;
        for(int i=0;i<active.size();i++){
            EditProject.Overlay layer=active.get(i);
            // A bypassed adjustment must not split a group of Canvas blend modes.
            if(!layer.adjustment||!filtered(layer))continue;
            if(start<i)drawArtwork(compositor,active.subList(start,i),timeMs,plan);
            compositor.adjust(layer,Math.max(0,timeMs-layer.startMs));
            start=i+1;
        }
        if(start<active.size())drawArtwork(compositor,start==0?active:active.subList(start,active.size()),timeMs,plan);
    }
    private static boolean filtered(EditProject.Overlay layer) {
        return layer.hasEffects() && EffectPrograms.anyVisible(layer.effects());
    }

    private void drawArtwork(Compositor compositor,List<EditProject.Overlay> active,long timeMs,
                             com.blackice.bc1.core.RenderPlan plan) throws Exception {
        boolean fx=false,blend=false;
        for(EditProject.Overlay o:active){fx|=filtered(o);blend|=o.blend!=0;}
        if(!fx){compositor.drawOverlay(texture(active,timeMs,plan));return;}
        if(blend)compositor.beginOverlayGroup();
        for(int i=0;i<active.size();){
            EditProject.Overlay o=active.get(i);
            if(filtered(o)||o.blend!=0){
                compositor.drawFilteredOverlay(texture(java.util.Collections.singletonList(o),timeMs,plan,true),
                        o,Math.max(0,timeMs-o.startMs));
                i++;
            }else{
                int start=i++;
                while(i<active.size()&&!filtered(active.get(i))&&active.get(i).blend==0)i++;
                compositor.drawOverlay(texture(active.subList(start,i),timeMs,plan));
            }
        }
        if(blend)compositor.endOverlayGroup();
    }
    int texture(List<EditProject.Overlay> active, long timeMs) throws Exception { return texture(active, timeMs, null); }
    /** {@code plan} supplies Joint Movement poses; a linked layer repaints every frame because its parent may be animated. */
    int texture(List<EditProject.Overlay> active, long timeMs, com.blackice.bc1.core.RenderPlan plan) throws Exception {
        return texture(active,timeMs,plan,false);
    }
    private int texture(List<EditProject.Overlay> active, long timeMs, com.blackice.bc1.core.RenderPlan plan,
                        boolean filteredUpload) throws Exception {
        boolean animated = false;
        for (EditProject.Overlay o : active) animated |= (o.visualizerClipId!=null||o.motion.animated()||o.fill!=null&&o.fill.animated()||plan != null && plan.overlayPose(o, timeMs) != null);
        if (animated || filteredUpload!=shownIsolated || !active.equals(shown)) {
            bitmap.eraseColor(Color.TRANSPARENT);
            Canvas canvas = new Canvas(bitmap);
            for (EditProject.Overlay o : active) {
                // A single blended source is isolated only in the filtered path. The GL
                // compositor will apply the blend after the effect stack.
                EditProject.Overlay source=o;
                if(active.size()==1&&o.blend!=0&&filteredUpload){source=o.copy();source.blend=0;}
                painter.draw(canvas, bitmap.getWidth(), bitmap.getHeight(), source, Math.max(0, timeMs - o.startMs),
                        plan == null ? null : plan.overlayPose(o, timeMs));
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture);
            GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, bitmap);
            shown = active;shownIsolated=filteredUpload;
        }
        return texture;
    }
    void release() { painter.release(); bitmap.recycle(); GLES30.glDeleteTextures(1, new int[]{texture}, 0); }
}
