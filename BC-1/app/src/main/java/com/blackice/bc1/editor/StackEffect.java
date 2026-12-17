package com.blackice.bc1.editor;

import android.content.Context;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;
import com.blackice.bc1.core.RenderPlan;
import com.blackice.bc1.engine.bc.EffectPrograms;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Media3 manages the texture pool. The GL pass is identical to the ICE Lite pass. */
@androidx.annotation.OptIn(markerClass=UnstableApi.class)
final class StackEffect implements GlEffect {
    private final EditProject.Placement placement;
    private final EffectInstance effect;
    StackEffect(EditProject.Placement p,EffectInstance e){placement=p;effect=e;}

    @Override public GlShaderProgram toGlShaderProgram(Context context,boolean hdr)
            throws VideoFrameProcessingException {
        return new Program(context,hdr);
    }

    private static String read(Context context,String asset) throws IOException {
        try(InputStream in=context.getAssets().open(asset)){
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buffer=new byte[4096];int n;
            while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
            return out.toString("UTF-8");
        }
    }

    private final class Program extends BaseGlShaderProgram {
        private final EffectPrograms programs;
        private int width,height;
        Program(Context context,boolean hdr) throws VideoFrameProcessingException {
            super(hdr,1);
            try {
                programs=new EffectPrograms(read(context,"shaders/video.vert"),read(context,"shaders/video.frag"));
            } catch(IOException | RuntimeException e) { throw new VideoFrameProcessingException(e); }
        }

        @Override public Size configure(int w,int h){
            width=w;
            height=h;
            return new Size(w,h);
        }

        @Override public void drawFrame(int texture,long timeUs) throws VideoFrameProcessingException {
            long sourceMs=RenderPlan.sourceTime(placement,timeUs/1000);
            try {
                programs.draw(effect,sourceMs,texture,width,height);
            } catch(RuntimeException e) { throw new VideoFrameProcessingException(e,timeUs); }
        }

        @Override public void release() throws VideoFrameProcessingException {
            try { programs.release(); }
            finally { super.release(); }
        }
    }
}
