package com.blackice.bc1;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectStore;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Pixel centring and real transport rebuilds catch the old compound-drawable/padding drift. */
@RunWith(AndroidJUnit4.class)
public class PlaybackButtonTest {
    private final WorkspaceV2Test h=new WorkspaceV2Test();

    @Test public void solidGlyphsStayCentredAndCircleNeverMovesBetweenStates(){
        h.inst.runOnMainSync(()->{
            for(int dpi:new int[]{160,240,320,420}){
                Configuration configuration=new Configuration(h.inst.getTargetContext().getResources().getConfiguration());
                configuration.densityDpi=dpi;configuration.fontScale=2f;
                Context context=h.inst.getTargetContext().createConfigurationContext(configuration);
                PlaybackButton button=new PlaybackButton(context);
                button.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                int size=button.diameterPx(),spec=View.MeasureSpec.makeMeasureSpec(size,View.MeasureSpec.EXACTLY);
                button.measure(spec,spec);button.layout(0,0,size,size);
                for(boolean playing:new boolean[]{false,true,false}){
                    button.setPlaying(playing);
                    assertFalse("Playback state must not request layout",button.isLayoutRequested());
                    assertEquals(playing?"Pause":"Play",button.getContentDescription());
                    assertEquals("android.widget.Button",button.getAccessibilityClassName());
                    assertEquals(size,button.getWidth());assertEquals(size,button.getHeight());
                    assertEquals(0,button.getPaddingLeft());assertEquals(0,button.getPaddingTop());
                    Bitmap pixels=draw(button);
                    assertEquals("A circular control has transparent corners",0,Color.alpha(pixels.getPixel(1,1)));
                    assertTrue("Circle reaches the upper midpoint",Color.alpha(pixels.getPixel(size/2,1))>0);
                    assertGlyphCentred(pixels);
                    pixels.recycle();
                }
            }
        });
    }

    @Test public void phoneLandscapeDexAndFullscreenUseSameControlAcrossMenus()throws Exception{
        String originalSize=h.override(h.shell("wm size")),originalDensity=h.override(h.shell("wm density"));
        Context context=h.inst.getTargetContext();SharedPreferences preferences=context.getSharedPreferences(EditorActivity.PREFS,0);
        String previousMode=preferences.getString("mode","AUTO"),previousProject=preferences.getString("last-project",null);
        boolean previousLocked=preferences.getBoolean("ui-locked",false),previousMotion=preferences.getBoolean("reduced-motion",false);
        try{
            String[][] layouts={{"824x1784","320","PHONE","phone"},{"1784x824","320","PHONE","landscape"},{"1920x1080","160","WIDE","dex"}};
            for(String[] layout:layouts){
                h.shell("wm size "+layout[0]);h.shell("wm density "+layout[1]);
                EditProject project=fixture(context);
                preferences.edit().putString("last-project",project.id).putString("mode",layout[2]).putBoolean("ui-locked",false).putBoolean("reduced-motion",true).commit();
                try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                    h.waitLoaded(scene);
                    AtomicReference<Bitmap> appearance=new AtomicReference<>();
                    scene.onActivity(a->{assertEquals(project.id,a.project.id);assertTransport(a);appearance.set(draw(a.play));});
                    scene.onActivity(a->a.selectClip(0,false));h.inst.waitForIdleSync();
                    scene.onActivity(a->{assertTransport(a);assertSamePixels(appearance.get(),a.play);});
                    h.capture("v156-playback-"+layout[3]+"-selected");
                    for(String menu:new String[]{"Move & Transform","Blending & Opacity","Effects"}){
                        scene.onActivity(a->{a.panels.reset();a.panels.category(menu);});h.inst.waitForIdleSync();
                        scene.onActivity(a->{assertTransport(a);assertSamePixels(appearance.get(),a.play);});
                    }
                    scene.onActivity(a->{a.panels.reset();a.deselect();a.tab=1;a.renderInspector();});h.inst.waitForIdleSync();
                    scene.onActivity(a->{assertTransport(a);assertSamePixels(appearance.get(),a.play);a.fullscreenPreview=true;a.buildWorkspace();});h.inst.waitForIdleSync();
                    scene.onActivity(a->{assertTransport(a);assertSamePixels(appearance.get(),a.play);});
                    h.capture("v156-playback-"+layout[3]+"-fullscreen");
                    appearance.get().recycle();
                }
            }
        }finally{
            h.shell("wm size "+originalSize);h.shell("wm density "+originalDensity);
            preferences.edit().putString("mode",previousMode).putString("last-project",previousProject).putBoolean("ui-locked",previousLocked).putBoolean("reduced-motion",previousMotion).commit();
        }
    }

    private static EditProject fixture(Context context)throws Exception{
        File image=new File(context.getFilesDir(),"playback-button-fixture.png");
        Bitmap bitmap=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);bitmap.eraseColor(0xFF244366);
        try(FileOutputStream out=new FileOutputStream(image)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));}bitmap.recycle();
        EditProject project=new EditProject();project.name="Playback consistency QA";
        EditProject.Clip clip=new EditProject.Clip();clip.name="Playback fixture";clip.image=true;clip.uri=android.net.Uri.fromFile(image).toString();clip.outMs=clip.sourceDurationMs=4000;
        project.clips.add(clip);new ProjectStore(context).save(project);return project;
    }

    private static void assertTransport(EditorActivity a){
        PlaybackButton button=a.play;assertNotNull(button);assertTrue(button.isShown());
        assertEquals(a.dp(48),button.getWidth());assertEquals(a.dp(48),button.getHeight());
        assertTrue(button.hasOnClickListeners());assertTrue(button.isFocusable());
        int left=button.getLeft(),top=button.getTop(),width=button.getWidth(),height=button.getHeight();
        for(boolean playing:new boolean[]{true,false}){
            button.setPlaying(playing);assertEquals(playing?"Pause":"Play",button.getContentDescription());
            assertEquals(left,button.getLeft());assertEquals(top,button.getTop());assertEquals(width,button.getWidth());assertEquals(height,button.getHeight());
        }
    }

    private static Bitmap draw(View view){Bitmap pixels=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);view.draw(new Canvas(pixels));return pixels;}
    private static void assertSamePixels(Bitmap expected,PlaybackButton button){Bitmap actual=draw(button);assertTrue("Same circle and glyph in every menu",expected.sameAs(actual));actual.recycle();}
    private static void assertGlyphCentred(Bitmap pixels){
        double weight=0,x=0,y=0;
        for(int row=0;row<pixels.getHeight();row++)for(int column=0;column<pixels.getWidth();column++){
            int color=pixels.getPixel(column,row);
            // Only the pale solid glyph, excluding the dark fill and mint focus/ripple ring.
            if(Color.red(color)>200&&Color.green(color)>200&&Color.blue(color)>200){weight++;x+=column;y+=row;}
        }
        assertTrue("Both states render a visible glyph",weight>10);
        assertEquals("Glyph visual mass is horizontally centred",(pixels.getWidth()-1)/2d,x/weight,1d);
        assertEquals("Glyph visual mass is vertically centred",(pixels.getHeight()-1)/2d,y/weight,1d);
    }
}
