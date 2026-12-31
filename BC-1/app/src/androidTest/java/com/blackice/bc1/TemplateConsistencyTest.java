package com.blackice.bc1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ExportService;
import com.blackice.bc1.editor.MediaImporter;
import com.blackice.bc1.editor.ProjectStore;
import com.blackice.bc1.editor.ShapeCatalog;
import com.blackice.bc1.menu.MenuScreenFactory;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Real native windows and pixels for the approved compact template; no synthetic screenshots. */
@RunWith(AndroidJUnit4.class)
public final class TemplateConsistencyTest {
    private static final JSONArray observations=new JSONArray();
    private static final JSONArray navigationChecks=new JSONArray();
    private final WorkspaceV2Test h=new WorkspaceV2Test();
    private final ArrayList<File> mediaFiles=new ArrayList<>();
    private ProjectFixtureScope fixtures;
    private Context context;
    private String oldSize,oldDensity,oldFont;

    @Before public void preserveState()throws Exception{
        context=h.inst.getTargetContext();
        fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS,ReleaseNotes.PREFS,
            "keyboard-shortcuts",MenuScreenFactory.CONTROL_PREFS,ExportService.PREFS);
        oldSize=h.override(h.shell("wm size"));oldDensity=h.override(h.shell("wm density"));
        oldFont=h.shell("settings get system font_scale").trim();
        context.getSharedPreferences(ReleaseNotes.PREFS,0).edit().putLong(ReleaseNotes.ACK,ReleaseNotes.versionCode(context)).commit();
    }

    @After public void restoreState()throws Exception{
        try{writeGeometry();}
        finally{
            try{h.shell("wm size "+oldSize);h.shell("wm density "+oldDensity);h.shell("settings "+("null".equals(oldFont)?"delete system font_scale":"put system font_scale "+oldFont));}
            finally{try{if(fixtures!=null)fixtures.close();}finally{for(File file:mediaFiles)file.delete();}}
        }
    }

    @Test public void compactTemplateAcrossEveryPrimaryEditingFamily()throws Exception{
        configure("824x1784",320,"1.0");fixture("PHONE");
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);scene.onActivity(a->{assertTrue(a.portraitPhone());a.selectOverlay(0);a.panels.reset();a.renderInspector();});
            Snapshot baseline=snapshot(scene);
            capture(scene,"phone-layer-menu",a->a.inspector);
            // A retained old preference must select the existing ruler, never introduce a Slider tab.
            scene.onActivity(a->{a.getSharedPreferences(MenuScreenFactory.CONTROL_PREFS,0).edit().putString(MenuScreenFactory.POSITION_CONTROL,"SLIDER").commit();a.transformPanel.tab=0;a.panels.category("Move & Transform");});
            noSlider(scene,true);focusPositionControls(scene,"Ruler");capture(scene,"phone-position-ruler",a->a.inspector);
            scene.onActivity(a->clickDescription(a.inspector,"Position control: Trackpad"));
            noSlider(scene,false);focusPositionControls(scene,"Trackpad");capture(scene,"phone-position-trackpad",a->a.inspector);
            scene.onActivity(a->a.phoneDrawer.scrollTo(0,0));h.inst.waitForIdleSync();
            scene.onActivity(a->clickText(a.inspector,"Rotation"));capture(scene,"phone-rotation",a->a.inspector);
            scene.onActivity(a->clickText(a.inspector,"Scale"));capture(scene,"phone-scale",a->a.inspector);
            open(scene,"Blending & Opacity");capture(scene,"phone-blending",a->a.inspector);
            scene.onActivity(a->{
                a.selectClip(0,false);a.panels.reset();a.panels.category("Effects");
                assertTrue(a.effectCatalog.showing);a.effectCatalog.close();
            });
            awaitPresentedFrame(scene,a->a.inspector);
            scene.onActivity(a->{
                View add=WorkspaceV2Test.described(a.inspector,"Add Effects");
                assertFullyVisible(add,"Add Effects on an empty stack");
                assertTrue(add.isEnabled()&&add.isClickable());
                assertTrue(add.getBackground() instanceof BlackIceTheme.CompactSurface);
                assertNull("Portrait has no Back button",WorkspaceV2Test.text(a.inspector,"Back"));
                assertTrue(add.performClick());assertTrue(a.effectCatalog.showing);a.effectCatalog.close();
                // Audit a populated stack too. Its real controls exercise the shared
                // template without counting an obsolete portrait Back button.
                a.selectClip(1,true);a.panels.reset();a.panels.category("Effects");
                assertFalse(a.effectCatalog.showing);
                clickDescription(a.inspector,"Collapse effect 1");
                assertNotNull(WorkspaceV2Test.described(a.inspector,"Expand effect 1"));
            });
            // This is the first seek to the fixture's effected clip. On a cold
            // GPU the new shader can still be compiling after the UI goes idle.
            // Require its actual buffer before starting the independent window fence.
            awaitEffectPreview(scene);
            capture(scene,"phone-effects",a->a.inspector);
            scene.onActivity(a->{a.selectOverlay(0);a.panels.reset();a.panels.category("Shape & Style");});capture(scene,"phone-shape-style",a->a.inspector);
            open(scene,"Color & Fill");capture(scene,"phone-color-fill",a->a.inspector);
            open(scene,"Border & Shadow");capture(scene,"phone-border-shadow",a->a.inspector);
            scene.onActivity(a->{a.panels.reset();a.layerTools.open();
                assertNotNull(WorkspaceV2Test.described(a.inspector,"Duration, selected tab"));
                assertNull(WorkspaceV2Test.described(a.inspector,"Reverse tab"));
                a.panels.reset();a.selectClip(3,true);a.layerTools.open();
            });
            String[] layerNames={"speed","reverse","screenshot","joint","copy"};
            for(int i=0;i<layerNames.length;i++){
                final int index=i;scene.onActivity(a->{
                    if(index==2){a.panels.reset();a.selectOverlay(0);a.seek(0);a.layerTools.open();}
                    a.layerTools.select(index);assertEquals(index,a.layerTools.tab());
                });capture(scene,"phone-layer-"+layerNames[i],a->a.inspector);
            }
            scene.onActivity(a->{a.selectOverlay(1);a.panels.reset();a.renderInspector();clickDescription(a.inspector,"Media Settings: Text & Style");});
            capture(scene,"phone-text-style",a->a.inspector);
            scene.onActivity(TemplateConsistencyTest::checkPhoneTextTools);
            scene.onActivity(a->{a.selectClip(2,false);a.panels.reset();a.renderInspector();clickDescription(a.inspector,"Media Settings: Audio");});
            capture(scene,"phone-audio",a->a.inspector);
            scene.onActivity(a->{a.selectOverlay(0);a.panels.reset();a.tab=2;a.renderInspector();clickText(a.inspector,"Styles");});
            capture(scene,"phone-styles",a->a.inspector);
            scene.onActivity(a->{a.selectClip(0,false);a.panels.reset();a.tab=2;a.renderInspector();clickText(a.inspector,"Transitions");});
            capture(scene,"phone-transitions",a->a.inspector);
            scene.onActivity(a->{a.selectOverlay(0);a.panels.reset();a.panels.runTool("Animation");});
            capture(scene,"phone-animation",a->a.inspector);
            scene.onActivity(a->{a.panels.reset();a.tab=3;a.renderInspector();});capture(scene,"phone-layers",a->a.inspector);
            scene.onActivity(LandmarkControls::show);capture(scene,"phone-markers",a->focusedDialog(a,"Timeline markers"));
            h.inst.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);h.inst.waitForIdleSync();
            unchanged(scene,baseline);
        }
    }

    @Test public void compactTemplateAcrossDialogsHomeAndDesktopWindows()throws Exception{
        configure("824x1784",320,"1.0");fixture("PHONE");
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);Snapshot baseline=snapshot(scene);
            nativeListSelectionFollowsState(scene);
            scene.onActivity(a->a.settingsPanel());capture(scene,"phone-settings",a->a.settingsDialog.getWindow().getDecorView());
            scene.onActivity(a->a.settingsDialog.dismiss());
            AtomicReference<InputMappingDialog> mapping=new AtomicReference<>();
            scene.onActivity(a->{InputMappingDialog dialog=new InputMappingDialog(a);mapping.set(dialog);dialog.show();});
            for(String tab:new String[]{"Keyboard","Mouse","Commands"}){
                scene.onActivity(a->clickText(mapping.get().root,tab));
                capture(scene,"phone-mapping-"+tab.toLowerCase(java.util.Locale.ROOT),a->mapping.get().root);
            }
            scene.onActivity(a->mapping.get().dialog.dismiss());
            scene.onActivity(CaptionPanel::show);capture(scene,"phone-speech-captions",a->focusedDialog(a,"Speech & captions"));
            scene.onActivity(a->{
                View dialog=focusedDialog(a,"Speech & captions");ListView list=MenuConsistencyTest.find(dialog,ListView.class);assertNotNull(list);
                assertEquals("Only applicable caption actions are shown",2,list.getCount());
                assertEquals("Available caption rows fit this portrait viewport",2,list.getChildCount());
                assertNotNull("Caption selection keeps its native click handler",list.getOnItemClickListener());
                assertNativeChoiceRowsFillWidth(list,"Speech & captions");
                String[] labels={"Generate auto captions","Speech models"};
                for(int i=0;i<labels.length;i++)assertEquals("Available caption actions",labels[i],((TextView)list.getChildAt(i)).getText().toString());
                TextView close=dialog.findViewById(android.R.id.button2);assertNotNull(close);
                assertEquals("Native footer label is preserved","Close",close.getText().toString());
                assertTrue("Native footer remains enabled and clickable",close.isEnabled()&&close.isClickable());
                assertTrue("Close remains a compact footer, not a stretched choice row",close.getWidth()<list.getChildAt(0).getWidth()/2);
            });
            h.inst.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);h.inst.waitForIdleSync();
            scene.onActivity(EditorActivity::exportMenu);capture(scene,"phone-export",a->a.exportFormDialog.getWindow().getDecorView());
            scene.onActivity(a->a.exportFormDialog.dismiss());unchanged(scene,baseline);
        }
        HomeActivity.deferRecovery();
        try(ActivityScenario<HomeActivity> scene=ActivityScenario.launch(HomeActivity.class)){
            capture(scene,"phone-home",a->a.getWindow().getDecorView());
            scene.onActivity(a->clickText(a.getWindow().getDecorView(),"Projects"));capture(scene,"phone-projects",a->a.getWindow().getDecorView());
            AtomicReference<AlertDialog> create=new AtomicReference<>();
            scene.onActivity(a->create.set(NewProjectDialog.show(a,p->{throw new AssertionError("Visual navigation must not create a project");})));
            capture(scene,"phone-create-project",a->create.get().getWindow().getDecorView());scene.onActivity(a->create.get().dismiss());
        }
        configure("1920x1080",160,"1.0");fixture("WIDE");
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);scene.onActivity(a->{assertTrue(a.wideLayout);a.selectOverlay(0);a.panels.reset();a.renderInspector();});
            Snapshot baseline=snapshot(scene);capture(scene,"dex-layer-menu",a->a.inspector);
            scene.onActivity(a->{
                a.selectOverlay(1);a.panels.reset();a.renderInspector();
                assertNull(WorkspaceV2Test.described(a.inspector,"Media Settings: Audio"));
                clickDescription(a.inspector,"Media Settings: Text & Style");
                assertNotNull(WorkspaceV2Test.text(a.inspector,"Edit Text"));
                assertNotNull(WorkspaceV2Test.text(a.inspector,"Font"));
                a.selectOverlay(0);a.panels.reset();
                a.transformPanel.tab=0;a.panels.category("Move & Transform");
            });noSlider(scene,false);
            capture(scene,"dex-position",a->a.inspector);
            scene.onActivity(EditorActivity::openMediaBrowser);capture(scene,"dex-media",a->a.mediaImportWindow.content);
            scene.onActivity(a->{a.mediaImportWindow.close();a.settingsPanel();});capture(scene,"dex-settings",a->a.settingsDialog.getWindow().getDecorView());
            scene.onActivity(a->a.settingsDialog.dismiss());unchanged(scene,baseline);
        }
    }

    private void nativeListSelectionFollowsState(ActivityScenario<EditorActivity> scene)throws Exception{
        AtomicReference<AlertDialog> shown=new AtomicReference<>();
        TextView[] rows=new TextView[2];Drawable[] backgrounds=new Drawable[2];
        boolean[] originalTouchMode=new boolean[1];
        scene.onActivity(a->originalTouchMode[0]=a.getWindow().getDecorView().isInTouchMode());
        awaitNoAppToasts();
        try{
            scene.onActivity(a->{
                AlertDialog dialog=new TraceDialogBuilder(a).setTitle("Selection highlight QC")
                    .setItems(new String[]{"First row","Second row","Third row"},(d,which)->{
                        throw new AssertionError("Selection navigation must not invoke a row action");
                    }).setNegativeButton("Close",null).create();
                shown.set(dialog);
                dialog.show();
            });
            h.inst.waitForIdleSync();
            awaitPresentedFrame(scene,a->shown.get().getWindow().getDecorView());
            scene.onActivity(a->{
                ListView list=shown.get().getListView();assertNotNull(list);
                assertTrue("Native list window is focused and laid out",list.hasWindowFocus()&&list.isLaidOut());
                assertTrue("Native list acquires keyboard focus after window initialization",list.requestFocusFromTouch());
            });
            h.inst.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_MOVE_HOME);
            h.inst.waitForIdleSync();
            awaitPresentedFrame(scene,a->shown.get().getWindow().getDecorView());
            scene.onActivity(a->{
                ListView list=shown.get().getListView();
                assertTrue("Keyboard focus belongs to the native list",list.isFocused());
                assertFalse("Native keyboard selection is outside touch mode",list.isInTouchMode());
                assertEquals("Home selects the first native row",0,list.getSelectedItemPosition());
                assertTrue(list.getChildAt(0) instanceof TextView);
                TextView row=(TextView)list.getChildAt(0);assertTrue(row.isSelected());
                // Reproduce creation-time styling of an already-selected native row once.
                // Its existing background must then follow selection without restyling.
                BlackIceTheme.styleControl(row,true);
            });
            for(int selected:new int[]{0,1,0}){
                if(rows[0]!=null)h.inst.sendKeyDownUpSync(selected==1?android.view.KeyEvent.KEYCODE_DPAD_DOWN:android.view.KeyEvent.KEYCODE_DPAD_UP);
                h.inst.waitForIdleSync();h.inst.getUiAutomation().waitForIdle(250,5000);
                awaitPresentedFrame(scene,a->shown.get().getWindow().getDecorView());
                int[][] samples=new int[2][3];
                scene.onActivity(a->{
                    ListView list=shown.get().getListView();
                    assertNativeChoiceRowsFillWidth(list,"Native keyboard selection");
                    assertEquals("Plain native list has no persistent checked items",ListView.CHOICE_MODE_NONE,list.getChoiceMode());
                    assertEquals("Native selection moved to the requested row",selected,list.getSelectedItemPosition());
                    assertEquals("Both observed rows remain onscreen",0,list.getFirstVisiblePosition());
                    assertTrue("Native rows are laid out",list.getChildCount()>=2);
                    for(int i=0;i<2;i++){
                        assertTrue(list.getChildAt(i) instanceof TextView);TextView row=(TextView)list.getChildAt(i);
                        if(rows[i]==null){rows[i]=row;backgrounds[i]=row.getBackground();}
                        assertSame("Selection retains the existing native row",rows[i],row);
                        assertSame("Selection changes must not require restyling",backgrounds[i],row.getBackground());
                        assertTrue(row.getBackground() instanceof BlackIceTheme.CompactSurface);
                        assertEquals("Only the native selected row is selected",i==selected,row.isSelected());
                        assertFalse("No row is activated",row.isActivated());
                        assertFalse("Selection does not press a row",row.isPressed());
                        assertFalse("Focus belongs to the native list, not the label",row.isFocused());
                        assertFullyVisible(row,"Native selection row "+i);
                        BlackIceTheme.CompactSurface surface=(BlackIceTheme.CompactSurface)row.getBackground();
                        int expectedFill=i==selected?BlackIceTheme.CONTROL_SELECTED_FILL:BlackIceTheme.CONTROL_FILL;
                        int expectedBorder=i==selected?BlackIceTheme.CONTROL_SELECTED_BORDER:BlackIceTheme.CONTROL_BORDER;
                        assertEquals("Fill follows current native selection",expectedFill,surface.fillColorForState(row.getDrawableState()));
                        assertEquals("Border follows current native selection",expectedBorder,surface.borderColorForState(row.getDrawableState()));
                        Rect bounds=rect(row);RectF painted=surface.paintedBounds();painted.offset(bounds.left,bounds.top);
                        float density=row.getResources().getDisplayMetrics().density;
                        // Plain one-line native rows: above their centered text and lower-half waves.
                        samples[i][0]=Math.round(painted.centerX());samples[i][1]=Math.round(painted.top+3*density);
                        samples[i][2]=expectedFill;
                    }
                });
                Bitmap screenshot=h.inst.getUiAutomation().takeScreenshot();assertNotNull(screenshot);
                try{
                    for(int i=0;i<2;i++){
                        int actual=screenshot.getPixel(samples[i][0],samples[i][1]);
                        assertTrue("Native row "+i+" pixel follows selection "+selected+": expected "+
                            Integer.toHexString(samples[i][2])+" got "+Integer.toHexString(actual),near(actual,samples[i][2],8));
                    }
                }finally{screenshot.recycle();}
            }
        }finally{
            scene.onActivity(a->{if(shown.get()!=null&&shown.get().isShowing())shown.get().dismiss();});
            h.inst.setInTouchMode(originalTouchMode[0]);h.inst.waitForIdleSync();
        }
    }

    private static void assertNativeChoiceRowsFillWidth(ListView list,String label){
        int left=list.getListPaddingLeft(),right=list.getWidth()-list.getListPaddingRight();
        assertTrue(label+": list has usable content width",right>left);
        assertTrue(label+": native rows are visible",list.getChildCount()>0);
        for(int i=0;i<list.getChildCount();i++){
            View row=list.getChildAt(i);assertTrue(label+": direct choice label is native TextView",row instanceof TextView);
            assertEquals(label+": direct choice retains native identity",android.R.id.text1,row.getId());
            assertEquals(label+": row "+i+" starts at list content edge",left,row.getLeft());
            assertEquals(label+": row "+i+" fills list content width",right,row.getRight());
            assertTrue(label+": row "+i+" retains text padding",row.getPaddingStart()>0&&row.getPaddingEnd()>0);
            assertTrue(label+": row "+i+" keeps the compact frame",row.getBackground() instanceof BlackIceTheme.CompactSurface);
        }
    }

    private void fixture(String mode)throws Exception{
        EditProject project=fixtures.track(new EditProject());project.name="ICE template QC";project.setCanvasRatio("16:9");
        File image=new File(context.getFilesDir(),"template-qc-"+project.id+".png");mediaFiles.add(image);
        Bitmap bitmap=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);bitmap.eraseColor(0xFF245AA6);
        try(FileOutputStream output=new FileOutputStream(image)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));}bitmap.recycle();
        EditProject.Clip clip=new MediaImporter(context).importClip(Uri.fromFile(image),false);trackImported(clip);clip.name="Preview fixture";clip.outMs=clip.sourceDurationMs=4000;
        project.library.add(clip.copy());project.clips.add(clip);EditProject.Clip second=clip.copy();second.id=java.util.UUID.randomUUID().toString();second.name="Next fixture";
        second.addEffect(1);project.clips.add(second);
        File audio=new File(context.getFilesDir(),"template-qc-"+project.id+".wav");mediaFiles.add(audio);
        try(InputStream source=h.inst.getContext().getAssets().open("music.wav");FileOutputStream output=new FileOutputStream(audio)){source.transferTo(output);}
        EditProject.Clip sound=new MediaImporter(context).importClip(Uri.fromFile(audio),true);trackImported(sound);sound.name="Audio fixture";sound.track=EditProject.AUDIO_FIRST;project.clips.add(sound);project.library.add(sound.copy());
        // Use real moving footage for the Speed and Reverse screenshots.
        File video=new File(context.getFilesDir(),"template-qc-"+project.id+".mp4");mediaFiles.add(video);
        try(InputStream source=h.inst.getContext().getAssets().open("red.mp4");FileOutputStream output=new FileOutputStream(video)){source.transferTo(output);}
        EditProject.Clip footage=new MediaImporter(context).importClip(Uri.fromFile(video),false);trackImported(footage);
        footage.name="Video fixture";project.clips.add(footage);project.library.add(footage.copy());
        EditProject.Overlay shape=ShapeCatalog.create(14,0);shape.endMs=8000;shape.color=0xFF40BFFF;shape.scale=.5f;project.overlays.add(shape);
        EditProject.Overlay text=new EditProject.Overlay();text.text="BLACK ICE";text.startMs=0;text.endMs=8000;text.x=.25f;text.y=.25f;project.overlays.add(text);
        new ProjectStore(context).save(project);
        context.getSharedPreferences(DynamicWorkspace.PREFS,0).edit().clear().commit();
        context.getSharedPreferences(MenuScreenFactory.CONTROL_PREFS,0).edit().clear().commit();
        Shortcuts.prefs(context).edit().clear().commit();
        context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id).putString("mode",mode)
            .putBoolean("ui-locked",false).putBoolean("reduced-motion",true).putInt("workspace-focus",0).putInt("portrait-workspace-focus",0).commit();
    }
    private void trackImported(EditProject.Clip clip){Uri uri=Uri.parse(clip.uri);if("file".equals(uri.getScheme()))mediaFiles.add(new File(uri.getPath()));}

    private void configure(String size,int density,String font)throws Exception{
        h.shell("wm size "+size);h.shell("wm density "+density);h.shell("settings put system font_scale "+font);
        int width=Math.round(Integer.parseInt(size.substring(0,size.indexOf('x')))*160f/density);float scale=Float.parseFloat(font);
        long deadline=SystemClock.elapsedRealtime()+15000;
        while(SystemClock.elapsedRealtime()<deadline){
            Configuration c=context.getResources().getConfiguration();
            if(c.screenWidthDp==width&&c.densityDpi==density&&Math.abs(c.fontScale-scale)<.001f){h.inst.getUiAutomation().waitForIdle(300,5000);return;}
            Thread.sleep(50);
        }
        fail("Display configuration was not applied: "+size+" at "+density+" dpi");
    }

    private void open(ActivityScenario<EditorActivity> scene,String category){scene.onActivity(a->{a.panels.reset();a.panels.category(category);});}
    private void noSlider(ActivityScenario<EditorActivity> scene,boolean rulerSelected){
        scene.onActivity(a->{
            View ruler=WorkspaceV2Test.described(a.inspector,"Position control: Ruler"),pad=WorkspaceV2Test.described(a.inspector,"Position control: Trackpad");
            assertNotNull("The existing ruler remains available",ruler);assertNotNull("The existing trackpad remains available",pad);
            assertNull("No Slider mode is introduced",WorkspaceV2Test.described(a.inspector,"Position control: Slider"));
            assertNull("No Slider tab is visible",WorkspaceV2Test.text(a.inspector,"Slider"));
            if(rulerSelected)assertTrue("Legacy SLIDER preference migrates to the existing ruler",ruler.isSelected());
        });
    }
    private void focusPositionControls(ActivityScenario<EditorActivity> scene,String mode)throws Exception{
        h.inst.waitForIdleSync();awaitPresentedFrame(scene,a->a.inspector);
        scene.onActivity(a->{
            assertSame("Use the existing phone inspector viewport",a.phoneDrawer,a.inspector.getParent());
            View selector=WorkspaceV2Test.described(a.inspector,"Position control: "+mode);assertNotNull(selector);
            Rect target=new Rect(0,0,selector.getWidth(),selector.getHeight());a.inspector.offsetDescendantRectToMyCoords(selector,target);
            // Focus this unchanged drawer on the chosen mode and its coordinate values.
            // The full trackpad lies farther down the same scrollable panel; do not resize it for a capture.
            a.phoneDrawer.scrollTo(0,Math.max(0,target.top-a.dp(4)));
        });
        h.inst.waitForIdleSync();awaitPresentedFrame(scene,a->a.inspector);
        scene.onActivity(a->{
            for(String label:new String[]{"Ruler","Trackpad"}){
                View selector=WorkspaceV2Test.described(a.inspector,"Position control: "+label);
                assertFullyVisible(selector,"Position "+mode+" capture shows the "+label+" selector");
                assertEquals("Captured Position mode matches its selected selector",mode.equals(label),selector.isSelected());
            }
            assertFullyVisible(WorkspaceV2Test.described(a.inspector,"X exact value in pixels"),"Position "+mode+" capture shows the X value");
            if(mode.equals("Ruler"))assertFullyVisible(WorkspaceV2Test.described(a.inspector,"X"),"Ruler capture shows its actual X ruler");
            else assertFullyVisible(WorkspaceV2Test.described(a.inspector,"Y exact value in pixels"),"Trackpad capture shows its Y value");
        });
    }
    private static void assertFullyVisible(View view,String message){
        assertNotNull(message,view);Rect visible=new Rect();assertTrue(message,visibleOnScreen(view,visible));
        assertEquals(message+" without viewport clipping",rect(view),visible);
    }
    private static void checkPhoneTextTools(EditorActivity a){
        String[] labels={"Edit Text","Font","Size","Color","Alignment","Text Along Path","Transform","Opacity","Effects"};
        int[][] locations=new int[labels.length][2];
        TextView first=WorkspaceV2Test.text(a.inspector,labels[0]);
        assertNotNull(first);
        assertTrue("Large text tools",first.getHeight()>=a.dp(64));
        for(int i=0;i<labels.length;i++){
            String name=labels[i];
            TextView card=WorkspaceV2Test.text(a.inspector,name);
            assertNotNull(name,card);
            assertTrue(name,card.isClickable()&&card.isFocusable()&&card.isEnabled());
            assertEquals(name,name,card.getContentDescription().toString());
            assertNotNull(name,card.getCompoundDrawables()[1]);
            assertEquals(name,first.getWidth(),card.getWidth());
            assertEquals(name,first.getHeight(),card.getHeight());
            completeText(card,name);
            card.getLocationOnScreen(locations[i]);
            assertEquals(name,locations[i%3][0],locations[i][0]);
            assertEquals(name,locations[i-i%3][1],locations[i][1]);
            if(i%3!=0)assertTrue(name,Math.abs(locations[i][0]-locations[i-1][0])>first.getWidth());
            if(i>=3)assertTrue(name,locations[i][1]-locations[i-3][1]>first.getHeight());
        }
        EditProject.Overlay layer=a.overlay();
        String label="Duration: "+EditorActivity.seconds(layer.endMs-layer.startMs)+" s";
        TextView duration=WorkspaceV2Test.text(a.inspector,label);
        assertNotNull(label,duration);
        int[] pos=new int[2];duration.getLocationOnScreen(pos);
        assertTrue("Duration below all three rows",pos[1]>=locations[8][1]+first.getHeight());
        assertTrue("Full-width Duration action",duration.isClickable()&&duration.getWidth()>=3*first.getWidth());
        completeText(duration,label);
        assertTrue(scrollAncestor(duration));
        assertNotNull(WorkspaceV2Test.text(a.inspector,"Animation"));
        assertTrue(duration.performClick());
        assertEquals("Duration",a.panels.title());
    }
    private static void clickDescription(View root,String description){View target=WorkspaceV2Test.described(root,description);assertNotNull(description,target);assertTrue(description,target.performClick());}
    private static void clickText(View root,String label){View target=WorkspaceV2Test.text(root,label);assertNotNull(label,target);assertTrue(label,target.performClick());}
    private static View focusedDialog(Activity activity,String title){
        assertTrue("Native window inventory is available on the QC emulator",Build.VERSION.SDK_INT>=29);
        for(View root:WindowInspector.getGlobalWindowViews())if(root.hasWindowFocus()&&root!=activity.getWindow().getDecorView()&&WorkspaceV2Test.text(root,title)!=null)return root;
        throw new AssertionError("Focused native dialog not found: "+title);
    }

    private static final class Snapshot {String document;int undo,redo;}
    private Snapshot snapshot(ActivityScenario<EditorActivity> scene){Snapshot result=new Snapshot();scene.onActivity(a->{result.document=document(a.project);result.undo=a.undo.size();result.redo=a.redo.size();});return result;}
    private static String document(EditProject project){try{JSONObject document=new JSONObject(ProjectStore.encode(project));document.remove("playheadMs");return document.toString();}catch(Exception error){throw new AssertionError(error);}}
    private void unchanged(ActivityScenario<EditorActivity> scene,Snapshot before){scene.onActivity(a->{
        assertEquals("Tab navigation never edits the project",before.document,document(a.project));
        assertEquals("Tab navigation creates no undo entry",before.undo,a.undo.size());assertEquals("Tab navigation preserves redo",before.redo,a.redo.size());
        try{navigationChecks.put(new JSONObject().put("width_dp",a.getResources().getConfiguration().screenWidthDp)
            .put("document_unchanged",true).put("undo_unchanged",true).put("redo_unchanged",true)
            .put("undo_count",a.undo.size()).put("redo_count",a.redo.size()).put("ignored_navigation_field","playheadMs"));}
        catch(Exception error){throw new AssertionError(error);}
    });}

    private <A extends Activity> void capture(ActivityScenario<A> scene,String name,Function<A,View> scope)throws Exception{
        h.inst.waitForIdleSync();h.inst.getUiAutomation().waitForIdle(250,5000);awaitNoAppToasts();awaitPresentedFrame(scene,scope);
        AtomicReference<JSONObject> record=new AtomicReference<>();ArrayList<PixelSample> samples=new ArrayList<>();
        try{
            scene.onActivity(a->{try{
                View root=scope.apply(a);assertNotNull(name,root);assertTrue("Captured window owns focus",root.hasWindowFocus());
                assertFalse("Measured scope has no pending layout",root.isLayoutRequested());
                Rect visible=new Rect();assertTrue(name+": The audited scope is visible",visibleOnScreen(root,visible));
                Rect display=new Rect();root.getWindowVisibleDisplayFrame(display);Rect window=rect(root.getRootView());
                assertTrue(name+": Audited panel remains within its native window; visible="+visible+", window="+window,window.contains(visible));
                assertNull("No new Slider mode is visible in the captured window",WorkspaceV2Test.text(root,"Slider"));
                UiGuardian.Report guardian=UiGuardian.scan(root);JSONArray warnings=new JSONArray();int geometryIssues=0;
                for(String issue:guardian.details){warnings.put(issue);if(issue.startsWith("Overlapping sibling")||issue.startsWith("Possible vertical text clipping")||issue.startsWith("Catalog "))geometryIssues++;}
                assertEquals(name+": "+guardian.summary(),0,geometryIssues);
                JSONArray controls=new JSONArray(),partial=new JSONArray(),exceptions=new JSONArray();audit(root,controls,partial,exceptions,samples,name);
                assertTrue(name+" uses the shared compact surface",controls.length()>=2);
                assertTrue(name+" has a visible enabled shared surface for native pixel verification",samples.size()>0);
                Configuration cfg=a.getResources().getConfiguration();
                record.set(new JSONObject().put("name",name).put("filename","v1512-template-"+name+".png")
                    .put("package",a.getPackageName()).put("version_code",ReleaseNotes.versionCode(a))
                    .put("width_dp",cfg.screenWidthDp).put("height_dp",cfg.screenHeightDp).put("density",cfg.densityDpi).put("font_scale",cfg.fontScale)
                    .put("scope_bounds",array(rect(root))).put("scope_visible_bounds",array(visible)).put("display_frame",array(display)).put("window_bounds",array(window))
                    .put("style_id",BlackIceTheme.CONTROL_STYLE_ID).put("controls",controls).put("scroll_clipped_controls",partial).put("semantic_exceptions",exceptions)
                    .put("guardian_issues",guardian.issues).put("guardian_geometry_issues",geometryIssues).put("guardian_warnings",warnings)
                    .put("guardian_examined",guardian.examined).put("guardian_scan_partial",guardian.examined>=300)
                    .put("guardian_scope","Actual visible native subtree; compact wide targets and grouped gaps remain explicit review warnings")
                    .put("presentation_synchronized",true).put("toast_queue_drained",true).put("transient_compositor_layers_drained",true).put("no_new_position_slider",true)
                    .put("frame_commit_received",true).put("same_bitmap_verified",false)
                    .put("physical_device_tested",false).put("pixel_assertions_passed",false));
            }catch(Exception error){throw new AssertionError(error);}});
        }catch(AssertionError|RuntimeException failure){try{h.capture("v1512-template-"+name);}catch(Exception error){failure.addSuppressed(error);}throw failure;}
        Bitmap screenshot=h.inst.getUiAutomation().takeScreenshot();assertNotNull("Native application screenshot is available",screenshot);
        File image=new File(qaDirectory(),"v1512-template-"+name+".png");
        try(FileOutputStream output=new FileOutputStream(image)){assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG,100,output));}
        JSONObject observation=record.get();observation.put("sha256",sha256(image)).put("image_width",screenshot.getWidth()).put("image_height",screenshot.getHeight());
        synchronized(observations){observations.put(observation);}writeGeometry();
        try{
            JSONArray pixels=new JSONArray();observation.put("fill_samples",pixels);
            for(PixelSample sample:samples){
                int actual=screenshot.getPixel(sample.x,sample.y);
                pixels.put(new JSONObject().put("label",sample.label).put("point",new JSONArray().put(sample.x).put(sample.y)).put("expected_argb",sample.expected).put("actual_argb",actual));
                assertTrue(name+": actual compact navy/selected fill for "+sample.label+" at "+sample.x+","+sample.y+" expected "+Integer.toHexString(sample.expected)+" got "+Integer.toHexString(actual),near(actual,sample.expected,8));
            }
            observation.put("fill_samples",pixels).put("pixel_assertions_passed",true).put("same_bitmap_verified",true);
        }finally{try{writeGeometry();}finally{screenshot.recycle();}}
    }

    private static final class PixelSample {int x,y,expected;String label;PixelSample(int x,int y,int expected,String label){this.x=x;this.y=y;this.expected=expected;this.label=label;}}
    private static void audit(View view,JSONArray controls,JSONArray partial,JSONArray exceptions,List<PixelSample> samples,String screen)throws Exception{
        if(!view.isShown()||view.getAlpha()==0)return;Rect visible=new Rect();if(!visibleOnScreen(view,visible))return;
        Rect bounds=rect(view);Drawable drawable=view.getBackground();String label=label(view);
        boolean semantic=semanticException(view);boolean whole=bounds.equals(visible);
        if(drawable instanceof BlackIceTheme.CompactSurface){
            BlackIceTheme.CompactSurface surface=(BlackIceTheme.CompactSurface)drawable;float density=view.getResources().getDisplayMetrics().density;
            assertEquals(screen+": shared style id",BlackIceTheme.CONTROL_STYLE_ID,surface.styleId());
            assertEquals(screen+": consistent corner radius for "+label,BlackIceTheme.RADIUS*density,surface.radiusPx(),.5f);
            assertEquals(screen+": thin border for "+label,Math.max(1,Math.round(density)),surface.strokeWidthPx(),.5f);
            assertTrue(screen+": subtle static template wave is present",surface.wavesEnabled());
            int fill=surface.fillColorForState(view.getDrawableState()),border=surface.borderColorForState(view.getDrawableState());
            assertTrue(screen+": shared resting, selected or interaction fill for "+label,fill==BlackIceTheme.CONTROL_FILL||fill==BlackIceTheme.CONTROL_SELECTED_FILL||fill==BlackIceTheme.CONTROL_HOVER_FILL||fill==BlackIceTheme.CONTROL_PRESSED_FILL);
            if(!semantic)assertTrue(screen+": template border color for "+label,border==BlackIceTheme.CONTROL_BORDER||border==BlackIceTheme.CONTROL_SELECTED_BORDER||border==BlackIceTheme.CONTROL_DISABLED_BORDER||border==BlackIceTheme.ICE||border==BlackIceTheme.TEXT);
            RectF painted=surface.paintedBounds();painted.offset(bounds.left,bounds.top);
            JSONObject item=new JSONObject().put("label",label).put("class",view.getClass().getSimpleName()).put("bounds",array(bounds)).put("visible_bounds",array(visible))
                .put("painted_bounds",new JSONArray().put(painted.left).put(painted.top).put(painted.right).put(painted.bottom))
                .put("radius_px",surface.radiusPx()).put("stroke_px",surface.strokeWidthPx()).put("fill_argb",fill).put("border_argb",border)
                .put("inset_control",surface.isInsetControl()).put("vertical_inset_px",surface.verticalInsetPx())
                .put("enabled",view.isEnabled()).put("selected",view.isSelected()).put("hovered",view.isHovered()).put("focused",view.isFocused()).put("pressed",view.isPressed()).put("fully_visible",whole)
                .put("clickable",view.isClickable()).put("semantic_exception",semantic);
            if(view instanceof TextView&&!(view instanceof EditText)){
                TextView text=(TextView)view;
                boolean hasLabel=text.getText().length()>0;
                if(hasLabel&&view.isClickable()&&!semantic){
                    assertEquals(screen+": white enabled labels / muted disabled labels for "+label,
                        BlackIceTheme.controlTextColors().getColorForState(view.getDrawableState(),BlackIceTheme.TEXT),text.getCurrentTextColor());
                }
                if(whole)completeText(text,screen+": "+label);
                if(hasLabel)item.put("text_argb",text.getCurrentTextColor());
                item.put("text_complete",whole);
            }
            controls.put(item);
            if(!whole){assertTrue(screen+": clipping is confined to a scroll viewport for "+label,scrollAncestor(view));partial.put(item);}
            if(whole&&view.isEnabled()&&opaqueAncestors(view)&&view instanceof TextView&&view.isClickable()&&painted.height()>=24*density){
                samples.add(fillSample((TextView)view,surface,painted,bounds,density,fill,label));
            }
        }else if(view instanceof TextView&&view.isClickable()&&drawable instanceof GradientDrawable){
            assertTrue(screen+": boxed action must use shared compact styling: "+label,semantic);
            exceptions.put(new JSONObject().put("label",label).put("role","Existing primary or destructive action"));
        }
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;ArrayList<Rect> occupied=new ArrayList<>();
            boolean ordered=group instanceof LinearLayout||group instanceof GridLayout;
            for(int i=0;i<group.getChildCount();i++){
                View child=group.getChildAt(i);Rect childVisible=new Rect();
                if(ordered&&child.isShown()&&child.getAlpha()>0&&visibleOnScreen(child,childVisible)){
                    for(Rect previous:occupied){Rect intersection=new Rect(previous);if(intersection.intersect(childVisible))assertTrue(screen+": sibling controls do not overlap",intersection.width()<=1||intersection.height()<=1);}
                    occupied.add(childVisible);
                }
                audit(child,controls,partial,exceptions,samples,screen);
            }
        }
    }
    private static PixelSample fillSample(TextView text,BlackIceTheme.CompactSurface surface,RectF painted,Rect bounds,float density,int fill,String label){
        ArrayList<RectF> foreground=new ArrayList<>();Layout layout=text.getLayout();
        if(layout!=null&&text.getText().length()>0){
            float left=bounds.left+text.getCompoundPaddingLeft()-text.getScrollX(),top=bounds.top+text.getTotalPaddingTop()-text.getScrollY();
            for(int i=0;i<layout.getLineCount();i++)foreground.add(new RectF(left+layout.getLineLeft(i),top+layout.getLineTop(i),left+layout.getLineRight(i),top+layout.getLineBottom(i)));
        }
        // Physical compound-drawable positions follow TextView's draw geometry, including
        // top icons (Home navigation) and side icons. These can occupy the top fill strip.
        Drawable[] icons=text.getCompoundDrawables();
        float contentLeft=bounds.left+text.getCompoundPaddingLeft(),contentTop=bounds.top+text.getCompoundPaddingTop();
        float contentWidth=text.getWidth()-text.getCompoundPaddingLeft()-text.getCompoundPaddingRight();
        float contentHeight=text.getHeight()-text.getCompoundPaddingTop()-text.getCompoundPaddingBottom();
        for(int i=0;i<icons.length;i++)if(icons[i]!=null){
            int width=icons[i].getBounds().width(),height=icons[i].getBounds().height();if(width<=0||height<=0)continue;
            float x,y;
            if(i==0){x=bounds.left+text.getPaddingLeft();y=contentTop+(contentHeight-height)/2f;}
            else if(i==2){x=bounds.right-text.getPaddingRight()-width;y=contentTop+(contentHeight-height)/2f;}
            else{x=contentLeft+(contentWidth-width)/2f;y=i==1?bounds.top+text.getPaddingTop():bounds.bottom-text.getPaddingBottom()-height;}
            foreground.add(new RectF(x,y,x+width,y+height));
        }
        for(RectF area:foreground)area.inset(-density,-density); // Avoid glyph antialiasing at its edge.
        // Stay above the static lower-half waves and inside the straight portion of the
        // rounded border. Preserve the original center sample whenever no foreground covers it.
        int y=Math.round(painted.top+3*density);float edge=surface.radiusPx()+3*density;
        for(float candidate:new float[]{painted.centerX(),painted.left+edge,painted.right-edge}){
            int x=Math.round(candidate);boolean covered=false;
            for(RectF area:foreground)if(area.contains(x,y)){covered=true;break;}
            if(!covered&&x>=painted.left+edge&&x<=painted.right-edge)return new PixelSample(x,y,fill,label);
        }
        throw new AssertionError("No unobstructed inner fill sample for "+label+"; painted="+painted+", foreground="+foreground);
    }
    private static boolean semanticException(View view){
        if(!(view instanceof TextView))return false;String text=((TextView)view).getText().toString();
        return text.equals("Export")||text.equals("Choose destination")||text.equals("Create project")||text.equals("Create")
            ||text.equals("Remove Effect")||text.equals("Remove")||text.equals("Delete");
    }
    private static boolean opaqueAncestors(View view){for(View current=view;current!=null;current=current.getParent() instanceof View?(View)current.getParent():null)if(current.getAlpha()<.999f)return false;return true;}
    private static boolean scrollAncestor(View view){for(android.view.ViewParent parent=view.getParent();parent!=null;parent=parent.getParent())if(parent instanceof ScrollView||parent instanceof HorizontalScrollView||parent instanceof android.widget.AbsListView)return true;return false;}
    private static void completeText(TextView text,String label){
        Layout layout=text.getLayout();if(text.getText().length()==0)return;assertNotNull(label+": text layout",layout);
        assertTrue(label+": text has a line",layout.getLineCount()>0);int last=layout.getLineCount()-1;
        assertTrue(label+": no vertical text clipping",layout.getLineBottom(last)<=text.getHeight()-text.getCompoundPaddingTop()-text.getCompoundPaddingBottom()+1);
        for(int i=0;i<layout.getLineCount();i++){
            assertEquals(label+": no truncated action label",0,layout.getEllipsisCount(i));
            assertTrue(label+": no horizontal text clipping",layout.getLineWidth(i)<=text.getWidth()-text.getCompoundPaddingLeft()-text.getCompoundPaddingRight()+1);
        }
        assertEquals(label+": all characters are laid out",text.getText().length(),layout.getLineEnd(last));
    }

    private void awaitEffectPreview(ActivityScenario<EditorActivity> scene) throws Exception {
        AtomicReference<com.blackice.bc1.engine.bc.LivePreview> preview=new AtomicReference<>();
        long[] target=new long[1];
        scene.onActivity(a->{
            target[0]=a.project.placements().get(1).startMs;
            assertEquals("Effects clip selected at its start",target[0],a.project.playheadMs);
            assertNotNull("A paused effects preview must be active",a.live);
            preview.set(a.live);
        });
        // LivePreview publishes lastFrameMs only after submitting its buffer.
        // Poll the volatile result off the UI thread, just as in the scrub tests.
        com.blackice.bc1.engine.bc.LivePreview live=preview.get();
        long deadline=SystemClock.elapsedRealtime()+15_000;
        while(live.lastFrameMs()!=target[0]&&live.lastError()==null&&SystemClock.elapsedRealtime()<deadline){
            Thread.sleep(16);
        }
        assertNull("Effects preview failed before capture",live.lastError());
        assertEquals("The effected clip must render before the native window is measured",
                target[0],live.lastFrameMs());
        scene.onActivity(a->{
            assertSame("Preview changed owners during the seek",live,a.live);
            assertEquals("The seek target changed before capture",target[0],a.project.playheadMs);
            assertEquals(View.VISIBLE,a.liveView.getVisibility());
            assertFalse("Effects catalog reopened during the seek",a.effectCatalog.showing);
            assertNotNull(WorkspaceV2Test.described(a.inspector,"Expand effect 1"));
        });
    }

    private <A extends Activity> void awaitPresentedFrame(ActivityScenario<A> scene,Function<A,View> scope)throws Exception{
        CountDownLatch rendered=new CountDownLatch(1);View[] root=new View[1];Runnable[] committed=new Runnable[1];
        ViewTreeObserver.OnWindowFocusChangeListener[] focus=new ViewTreeObserver.OnWindowFocusChangeListener[1];
        scene.onActivity(a->{
            root[0]=scope.apply(a);assertNotNull(root[0]);
            assertTrue("QC uses a native hardware frame-commit fence",Build.VERSION.SDK_INT>=29&&root[0].isHardwareAccelerated());
            committed[0]=()->root[0].postOnAnimation(()->root[0].postOnAnimation(rendered::countDown));
            Runnable awaitDraw=()->{
                root[0].getViewTreeObserver().removeOnWindowFocusChangeListener(focus[0]);
                if(Build.VERSION.SDK_INT>=29&&root[0].isHardwareAccelerated()){root[0].getViewTreeObserver().registerFrameCommitCallback(committed[0]);root[0].invalidate();}
                else{root[0].invalidate();committed[0].run();}
            };
            focus[0]=hasFocus->{if(hasFocus)awaitDraw.run();};root[0].getViewTreeObserver().addOnWindowFocusChangeListener(focus[0]);
            if(root[0].hasWindowFocus())awaitDraw.run();
        });
        try{assertTrue("Native window must present the final measured frame before capture",rendered.await(5,TimeUnit.SECONDS));}
        finally{h.inst.runOnMainSync(()->{if(root[0].getViewTreeObserver().isAlive()){root[0].getViewTreeObserver().removeOnWindowFocusChangeListener(focus[0]);if(Build.VERSION.SDK_INT>=29)root[0].getViewTreeObserver().unregisterFrameCommitCallback(committed[0]);}});}
        h.inst.waitForIdleSync();scene.onActivity(a->{assertSame("Capture retains the measured native subtree",root[0],scope.apply(a));assertTrue(root[0].hasWindowFocus());});
    }
    private void awaitNoAppToasts()throws Exception{
        NativeTransientSurfaceFence.await(h::shell,SystemClock::elapsedRealtime,Thread::sleep,
            context.getPackageName(),20000);
    }
    private File qaDirectory(){File directory=new File(context.getFilesDir(),"qa");assertTrue(directory.isDirectory()||directory.mkdirs());return directory;}
    private void writeGeometry()throws Exception{
        JSONObject report=new JSONObject().put("environment","Android emulator").put("physical_device_tested",false)
            .put("source","Actual UiAutomation screenshots after native frame commit and Toast queue drain")
            .put("style_id",BlackIceTheme.CONTROL_STYLE_ID).put("observations",observations).put("navigation_checks",navigationChecks);
        try(FileOutputStream output=new FileOutputStream(new File(qaDirectory(),"v1512-template-geometry.json"))){output.write(report.toString(2).getBytes(StandardCharsets.UTF_8));}
    }
    private static String sha256(File file)throws Exception{MessageDigest digest=MessageDigest.getInstance("SHA-256");try(FileInputStream input=new FileInputStream(file)){byte[] buffer=new byte[8192];int length;while((length=input.read(buffer))>=0)digest.update(buffer,0,length);}StringBuilder result=new StringBuilder();for(byte value:digest.digest())result.append(String.format(java.util.Locale.ROOT,"%02x",value&255));return result.toString();}
    private static boolean visibleOnScreen(View view,Rect visible){
        if(!view.getGlobalVisibleRect(visible))return false;
        // Android returns root-view coordinates; offset dialogs do not share the screen origin.
        // Retain Android's ancestor/ScrollView clipping, then use the same screen space as rect()
        // and the UiAutomation screenshot pixel samples.
        int[] origin=new int[2];view.getRootView().getLocationOnScreen(origin);
        visible.offset(origin[0],origin[1]);return true;
    }
    private static Rect rect(View view){int[] location=new int[2];view.getLocationOnScreen(location);return new Rect(location[0],location[1],location[0]+view.getWidth(),location[1]+view.getHeight());}
    private static JSONArray array(Rect rect){return new JSONArray().put(rect.left).put(rect.top).put(rect.right).put(rect.bottom);}
    private static String label(View view){if(view.getContentDescription()!=null)return view.getContentDescription().toString();if(view instanceof TextView)return ((TextView)view).getText().toString();return view.getClass().getSimpleName();}
    private static boolean near(int actual,int expected,int tolerance){return Math.abs(Color.red(actual)-Color.red(expected))<=tolerance&&Math.abs(Color.green(actual)-Color.green(expected))<=tolerance&&Math.abs(Color.blue(actual)-Color.blue(expected))<=tolerance;}
}
