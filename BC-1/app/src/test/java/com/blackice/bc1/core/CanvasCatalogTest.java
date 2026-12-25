package com.blackice.bc1.core;
import com.blackice.bc1.editor.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class CanvasCatalogTest {
 @Test public void fiveRatiosRoundTripWithoutChangingCreationDefaults()throws Exception{int[][] expected={{1920,1080},{1080,1920},{1080,1350},{1080,1080},{1440,1080}};for(int i=0;i<CanvasFormat.RATIOS.length;i++){EditProject p=new EditProject();p.setCanvasRatio(CanvasFormat.RATIOS[i]);EditProject copy=ProjectStore.decode(ProjectStore.encode(p));assertEquals(p.ratioName(),copy.ratioName());assertArrayEquals(expected[i],copy.canvasSize(1080));assertEquals(30,copy.frameRate);assertEquals(540,copy.previewHeight);OutputSpec output=OutputSpec.of(copy,1080);assertEquals(expected[i][0],output.width);assertEquals(expected[i][1],output.height);}}
 @Test public void oldBooleanProjectsKeepTheirGeometry()throws Exception{for(boolean portrait:new boolean[]{true,false}){EditProject p=new EditProject();p.portrait=portrait;org.json.JSONObject json=new org.json.JSONObject(ProjectStore.encode(p));json.remove("canvasRatio");EditProject copy=ProjectStore.decode(json.toString());assertArrayEquals(ExportPlanner.size(1080,portrait),copy.canvasSize(1080));assertEquals(portrait,copy.portrait);}}
 @Test public void encoderCapabilityChecksActualRatio(){for(String ratio:CanvasFormat.RATIOS){int[] size=CanvasFormat.size(1080,ratio);ExportPlanner.Plan p=ExportPlanner.choose(1080,30,ratio,VideoCodec.Choice.AUTO,(codec,w,h,fps)->w==size[0]&&h==size[1]&&fps==30);assertEquals(size[0],p.width);assertEquals(size[1],p.height);assertFalse(p.reduced);}}
 @Test public void displayGroupsCoverExistingEffectsExactlyOnce(){
     assertEquals(Arrays.asList("Color & Tone","Transitions","Distortion & Glitch",
             "Blur & Focus","Atmosphere & Overlays","Motion & Keyframe"),
             Arrays.asList(EffectCatalogBrowser.CATEGORIES));
     Set<Integer> all=new HashSet<>();
     int cards=0;
     for(int i=0;i<EffectCatalogBrowser.CATEGORIES.length;i++){
         List<EffectGroups.Entry> entries=EffectCatalogBrowser.entries(i,"");
         // Transitions join main-track clips and do not occupy an effect slot.
         assertEquals("Unexpected empty group: "+EffectCatalogBrowser.CATEGORIES[i],i==1,entries.isEmpty());
         for(EffectGroups.Entry e:entries){
             assertEquals(i,e.category);
             cards++;
             for(EffectGroups.Mode m:e.allModes()){
                 assertTrue(EffectCatalog.valid(m.id));
                 assertTrue("Duplicate effect ID "+m.id,all.add(m.id));
             }
         }
     }
     assertEquals(28,cards);
     assertTrue("Legacy opacity is retained outside the displayed groups",all.add(5));
     assertTrue(EffectGroups.entry(5).mode(5).legacy);
     assertEquals(EffectCatalog.count()-1,all.size());
     for(int id=1;id<EffectCatalog.count();id++)assertTrue("Missing effect "+id,all.contains(id));
     assertEquals("Blur",EffectCatalogBrowser.entries(-1,"gaussian").get(0).name);
     assertEquals(1,EffectCatalogBrowser.entries(-1,"gaussian").size());
     assertTrue(EffectCatalogBrowser.entries(0,"gaussian").isEmpty());
 }
}
