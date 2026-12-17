package com.blackice.bc1.editor;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class GradeLutTest {
    private static JSONObject cube(String source)throws Exception {
        return GradeLut.importCube(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
    }
    private static final String IDENTITY =
        "TITLE \"Unit transform\"\n# IRIDAS / red fastest\nLUT_3D_SIZE 2\n"+
        "0 0 0\n1 0 0 # red\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n";

    @Test public void legacyNeverUsesCustomTexture(){
        for(int i=1;i<=80;i++){
            EffectInstance e=new EffectInstance(i);
            assertNull(GradeLut.rgba(e));
            assertEquals(0,GradeLut.size(e));
            assertNull(GradeLut.title(e));
        }
    }

    @Test public void importsRedFastestAndPreservesCubeWhenSwitchingLooks()throws Exception{
        EffectInstance e=new EffectInstance(11);
        e.settings=GradeLut.settings(e,"cube",cube(IDENTITY));
        GradeLut.validate(e);
        assertEquals(2,GradeLut.size(e));
        byte[] rgb=GradeLut.rgba(e);
        assertEquals(32,rgb.length);
        for(int i=0;i<8;i++){
            for(int c=0;c<3;c++)assertEquals(255*((i>>c)&1),rgb[4*i+c]&255);
            assertEquals(255,rgb[4*i+3]&255);
        }
        EffectInstance snapshot=e.copy(false);
        e.settings=GradeLut.settings(e,"base",null);
        assertNull(GradeLut.rgba(e));
        assertArrayEquals(rgb,GradeLut.rgba(snapshot));
        e.settings=GradeLut.settings(e,"cube",null);
        assertArrayEquals(rgb,GradeLut.rgba(e));
    }

    @Test public void domainAndInputRangesInterpolatedBeforeSaving()throws Exception{
        EffectInstance e=new EffectInstance(11);
        e.settings=GradeLut.settings(e,"cube",cube("DOMAIN_MIN -1 -1 -1\nDOMAIN_MAX 1 1 1\n"+IDENTITY));
        byte[] full=GradeLut.rgba(e);
        assertEquals(128,full[0]&255);
        assertEquals(255,full[full.length-2]&255);
        e.settings=GradeLut.settings(e,"cube",cube("LUT_1D_SIZE 2\r\nLUT_1D_INPUT_RANGE 0 1\n1 1 1\n0 0 0"));
        byte[] inverted=GradeLut.rgba(e);
        assertEquals(255,inverted[0]&255);
        assertEquals(128,inverted[16*4]&255);
        assertEquals(0,inverted[inverted.length-2]&255);
    }

    @Test public void brightTablesStayUnderProjectModeLimit()throws Exception{
        EffectInstance e=new EffectInstance(11);
        e.settings=GradeLut.settings(e,"cube",cube("LUT_1D_SIZE 2\n1 1 1\n1 1 1"));
        assertFalse(e.settings.toString().contains("/"));
        assertTrue(e.settings.toString().length()<262144);
        EffectInstance loaded=EffectInstance.read(new JSONObject(e.json().toString()));
        assertEquals(255,GradeLut.rgba(loaded)[0]&255);
    }

    @Test public void rejectsIncompleteOversizedAndNonFiniteTables()throws Exception{
        for(String bad: new String[]{"", "LUT_3D_SIZE 1", "LUT_3D_SIZE 66","LUT_3D_SIZE 2\n1 1 1",
                IDENTITY+"1 1 1", IDENTITY.replace("0 1 0","0 NaN 0"),"DOMAIN_MAX 1 0 1\n"+IDENTITY,
                "LUT_1D_SIZE 2\n"+IDENTITY,"LUT_3D_SIZE 99999999999999","a".repeat(4097)}){
            try{cube(bad);fail("Bad input reached the renderer");}catch(IOException expected){}
        }
        EffectInstance e=new EffectInstance(11);
        e.settings=GradeLut.settings(e,"cube",new JSONObject().put("size",33).put("data","AAAA"));
        try{GradeLut.validate(e);fail("Truncated cube accepted");}catch(IllegalArgumentException expected){}
    }

    private static GradeLut.Stats flat(int color){
        return GradeLut.Stats.measure(new int[]{color},1,0,0,1,1);
    }

    @Test public void toneUsesOnlyRegionAndIgnoresTransparentPixelsAndLetterbox()throws Exception{
        int[] p={0xff000000,0xff000000,0xff000000,0xff40b0ff,0,0xffd05020,0xff000000,0xff000000,0xff000000};
        GradeLut.Stats source=flat(0xff808080);
        GradeLut.Tone tone=new GradeLut.Tone(source,GradeLut.Stats.measure(p,3,0,0,2,3));
        tone.color=tone.light=tone.contrast=100;
        assertEquals(0xff40b0ff,tone.preview(0xff808080,1));
        assertEquals(0xff808080,tone.preview(0xff808080,0));
        assertEquals(0x7f40b0ff,tone.preview(0x7f808080,1));
        assertEquals(0xffffffff,tone.preview(0xffffffff,1));
        GradeLut.Tone warm=new GradeLut.Tone(source,GradeLut.Stats.measure(p,3,2,1,3,2));
        warm.color=warm.light=100;
        assertEquals(0xffd05020,warm.preview(0xff808080,1));
        try{GradeLut.Stats.measure(p,3,1,1,2,2);fail("Transparent sample accepted");}catch(IllegalArgumentException expected){}
        assertEquals(0xff40b0ff,GradeLut.Tone.read(tone.json()).preview(0xff808080,1));
    }

    @Test public void blackArtworkSurvivesTransparentLetterbox(){
        GradeLut.Stats black=GradeLut.Stats.measure(new int[]{0,0xff000000,0},1,0,0,1,3);
        GradeLut.Tone tone=new GradeLut.Tone(black,flat(0xff808080));
        tone.light=100;
        assertEquals(0xff808080,tone.preview(0xff000000,1));
    }

    @Test public void toneControlsAndSkinProtectionAreIndependent(){
        GradeLut.Tone tone=new GradeLut.Tone(flat(0xff888888),flat(0xff4088de));
        tone.light=tone.contrast=0;
        int protectedSkin=tone.preview(0xffc98969,1);
        tone.skin=false;
        int shifted=tone.preview(0xffc98969,1);
        assertTrue((protectedSkin&255)<(shifted&255));
        tone.color=0;
        assertEquals(0xffc98969,tone.preview(0xffc98969,1));
        tone.light=100;
        assertNotEquals(0xff888888,tone.preview(0xff888888,1));
    }

    @Test public void masterAndChannelCurvesRoundTripAndClampHandles()throws Exception {
        GradeLut.Curves c=new GradeLut.Curves();
        int index=c.insert(1,128,200);
        assertEquals(0xffc88080,c.preview(0xff808080,1));
        c.move(1,index,340,-20);
        assertEquals(254,c.x(1,index));
        assertEquals(0,c.y(1,index));
        c.remove(1,index);
        c.black=32;c.white=224;
        assertEquals(0xff000000,c.preview(0xff202020,1));
        assertEquals(0xffffffff,c.preview(0xffe0e0e0,1));
        c.insert(0,128,90);
        c.insert(2,90,230);
        int mapped=c.preview(0xff808080,1);
        assertTrue(((mapped>>8)&255)>200);
        assertEquals(mapped,GradeLut.Curves.read(c.json()).preview(0xff808080,1));
        try{GradeLut.Curves.read(c.json().put("black",224));fail();}catch(IllegalArgumentException expected){}
        JSONObject broken=c.json();
        broken.getJSONArray("points").put(2,new JSONArray("[0,5,155,50,155,90,255,242]"));
        try{GradeLut.Curves.read(broken);fail();}catch(IllegalArgumentException expected){}
    }

    @Test public void independentSettingsSurviveStorageMotionAndModeSwitch()throws Exception{
        EditProject p=new EditProject();
        EditProject.Clip c=new EditProject.Clip();
        c.uri="content://example";c.name="Source";c.sourceDurationMs=c.outMs=6000;c.image=true;
        p.clips.add(c);
        String id=c.addEffect(11);
        EffectInstance e=c.effect(id);
        GradeLut.Tone t=new GradeLut.Tone(flat(0xff999999),flat(0xff4a81b9));
        e.settings=GradeLut.settings(e,"tone",t.json());
        e.motion.put(Motion.INTENSITY,new Motion.Key(0,0));
        e.motion.put(Motion.INTENSITY,new Motion.Key(5000,1));
        c.updateEffect(e);
        byte[] original=GradeLut.rgba(e);
        assertEquals(GradeLut.EDGE*GradeLut.EDGE*GradeLut.EDGE*4,original.length);
        c.switchMode(id,26);
        EditProject.Clip restored=ProjectStore.decode(ProjectStore.encode(p)).clips.get(0);
        restored.switchMode(id,11);
        EffectInstance result=restored.effect(id);
        assertEquals("Tone Copy",GradeLut.title(result));
        assertEquals(0,result.strength(0),0);
        assertEquals(1,result.strength(5000),0);
        assertTrue(Arrays.equals(original,GradeLut.rgba(result)));
    }
}
