package com.blackice.bc1;

import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** v1.5.8 visual contract: tab title color must not replace native component styling. */
@RunWith(AndroidJUnit4.class)
public final class UiContinuationTest {
    @Test public void tabColorDoesNotReplaceExistingComponentStyle(){
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            TextView tab=new TextView(InstrumentationRegistry.getInstrumentation().getTargetContext());
            ColorDrawable background=new ColorDrawable(0xff0c1825);
            tab.setBackground(background);
            tab.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
            Typeface type=tab.getTypeface();
            tab.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            int gravity=tab.getGravity();
            tab.setPadding(9,5,13,7);tab.setTextSize(13);
            float size=tab.getTextSize();
            for(boolean selected:new boolean[]{false,true,false}){
                BlackIceTheme.styleTab(tab,selected);
                assertEquals(selected,tab.isSelected());
                assertEquals(BlackIceTheme.ACCENT,tab.getCurrentTextColor());
                assertSame("Existing v1.5.8 background is not replaced",background,tab.getBackground());
                assertSame("Existing typography is retained",type,tab.getTypeface());
                assertEquals(gravity,tab.getGravity());
                assertEquals(size,tab.getTextSize(),0f);
                assertEquals(9,tab.getPaddingLeft());assertEquals(5,tab.getPaddingTop());
                assertEquals(13,tab.getPaddingRight());assertEquals(7,tab.getPaddingBottom());
            }
            tab.setEnabled(false);assertEquals(BlackIceTheme.DISABLED,tab.getCurrentTextColor());
        });
    }
    @Test public void portraitMediaActionsKeepV158RoundedSurfaces()throws Exception{
        WorkspaceV2Test h=new WorkspaceV2Test();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);
            scene.onActivity(a->{
                PhoneActionView action=new PhoneActionView(a,"All","Grid",false,36,()->{});
                Typeface type=action.text.getTypeface();
                int gravity=action.text.getGravity();
                for(boolean selected:new boolean[]{false,true,false}){
                    action.active(a,selected);
                    assertEquals(selected,action.isSelected());
                    assertTrue("Keep v1.5.8 rounded painted button, not an underline-only tab",
                        action.text.getBackground() instanceof GradientDrawable);
                    GradientDrawable bg=(GradientDrawable)action.text.getBackground();
                    assertNotNull(bg.getColor());
                    assertEquals(selected?0xff103a35:BlackIceTheme.PRIMARY,bg.getColor().getDefaultColor());
                    assertSame(type,action.text.getTypeface());
                    assertEquals(gravity,action.text.getGravity());
                    assertEquals(BlackIceTheme.ACCENT,action.text.getCurrentTextColor());
                }
            });
        }
    }
}
