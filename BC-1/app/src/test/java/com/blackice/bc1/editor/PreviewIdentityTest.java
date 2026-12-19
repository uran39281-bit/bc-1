package com.blackice.bc1.editor;
import org.junit.Test;
import static org.junit.Assert.*;

public class PreviewIdentityTest {
    private static EditProject timeline(long duration){
        EditProject p=new EditProject();
        EditProject.Clip c=new EditProject.Clip();
        c.uri="file:///sample.mp4";c.name="Camera";c.sourceDurationMs=c.outMs=duration;
        p.clips.add(c);return p;
    }
    @Test public void organizationReusesRenderWithoutHidingEditsFromSave()throws Exception{
        EditProject p=timeline(18000);
        String first=new PreviewIdentity(p).whole(),doc=DocumentIdentity.fingerprint(p);
        p.tracks[0].locked=true;p.tracks[0].name="Locked";p.tracks[0].collapsed=true;
        p.playheadMs=4500;p.addLandmark(6000);p.name="My title";p.markers.add(100L);
        assertEquals(first,new PreviewIdentity(p).whole());
        assertFalse(doc.equals(DocumentIdentity.fingerprint(p)));
        p.clips.get(0).outMs-=150;
        assertFalse(first.equals(new PreviewIdentity(p).whole()));
    }
    @Test public void updateOnlyAffectedSections()throws Exception{
        EditProject p=timeline(18000);
        EditProject.Overlay title=new EditProject.Overlay();
        title.startMs=11000;title.endMs=14500;p.overlays.add(title);
        PreviewIdentity before=new PreviewIdentity(p);
        title.text="Revised";PreviewIdentity after=new PreviewIdentity(p);
        assertEquals(before.part(0),after.part(0));
        assertFalse(before.part(1).equals(after.part(1)));
        assertEquals(before.part(2),after.part(2));
        assertFalse(before.whole().equals(after.whole()));
        p.clips.get(0).volume=.25f;
        assertFalse(after.part(0).equals(new PreviewIdentity(p).part(0)));
    }
    @Test public void noUnrenderableTail()throws Exception{
        PreviewIdentity a=new PreviewIdentity(timeline(16050));
        assertEquals(2,a.count());assertEquals(16050,a.end(1));
        PreviewIdentity b=new PreviewIdentity(timeline(16100));
        assertEquals(3,b.count());assertEquals(16100,b.end(2));
    }

    @Test public void sectionMembershipUsesTheSameSnapshotAsTheEffectKeys() throws Exception {
        EditProject p=timeline(18000);
        EditProject.Overlay layer=new EditProject.Overlay();
        layer.startMs=11000;layer.endMs=14500;p.overlays.add(layer);
        layer.effect(layer.addEffect(66)).parameterMotion().put(0,new Motion.Key(0,.75f));
        PreviewIdentity captured=new PreviewIdentity(p);
        String first=captured.part(0),second=captured.part(1);
        layer.startMs=1000;layer.endMs=4500;
        PreviewIdentity moved=new PreviewIdentity(p);
        assertNotEquals(first,moved.part(0));
        assertNotEquals(second,moved.part(1));
        assertEquals(first,captured.part(0));
        assertEquals(second,captured.part(1));
        p.overlays.clear();
        assertEquals(first,captured.part(0));
        assertEquals(second,captured.part(1));
        assertNotEquals(second,new PreviewIdentity(p).part(1));
    }
}
