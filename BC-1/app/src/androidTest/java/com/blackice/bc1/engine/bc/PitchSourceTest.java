package com.blackice.bc1.engine.bc;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.core.Resampler;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PitchSourceTest {
    @Test public void doubleSpeedKeepsVoiceFrequencyAndEndsAtTrim()throws Exception{
        final int[] cursor={0};
        Resampler.Source raw=(stereo,count)->{
            for(int i=0;i<count;i++){
                float v=(float)(.5*Math.sin((cursor[0]++)*2*Math.PI*440/48000));
                stereo[2*i]=stereo[i*2+1]=v;
            }
            return count;
        };
        PitchSource source=new PitchSource(raw,48000,2f,48000);
        int total=0,crossings=0;float last=0;
        float[] block=new float[1000];
        for(int n;(n=source.read(block,500))>0;){
            total+=n;
            for(int i=0;i<n;i++){
                float value=block[i*2];if(last<=0&&value>0)crossings++;
                last=value;
            }
            assertTrue(total<50000);
        }
        assertEquals(48000,cursor[0]);
        assertEquals(24000,total,1000);
        assertEquals(440,crossings*48000d/total,10);
    }
}
