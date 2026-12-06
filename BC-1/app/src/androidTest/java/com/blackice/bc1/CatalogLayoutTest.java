package com.blackice.bc1;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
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
        fixtures=new ProjectFixtureScope(h.inst.getTargetContext(),EditorActivity.PREFS);
    }

    @After public void removeFixtureProjects()throws Exception{
        if(fixtures!=null)fixtures.close();
    }

    @Test public void catalogGridAndPreviewFitAcrossPhoneTabletAndDesktopWindows()throws Exception {
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        String font=h.shell("settings get system font_scale").trim();
        Context context=h.inst.getTargetContext();SharedPreferences prefs=context.getSharedPreferences(EditorActivity.PREFS,0);
        String[][] configurations={
            {"phone","720x1280","320","PHONE","1.0"},
            {"phone-large-text","824x1784","320","PHONE","1.3"},
            {"landscape","1472x824","320","PHONE","1.0"},
            {"tablet","1600x2560","320","AUTO","1.0"},
            {"desktop","1920x1080","160","WIDE","1.0"},
            {"compact-desktop","1366x768","240","WIDE","1.0"}
        };
        try {
            for(String[] config:configurations){
                h.shell("wm size "+config[1]);h.shell("wm density "+config[2]);h.shell("settings put system font_scale "+config[4]);
                EditProject p=fixture(context);prefs.edit().putString("last-project",p.id).putString("mode",config[3]).putBoolean("reduced-motion",true).putBoolean("ui-locked",false).commit();
                try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                    h.waitLoaded(scene);int[] original=new int[3];
                    scene.onActivity(a->{
                        if(a.wideLayout){original[0]=((View)a.mediaBrowser.getParent()).getWidth();original[1]=((View)a.inspector.getParent()).getWidth();original[2]=a.timeline.getHeight();}
                        a.selectClip(0,false);a.effectCatalog.open();
                        WorkspaceV2Test.described(a.getWindow().getDecorView(),"Color & Light").performClick();
                    });
                    h.inst.waitForIdleSync();Thread.sleep(200);
                    scene.onActivity(a->{
                        View root=a.getWindow().getDecorView();List<EffectCardGrid> grids=grids(root);assertEquals(1,grids.size());
                        EffectCardGrid grid=grids.get(0);assertEquals(13,grid.getChildCount());auditGrid(grid);
                        for(int i=0;i<2;i++){View name=((ViewGroup)((ViewGroup)grid.getChildAt(i)).getChildAt(0)).getChildAt(1);Rect nameBounds=new Rect();assertTrue(config[0]+": first row effect names are immediately visible",name.getGlobalVisibleRect(nameBounds));assertEquals(config[0]+": first row effect names fit the usable viewport",name.getHeight(),nameBounds.height());}
                        assertNull("Obsolete instruction removed",WorkspaceV2Test.text(root,"Tap to apply"));
                        ScrollView viewport=(ScrollView)WorkspaceV2Test.described(root,"Effect preview list");assertTrue(viewport.getHeight()>0);assertTrue(viewport.getChildAt(0).getHeight()>viewport.getHeight());Rect visible=new Rect();assertTrue(viewport.getGlobalVisibleRect(visible));assertEquals("Full catalog viewport remains reachable",viewport.getHeight(),visible.height());
                        View search=WorkspaceV2Test.described(root,"Search effects...");Rect searchBounds=new Rect();assertNotNull(search);
                        assertTrue(config[0]+": search field visible",search.getGlobalVisibleRect(searchBounds));
                        assertTrue(config[0]+": at least 4dp separates search and results",visible.top-searchBounds.bottom>=a.dp(4));
                        if(a.wideLayout){
                            assertNotNull("Current BLACK ICE wordmark",WorkspaceV2Test.text(root,"BLACK ICE"));
                            assertNull("Retired editor subtitle is absent",WorkspaceV2Test.text(root,"EDITOR"));
                            int actual=((View)a.mediaBrowser.getParent()).getWidth();
                            assertTrue("Exactly ten percent of original panel",Math.abs(actual-Math.round(original[0]*1.1f))<=1);
                            assertEquals("Right inspector width retained",original[1],((View)a.inspector.getParent()).getWidth());
                            assertEquals("Timeline height retained",original[2],a.timeline.getHeight());
                        }
                        assertTrue("Preview keeps its project aspect",Math.abs(a.liveView.getWidth()/(float)Math.max(1,a.liveView.getHeight())-a.project.canvasAspect())<.03f);
                        TextView tab=new TextView(a);BlackIceTheme.styleTab(tab,false);assertEquals(BlackIceTheme.ACCENT,tab.getCurrentTextColor());
                        BlackIceTheme.styleTab(tab,true);assertEquals(BlackIceTheme.ACCENT,tab.getCurrentTextColor());assertTrue(tab.isSelected());tab.setEnabled(false);assertEquals(BlackIceTheme.DISABLED,tab.getCurrentTextColor());
                    });
                    awaitFixtureFrame(scene);
                    scene.onActivity(a->{auditFullscreenControl(a,config[0]);if(a.wideLayout)auditTransportTime(a);});
                    h.capture("v160-catalog-"+config[0]);
                    scene.onActivity(a->{
                        EffectCardGrid grid=grids(a.getWindow().getDecorView()).get(0);View card=grid.getChildAt(0);assertTrue("The complete card is actionable",card.isClickable()&&card.isEnabled());
                        int undo=a.undo.size();card.performClick();assertEquals(1,a.clip().effects().size());assertEquals(undo+1,a.undo.size());a.undo(false);assertTrue(a.clip().effects().isEmpty());
                        a.effectCatalog.close();
                    });
                    h.inst.waitForIdleSync();
                    scene.onActivity(a->{if(a.wideLayout)assertEquals("Closing restores original library width",original[0],((View)a.mediaBrowser.getParent()).getWidth());});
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
            assertEquals("Transport time slot retains its height",a.dp(48),a.time.getHeight());
            assertEquals("Fullscreen slot retains its height",a.dp(48),((View)fullscreen.getParent()).getHeight());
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

    /** Capture the finished preview after a window resize, not its initial black surface. */
    private void awaitFixtureFrame(ActivityScenario<EditorActivity> scene)throws Exception{
        long deadline=android.os.SystemClock.elapsedRealtime()+20000;boolean presented=false;
        while(!presented&&android.os.SystemClock.elapsedRealtime()<deadline){
            boolean[] ready={false};int[] point=new int[2];
            scene.onActivity(a->{ready[0]=a.live!=null&&a.live.lastError()==null&&a.live.lastFrameMs()==a.project.playheadMs&&a.liveView.isAvailable();a.liveView.getLocationOnScreen(point);point[0]+=a.liveView.getWidth()/3;point[1]+=a.liveView.getHeight()/3;});
            if(ready[0]){
                Bitmap screen=h.inst.getUiAutomation().takeScreenshot();
                if(screen!=null){
                    if(point[0]>=0&&point[1]>=0&&point[0]<screen.getWidth()&&point[1]<screen.getHeight()){
                        int pixel=screen.getPixel(point[0],point[1]);presented=Math.abs(android.graphics.Color.red(pixel)-52)<12&&Math.abs(android.graphics.Color.green(pixel)-121)<12&&Math.abs(android.graphics.Color.blue(pixel)-144)<12;
                    }
                    screen.recycle();
                }
            }
            if(!presented)Thread.sleep(100);
        }
        assertTrue("The actual catalog preview presents the saved image after resizing",presented);
    }

    private static void auditGrid(EffectCardGrid grid){
        View first=grid.getChildAt(0);assertTrue(first.getWidth()>0&&first.getHeight()>0);
        for(int i=0;i<grid.getChildCount();i++){
            View card=grid.getChildAt(i);assertEquals(first.getWidth(),card.getWidth());assertEquals(first.getHeight(),card.getHeight());
            assertTrue("Card contained in grid",card.getLeft()>=0&&card.getRight()<=grid.getWidth());
            Rect bounds=new Rect(card.getLeft(),card.getTop(),card.getRight(),card.getBottom());
            for(int j=0;j<i;j++){View earlier=grid.getChildAt(j);assertFalse("Cards do not overlap",Rect.intersects(bounds,new Rect(earlier.getLeft(),earlier.getTop(),earlier.getRight(),earlier.getBottom())));}
            LinearLayout line=(LinearLayout)((LinearLayout)card).getChildAt(0);View preview=line.getChildAt(0);TextView label=(TextView)line.getChildAt(1);
            assertTrue("Preview stays left of name",preview.getRight()<=label.getLeft());
            assertTrue("Name vertically centered with preview",Math.abs(preview.getTop()+preview.getHeight()/2f-label.getTop()-label.getHeight()/2f)<=1.5f);
            assertTrue("Thumbnail remains 16:9",Math.abs(preview.getWidth()/(float)preview.getHeight()-16f/9f)<.08f);
            assertNotNull(label.getLayout());assertTrue("Complete wrapped name fits",label.getLayout().getHeight()<=label.getHeight()-label.getCompoundPaddingTop()-label.getCompoundPaddingBottom());
            for(int lineIndex=0;lineIndex<label.getLineCount();lineIndex++)assertEquals("Effect name is never truncated",0,label.getLayout().getEllipsisCount(lineIndex));
        }
    }

    private static List<EffectCardGrid> grids(View view){List<EffectCardGrid> out=new ArrayList<>();collect(view,out);return out;}
    private static void collect(View view,List<EffectCardGrid> out){if(view instanceof EffectCardGrid)out.add((EffectCardGrid)view);if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)collect(((ViewGroup)view).getChildAt(i),out);}
    private EditProject fixture(Context context)throws Exception{
        File file=new File(context.getFilesDir(),"v160-catalog.png");Bitmap image=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);image.eraseColor(0xff347990);
        try(FileOutputStream out=new FileOutputStream(file)){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();
        EditProject p=fixtures.track(new EditProject());p.name="BLACK ICE catalog QC";EditProject.Clip c=new EditProject.Clip();c.image=true;c.name="Catalog fixture";c.uri=android.net.Uri.fromFile(file).toString();c.outMs=c.sourceDurationMs=4000;p.clips.add(c);new ProjectStore(context).save(p);return p;
    }
}
