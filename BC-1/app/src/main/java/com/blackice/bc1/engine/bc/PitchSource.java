package com.blackice.bc1.engine.bc;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.SonicAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import com.blackice.bc1.core.Resampler;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Time-stretch only the selected source interval. ICE Lite still resamples to the output sample rate. */
@androidx.annotation.OptIn(markerClass=UnstableApi.class)
final class PitchSource implements Resampler.Source {
    private static final int BLOCK=1024;
    private final Resampler.Source source;
    private final SonicAudioProcessor sonic=new SonicAudioProcessor();
    private final float[] pcm=new float[BLOCK*2];
    private final ByteBuffer input=ByteBuffer.allocateDirect(BLOCK*8).order(ByteOrder.nativeOrder());
    private ByteBuffer output=AudioProcessor.EMPTY_BUFFER;
    private long remaining;
    private boolean ended;

    PitchSource(Resampler.Source source,int rate,float speed,long inputFrames)throws Exception{
        this.source=source;
        remaining=inputFrames;
        sonic.setSpeed(speed);
        sonic.setPitch(1f);
        sonic.configure(new AudioProcessor.AudioFormat(rate,2,C.ENCODING_PCM_FLOAT));
        sonic.flush(AudioProcessor.StreamMetadata.DEFAULT);
    }

    @Override public int read(float[] stereo,int maxFrames)throws Exception{
        int written=0;
        while(written<maxFrames){
            if(output.hasRemaining()){
                int count=Math.min(maxFrames-written,output.remaining()/8);
                for(int i=0;i<count*2;i++)stereo[written*2+i]=output.getFloat();
                written+=count;
                continue;
            }
            output=sonic.getOutput().order(ByteOrder.nativeOrder());
            if(output.hasRemaining())continue;
            if(ended)break;
            int n=remaining<=0?-1:source.read(pcm,(int)Math.min(BLOCK,remaining));
            if(n<0){
                ended=true;
                sonic.queueEndOfStream();
            }else if(n>0){
                input.clear();
                for(int i=0;i<n*2;i++)input.putFloat(pcm[i]);
                input.flip();
                sonic.queueInput(input);
                remaining-=n;
            }
        }
        return written==0&&ended?-1:written;
    }
}
