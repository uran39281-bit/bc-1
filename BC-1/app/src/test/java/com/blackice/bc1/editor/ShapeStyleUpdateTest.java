package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public class ShapeStyleUpdateTest {
    private static void rejects(Runnable edit) {
        try { edit.run(); fail("Invalid style accepted"); }
        catch(IllegalArgumentException expected) { /* required */ }
    }

    @Test public void quickChoicesKeepExistingShapeIdsAndFullCatalog() {
        int[] ids=ShapeCatalog.quickIds();
        assertArrayEquals(new int[]{1,2,3,15,23,9},ids);
        String[] names={"Square","Circle","Triangle","Star","Heart","Hexagon"};
        for(int i=0;i<ids.length;i++)assertEquals(names[i],EditProject.SHAPES[ids[i]]);
        ids[0]=0;
        assertEquals(1,ShapeCatalog.quickIds()[0]);
        assertEquals(28,ShapeCatalog.ids().length);
    }

    @Test public void rgbaFieldsRoundTripAllAlphaBytesWithoutSwappingChannels() {
        for(int a=0;a<=255;a++){
            int packed=(a<<24)|0x1256ef;
            assertEquals(packed,FillColor.parseHex(FillColor.hex(packed)));
            assertEquals(packed,FillColor.parseRgba(FillColor.rgba(packed)));
        }
        assertEquals("#12345680",FillColor.hex(0x80123456));
        assertEquals("18, 52, 86, 128",FillColor.rgba(0x80123456));
        assertEquals(0xff11aa33,FillColor.parseHex(" 11aa33 "));
        for(String v:new String[]{"","123","1234567","123456789","##123456","-00001","ZZZZZZ"})
            rejects(()->FillColor.parseHex(v));
        for(String v:new String[]{"1,2,3","1,2,3,","1,2,3,-1","1,2,3,256","1,2,3,4.2","1,2,3,4,"})
            rejects(()->FillColor.parseRgba(v));
    }

    @Test public void legacyInterpolationAndFallbackSurviveWithoutAuthoringChannels() throws Exception {
        FillStyle style=new FillStyle(0x20ff0000);
        style.solid.toggle(0);
        style.solid.set(1000,0xe00000ff);
        style.solid.ease(0,2);
        FillStyle read=FillStyle.read(style.json());
        for(long t=0;t<=1000;t+=20)
            assertEquals(FillStyle.mix(0x20ff0000,0xe00000ff,Motion.progress(t/1000d,2)),(int)read.solid.at(t));
        assertEquals(.15,read.borderWidth.resolved(500,.15),0);
        assertEquals(.7,read.shadow.resolved(500,.7),0);
        assertFalse(read.json().has("borderWidth"));
        assertFalse(read.json().getJSONObject("solid").has("alpha"));
        assertFalse(read.json().getJSONObject("solid").has("brightness"));
    }

    @Test public void zeroBrightnessPreservesHueAndSeparateAlpha() {
        FillStyle style=new FillStyle(0x40ff8000);
        style.solid.brightness.set(0,0);
        assertEquals(0x40000000,(int)style.solid.at(0));
        style.solid.alpha.set(0,.5);
        style.solid.brightness.set(0,1);
        assertEquals(0x80ff8000,(int)style.solid.at(0));
        assertEquals(0x40ff8000,(int)style.solid.rawAt(0));
        assertEquals(0x73808080,FillColor.adjust(0x73000000,.5,-1));
    }

    @Test public void gradientsKeepIndependentStopKeysAcrossSaveSplitAndCopy() throws Exception {
        FillStyle style=new FillStyle(0x80ff0000);
        style.gradient=true;
        String id=style.active.get(0),other=style.active.get(1);
        FillStyle.Track stop=style.stops.get(id).color;
        stop.brightness.base=1;stop.brightness.toggle(0);stop.brightness.set(1000,0);
        stop.alpha.base=0;stop.alpha.toggle(0);stop.alpha.set(1000,1);
        stop.alpha.ease(0,1);
        assertTrue(style.animated());
        assertEquals(0x00ff0000,(int)stop.at(0));
        assertEquals(0xff000000,(int)stop.at(1000));
        assertEquals(128,(int)stop.at(500)>>16&255);
        assertEquals((int)Math.round(255*Motion.progress(.5,1)),(int)stop.at(500)>>>24);
        FillStyle saved=FillStyle.read(style.json());
        FillStyle split=saved.copy();
        split.split(350);
        split.validate();
        FillStyle.Track right=split.stops.get(id).color;
        for(long t=350;t<=1000;t+=10){
            assertEquals((int)stop.at(t),(int)right.at(t-350));
            assertEquals(0xff40bfff,(int)split.stops.get(other).color.at(t-350));
        }
        right.alpha.set(150,.9);
        assertEquals(3,right.alpha.keys.size());
        assertEquals(2,right.brightness.keys.size());
        assertEquals(2,saved.stops.get(id).color.alpha.keys.size());
        assertFalse(split.stops.get(other).color.alpha.assigned());
    }

    @Test public void sampledRgbPreservesAlphaAndExplicitRgbaUpdatesIt() {
        FillStyle.Track track=new FillStyle(0x2080ff00).solid;
        track.toggle(0);
        track.alpha.base=.25;track.alpha.toggle(0);
        track.brightness.base=1;
        track.setColor(50,0xff0080ff,false);
        assertEquals(0x400080ff,(int)track.at(50));
        assertEquals(0x200080ff,(int)track.rawAt(50));
        assertEquals(1,track.alpha.keys.size());
        track.setColor(100,0x7f554411,true);
        assertEquals(0x7f554411,(int)track.at(100));
        assertEquals(2,track.alpha.keys.size());
        assertEquals(.25,track.alpha.at(0),0);
    }

    @Test public void borderAndShadowUseOwnKeyframesAndLocalTime() throws Exception {
        FillStyle style=new FillStyle(0xffffffff);
        style.borderWidth.base=.1;style.borderWidth.toggle(0);style.borderWidth.set(1000,.9);
        style.shadow.base=.8;style.shadow.toggle(0);style.shadow.set(500,.4);
        assertEquals(500,style.neighbor(0,true,1));
        FillStyle restored=FillStyle.read(style.json()).copy();
        restored.split(250);
        assertEquals(.5,restored.borderWidth.at(250),1e-6);
        assertEquals(.4,restored.shadow.at(250),1e-6);
        assertEquals(.6,restored.shadow.at(0),1e-6);
        assertEquals(.3,restored.borderWidth.at(0),1e-6);
        assertEquals(250,restored.neighbor(0,true,1));
        assertTrue(restored.solid.keys.isEmpty());
    }

    @Test public void inheritedSentinelCannotBecomeAKeyAndBoundsAreStrict() {
        FillStyle style=new FillStyle(0xffffffff);
        style.solid.alpha.base=1.001;rejects(style::validate);
        style.solid.alpha.base=-1;
        style.solid.brightness.base=-.1;rejects(style::validate);
        style.solid.brightness.base=-1;
        style.borderWidth.keys.put(100L,-1d);rejects(style::validate);
        style.borderWidth.keys.clear();
        style.shadow.base=Double.NaN;rejects(style::validate);
        style.shadow.base=-1;style.validate();
    }
    @Test public void styleOnlyPasteDropsKeysButKeepsHueUnderZeroBrightness() {
        EditProject.Overlay source=ShapeCatalog.create(1,0),dest=ShapeCatalog.create(3,500);
        source.fill=new FillStyle(0xff33ff44);
        source.fill.solid.brightness.base=0;
        source.fill.solid.brightness.toggle(0);
        source.fill.solid.brightness.set(1000,1);
        source.fill.shadow.base=.4;
        source.fill.shadow.toggle(0);
        source.fill.shadow.set(500,.8);
        assertEquals(Attributes.STYLE,Attributes.of(source,Attributes.STYLE).applyTo(dest,Attributes.STYLE));
        assertFalse(dest.fill.animated());
        assertEquals(0xff000000,(int)dest.fill.solid.at(0));
        assertEquals(.4,dest.fill.shadow.at(400),0);
        dest.fill.solid.brightness.set(0,1);
        assertEquals(0xff33ff44,(int)dest.fill.solid.at(0));
        assertEquals(0xff000000,(int)source.fill.solid.at(0));
    }

    @Test public void borderAnimationAloneMustNotChangeGradientStopMembershipTiming() {
        FillStyle style=new FillStyle(0xffffffff);
        style.gradient=true;
        style.borderWidth.base=.5;style.borderWidth.toggle(0);style.borderWidth.set(1000,.7);
        String id=style.add(500,.25,0xff123456);
        assertTrue(style.animated());
        assertTrue(style.structures.isEmpty());
        assertTrue(style.ids(0).contains(id));
        style.stops.get(id).color.alpha.base=1;
        style.stops.get(id).color.alpha.toggle(0);
        style.remove(750,id);
        assertTrue(style.ids(749).contains(id));
        assertFalse(style.ids(750).contains(id));
        style.validate();
    }
}
