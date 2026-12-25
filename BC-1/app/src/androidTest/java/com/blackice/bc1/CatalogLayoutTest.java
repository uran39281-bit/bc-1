package com.blackice.bc1;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectStore;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Measured, native layout checks: dense columns, complete names, balanced cards and fixed chrome. */
@RunWith(AndroidJUnit4.class)
public final class CatalogLayoutTest {
    private final WorkspaceV2Test h=new WorkspaceV2Test();
    private ProjectFixtureScope fixtures;

    @Before public void keepPriorState()throws Exception{
        Context context=h.inst.getTargetContext();
        fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS);
        context.getSharedPreferences(DynamicWorkspace.PREFS,0).edit().clear().commit();
    }

    @Test public void resizingSearchKeepsModesEqualCardsAndTheUneditedProject()throws Exception{
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        String font=h.shell("settings get system font_scale").trim();
        Context context=h.inst.getTargetContext();
        try{
            configureDisplay("1920x1080","160","1.0");
            EditProject project=fixture(context);context.getSharedPreferences(EditorActivity.PREFS,0).edit()
                .putString("last-project",project.id).putString("mode","WIDE").putBoolean("reduced-motion",true).putBoolean("ui-locked",false).commit();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);String[] document={null};int[] undo={0};EffectPreviewPlayer[] owner={null};
                scene.onActivity(a->{
                    a.selectClip(0,false);a.effectCatalog.open();
                    (WorkspaceV2Test.openCatalogSearch(a)).setText("a");
                    android.widget.Spinner modes=(android.widget.Spinner)WorkspaceV2Test.described(a.getWindow().getDecorView(),"Preview mode for Blur");
                    assertNotNull(modes);modes.setSelection(2);owner[0]=a.effectCatalog.previews;
                    document[0]=PortraitWorkspaceTest.document(a.project);undo[0]=a.undo.size();
                });
                h.inst.waitForIdleSync();
                for(int width:new int[]{180,420,250}){
                    scene.onActivity(a->a.workspace.resizeLeftDp(width));h.inst.waitForIdleSync();Thread.sleep(100);
                    try{scene.onActivity(a->{
                        List<EffectCardGrid> rendered=grids(a.getWindow().getDecorView());assertTrue("Search preserves its category groups",rendered.size()>2);
                        View reference=rendered.get(0).getChildAt(0);int count=0;
                        for(EffectCardGrid grid:rendered){
                            assertEquals(width==180?1:2,grid.columnCount());auditGrid(grid);count+=grid.getChildCount();
                            for(int i=0;i<grid.getChildCount();i++){assertEquals(reference.getWidth(),grid.getChildAt(i).getWidth());assertEquals(reference.getHeight(),grid.getChildAt(i).getHeight());}
                        }
                        assertEquals(com.blackice.bc1.core.EffectGroups.entries(-1,"a").size(),count);
                        assertEquals("a",a.effectCatalog.query);assertSame("Resizing retains the preview decoder owner",owner[0],a.effectCatalog.previews);
                        android.widget.Spinner modes=(android.widget.Spinner)WorkspaceV2Test.described(a.getWindow().getDecorView(),"Preview mode for Blur");assertEquals(2,modes.getSelectedItemPosition());
                        assertEquals(document[0],PortraitWorkspaceTest.document(a.project));assertEquals(undo[0],a.undo.size());
                        UiGuardian.Report report=UiGuardian.scanCatalog(a.getWindow().getDecorView());assertEquals(report.summary(),0,report.issues);
                    });}finally{h.capture("v1510-catalog-search-"+width);}
                }
                // Changing only the viewport height must invalidate cached card measurements.
                scene.onActivity(a->a.workspace.resizeLeftDp(420));h.inst.waitForIdleSync();Thread.sleep(100);
                int[] original=new int[2];
                scene.onActivity(a->{
                    View picture=((ViewGroup)grids(a.getWindow().getDecorView()).get(0).getChildAt(0)).getChildAt(0);
                    original[0]=picture.getWidth();original[1]=picture.getHeight();
                    View viewport=WorkspaceV2Test.described(a.getWindow().getDecorView(),"Effect preview list");
                    int viewportDp=Math.round(viewport.getHeight()/a.getResources().getDisplayMetrics().density);
                    a.workspace.resizeTimelineDp(a.workspace.timelineHeightDp()+viewportDp-128);
                });h.inst.waitForIdleSync();Thread.sleep(100);
                try{scene.onActivity(a->{
                    List<EffectCardGrid> rendered=grids(a.getWindow().getDecorView());
                    View first=rendered.get(0).getChildAt(0),picture=((ViewGroup)first).getChildAt(0);
                    assertTrue("A height-only resize reduces the preview",picture.getHeight()<original[1]);
                    assertTrue("A capped preview stays proportionate",picture.getWidth()<original[0]);
                    for(EffectCardGrid grid:rendered){
                        auditGrid(grid);
                        for(int i=0;i<grid.getChildCount();i++)assertEquals("Height-only resize keeps every category equal",first.getHeight(),grid.getChildAt(i).getHeight());
                    }
                    auditFirstRowNames(rendered.get(0),"height-only resize");
                    assertSame(owner[0],a.effectCatalog.previews);assertEquals(document[0],PortraitWorkspaceTest.document(a.project));assertEquals(undo[0],a.undo.size());
                    UiGuardian.Report report=UiGuardian.scanCatalog(a.getWindow().getDecorView());assertEquals(report.summary(),0,report.issues);
                });}finally{h.capture("v1510-catalog-search-short-viewport");}
            }
        }finally{
            h.shell("wm size "+size);h.shell("wm density "+density);
            h.shell("settings "+("null".equals(font)?"delete system font_scale":"put system font_scale "+font));
        }
    }

    @Test public void catalogAnimationsAdvanceWhenRecentProjectsSwitchInPlace()throws Exception{
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        String font=h.shell("settings get system font_scale").trim();
        String animationScale=h.shell("settings get global animator_duration_scale").trim();
        Context context=h.inst.getTargetContext();
        try{
            configureDisplay("1920x1080","160","1.0");
            h.shell("settings put global animator_duration_scale 1");
            EditProject first=fixture(context,"Catalog switch first ");
            EditProject second=fixture(context,"Catalog switch second ");
            context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",first.id)
                .putString("mode","WIDE").putBoolean("reduced-motion",false).putBoolean("ui-locked",false).commit();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitPresented(scene);
                EditorActivity[] editor={null};
                scene.onActivity(a->{editor[0]=a;assertEquals(first.id,a.project.id);});
                assertCatalogAnimationAdvances(scene,first.id);
                for(EditProject next:new EditProject[]{second,first}){
                    scene.onActivity(EditorActivity::projectsMenu);
                    WorkflowControlsTest.click(h,"Recent projects");
                    WorkflowControlsTest.click(h,next.name);

                    boolean[] switched={false};
                    long deadline=SystemClock.uptimeMillis()+30000;
                    do{
                        scene.onActivity(a->{
                            assertSame("The Recent projects dialog keeps the editor activity",editor[0],a);
                            switched[0]=!a.loading&&next.id.equals(a.project.id);
                        });
                        if(!switched[0])Thread.sleep(50);
                    }while(!switched[0]&&SystemClock.uptimeMillis()<deadline);
                    assertTrue("Recent projects loaded "+next.name,switched[0]);
                    assertCatalogAnimationAdvances(scene,next.id);
                }
            }
        }finally{
            h.shell("wm size "+size);h.shell("wm density "+density);
            h.shell("settings "+("null".equals(font)?"delete system font_scale":"put system font_scale "+font));
            h.shell("settings "+("null".equals(animationScale)?"delete global animator_duration_scale":"put global animator_duration_scale "+animationScale));
        }
    }

    private void assertCatalogAnimationAdvances(ActivityScenario<EditorActivity> scene,String projectId)throws Exception{
        h.waitPresented(scene);
        long[] before={0},current={0};
        scene.onActivity(a->{
            assertEquals(projectId,a.project.id);
            a.selectClip(0,false);
            a.effectCatalog.open();
            View category=WorkspaceV2Test.described(a.getWindow().getDecorView(),"Color & Tone");
            if(category!=null)assertTrue(category.performClick());
            before[0]=drawnCatalogFrames(a.getWindow().getDecorView());
        });
        long deadline=SystemClock.uptimeMillis()+10000;
        do{
            scene.onActivity(a->current[0]=drawnCatalogFrames(a.getWindow().getDecorView()));
            if(current[0]>0&&before[0]==0)before[0]=current[0];
            if(current[0]<=before[0])Thread.sleep(50);
        }while(current[0]<=before[0]&&SystemClock.uptimeMillis()<deadline);
        assertTrue("Animated thumbnails must draw additional frames in project "+projectId,current[0]>before[0]);
    }

    private static long drawnCatalogFrames(View view){
        if(view instanceof EffectPreviewPlayer.Preview)return ((EffectPreviewPlayer.Preview)view).drawnFrames();
        if(!(view instanceof ViewGroup))return 0;
        ViewGroup group=(ViewGroup)view;
        long draws=0;
        for(int i=0;i<group.getChildCount();i++)draws+=drawnCatalogFrames(group.getChildAt(i));
        return draws;
    }

    @After public void removeFixtureProjects()throws Exception{
        if(fixtures!=null)fixtures.close();
    }

    @Test public void catalogGridAndPreviewFitAcrossPhoneTabletAndDesktopWindows()throws Exception {
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        String font=h.shell("settings get system font_scale").trim();
        Context context=h.inst.getTargetContext();SharedPreferences prefs=context.getSharedPreferences(EditorActivity.PREFS,0);
        String[][] configurations={
            {"phone","720x1280","320","PHONE","1.0","0"},
            {"phone-large-text","824x1784","320","PHONE","1.3","0"},
            {"landscape","1472x824","320","PHONE","1.0","0"},
            {"tablet","1600x2560","320","AUTO","1.0","0"},
            {"tablet-large-text","1600x2560","320","AUTO","1.5","0"},
            {"desktop","1920x1080","160","WIDE","1.0","0"},
            {"desktop-large-text","1920x1080","160","WIDE","2.0","0"},
            {"compact-desktop","1366x768","240","WIDE","1.0","0"},
            {"compact-expanded-timeline","1366x768","240","WIDE","1.0","1"}
        };
        try {
            for(String[] config:configurations){
                configureDisplay(config[1],config[2],config[4]);
                // Both compact cases use the same window. The second restores the existing
                // Expand timeline preference that a real retained-key upgrade keeps.
                int focus=Integer.parseInt(config[5]);
                EditProject p=fixture(context);prefs.edit().putString("last-project",p.id).putString("mode",config[3]).putBoolean("reduced-motion",true).putBoolean("ui-locked",false).putInt("workspace-focus",focus).commit();
                try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                    h.waitLoaded(scene);int[] original=new int[5];
                    try{scene.onActivity(a->{
                        assertEquals(config[0]+": launch restores the saved workspace preference",focus,a.workspaceFocus);
                        if(a.wideLayout){original[0]=((View)a.mediaBrowser.getParent()).getWidth();original[1]=((View)a.inspector.getParent()).getWidth();original[2]=a.workspace.timelineArea.getHeight();original[3]=a.workspace.leftPanel.getHeight();original[4]=a.timeline.getHeight();}
                        a.selectClip(0,false);a.effectCatalog.open();
                        WorkspaceV2Test.described(a.getWindow().getDecorView(),"Color & Tone").performClick();
                        assertEquals(View.GONE,WorkspaceV2Test.described(a.getWindow().getDecorView(),"Search effects...").getVisibility());WorkspaceV2Test.openCatalogSearch(a);
                    });
                    h.inst.waitForIdleSync();Thread.sleep(200);
                    scene.onActivity(a->{
                        View root=a.getWindow().getDecorView();List<EffectCardGrid> grids=grids(root);assertEquals(1,grids.size());
                        EffectCardGrid grid=grids.get(0);assertEquals(10,grid.getChildCount());auditGrid(grid);
                        assertEquals("Default catalog adapts to accessible font size",config[0].equals("desktop-large-text")?1:2,grid.columnCount());
                        auditFirstRowNames(grid,config[0]);
                        assertNull("Obsolete instruction removed",WorkspaceV2Test.text(root,"Tap to apply"));
                        ScrollView viewport=(ScrollView)WorkspaceV2Test.described(root,"Effect preview list");assertTrue(viewport.getHeight()>0);assertTrue(viewport.getChildAt(0).getHeight()>viewport.getHeight());Rect visible=new Rect();assertTrue(viewport.getGlobalVisibleRect(visible));assertEquals("Full catalog viewport remains reachable",viewport.getHeight(),visible.height());
                        if(config[0].startsWith("compact-"))auditFirstRowCards(grid,viewport,config[0]);
                        View search=WorkspaceV2Test.described(root,"Search effects...");Rect searchBounds=new Rect();assertNotNull(search);
                        assertTrue(config[0]+": search field visible",search.getGlobalVisibleRect(searchBounds));
                        assertTrue(config[0]+": at least 4dp separates search and results",visible.top-searchBounds.bottom>=a.dp(4));
                        UiGuardian.Report catalog=UiGuardian.scanCatalog(root);assertEquals(catalog.summary(),0,catalog.issues);
                        if(a.wideLayout){
                            assertNotNull("Current BLACK ICE wordmark",WorkspaceV2Test.text(root,"BLACK ICE"));
                            assertNull("Retired editor subtitle is absent",WorkspaceV2Test.text(root,"EDITOR"));
                            int actual=((View)a.mediaBrowser.getParent()).getWidth();
                            assertTrue("Exactly ten percent of original panel",Math.abs(actual-Math.round(original[0]*1.1f))<=1);
                            assertEquals("Right inspector width retained",original[1],((View)a.inspector.getParent()).getWidth());
                            int minimum=a.workspace.minimumBodyHeightPx();
                            assertEquals("Catalog resizing retains scrollable timeline content height",original[4],a.timeline.getHeight());
                            if(original[3]>=minimum)assertEquals("A feasible original timeline viewport height is retained",original[2],a.workspace.timelineArea.getHeight());
                            else{
                                assertTrue("Only the body space needed for accessible catalog content is reserved",Math.abs(a.workspace.leftPanel.getHeight()-minimum)<=Math.max(1,a.dp(1)));
                                assertTrue("Content protection reduces the timeline viewport only when necessary",a.workspace.timelineArea.getHeight()<original[2]);
                            }
                            assertEquals("Opening the catalog does not replace the saved workspace preset",focus,prefs.getInt("workspace-focus",-1));
                            assertEquals("Catalog protection does not save a custom timeline size",0,a.workspace.savedTimelineDp());
                        }
                        assertTrue("Preview keeps its project aspect",Math.abs(a.liveView.getWidth()/(float)Math.max(1,a.liveView.getHeight())-a.project.canvasAspect())<.03f);
                        TextView tab=new TextView(a);BlackIceTheme.styleTab(tab,false);assertEquals(BlackIceTheme.TEXT,tab.getCurrentTextColor());
                        BlackIceTheme.styleTab(tab,true);assertEquals(BlackIceTheme.TEXT,tab.getCurrentTextColor());assertTrue(tab.isSelected());tab.setEnabled(false);assertEquals(BlackIceTheme.DISABLED,tab.getCurrentTextColor());
                    });
                    h.waitPresented(scene);
                    awaitFixtureFrame(scene,config[0]);
                    scene.onActivity(a->{auditFullscreenControl(a,config[0]);if(a.wideLayout)auditTransportTime(a);});
                    }finally{h.capture("v1510-catalog-"+config[0]);}
                    scene.onActivity(a->{
                        EffectCardGrid grid=grids(a.getWindow().getDecorView()).get(0);View card=grid.getChildAt(0);assertTrue("The complete card is actionable",card.isClickable()&&card.isEnabled());
                        int undo=a.undo.size();card.performClick();assertEquals(1,a.clip().effects().size());assertEquals(undo+1,a.undo.size());a.undo(false);assertTrue(a.clip().effects().isEmpty());
                        a.effectCatalog.close();
                    });
                    h.inst.waitForIdleSync();
                    scene.onActivity(a->{
                        if(a.wideLayout){
                            assertEquals("Closing restores original library width",original[0],((View)a.mediaBrowser.getParent()).getWidth());
                            assertEquals("Closing restores the retained preset's original timeline viewport height",original[2],a.workspace.timelineArea.getHeight());
                        }
                        assertEquals("Catalog use retains the stored workspace preference",focus,prefs.getInt("workspace-focus",-1));
                    });
                }
            }
        }finally{
            h.shell("wm size "+size);h.shell("wm density "+density);
            h.shell("settings "+("null".equals(font)?"delete system font_scale":"put system font_scale "+font));
        }
    }

    private static void auditFullscreenControl(EditorActivity a,String configuration){
        View fullscreen=WorkspaceV2Test.described(a.getWindow().getDecorView(),"Fullscreen preview");
        assertNotNull(configuration+": fullscreen control is present",fullscreen);
        assertTrue(configuration+": fullscreen action remains available",fullscreen.isEnabled()&&fullscreen.hasOnClickListeners());
        int[] location=new int[2];fullscreen.getLocationOnScreen(location);
        Rect entire=new Rect(location[0],location[1],location[0]+fullscreen.getWidth(),location[1]+fullscreen.getHeight());
        Rect visible=new Rect();assertTrue(configuration+": fullscreen control is visible",fullscreen.getGlobalVisibleRect(visible));
        assertEquals(configuration+": the entire fullscreen control is visible",entire,visible);
        View pane=a.wideLayout?(View)a.monitor.getParent():a.monitor;
        Rect paneBounds=new Rect();assertTrue(pane.getGlobalVisibleRect(paneBounds));
        assertTrue(configuration+": fullscreen control stays inside the preview pane",paneBounds.contains(entire));
        if(a.wideLayout){
            View row=(View)a.time.getParent();Rect rowBounds=new Rect();assertTrue(row.getGlobalVisibleRect(rowBounds));
            assertTrue(configuration+": fullscreen control stays inside the transport row",rowBounds.contains(entire));
            assertEquals("Fullscreen action retains its width",a.dp(44),fullscreen.getWidth());
            assertEquals("Fullscreen action retains its height",a.dp(44),fullscreen.getHeight());
            Rect timeBounds=new Rect();assertTrue("Transport time remains visible",a.time.getGlobalVisibleRect(timeBounds));
            assertEquals("Transport time is fully visible horizontally",a.time.getWidth(),timeBounds.width());
            assertEquals("Transport time is fully visible vertically",a.time.getHeight(),timeBounds.height());
            int[] playbackLocation=new int[2];a.jumpStart.getLocationOnScreen(playbackLocation);
            // Narrow centers move the complete timecode above the playback actions.
            if(timeBounds.bottom>playbackLocation[1])assertEquals("Single-row transport time retains its height",a.dp(48),a.time.getHeight());
        }
    }

    private static void auditTransportTime(EditorActivity a){
        TextView time=a.time;assertNotNull(time);assertTrue(time.isShown());
        assertEquals(EditorActivity.clock(a.project.playheadMs)+"  /  "+EditorActivity.clock(a.project.durationMs()),time.getText().toString());
        android.text.Layout layout=time.getLayout();assertNotNull(layout);
        assertTrue("Timecodes fit the permitted lines",layout.getLineCount()>0&&layout.getLineCount()<=time.getMaxLines());
        int available=time.getWidth()-time.getCompoundPaddingLeft()-time.getCompoundPaddingRight();
        for(int line=0;line<layout.getLineCount();line++){
            assertEquals("No timecode is ellipsized",0,layout.getEllipsisCount(line));
            assertTrue("Complete position and duration fit horizontally",layout.getLineMax(line)<=available+1f);
        }
        assertEquals("The complete duration is laid out",time.getText().length(),layout.getLineEnd(layout.getLineCount()-1));
        assertTrue("Both timecodes fit vertically",layout.getLineBottom(layout.getLineCount()-1)<=time.getHeight()-time.getCompoundPaddingTop()-time.getCompoundPaddingBottom());
    }

    private void configureDisplay(String size,String density,String font)throws Exception{
        h.shell("wm size "+size);h.shell("wm density "+density);h.shell("settings put system font_scale "+font);
        int dpi=Integer.parseInt(density),widthDp=Math.round(Integer.parseInt(size.substring(0,size.indexOf('x')))*160f/dpi);
        float scale=Float.parseFloat(font);long deadline=android.os.SystemClock.elapsedRealtime()+15000;
        // Shell settings return before Android finishes the display/font transition. Launching
        // during that transition can put the new task under its display snapshot. These are
        // independent device profiles; the live-window resize regression remains separate.
        while(android.os.SystemClock.elapsedRealtime()<deadline){
            android.content.res.Configuration configuration=h.inst.getTargetContext().getResources().getConfiguration();
            if(configuration.densityDpi==dpi&&configuration.screenWidthDp==widthDp&&Math.abs(configuration.fontScale-scale)<.001f){
                // Only wait for global idle while the editor is closed; its foreground work
                // clock intentionally emits periodic accessibility updates during editing.
                h.inst.getUiAutomation().waitForIdle(750,Math.max(750,deadline-android.os.SystemClock.elapsedRealtime()));
                configuration=h.inst.getTargetContext().getResources().getConfiguration();
                if(configuration.densityDpi==dpi&&configuration.screenWidthDp==widthDp&&Math.abs(configuration.fontScale-scale)<.001f)return;
            }
            Thread.sleep(50);
        }
        fail("Display configuration did not settle before launch: "+h.inst.getTargetContext().getResources().getConfiguration());
    }

    /** Capture the finished preview after a window resize, not its initial black surface. */
    private void awaitFixtureFrame(ActivityScenario<EditorActivity> scene,String configuration)throws Exception{
        long deadline=android.os.SystemClock.elapsedRealtime()+20000;boolean presented=false;
        String[] state={"No frame observation"};String sample="No screenshot sampled";
        while(!presented&&android.os.SystemClock.elapsedRealtime()<deadline){
            boolean[] ready={false};int[] point=new int[2];
            scene.onActivity(a->{
                ready[0]=a.live!=null&&a.live.lastError()==null&&a.live.lastFrameMs()==a.project.playheadMs&&a.liveView.isAvailable();
                a.liveView.getLocationOnScreen(point);point[0]+=a.liveView.getWidth()/3;point[1]+=a.liveView.getHeight()/3;
                state[0]=a.previewDebug()+" active="+a.active+" windowFocus="+a.getWindow().getDecorView().hasWindowFocus()
                    +" shown="+a.liveView.isShown()+" texture="+a.liveView.getWidth()+"x"+a.liveView.getHeight()+" sample="+point[0]+","+point[1];
            });
            if(ready[0]){
                Bitmap screen=h.inst.getUiAutomation().takeScreenshot();
                if(screen!=null){
                    sample="Screenshot "+screen.getWidth()+"x"+screen.getHeight()+", sample outside bounds";
                    if(point[0]>=0&&point[1]>=0&&point[0]<screen.getWidth()&&point[1]<screen.getHeight()){
                        int pixel=screen.getPixel(point[0],point[1]);presented=Math.abs(android.graphics.Color.red(pixel)-52)<12&&Math.abs(android.graphics.Color.green(pixel)-121)<12&&Math.abs(android.graphics.Color.blue(pixel)-144)<12;
                        sample="Screenshot "+screen.getWidth()+"x"+screen.getHeight()+", pixel="+Integer.toHexString(pixel);
                    }
                    screen.recycle();
                }
            }
            if(!presented)Thread.sleep(100);
        }
        assertTrue(configuration+": the actual catalog preview presents the saved image after resizing; "+state[0]+"; "+sample,presented);
    }

    private static void auditGrid(EffectCardGrid grid){
        View first=grid.getChildAt(0);assertTrue(first.getWidth()>0&&first.getHeight()>0);
        for(int i=0;i<grid.getChildCount();i++){
            View card=grid.getChildAt(i);assertEquals(first.getWidth(),card.getWidth());assertEquals(first.getHeight(),card.getHeight());
            assertTrue("Card contained in grid",card.getLeft()>=0&&card.getRight()<=grid.getWidth());
            Rect bounds=new Rect(card.getLeft(),card.getTop(),card.getRight(),card.getBottom());
            for(int j=0;j<i;j++){View earlier=grid.getChildAt(j);assertFalse("Cards do not overlap",Rect.intersects(bounds,new Rect(earlier.getLeft(),earlier.getTop(),earlier.getRight(),earlier.getBottom())));}
            LinearLayout content=(LinearLayout)card;assertEquals("Cards reserve no extra mode row",2,content.getChildCount());
            ViewGroup picture=(ViewGroup)content.getChildAt(0);View preview=picture.getChildAt(0);ViewGroup caption=(ViewGroup)content.getChildAt(1);TextView label=(TextView)caption.findViewWithTag("effect-name");
            assertTrue("The real effect preview is rendered",preview instanceof EffectPreviewPlayer.Preview);
            assertTrue("Preview appears above its name",picture.getTop()+preview.getBottom()<=caption.getTop());
            assertTrue("Preview and caption row share a horizontal center",Math.abs(picture.getLeft()+preview.getLeft()+preview.getWidth()/2f-caption.getLeft()-caption.getWidth()/2f)<=1.5f);
            assertEquals("Effect names are centered",android.view.Gravity.CENTER,label.getGravity());
            assertTrue("Thumbnail remains 16:9",Math.abs(preview.getWidth()/(float)preview.getHeight()-16f/9f)<.08f);
            assertNotNull(label.getLayout());assertTrue("Complete wrapped name fits",label.getLayout().getHeight()<=label.getHeight()-label.getCompoundPaddingTop()-label.getCompoundPaddingBottom());
            for(int lineIndex=0;lineIndex<label.getLineCount();lineIndex++)assertEquals("Effect name is never truncated",0,label.getLayout().getEllipsisCount(lineIndex));
            assertEquals("The complete effect name is laid out",label.getText().length(),label.getLayout().getLineEnd(label.getLineCount()-1));
            int available=label.getWidth()-label.getCompoundPaddingLeft()-label.getCompoundPaddingRight();
            for(int lineIndex=0;lineIndex<label.getLineCount();lineIndex++)assertTrue("Wrapped name fits the card width",label.getLayout().getLineMax(lineIndex)<=available+1);
            View mode=card.findViewWithTag("effect-preview-mode");
            if(mode!=null){
                int target=Math.round(48*grid.getResources().getDisplayMetrics().density);
                assertTrue("Preview modes retain a 48dp input target",mode.getWidth()>=target&&mode.getHeight()>=target);
                assertTrue("Mode selector cannot intercept thumbnail or label taps",mode.getParent()==caption&&mode.getLeft()>=label.getRight()&&mode.getTop()>=0&&mode.getRight()<=caption.getWidth()&&mode.getBottom()<=caption.getHeight()&&caption.getTop()>=picture.getBottom());
                assertTrue("Mode selector is actionable",mode.isEnabled()&&mode.isClickable());
            }
        }
    }

    private static void auditFirstRowNames(EffectCardGrid grid,String configuration){
        for(int i=0;i<Math.min(grid.columnCount(),grid.getChildCount());i++){
            View name=grid.getChildAt(i).findViewWithTag("effect-name");Rect visible=new Rect();assertNotNull(name);
            assertTrue(configuration+": first row effect names are immediately visible",name.getGlobalVisibleRect(visible));
            assertEquals(configuration+": first row effect names fit the usable viewport",name.getHeight(),visible.height());
            View mode=grid.getChildAt(i).findViewWithTag("effect-preview-mode");
            if(mode!=null){
                assertTrue(configuration+": first row mode is visible",mode.getGlobalVisibleRect(visible));
                assertEquals(configuration+": entire mode width is reachable",mode.getWidth(),visible.width());
                assertEquals(configuration+": entire mode height is reachable",mode.getHeight(),visible.height());
            }
        }
    }

    private static void auditFirstRowCards(EffectCardGrid grid,View viewport,String configuration){
        Rect viewportBounds=new Rect();assertTrue(viewport.getGlobalVisibleRect(viewportBounds));
        for(int i=0;i<Math.min(grid.columnCount(),grid.getChildCount());i++){
            View card=grid.getChildAt(i);int[] location=new int[2];card.getLocationOnScreen(location);
            Rect entire=new Rect(location[0],location[1],location[0]+card.getWidth(),location[1]+card.getHeight());
            Rect visible=new Rect();assertTrue(configuration+": first row cards are visible",card.getGlobalVisibleRect(visible));
            assertEquals(configuration+": complete first row cards are visible",entire,visible);
            assertTrue(configuration+": first row cards stay inside the results viewport",viewportBounds.contains(entire));
        }
    }

    private static List<EffectCardGrid> grids(View view){List<EffectCardGrid> out=new ArrayList<>();collect(view,out);return out;}
    private static void collect(View view,List<EffectCardGrid> out){if(view instanceof EffectCardGrid)out.add((EffectCardGrid)view);if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)collect(((ViewGroup)view).getChildAt(i),out);}
    private EditProject fixture(Context context)throws Exception{return fixture(context,null);}
    private EditProject fixture(Context context,String namePrefix)throws Exception{
        File file=new File(context.getFilesDir(),"v160-catalog.png");Bitmap image=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);image.eraseColor(0xff347990);
        try(FileOutputStream out=new FileOutputStream(file)){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();
        EditProject p=fixtures.track(new EditProject());p.name=namePrefix==null?"BLACK ICE catalog QC":namePrefix+p.id.substring(0,8);EditProject.Clip c=new EditProject.Clip();c.image=true;c.name="Catalog fixture";c.uri=android.net.Uri.fromFile(file).toString();c.outMs=c.sourceDurationMs=4000;p.clips.add(c);new ProjectStore(context).save(p);return p;
    }
}
