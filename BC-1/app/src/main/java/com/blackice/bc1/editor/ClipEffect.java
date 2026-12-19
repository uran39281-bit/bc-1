package com.blackice.bc1.editor;

import android.content.Context;
import android.opengl.GLES30;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.*;
import androidx.media3.effect.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** GLES 3 port of the v0.3 effects, with deterministic timeline-time transition masks. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class ClipEffect implements GlEffect {
    private final EditProject.Placement placement;
    private final EditProject.Clip previous;
    private final boolean top,visible;
    private ParentTransforms parents;
    private boolean baseOnly, opaqueOutput;
    ClipEffect opaqueOutput(boolean value){opaqueOutput=value;return this;}
    public ClipEffect baseOnly(boolean value){baseOnly=value;return this;}
    /** Joint Movement: set by the composition builder when the project has links, so this layer's pose includes its parents. */
    public ClipEffect parents(ParentTransforms parents){this.parents=parents;return this;}
    public ClipEffect(EditProject.Placement placement,EditProject.Clip previous){this(placement,previous,placement.index%2==0);}
    public ClipEffect(EditProject.Placement placement,EditProject.Clip previous,boolean top){this(placement,previous,top,true);}
    /** Hidden layers keep their decoder slot and timing but contribute no pixels. */
    public ClipEffect(EditProject.Placement placement,EditProject.Clip previous,boolean top,boolean visible){this.placement=placement;this.previous=previous;this.top=top;this.visible=visible;}
    @Override public GlShaderProgram toGlShaderProgram(Context context,boolean useHdr) throws VideoFrameProcessingException {
        return new Program(context,placement,previous,top,visible,useHdr,parents,baseOnly,opaqueOutput);
    }
    private static final class Program extends BaseGlShaderProgram {
        private final GlProgram program;
        private final EditProject.Placement p;
        private final EditProject.Clip previous;
        private final boolean top,visible;
        private final ParentTransforms parents;
        private final boolean baseOnly;
        private int outWidth, outHeight;
        Program(Context context,EditProject.Placement p,EditProject.Clip previous,boolean top,boolean visible,boolean hdr,ParentTransforms parents,boolean baseOnly,boolean opaqueOutput) throws VideoFrameProcessingException {
            super(hdr,1);this.baseOnly=baseOnly; this.parents=parents; this.p=p; this.previous=previous;this.top=top;this.visible=visible;
            try {
                String vertex,fragment;
                try(java.io.InputStream in=context.getAssets().open("shaders/video.vert")) { vertex=readShader(in); }
                try(java.io.InputStream in=context.getAssets().open("shaders/video.frag")) { fragment=readShader(in); }
                if (opaqueOutput) {
                    // Only the Media3 single-video path needs an opaque output. Leave the
                    // shared effect shader and its preview specializations untouched.
                    String entry = "void main()";
                    if (fragment.indexOf(entry) < 0 || fragment.indexOf(entry) != fragment.lastIndexOf(entry))
                        throw new IOException("Expected one video shader entry point");
                    try (java.io.InputStream in=context.getAssets().open("shaders/media3-opaque.glsl")) {
                        fragment = fragment.replace(entry, "void bcRenderLayer()") + "\n" + readShader(in);
                    }
                }
                program=new GlProgram(vertex,com.blackice.bc1.core.LayerShader.forEffect(fragment,baseOnly?0:p.clip.effect));
                program.setBufferAttribute("aPosition",GlUtil.getNormalizedCoordinateBounds(),4);
            } catch(IOException|GlUtil.GlException e) { throw new VideoFrameProcessingException(e); }
        }
        private static String readShader(java.io.InputStream in) throws IOException {
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] buffer=new byte[4096];int n;
            while((n=in.read(buffer))!=-1)out.write(buffer,0,n);return out.toString("UTF-8");
        }
        @Override public Size configure(int w,int h) {
            program.setFloatsUniform("uTexel",new float[]{1f/w,1f/h});
            program.setFloatUniform("uAspect",(float)w/h);
            outWidth=w; outHeight=h;
            return new Size(w,h);
        }
        @Override public void drawFrame(int tex,long timeUs) throws VideoFrameProcessingException {
            long timeMs=timeUs/1000; EditProject.Clip c=p.clip;
            // Shared with ICE Lite so both engines resolve transitions identically.
            com.blackice.bc1.core.RenderPlan.Transition transition=com.blackice.bc1.core.RenderPlan.transition(p,previous,timeMs);
            int type=transition.type,role=transition.role; float progress=transition.progress;
            try {
                program.use(); program.setSamplerTexIdUniform("uInput",tex,0);
                long sourceTime=Math.round(Math.max(0,timeMs-p.startMs)*c.speed)+c.inMs;
                TransformMath.Transform t=parents!=null&&ParentTransforms.linked(c)?parents.effective(c,timeMs):TransformMath.of(c,sourceTime);
                program.setFloatsUniform("uTransform",new float[]{t.x,t.y,t.scale,(float)Math.toRadians(t.rotation%360)});
                program.setFloatsUniform("uShape",new float[]{t.flipH?-1:1,t.aspect*(t.flipV?-1:1),(float)Math.tan(Math.toRadians(t.skewX)),(float)Math.tan(Math.toRadians(t.skewY))});
                program.setFloatsUniform("uAnchor",new float[]{t.anchorX,t.anchorY});
                program.setFloatsUniform("uKeyColor",new float[]{((c.keyColor>>16)&255)/255f,((c.keyColor>>8)&255)/255f,(c.keyColor&255)/255f});
                program.setFloatsUniform("uChroma",new float[]{c.chroma?1:0,c.keyTolerance,c.keySoftness,c.keySpill});
                float[] fx=c.effectParams();program.setFloatsUniform("uParams",new float[]{fx[0],fx[1],fx[2],fx[3]});program.setIntUniform("uEffect",baseOnly?0:c.effect); program.setFloatUniform("uIntensity",c.motion.value(5,sourceTime,c.intensity));
                program.setFloatUniform("uOpacity",visible?c.motion.value(4,sourceTime,c.opacity):0); program.setIntUniform("uTransition",type);
                program.setIntUniform("uRole",role); program.setIntUniform("uTop",top?1:0); if(program.getUniformLocation("uTime")>=0)program.setFloatUniform("uTime",sourceTime/1000f); // only effects that animate use it
                program.setFloatUniform("uProgress",progress); program.bindAttributesAndUniforms();
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP,0,4); GlUtil.checkGlError();
                if(GlStageProbe.active(timeUs))GlStageProbe.readBound("clip-output",timeUs,outWidth,outHeight); // QC only
            } catch(GlUtil.GlException e) { throw new VideoFrameProcessingException(e,timeUs); }
        }
        @Override public void release() throws VideoFrameProcessingException {
            super.release(); try {program.delete();} catch(GlUtil.GlException e) {throw new VideoFrameProcessingException(e);}
        }
    }
}
