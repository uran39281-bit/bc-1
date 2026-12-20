package com.blackice.bc1.engine.bc;

import android.content.Context;
import android.opengl.GLES11Ext;
import android.opengl.GLES30;
import com.blackice.bc1.core.RenderPlan;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.EffectInstance;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * ICE Lite GLES compositor. Each source is first fitted (rotation, letterbox) into a frame-sized texture,
 * then drawn with the shipping layer shader (assets/shaders/video.frag), so effects, chroma key,
 * transforms and transition masks are pixel-for-pixel the same code as the Media3 path.
 */
final class Compositor {
    private static final String FIT_VERTEX =
            "attribute vec4 aPosition;\n" +
            "uniform mat4 uSt;\n" +
            "uniform int uRotation;\n" +
            "uniform float uFlipY;\n" +
            "varying vec2 vTex;\n" +
            "void main() {\n" +
            "  gl_Position = aPosition;\n" +
            "  vec2 d = aPosition.xy * 0.5 + 0.5;\n" +
            "  vec2 c = d;\n" +
            "  if (uRotation == 90) c = vec2(1.0 - d.y, d.x);\n" +
            "  else if (uRotation == 180) c = vec2(1.0 - d.x, 1.0 - d.y);\n" +
            "  else if (uRotation == 270) c = vec2(d.y, 1.0 - d.x);\n" +
            "  if (uFlipY > 0.5) c.y = 1.0 - c.y;\n" +
            "  vTex = (uSt * vec4(c, 0.0, 1.0)).xy;\n" +
            "}\n";
    private static final String FIT_EXTERNAL =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "varying vec2 vTex;\n" +
            "uniform samplerExternalOES uTex;\n" +
            "void main() { gl_FragColor = texture2D(uTex, vTex); }\n";
    private static final String FIT_2D =
            "precision mediump float;\n" +
            "varying vec2 vTex;\n" +
            "uniform sampler2D uTex;\n" +
            "void main() { gl_FragColor = texture2D(uTex, vTex); }\n";
    /** Overlay bitmaps are premultiplied and stored top row first. */
    private static final String OVERLAY_VERTEX =
            "attribute vec4 aPosition;\n" +
            "varying vec2 vTex;\n" +
            "void main() { gl_Position = aPosition; vTex = vec2(aPosition.x * 0.5 + 0.5, 0.5 - aPosition.y * 0.5); }\n";
    private static final float[] IDENTITY = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    final int width, height;
    private final GlKit.Quad quad;
    private final GlKit.Program fitExternal, fit2d, overlay, sdrProxy;
    /**
     * Layer programs, compiled on first use: the shipping shader is large, and a software GL (emulators)
     * takes seconds per compile, so a frame only pays for the variants it draws with.
     * External: reads the decoder's texture directly (null if the GPU lacks ESSL 3 external sampling).
     * Blend: reads the composite so far as a backdrop and writes the blended result.
     */
    private final String vertex, fragment;
    /** Per effect id (each program compiles only that effect's code; see LayerShader). */
    private final java.util.Map<Integer, GlKit.Program> layer = new java.util.HashMap<>(), layerBlend = new java.util.HashMap<>(),
            layerExternal = new java.util.HashMap<>(), layerExternalBlend = new java.util.HashMap<>();
    /** Null when the GPU cannot sample external textures in ESSL 3; layers are then copied first. */
    private Boolean externalSupported;
    /** Ping-pong composite targets, used only in frames that contain a blend-mode layer. */
    private GlKit.Target[] accum;
    private boolean accumulating;
    private int current;
    /**
     * Live preview: effects 12+ are applied by a small per-effect pass into {@link #effected}, and the layer is
     * then drawn with the base program. Switching a clip's effect compiles only that pass (milliseconds even
     * on software GL) instead of a new copy of the whole layer shader. Export keeps the single-pass programs.
     */
    private final boolean effectPasses;
    private final EffectPrograms programs;
    private GlKit.Target[] effected;
    private GlKit.Target stackedExternal;
    private GlKit.Target previewOutput;

    Compositor(Context context, int width, int height) throws IOException { this(context, width, height, false); }

    Compositor(Context context, int width, int height, boolean effectPasses) throws IOException {
        this.width = width; this.height = height; this.effectPasses = effectPasses;
        quad = new GlKit.Quad();
        fitExternal = new GlKit.Program(FIT_VERTEX, FIT_EXTERNAL);
        fit2d = new GlKit.Program(FIT_VERTEX, FIT_2D);
        sdrProxy = new GlKit.Program(FIT_VERTEX, HdrNeutralRecovery.FRAGMENT);
        vertex = asset(context, "shaders/video.vert"); fragment = asset(context, "shaders/video.frag");
        overlay = new GlKit.Program(OVERLAY_VERTEX, FIT_2D);
        programs = new EffectPrograms(vertex,fragment,quad);
        GlKit.check("compositor programs");
    }

    private String source(int effect) { return com.blackice.bc1.core.LayerShader.forEffect(fragment, effect); }
    private GlKit.Program layer(int effect) {
        GlKit.Program p = layer.get(effect);
        if (p == null) {
            long start = System.nanoTime();
            layer.put(effect, p = new GlKit.Program(vertex, source(effect)));
            android.util.Log.d("BC1Live", "layer program " + effect + " compiled in " + (System.nanoTime() - start) / 1_000_000 + " ms");
        }
        return p;
    }
    private GlKit.Program layerBlend(int effect) {
        GlKit.Program p = layerBlend.get(effect);
        if (p == null) layerBlend.put(effect, p = new GlKit.Program(vertex, blendVariant(source(effect))));
        return p;
    }
    private GlKit.Program layerExternal(int effect) {
        if (Boolean.FALSE.equals(externalSupported)) return null;
        GlKit.Program p = layerExternal.get(effect);
        if (p == null) {
            try { layerExternal.put(effect, p = new GlKit.Program(vertex, externalVariant(source(effect)))); externalSupported = true; }
            catch (RuntimeException e) {
                if (externalSupported != null) throw e; // external sampling works; this effect's shader itself failed
                GLES30.glGetError(); externalSupported = false; // fall back to a fitted copy per layer
            }
        }
        return p;
    }
    private GlKit.Program layerExternalBlend(int effect) {
        GlKit.Program p = layerExternalBlend.get(effect);
        if (p == null && layerExternal(effect) != null) {
            try { layerExternalBlend.put(effect, p = new GlKit.Program(vertex, externalVariant(blendVariant(source(effect))))); }
            catch (RuntimeException unsupported) { GLES30.glGetError(); }
        }
        return p;
    }

    /**
     * The shipping layer shader, rewritten to sample a decoder's external texture: frame UVs are mapped
     * through the letterbox rectangle, the rotation and the SurfaceTexture matrix, and are transparent
     * outside the picture. Every effect, transform and transition line stays the shipping code.
     */
    static String externalVariant(String fragment) {
        String header = "#version 300 es";
        if (!fragment.startsWith(header) || !fragment.contains("uniform sampler2D uInput;"))
            throw new IllegalStateException("Unexpected layer shader layout");
        // Keep the centre sample transparent outside the layer during motion
        // and transitions. Neighbouring filter taps instead repeat the canvas
        // edge, just as a fitted GL_CLAMP_TO_EDGE texture does. Clamp before
        // uFit so taps into letterbox bars continue to return transparent black.
        String body = fragment.substring(header.length())
                .replace("texture(uInput,coord)", "sampleSource(coord)")
                .replace("texture(uInput,", "sampleTap(")
                .replace("uniform sampler2D uInput;",
                        "uniform samplerExternalOES uInput;\n" +
                        "uniform mat4 uSt;\nuniform int uRotation;\nuniform vec4 uFit;\n" +
                        "vec4 sampleSource(vec2 uv) {\n" +
                        "  vec2 d = (uv - uFit.xy) / uFit.zw;\n" +
                        "  if (d.x < 0.0 || d.y < 0.0 || d.x > 1.0 || d.y > 1.0) return vec4(0.0);\n" +
                        "  vec2 c = d;\n" +
                        "  if (uRotation == 90) c = vec2(1.0 - d.y, d.x);\n" +
                        "  else if (uRotation == 180) c = vec2(1.0 - d.x, 1.0 - d.y);\n" +
                        "  else if (uRotation == 270) c = vec2(d.y, 1.0 - d.x);\n" +
                        "  return texture(uInput, (uSt * vec4(c, 0.0, 1.0)).xy);\n" +
                        "}\n" +
                        "vec4 sampleTap(vec2 uv) {\n" +
                        "  return sampleSource(clamp(uv, vec2(0.0), vec2(1.0)));\n" +
                        "}");
        return header + "\n#extension GL_OES_EGL_image_external_essl3 : require" + body;
    }

    /**
     * The shipping layer shader, ending in a blend over a backdrop texture instead of alpha output: the
     * layer's blended colour (core.BlendMode formulas) is mixed into the backdrop by the layer's alpha.
     */
    static String blendVariant(String fragment) {
        String precision = "precision highp float;";
        String output = "fragColor=vec4(clamp(a.rgb,0.0,1.0),a.a*uOpacity);";
        if (!fragment.contains(precision) || !fragment.contains(output)) throw new IllegalStateException("Unexpected layer shader layout");
        return fragment
                .replace(precision, precision + "\nuniform sampler2D uBackdrop;\nuniform int uBlend;\n" + com.blackice.bc1.core.BlendMode.GLSL)
                .replace(output, "vec3 bcBack=texture(uBackdrop,vUV).rgb; vec3 bcSrc=clamp(a.rgb,0.0,1.0);\n" +
                        "    fragColor=vec4(mix(bcBack,clamp(bcBlend(uBlend,bcBack,bcSrc),0.0,1.0),clamp(a.a*uOpacity,0.0,1.0)),1.0);");
    }

    /** True when layers can be drawn straight from decoder textures (no per-layer copy). */
    boolean drawsExternal() { return layerExternal(0) != null; }

    private static String asset(Context context, String name) throws IOException {
        try (InputStream in = context.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096]; int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        }
    }

    /** Draws a decoded frame into {@code target}, rotated and letterboxed with transparent bars. */
    void fitExternal(int oesTexture, float[] stMatrix, int rotation, double displayAspect, GlKit.Target target) {
        target.bind(); clear(0, 0, 0, 0);
        int[] v = GlKit.fit(target.width, target.height, displayAspect);
        GLES30.glViewport(v[0], v[1], v[2], v[3]);
        GLES30.glDisable(GLES30.GL_BLEND);
        fitExternal.use();
        fitExternal.matrix("uSt", stMatrix); fitExternal.set("uRotation", rotation); fitExternal.set("uFlipY", 0f);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexture);
        fitExternal.set("uTex", 0);
        quad.draw();
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0);
        GlKit.check("fit external");
    }

    /** Draws a bitmap texture (top row first) into {@code target}, letterboxed. */
    void fitBitmap(int texture, double aspect, GlKit.Target target) {
        target.bind(); clear(0, 0, 0, 0);
        int[] v = GlKit.fit(target.width, target.height, aspect);
        GLES30.glViewport(v[0], v[1], v[2], v[3]);
        GLES30.glDisable(GLES30.GL_BLEND);
        fit2d.use();
        fit2d.matrix("uSt", IDENTITY); fit2d.set("uRotation", 0); fit2d.set("uFlipY", 1f);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture);
        fit2d.set("uTex", 0);
        quad.draw();
        GlKit.check("fit bitmap");
    }

    /** Opaque full-frame copy of a frame-sized texture (a previous render pass) as the bottom layer. */
    void drawPlain(int texture) {
        GLES30.glDisable(GLES30.GL_BLEND);
        fit2d.use();
        fit2d.matrix("uSt", IDENTITY); fit2d.set("uRotation", 0); fit2d.set("uFlipY", 0f);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture);
        fit2d.set("uTex", 0);
        quad.draw();
        GlKit.check("plain");
    }

    /** Plain full-frame draw with the affected emulator decoder's neutral-axis recovery. */
    void drawSdrProxy(int texture) {
        GLES30.glDisable(GLES30.GL_BLEND);
        sdrProxy.use();
        sdrProxy.matrix("uSt", IDENTITY); sdrProxy.set("uRotation", 0); sdrProxy.set("uFlipY", 0f);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture);
        sdrProxy.set("uTex", 0);
        quad.draw();
        GlKit.check("SDR proxy neutral recovery");
    }

    /** Keep preview raster resolution independent of a resizable TextureView's native buffer. */
    void beginPreviewFrame(boolean accumulate) {
        if(previewOutput==null)previewOutput=new GlKit.Target(width,height);
        beginFrame(accumulate);
    }
    private void bindOutput(){
        if(previewOutput!=null)previewOutput.bind();
        else { GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0); GLES30.glViewport(0,0,width,height); }
    }
    /** Restore the selected target after a source fit or a separate effect pass. */
    void resumeLayerTarget() {
        if (accumulating) accum[current].bind();
        else bindOutput();
    }
    void presentPreview(int displayWidth,int displayHeight){
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0);
        GLES30.glViewport(0,0,displayWidth,displayHeight);
        drawPlain(previewOutput.texture);
    }

    /** Starts an output frame on the encoder surface: opaque black, like an empty Media3 composition. */
    void beginFrame() { beginFrame(false); }

    /**
     * Starts an output frame. With {@code accumulate} (a blend-mode layer is visible) layers are composed in
     * an off-screen target so blended layers can read what lies beneath; {@link #endLayers} copies it out.
     */
    void beginFrame(boolean accumulate) {
        accumulating = accumulate;
        if (accumulate) {
            if (accum == null) accum = new GlKit.Target[]{new GlKit.Target(width, height), new GlKit.Target(width, height)};
            current = 0;
            accum[0].bind();
        } else {
            bindOutput();
        }
        clear(0, 0, 0, transparentBackground ? 0 : 1);
    }

    /** Layer capture: frames start fully transparent instead of opaque black. */
    void setTransparentBackground(boolean on) { transparentBackground = on; }
    private boolean transparentBackground;

    /** The frame composed since {@link #beginPreviewFrame}, top row first, as premultiplied ARGB. */
    android.graphics.Bitmap readPreview() {
        if (previewOutput == null) throw new IllegalStateException("No frame has been composed");
        previewOutput.bind();
        java.nio.ByteBuffer pixels = java.nio.ByteBuffer.allocateDirect(width * height * 4).order(java.nio.ByteOrder.nativeOrder());
        GLES30.glReadPixels(0, 0, width, height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels);
        GlKit.check("read pixels");
        android.graphics.Bitmap raw = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888);
        raw.copyPixelsFromBuffer(pixels);
        android.graphics.Matrix flip = new android.graphics.Matrix();
        flip.setScale(1, -1, width / 2f, height / 2f);
        android.graphics.Bitmap upright = android.graphics.Bitmap.createBitmap(raw, 0, 0, width, height, flip, false);
        if (upright != raw) raw.recycle();
        return upright;
    }

    /** Finishes the layer stack: overlays and the encoder then see the composed frame. */
    void endLayers() {
        if (!accumulating) return;
        bindOutput();
        drawPlain(accum[current].texture);
        accumulating = false;
    }

    /** Selects the plain or blend program; for a blend layer, targets the other composite buffer. */
    private GlKit.Program begin(RenderPlan.LayerDraw d, boolean external, int e) {
        GlKit.Program blend = accumulating && d.blend != 0 ? (external ? layerExternalBlend(e) : layerBlend(e)) : null;
        if (blend == null) { GlKit.Program plain = external ? layerExternal(e) : layer(e); plain.use(); return plain; }
        int backdrop = accum[current].texture;
        accum[1 - current].bind();
        blend.use();
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, backdrop);
        blend.set("uBackdrop", 1);
        blend.set("uBlend", d.blend);
        return blend;
    }

    private void end(GlKit.Program used, boolean blended) {
        if (blended) {
            current = 1 - current;
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        }
    }

    /** One layer through the shipping shader, alpha-composited over what is already drawn. */
    void drawLayer(RenderPlan.LayerDraw d, int texture) {
        boolean pass=EffectPrograms.separate(d.effects)
                || (effectPasses && com.blackice.bc1.core.LayerShader.separable(d.clip.effect));
        int key=pass?0:d.clip.effect;
        if (pass) {
            int target=0;
            for (EffectInstance instance : d.effects) if (EffectPrograms.visible(instance)) {
                texture=applyEffect(d.sourceTimeMs,instance,texture,target);
                target=1-target;
            }
        }
        GlKit.Program p = begin(d, false, key);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture);
        boolean blended = p == layerBlend.get(key);
        drawWith(p, d, blended, pass ? 0 : d.effect);
        end(p, blended);
        GlKit.check("layer");
    }

    /** Runs the clip's effect over a frame-sized texture with the layer shader's own uniforms; returns the result. */
    private int applyEffect(long sourceTimeMs, EffectInstance instance,int texture,int target) {
        if(effected==null)effected=new GlKit.Target[2];
        // A single effect keeps the original one-target cost; a stack allocates the second only when needed.
        if(effected[target]==null)effected[target]=new GlKit.Target(width,height);
        effected[target].bind();
        programs.draw(instance,sourceTimeMs,texture,width,height);
        resumeLayerTarget();
        return effected[target].texture;
    }

    /** Same, sampling a decoder's external texture directly through the letterbox and rotation. */
    void drawLayerExternal(RenderPlan.LayerDraw d, int oesTexture, float[] stMatrix, int rotation, double displayAspect) {
        boolean separate = EffectPrograms.separate(d.effects);
        // Pixelate's partial cells and Digital Glitch's channel offsets sample
        // past the canvas. Match LayerCapture's edge clamp on the fitted texture.
        // Direct external sampling returns transparent black at those coordinates.
        if ((separate || d.effect == 8 || d.effect == 44) && EffectPrograms.anyVisible(d.effects)) {
            if(stackedExternal==null)stackedExternal=new GlKit.Target(width,height);
            fitExternal(oesTexture,stMatrix,rotation,displayAspect,stackedExternal);
            resumeLayerTarget();
            drawLayer(d,stackedExternal.texture);
            return;
        }
        // With all slots off, read the decoder directly with the plain layer program.
        int key = separate ? 0 : d.clip.effect;
        GlKit.Program p = begin(d, true, key);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexture);
        int[] v = GlKit.fit(width, height, displayAspect);
        p.matrix("uSt", stMatrix);
        p.set("uRotation", rotation);
        p.set("uFit", v[0] / (float) width, v[1] / (float) height, v[2] / (float) width, v[3] / (float) height);
        boolean blended = p == layerExternalBlend.get(key);
        drawWith(p, d, blended, key);
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0);
        end(p, blended);
        GlKit.check("external layer");
    }

    private void drawWith(GlKit.Program program, RenderPlan.LayerDraw d, boolean blendMode, int effectId) {
        EditProject.Clip c = d.clip;
        if (blendMode) GLES30.glDisable(GLES30.GL_BLEND); // the shader writes the finished pixel
        else {
            GLES30.glEnable(GLES30.GL_BLEND);
            GLES30.glBlendFuncSeparate(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        }
        program.set("uInput", 0);
        program.set("uTexel", 1f / width, 1f / height);
        program.set("uAspect", (float) width / height);
        program.set("uTransform", d.transform.x, d.transform.y, d.transform.scale, (float) Math.toRadians(d.transform.rotation%360));
        program.set("uShape", d.transform.flipH ? -1 : 1, d.transform.aspect * (d.transform.flipV ? -1 : 1),
                (float) Math.tan(Math.toRadians(d.transform.skewX)), (float) Math.tan(Math.toRadians(d.transform.skewY)));
        program.set("uAnchor", d.transform.anchorX, d.transform.anchorY);
        program.set("uKeyColor", ((c.keyColor >> 16) & 255) / 255f, ((c.keyColor >> 8) & 255) / 255f, (c.keyColor & 255) / 255f);
        program.set("uChroma", c.chroma ? 1 : 0, c.keyTolerance, c.keySoftness, c.keySpill);
        program.set("uEffect", effectId);
        program.set("uIntensity", d.intensity);
        program.set("uParams", d.params[0], d.params[1], d.params[2], d.params[3]);
        program.set("uOpacity", d.opacity);
        program.set("uTransition", d.transition);
        program.set("uRole", d.role);
        program.set("uTop", d.top ? 1 : 0);
        program.set("uProgress", d.progress);
        program.set("uTime", d.sourceTimeMs / 1000f);
        quad.draw();
    }

    // Canvas pixels have a top-left origin and premultiplied RGB. Convert once before the
    // same straight-alpha shader stack used for video. Keep every intermediate on the GPU.
    private GlKit.Program unpackOverlay, composeOverlay;
    private static final String UNPACK_OVERLAY =
            "precision highp float; varying vec2 vTex; uniform sampler2D uTex;\n" +
            "void main(){vec4 s=texture2D(uTex,vTex); gl_FragColor=s.a>0.0?vec4(s.rgb/s.a,s.a):vec4(0.0);}";
    private static final String OVERLAY_BLEND =
            "#version 300 es\nprecision highp float; in vec2 vUV; out vec4 fragColor;\n" +
            "uniform sampler2D uInput,uBackdrop;uniform int uMode;\n" +
            "void main(){vec4 s=texture(uInput,vUV),d=texture(uBackdrop,vUV);float A=s.a,B=d.a;" +
            "vec3 a=s.rgb*A,b=d.rgb;vec3 edges=a*(1.0-B)+b*(1.0-A);" +
            "float alpha=A+B-A*B;vec3 rgb=a+b*(1.0-A);" +
            // Android PorterDuff modes in EditProject.BLENDS order. Keep RGB premultiplied.
            "if(uMode==1){rgb=a*b;alpha=A*B;}" +
            "if(uMode==2)rgb=a+b-a*b;" +
            "if(uMode==3)rgb=edges+mix(2.0*a*b,vec3(A*B)-2.0*(vec3(A)-a)*(vec3(B)-b),step(vec3(B*.5),b));" +
            "if(uMode==4){rgb=a+b;alpha=A+B;}" +
            "if(uMode==5)rgb=edges+min(a*B,b*A);" +
            "if(uMode==6)rgb=edges+max(a*B,b*A);" +
            "fragColor=vec4(rgb,alpha);}";
    /** Isolate overlay blend modes from the video beneath, just as the original Canvas path does. */
    void beginOverlayGroup() {
        if(accum==null)accum=new GlKit.Target[]{new GlKit.Target(width,height),new GlKit.Target(width,height)};
        current=0;accumulating=true;accum[current].bind();clear(0,0,0,0);
    }
    void endOverlayGroup() {
        accumulating=false;bindOutput();
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_ONE,GLES30.GL_ONE_MINUS_SRC_ALPHA);
        drawOverlayTexture(accum[current].texture);
    }
    private void drawOverlayTexture(int texture) {
        fit2d.use();fit2d.matrix("uSt",IDENTITY);fit2d.set("uRotation",0);fit2d.set("uFlipY",0f);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,texture);
        fit2d.set("uTex",0);quad.draw();
    }
    void drawFilteredOverlay(int texture, EditProject.Overlay o, long localMs) {
        if(unpackOverlay==null)unpackOverlay=new GlKit.Program(OVERLAY_VERTEX,UNPACK_OVERLAY);
        if(effected==null)effected=new GlKit.Target[2];
        if(effected[1]==null)effected[1]=new GlKit.Target(width,height);
        effected[1].bind();GLES30.glDisable(GLES30.GL_BLEND);
        unpackOverlay.use();GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,texture);unpackOverlay.set("uTex",0);quad.draw();
        int sampled=effected[1].texture,target=0;
        for(EffectInstance instance:o.effects())if(EffectPrograms.visible(instance)){
            sampled=applyEffect(localMs,instance,sampled,target);target=1-target;
        }
        if(o.blend!=0&&accumulating){
            if(composeOverlay==null)composeOverlay=new GlKit.Program(vertex,OVERLAY_BLEND);
            accum[1-current].bind();GLES30.glDisable(GLES30.GL_BLEND);composeOverlay.use();
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1);GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,accum[current].texture);
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,sampled);
            composeOverlay.set("uInput",0);composeOverlay.set("uBackdrop",1);composeOverlay.set("uMode",o.blend);
            quad.draw();current=1-current;
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1);GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,0);
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        }else{
            if(accumulating)accum[current].bind();else bindOutput();
            GLES30.glEnable(GLES30.GL_BLEND);
            GLES30.glBlendFuncSeparate(GLES30.GL_SRC_ALPHA,GLES30.GL_ONE_MINUS_SRC_ALPHA,GLES30.GL_ONE,GLES30.GL_ONE_MINUS_SRC_ALPHA);
            drawOverlayTexture(sampled);
        }
        GlKit.check("overlay effects");
    }

    /** Capture the current framebuffer on the GPU. A later adjustment sees earlier adjustments
     * and any intervening artwork. Never change clip attributes or sample an attached texture. */
    private GlKit.Program adjustmentMix;
    void adjust(EditProject.Overlay layer,long localMs) {
        float amount=layer.motion.value(com.blackice.bc1.editor.Motion.OPACITY,localMs,layer.opacity);
        if(amount<=0)return;
        if(effected==null)effected=new GlKit.Target[2];
        if(effected[1]==null)effected[1]=new GlKit.Target(width,height);
        bindOutput();
        int sampled=effected[1].texture,target=0;
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,sampled);
        GLES30.glCopyTexSubImage2D(GLES30.GL_TEXTURE_2D,0,0,0,0,0,width,height);
        for(EffectInstance fx:layer.effects())if(EffectPrograms.visible(fx)){
            sampled=applyEffect(localMs,fx,sampled,target);target=1-target;
        }
        // Keyed-out regions reveal the unmodified framebuffer. Weight coverage
        // once, through the source-alpha blend factor, not in the result RGB.
        if(adjustmentMix==null)adjustmentMix=new GlKit.Program(vertex,
                "#version 300 es\nprecision highp float; in vec2 vUV;out vec4 fragColor;"+
                "uniform sampler2D uInput;uniform float uAmount;"+
                "void main(){vec4 s=texture(uInput,vUV);fragColor=vec4(s.rgb,s.a*uAmount);}");
        bindOutput();
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFuncSeparate(GLES30.GL_SRC_ALPHA,GLES30.GL_ONE_MINUS_SRC_ALPHA,GLES30.GL_ONE,GLES30.GL_ONE_MINUS_SRC_ALPHA);
        adjustmentMix.use();adjustmentMix.set("uInput",0);adjustmentMix.set("uAmount",amount);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,sampled);
        quad.draw();GlKit.check("adjustment layer");
    }

    /** Premultiplied overlay texture over the whole frame. */
    void drawOverlay(int texture) {
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        overlay.use();
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture);
        overlay.set("uTex", 0);
        quad.draw();
        GlKit.check("overlay");
    }

    private static void clear(float r, float g, float b, float a) {
        GLES30.glClearColor(r, g, b, a);
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
    }

    void release() {
        programs.release();
        fitExternal.release(); fit2d.release(); sdrProxy.release();
        for (java.util.Map<Integer, GlKit.Program> m : java.util.List.of(layer, layerBlend, layerExternal, layerExternalBlend)) {
            for (GlKit.Program p : m.values()) p.release();
            m.clear();
        }
        if (accum != null) for (GlKit.Target t : accum) t.release();
        if(effected!=null)for(GlKit.Target t:effected)if(t!=null)t.release();
        if(stackedExternal!=null)stackedExternal.release();
        if (previewOutput != null) previewOutput.release();
        if(adjustmentMix!=null)adjustmentMix.release();
        if(unpackOverlay!=null)unpackOverlay.release();
        if(composeOverlay!=null)composeOverlay.release();
        overlay.release(); quad.release();
    }
}
