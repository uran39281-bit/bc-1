package com.blackice.bc1;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Layer Tools navigation and Copy style, plus the compact timeline toolbar without timeline zoom. */
@RunWith(AndroidJUnit4.class)
public class LayerToolsTest {
    final WorkspaceV2Test h=new WorkspaceV2Test();

    @Test public void stillLayerToolsShowOnlyApplicableTabsAndBackKeepsTheSelection()throws Exception{
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        try{new Workspace144Test().fixture();
            h.shell("wm size 1920x900");h.shell("wm density 160");
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);Thread.sleep(700);
                final long[] playhead=new long[1];final int[] undoBefore=new int[1];
                scene.onActivity(a->{a.selectClip(0,false);a.seek(700);playhead[0]=a.project.playheadMs;a.panels.reset();a.renderInspector();undoBefore[0]=a.undo.size();
                    View tile=WorkspaceV2Test.described(a.inspector,"Media Settings: Layer Tools");assertNotNull("Media Settings has a Layer Tools card",tile);
                    assertNotNull("Existing cards remain",WorkspaceV2Test.described(a.inspector,"Media Settings: Move & Transform"));
                    tile.performClick();assertEquals("Layer Tools",a.panels.title());});
                Thread.sleep(400);
                scene.onActivity(a->{
                    String[] order={"Duration","Reverse","Screenshot","Joint Movement","Copy style"};
                    assertNotNull(WorkspaceV2Test.described(a.inspector,"Duration, selected tab"));
                    assertNull(WorkspaceV2Test.described(a.inspector,"Speed tab"));
                    assertNull(WorkspaceV2Test.described(a.inspector,"Reverse tab"));
                    assertNotNull("Back returns to Media Settings",WorkspaceV2Test.described(a.inspector,"Back to Media Settings"));
                    for(int i=2;i<order.length;i++){
                        assertNotNull(order[i]+" tab",WorkspaceV2Test.described(a.inspector,order[i]+" tab"));
                        a.layerTools.select(i);assertEquals("Switching tabs",i,a.layerTools.tab());
                        assertEquals("Tab changes are not document edits",undoBefore[0],a.undo.size());
                    }
                    assertNotNull(WorkspaceV2Test.text(a.inspector,"Copy style"));
                    assertFalse(WorkspaceV2Test.text(a.inspector,"Paste style").isEnabled());
                });
                h.capture("v150-layer-tools-copy-all");
                scene.onActivity(a->{
                    a.layerTools.select(1);assertEquals("Pictures cannot enter Reverse",4,a.layerTools.tab());
                    a.layerTools.select(2);assertNotNull(WorkspaceV2Test.startsWith(a.inspector,"Capture the selected layer at the playhead"));
                    a.layerTools.select(3);assertNotNull(WorkspaceV2Test.text(a.inspector,"Parent & Child"));
                    a.layerTools.select(4);
                    boolean dirty=a.dirty;int undo=a.undo.size();
                    a.layerTools.copy();assertTrue(WorkspaceV2Test.text(a.inspector,"Paste style").isEnabled());
                    assertNotNull("Copy style snapshots the selected layer",a.copiedAttributes);assertEquals("Copy style is not a document edit",undo,a.undo.size());assertEquals(dirty,a.dirty);
                    int categories=a.copiedAttributes.categories;assertTrue((categories&com.blackice.bc1.editor.Attributes.TRANSFORM)!=0);
                    a.panels.back();assertNull("Back leaves Layer Tools",a.panels.title());assertEquals("Same layer",0,a.selected);assertEquals("Same playhead",playhead[0],a.project.playheadMs);
                    assertNotNull("Media Settings shown again",WorkspaceV2Test.described(a.inspector,"Media Settings: Layer Tools"));
                });
            }
        }finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }

    @Test public void compactToolbarHasNoZoomAndKeepsTouchTargetsApart()throws Exception{
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        try{new Workspace144Test().fixture();
            h.shell("wm size 1920x900");h.shell("wm density 160");
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);Thread.sleep(700);
                scene.onActivity(a->{a.selectClip(0,false);a.forcePointerToolbar=true;a.renderTimelineTools();});
                Thread.sleep(500);
                scene.onActivity(a->{
                    LinearLayout bar=a.timelineTools;float dp=a.getResources().getDisplayMetrics().density;
                    for(String gone:new String[]{"Zoom in timeline","Zoom out timeline"})assertNull(gone+" is removed",WorkspaceV2Test.described(bar,gone));
                    for(int i=0;i<bar.getChildCount();i++){View v=bar.getChildAt(i);assertFalse("No zoom ruler",v instanceof NumberRuler);assertTrue("No empty spacer or leftover hit region",v.getWidth()>0&&v.getContentDescription()!=null);}
                    String[] names={"Delete selected layer","Undo","Redo","Trim Start","Split","Trim End"};
                    View first=WorkspaceV2Test.described(bar,"Delete selected layer");int at=bar.indexOfChild(first);assertEquals("Undo",bar.getChildAt(at+1).getContentDescription());assertEquals("Redo",bar.getChildAt(at+2).getContentDescription());
                    List<View> row=new ArrayList<>();for(int i=0;i<bar.getChildCount();i++)row.add(bar.getChildAt(i));
                    assertEquals("Trash, Undo, Redo, Trim Start, Split, Trim End, Snap, Fit, Markers",9,row.size());
                    float center=-1;
                    for(int i=0;i<row.size();i++){View v=row.get(i);assertEquals("Compact button height",32,v.getHeight()/dp,.6f);
                        float c=v.getTop()+v.getHeight()/2f;if(center<0)center=c;assertEquals("Common centerline",center,c,1.5f);
                        if(i>0){View p=row.get(i-1);float gap=(v.getLeft()-p.getRight())/dp;boolean group=i==3||i==6;assertTrue("Gap "+i+" "+gap,group?gap>=11.4f&&gap<=16.6f:Math.abs(gap-8)<=.6f);}}
                    for(int i=0;i<6;i++)assertEquals(names[i]+" is a 32 dp square",32,row.get(i).getWidth()/dp,.6f);
                });
                h.capture("v150-toolbar-pointer");
                scene.onActivity(a->{a.forcePointerToolbar=false;a.renderTimelineTools();});
                Thread.sleep(500);
                scene.onActivity(a->{
                    LinearLayout bar=a.timelineTools;float dp=a.getResources().getDisplayMetrics().density;
                    for(int i=0;i<bar.getChildCount();i++){View v=bar.getChildAt(i);assertTrue("Touch height "+v.getHeight()/dp,v.getHeight()/dp>=43.5f);assertTrue("Touch width "+v.getWidth()/dp,v.getWidth()/dp>=43.5f);
                        if(i>0)assertTrue("Touch targets never overlap",bar.getChildAt(i-1).getRight()<=v.getLeft());}
                    assertNotNull("Playhead tools remain",WorkspaceV2Test.described(bar,"Split"));
                    long playhead=a.project.playheadMs;a.fitTimeline();assertTrue(a.pixelsPerSecond>=8&&a.pixelsPerSecond<=2400);assertEquals(playhead,a.project.playheadMs);
                });
                h.capture("v150-toolbar-touch");
            }
        }finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }

    private static void waitForCapture(ActivityScenario<EditorActivity> scene)throws Exception{
        boolean[] running={true};
        for(int i=0;i<300&&running[0];i++){scene.onActivity(a->running[0]=a.screenshotTool.running());if(running[0])Thread.sleep(100);}
        assertFalse("Capture finished",running[0]);Thread.sleep(300);
    }

    @Test public void screenshotCapturesOnlyTheSelectedLayerAsATransparentNewImageLayer()throws Exception{
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        try{new Workspace144Test().fixture();
            h.shell("wm size 1920x900");h.shell("wm density 160");
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);Thread.sleep(700);
                final String[] uri=new String[2];final float[] original=new float[3];final int[] undo=new int[1];
                for(int pass=0;pass<2;pass++){
                    final int which=pass;
                    scene.onActivity(a->{if(which==0)a.selectOverlay(0);else a.selectClip(0,false);a.seek(1500);a.panels.reset();a.renderInspector();
                        EditProject.Overlay shape=a.project.overlays.get(0);original[0]=shape.x;original[1]=shape.y;original[2]=shape.scale;undo[0]=a.undo.size();
                        assertNull("Screenshot is available for a visible layer at the playhead",a.screenshotTool.unavailableReason());a.screenshotTool.start();});
                    waitForCapture(scene);
                    scene.onActivity(a->{
                        assertEquals("One new image layer",2+which,a.project.overlays.size());
                        EditProject.Overlay added=a.project.overlays.get(a.project.overlays.size()-1);
                        assertEquals("The new layer is selected",a.project.overlays.size()-1,a.selectedOverlay);assertEquals(-1,a.selected);
                        assertNotNull(added.imageUri);assertEquals(1500,added.startMs);assertEquals("Neutral full-canvas transform",0f,added.x,0);assertEquals(0f,added.y,0);assertEquals(1f,added.opacity,0);
                        assertEquals(ScreenshotTool.FULL_CANVAS_SCALE,added.scale,.0001f);assertTrue("No motion tracks copied",!added.motion.animated());
                        assertEquals("One undo step",undo[0]+1,a.undo.size());
                        EditProject.Overlay shape=a.project.overlays.get(0);assertEquals("The original layer is unchanged",original[0],shape.x,0);assertEquals(original[1],shape.y,0);assertEquals(original[2],shape.scale,0);
                        uri[which]=added.imageUri;
                    });
                    java.io.File file=new java.io.File(android.net.Uri.parse(uri[which]).getPath());assertTrue("PNG saved in managed storage",file.isFile()&&file.length()>0);
                    android.graphics.Bitmap png=android.graphics.BitmapFactory.decodeFile(file.getPath());assertNotNull(png);
                    final int[] canvas=new int[2];scene.onActivity(a->{int[] c=a.project.canvasSize(ScreenshotTool.SHORT_EDGE);canvas[0]=c[0];canvas[1]=c[1];});
                    assertEquals("Canvas resolution, not preview pixels",canvas[0],png.getWidth());assertEquals(canvas[1],png.getHeight());
                    assertTrue("The layer's own pixels are present",android.graphics.Color.alpha(png.getPixel(png.getWidth()/2,png.getHeight()/2))>0);
                    if(which==0)assertEquals("Everything else is transparent",0,android.graphics.Color.alpha(png.getPixel(2,2)));
                    png.recycle();
                }
                scene.onActivity(a->{a.undo(false);assertEquals("Undo removes the new layer",2,a.project.overlays.size());});
                assertTrue("The asset stays while history can redo it",new java.io.File(android.net.Uri.parse(uri[1]).getPath()).isFile());
                scene.onActivity(a->{a.undo(true);assertEquals("Redo restores it",3,a.project.overlays.size());assertEquals(uri[1],a.project.overlays.get(2).imageUri);});
                h.capture("v150-screenshot-result");
            }
        }finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }

    @Test public void jointMovementKeepsPoseSurvivesDeleteUndoAndRejectsCycles()throws Exception{
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        try{new Workspace144Test().fixture();
            h.shell("wm size 1920x900");h.shell("wm density 160");
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);Thread.sleep(700);
                final String[] ids=new String[2];final double[][] before=new double[1][];
                scene.onActivity(a->{
                    a.edit("Second shape",()->{EditProject.Overlay other=new EditProject.Overlay();other.endMs=5000;other.x=.4f;other.y=-.2f;other.rotation=30;other.scale=1.4f;other.text="Parent";other.shape=1;a.project.overlays.add(other);});
                    a.seek(1000);ids[0]=a.project.overlays.get(0).id;ids[1]=a.project.overlays.get(1).id;
                    a.selectOverlay(0);a.panels.reset();a.renderInspector();a.layerTools.open();a.layerTools.select(3);
                    assertNotNull("Parent & Child",WorkspaceV2Test.text(a.inspector,"Parent & Child"));
                    assertNotNull(WorkspaceV2Test.startsWith(a.inspector,"Current Parent: None"));
                    before[0]=TransformMath.forward(new ParentTransforms(a.project).effective(a.project.overlays.get(0),1000),a.project.canvasAspect(),.1,.1);
                });
                final int[] undo=new int[1];
                scene.onActivity(a->{undo[0]=a.undo.size();a.layerTools.pick(ids[1]);a.layerTools.applyParent(ids[0]);});
                Thread.sleep(300);
                scene.onActivity(a->{
                    EditProject.Overlay child=a.project.overlays.get(0);assertEquals(ids[1],child.parentId);assertEquals("One undo step",undo[0]+1,a.undo.size());
                    double[] after=TransformMath.forward(new ParentTransforms(a.project).effective(child,1000),a.project.canvasAspect(),.1,.1);
                    assertEquals("Attaching does not move the child",before[0][0],after[0],1e-3);assertEquals(before[0][1],after[1],1e-3);
                    assertNotNull(WorkspaceV2Test.startsWith(a.inspector,"Current Parent: Shape"));
                    // A parent edit moves the child; the parent's own values are what changed.
                    a.edit("Move parent",()->a.project.overlays.get(1).x+=.2f);
                    double[] moved=TransformMath.forward(new ParentTransforms(a.project).effective(a.project.overlays.get(0),1000),a.project.canvasAspect(),.1,.1);
                    assertNotEquals("The child follows",after[0],moved[0],1e-3);
                    // A loop is refused before anything changes.
                    int count=a.undo.size();a.selectOverlay(1);a.layerTools.pick(ids[0]);a.layerTools.applyParent(ids[1]);
                    assertNull("Cycle rejected",a.project.overlays.get(1).parentId);assertEquals("No history entry for a refused change",count,a.undo.size());
                });
                scene.onActivity(a->{
                    // Deleting the parent releases the child where it is, in the same undo step.
                    EditProject project=a.project;double[] worldBefore=TransformMath.forward(new ParentTransforms(project).effective(project.overlays.get(0),1000),project.canvasAspect(),.1,.1);
                    a.selectOverlay(1);int count=a.undo.size();a.deleteSelection();
                    assertEquals(1,a.project.overlays.size());assertNull("No dangling parent",a.project.overlays.get(0).parentId);assertEquals(count+1,a.undo.size());
                    double[] worldAfter=TransformMath.forward(new ParentTransforms(a.project).effective(a.project.overlays.get(0),1000),a.project.canvasAspect(),.1,.1);
                    assertEquals("The child stays put",worldBefore[0],worldAfter[0],1e-3);assertEquals(worldBefore[1],worldAfter[1],1e-3);
                    a.undo(false);assertEquals("Undo restores the parent and the link",2,a.project.overlays.size());assertEquals(ids[1],a.project.overlays.get(0).parentId);
                    try{EditProject back=ProjectStore.decode(ProjectStore.encode(a.project));assertEquals("Survives save and reopen",ids[1],back.overlays.get(0).parentId);}catch(Exception e){throw new AssertionError(e);}
                    a.selectOverlay(0);a.layerTools.removeParent(ids[0]);assertNull(a.project.overlays.get(0).parentId);
                    assertNull("No render error with relationships",a.live.lastError());
                });
                h.capture("v150-joint-movement");
            }
        }finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }

    private static double luma(android.graphics.Bitmap b){long sum=0;int n=0;for(int y=b.getHeight()/4;y<b.getHeight()*3/4;y+=8)for(int x=b.getWidth()/4;x<b.getWidth()*3/4;x+=8){int c=b.getPixel(x,y);sum+=(299*android.graphics.Color.red(c)+587*android.graphics.Color.green(c)+114*android.graphics.Color.blue(c))/1000;n++;}return sum/(double)n;}
    private static double lumaAt(java.io.File video,long ms){try(android.media.MediaMetadataRetriever r=new android.media.MediaMetadataRetriever()){r.setDataSource(video.getPath());android.graphics.Bitmap b=r.getFrameAtTime(ms*1000,android.media.MediaMetadataRetriever.OPTION_CLOSEST);assertNotNull("Frame at "+ms,b);return luma(b);}catch(java.io.IOException e){throw new AssertionError(e);}}

    @Test public void reverseFootageEndToEndKeepsTimingAndRestoresTheOriginal()throws Exception{
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        try{
            android.content.Context context=h.inst.getTargetContext();
            java.io.File source=new java.io.File(context.getFilesDir(),"numbered.mp4");
            try(java.io.InputStream in=h.inst.getContext().getAssets().open("numbered.mp4");java.io.OutputStream out=new java.io.FileOutputStream(source)){byte[] bytes=new byte[8192];int n;while((n=in.read(bytes))!=-1)out.write(bytes,0,n);}
            EditProject project=new EditProject();project.name="Reverse";EditProject.Clip clip=new MediaImporter(context).importClip(android.net.Uri.fromFile(source),false);project.clips.add(clip);project.library.add(clip.copy());
            final String forwardUri=clip.uri;final long duration=project.clips.get(0).durationMs();
            new ProjectStore(context).save(project);context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id).putString("mode","AUTO").putBoolean("ui-locked",false).putInt("panel-width",360).putInt("timeline-height",0).commit();
            h.shell("wm size 1920x900");h.shell("wm density 160");
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);Thread.sleep(800);
                // Reproduce the production race: Reverse must begin while ICE Lite has
                // this same source open, then take decoder ownership without stalling.
                final long[] liveFrame={-1};
                for(int i=0;i<150&&liveFrame[0]<0;i++){scene.onActivity(a->liveFrame[0]=a.live.lastFrameMs());if(liveFrame[0]<0)Thread.sleep(100);}
                assertTrue("Live preview opened the source before Reverse",liveFrame[0]>=0);
                final int[] undo=new int[1];
                scene.onActivity(a->{a.selectClip(0,false);a.panels.reset();a.renderInspector();a.layerTools.open();
                    for(String label:new String[]{"Speed, selected tab","Reverse tab","Screenshot tab","Joint Movement tab","Copy style tab"})
                        assertNotNull(label,WorkspaceV2Test.described(a.inspector,label));
                    a.layerTools.select(1);
                    assertNotNull("Direction readout",WorkspaceV2Test.text(a.inspector,"Direction: Forward"));assertNotNull(WorkspaceV2Test.text(a.inspector,"Reverse Footage"));
                    undo[0]=a.undo.size();assertNull(a.reverseTool.unavailableReason());a.reverseTool.start();assertTrue("Runs in the background",a.reverseTool.running());});
                boolean[] running={true};for(int i=0;i<600&&running[0];i++){scene.onActivity(a->running[0]=a.reverseTool.running());if(running[0])Thread.sleep(200);}
                assertFalse("Reverse finished",running[0]);Thread.sleep(500);
                final String[] reversedUri=new String[1];
                scene.onActivity(a->{
                    EditProject.Clip c=a.project.clips.get(0);assertTrue("Clip is reversed",c.reversed);assertEquals("One undo step",undo[0]+1,a.undo.size());
                    assertEquals("Timeline duration unchanged",duration,c.durationMs(),40);assertEquals(forwardUri,c.forwardUri);assertTrue(c.uri.contains("/reversed/"));
                    reversedUri[0]=c.uri;assertNotNull(WorkspaceV2Test.text(a.inspector,"Direction: Reversed"));assertNotNull(WorkspaceV2Test.text(a.inspector,"Restore Forward"));
                });
                java.io.File reversed=new java.io.File(android.net.Uri.parse(reversedUri[0]).getPath());assertTrue(reversed.isFile());
                double first=lumaAt(reversed,60),middle=lumaAt(reversed,1000),last=lumaAt(reversed,1900);
                assertTrue("Starts on the original last frame (bright): "+first,first>200);assertTrue("Ends on the original first frame (dark): "+last,last<45);assertTrue("In order: "+first+" > "+middle+" > "+last,first>middle+40&&middle>last+40);
                java.io.File qa=new java.io.File(context.getFilesDir(),"qa");qa.mkdirs();java.nio.file.Files.copy(reversed.toPath(),new java.io.File(qa,"v150-reversed.mp4").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                h.capture("v150-reverse-tab");
                scene.onActivity(a->{a.reverseTool.restore();});
                scene.onActivity(a->{EditProject.Clip c=a.project.clips.get(0);assertFalse(c.reversed);assertEquals(forwardUri,c.uri);assertEquals(0,c.inMs);assertEquals("Restores the same original range",2000,c.outMs,60);assertEquals(duration,c.durationMs(),60);
                    a.undo(false);assertTrue("Undo of the restore brings the reversed state back",a.project.clips.get(0).reversed);a.undo(false);assertFalse("Undo of the reverse brings the forward clip back",a.project.clips.get(0).reversed);assertEquals(forwardUri,a.project.clips.get(0).uri);
                    a.undo(true);a.undo(true);});
            }
        }finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }
}
