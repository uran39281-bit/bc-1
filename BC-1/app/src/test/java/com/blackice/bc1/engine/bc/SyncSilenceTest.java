package com.blackice.bc1.engine.bc;

import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class SyncSilenceTest {
    @Test public void substantialUnexpectedSoundCannotQualifyAsTimingEvidence() {
        int n = 768, margin = 256, required = n + 2 * margin;
        for (int channel = 0; channel < 2; channel++) {
            for (int lag : new int[]{-192, -65, 0, 65, 192}) {
                for (float gain : new float[]{.16f, .22f, .30f, .60f}) {
                    float[] reference = new float[2*n], clean = new float[2*required];
                    float[] sound = new float[n];
                    Random rng = new Random(551 + channel + lag);
                    int first = margin + lag;
                    for (int i=0; i<n; i++) {
                        reference[2*i+channel] = (rng.nextFloat()-.5f)*.8f;
                        clean[2*(first+i)+channel] = reference[2*i+channel];
                        sound[i] = (rng.nextFloat()-.5f)*.8f;
                    }
                    float[] unexpected = clean.clone(), leakage = clean.clone(), dc = clean.clone();
                    float[] padding = clean.clone(), both = clean.clone(), bothRef = reference.clone();
                    for (int i=0; i<n; i++) {
                        int ix = 2*(first+i)+1-channel;
                        unexpected[ix] = gain*sound[i];
                        leakage[ix] = .01f*sound[i];
                        dc[ix] = .04f;
                        bothRef[2*i+1-channel] = gain*sound[i];
                        both[ix] = bothRef[2*i+1-channel];
                    }
                    for (int i=0; i<required; i++)
                        if(i<first || i>=first+n) padding[2*i+1-channel] = gain*sound[i%n];
                    assertEquals("unexpected channel", SyncMatcher.CONFLICT,
                            SyncMatcher.lagDecoded(reference,unexpected,margin,required,required,0));
                    assertEquals("intentional silence", lag, SyncMatcher.lag(reference,clean,margin));
                    assertEquals("quiet leakage", lag, SyncMatcher.lag(reference,leakage,margin));
                    assertEquals("DC", lag, SyncMatcher.lag(reference,dc,margin));
                    assertEquals("search padding", lag, SyncMatcher.lag(reference,padding,margin));
                    assertEquals("two active channels", lag, SyncMatcher.lag(bothRef,both,margin));
                    assertEquals("incomplete decode", SyncMatcher.UNKNOWN,
                            SyncMatcher.lagDecoded(reference,unexpected,margin,required,required-1,0));
                    assertEquals("synthesized frames", SyncMatcher.UNKNOWN,
                            SyncMatcher.lagDecoded(reference,unexpected,margin,required,required,1));
                }
            }
        }
    }

    @Test public void independentChannelEvidenceCanVetoButNotPromoteAmbiguousStereo() {
        int n=768,m=256;
        for(int ch=0;ch<2;ch++) for(int lag:new int[]{-120,-60,0,60,120})
            for(float gain:new float[]{.16f,.22f,.30f}) {
                Random r=new Random(821+ch+lag);
                float[] ref=new float[2*n], clean=new float[2*(n+2*m)], inv=clean.clone(),
                        missing=clean.clone(), delayed=clean.clone(), anti=clean.clone(), antiRef=ref.clone();
                for(int i=0;i<n;i++) {
                    int k=2*(m+lag+i);
                    float a=(r.nextFloat()-.5f)*.8f,b=(r.nextFloat()-.5f)*gain*.8f;
                    ref[2*i+ch]=a; ref[2*i+1-ch]=b;
                    clean[k+ch]=inv[k+ch]=missing[k+ch]=delayed[k+ch]=anti[k+ch]=a;
                    clean[k+1-ch]=b; inv[k+1-ch]=-b; delayed[k+1-ch+2*64]=b;
                    antiRef[2*i+ch]=a;antiRef[2*i+1-ch]=-a*gain;anti[k+1-ch]=-a*gain;
                }
                assertEquals(lag,SyncMatcher.lag(ref,clean,m));
                assertEquals(SyncMatcher.CONFLICT,SyncMatcher.lag(ref,inv,m));
                assertEquals(SyncMatcher.CONFLICT,SyncMatcher.lag(ref,missing,m));
                assertEquals(SyncMatcher.CONFLICT,SyncMatcher.lag(ref,delayed,m));
                assertEquals(lag,SyncMatcher.lag(antiRef,anti,m));
            }
    }
}
