package com.blackice.bc1.core;

import com.blackice.bc1.audio.AudioSettings;
import com.blackice.bc1.editor.EditProject;
import org.junit.Test;
import static org.junit.Assert.*;

public class MusicDuckingTest {
    private static EditProject narration(){
        EditProject p=new EditProject();
        EditProject.Clip c=new EditProject.Clip();
        c.uri="file:///voice.m4a";c.name="Narration";c.audioOnly=true;c.track=8;
        c.sourceDurationMs=c.outMs=2500;c.inMs=500;c.startMs=500;c.speed=2;
        c.audio.duckDb=12;c.audio.duckReleaseMs=350;c.audio.voiceWindows=new long[]{700,1500};
        p.clips.add(c);
        p.music=new EditProject.Music();p.music.uri="file:///music.m4a";p.music.name="Music";
        p.music.volume=1;p.music.outMs=p.music.sourceDurationMs=500;
        return p;
    }

    @Test public void sourceWindowsFollowTrimAndSpeedAcrossMusicLoops(){
        EditProject p=narration();
        MusicDucking d=MusicDucking.of(p,false);
        assertEquals(1f,d.at(539),0);
        assertEquals(.62559,d.at(570),.0001);
        assertEquals(.25118,d.at(600),.0001);
        assertEquals(.25118,d.at(1000),.0001);
        assertEquals(.62559,d.at(1175),.0001);
        assertEquals(1f,d.at(1350),0);
        AudioPlan plan=AudioPlan.of(p,false);
        assertEquals(4,plan.segments.size());
        assertEquals(.25118,plan.segments.get(2).gainAt(300),.0001);
        assertEquals(.62559,plan.segments.get(3).gainAt(175),.0001);
        p.tracks[8].muted=true;
        assertEquals(1f,MusicDucking.of(p,false).at(750),0);
    }

    @Test public void sessionSaveAndReloadPreserveTheMix()throws Exception{
        EditProject p=narration();
        p.clips.get(0).audio.preservePitch=true;
        EditProject saved=com.blackice.bc1.editor.ProjectStore.decode(com.blackice.bc1.editor.ProjectStore.encode(p));
        assertTrue(saved.clips.get(0).audio.preservePitch);
        assertEquals(.25118,MusicDucking.of(saved,false).at(600),.0001);
        assertEquals(.62559,MusicDucking.of(saved,true).at(1175),.0001);
    }

    @Test public void bypassKeepsTimingAndUsesSameMixer()throws Exception{
        EditProject p=narration();
        AudioSettings settings=p.clips.get(0).audio;
        assertTrue(RenderPlan.usesIceAudio(p));
        settings.duckBypassed=true;
        assertTrue(RenderPlan.usesIceAudio(p));
        assertEquals(1,MusicDucking.of(p,true).at(620),0);
        AudioSettings saved=AudioSettings.from(settings.json());
        assertTrue(saved.duckBypassed);
        assertArrayEquals(settings.voiceWindows,saved.voiceWindows);
        p.clips.get(0).audio=saved;
        saved.duckBypassed=false;
        assertEquals(.25118,MusicDucking.of(p,true).at(620),.0001);
        saved.clearDucking();
        p.clips.get(0).speed=1;
        assertFalse(RenderPlan.usesIceAudio(p));
        saved.preservePitch=true;
        assertTrue(RenderPlan.usesIceAudio(p));
    }

    @Test public void settingsRoundTripWithOldDefaultsAndIndependentCopies()throws Exception{
        AudioSettings original=narration().clips.get(0).audio;
        original.preservePitch=true;
        AudioSettings saved=AudioSettings.from(original.json());
        assertTrue(saved.preservePitch);
        assertArrayEquals(original.voiceWindows,saved.voiceWindows);
        assertEquals(12,saved.duckDb);
        AudioSettings copy=original.copy();
        copy.voiceWindows[0]=0;
        assertEquals(700L,original.voiceWindows[0]);
        assertFalse(AudioSettings.from(null).preservePitch);
        assertEquals(0,AudioSettings.from(null).duckDb);
    }
}
