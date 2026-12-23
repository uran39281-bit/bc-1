package com.blackice.bc1.editor;

import org.junit.Test;
import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static org.junit.Assert.*;

public class AudioVisualizerTest {
    @Test public void deletionNeedsEveryLinkedLayerEvenWhenHidden() {
        EditProject p=new EditProject();
        EditProject.Clip a=new EditProject.Clip(), b=new EditProject.Clip();
        a.uri=b.uri="file:///same.wav";
        p.clips.add(a);p.clips.add(b);
        p.overlays.add(AudioVisualizer.create(a.id,0,1000,1));
        p.overlays.add(AudioVisualizer.create(a.id,1000,2000,2));
        p.overlays.get(1).hidden=true;
        assertTrue(AudioVisualizer.wouldOrphan(p,asList(0),emptyList()));
        assertTrue(AudioVisualizer.wouldOrphan(p,asList(1,0),asList(0)));
        assertFalse(AudioVisualizer.wouldOrphan(p,asList(1),emptyList()));
        assertFalse(AudioVisualizer.wouldOrphan(p,asList(0),asList(1,0)));
        assertFalse(AudioVisualizer.wouldOrphan(p,emptyList(),asList(0)));
    }

    @Test public void previouslyMissingSourceDoesNotBlockCleanupOrUnrelatedDeletion() {
        EditProject p=new EditProject();
        p.clips.add(new EditProject.Clip());
        p.overlays.add(AudioVisualizer.create("missing",0,1000,1));
        p.overlays.add(new EditProject.Overlay());
        assertFalse(AudioVisualizer.wouldOrphan(p,asList(0),emptyList()));
        assertFalse(AudioVisualizer.wouldOrphan(p,emptyList(),asList(0)));
    }

    @Test public void newVisualizerUsesTheCanvasCenterInsteadOfTextLayerDefaults(){
        EditProject.Overlay layer=AudioVisualizer.create("audio-source",250,1250,0xFF3EE0A4);
        assertEquals("audio-source",layer.visualizerClipId);
        assertEquals(250,layer.startMs);assertEquals(1250,layer.endMs);
        assertEquals(0f,layer.x,0);assertEquals(0f,layer.y,0);assertEquals(1f,layer.scale,0);
        assertEquals("",layer.text);assertEquals(0xFF3EE0A4,layer.color);
    }

    @Test public void samplesActualPeaksOnTheTrimmedSpeedAdjustedSourceClock(){
        EditProject project=new EditProject();
        EditProject.Clip clip=new EditProject.Clip();
        clip.id="audio-source";clip.uri="file:///tone.wav";clip.name="Tone";
        clip.track=EditProject.AUDIO_FIRST;clip.startMs=1000;clip.inMs=2000;clip.outMs=6000;
        clip.sourceDurationMs=8000;clip.speed=2f;project.clips.add(clip);
        EditProject.Placement placement=AudioVisualizer.placement(project,clip.id);
        assertTrue(placement!=null);
        assertEquals(3000,AudioVisualizer.sourceTime(placement,1500));
        float[] peaks=new float[80];for(int i=0;i<peaks.length;i++)peaks[i]=i/100f;
        float[] window=AudioVisualizer.window(peaks,3000,8000,5);
        float[] expected={.26f,.28f,.30f,.32f,.34f};
        for(int i=0;i<expected.length;i++)assertTrue(window[i]==expected[i]);
        assertEquals(-1,AudioVisualizer.sourceTime(placement,999));
        for(float value:AudioVisualizer.window(peaks,-1,8000,5))assertTrue(value==0f);
    }

    @Test public void missingOrInvalidSignalNeverFabricatesBars(){
        EditProject project=new EditProject();
        assertTrue(AudioVisualizer.placement(project,"missing")==null);
        try{AudioVisualizer.window(new float[0],0,1000,8);fail("Expected invalid signal rejection");}
        catch(IllegalArgumentException expected){assertTrue(expected.getMessage().contains("decoded audio"));}
    }
}
