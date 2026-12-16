package com.blackice.bc1.editor;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class AudioCueTest {
    @Test public void fourMinuteSongKeepsPulseTiming(){
        int duration=240_000;
        float[] peaks=new float[(int)(duration/Beats.WINDOW_MS)];
        for(int t=250;t<duration;t+=500)peaks[(int)(t/Beats.WINDOW_MS)]=1;
        List<Long> found=Beats.detect(peaks,duration,250);
        assertEquals(480,found.size());
        for(int i=0;i<found.size();i++)assertTrue(Math.abs(found.get(i)-(250L+i*500))<=5);
    }

    @Test public void appendReservesEveryExistingCue(){
        List<Long> original=new ArrayList<>();
        for(long i=1;i<=500;i++)original.add(i*500);
        Beats.Merge result=Beats.merge(original,Arrays.asList(0L,250L,500L),0,1000,1,250_000,false);
        assertEquals(original,result.times);assertEquals(0,result.added);assertEquals(2,result.skipped);
        result=Beats.merge(original,Arrays.asList(0L,250L),0,500,1,250_000,true);
        assertEquals(original,result.times);assertEquals(0,result.added);assertEquals(501,result.skipped);
        original.remove(0);
        result=Beats.merge(original,Arrays.asList(0L,250L),0,1000,1,250_000,false);
        assertEquals(1,result.added);assertEquals(1,result.skipped);
        assertTrue(result.times.containsAll(original));
    }

    @Test public void loopPlacementAndSpeedAreApplied(){
        Beats.Merge result=Beats.merge(Arrays.asList(0L),Arrays.asList(100L,600L),500,1000,2,1400,true);
        assertEquals(Arrays.asList(0L,550L,800L,1050L,1300L),result.times);
    }

    @Test public void auditionPlaysTrimmedSourceAcrossRepeatedCues(){
        assertEquals(2100,Beats.auditionTime(550,500,2000,3000,2));
        assertEquals(2100,Beats.auditionTime(1050,500,2000,3000,2));
        assertEquals(2600,Beats.auditionTime(1300,500,2000,3000,2));
        assertEquals(2999,Beats.auditionTime(2499,500,2000,3000,.5f));
    }

    @Test public void silenceAndNarrationAreMeasuredInSourceTime(){
        float[] peaks=new float[200];
        Arrays.fill(peaks,0,18,.8f);
        Arrays.fill(peaks,20,40,.8f);
        Arrays.fill(peaks,100,130,.3f);
        List<long[]> pauses=Beats.intervals(peaks,2000,.01f,true,400);
        assertEquals(2,pauses.size());assertArrayEquals(new long[]{400,1000},pauses.get(0));
        assertArrayEquals(new long[]{1300,2000},pauses.get(1));
        assertArrayEquals(new long[]{750,1150,1750,2050}, Beats.voiceWindows(peaks,2000,750));
    }
}
