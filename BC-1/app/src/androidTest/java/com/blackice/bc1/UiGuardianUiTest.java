package com.blackice.bc1;

import android.app.AlertDialog;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Real native hierarchy checks; intentional synthetic errors never enter the editor document. */
@RunWith(AndroidJUnit4.class)
public class UiGuardianUiTest {
    @Test public void catalogContractDetectsAndRetestsColorAlignmentAndClipping()throws Exception{
        WorkspaceV2Test h=new WorkspaceV2Test();
        AtomicReference<LinearLayout> root=new AtomicReference<>();
        AtomicReference<AlertDialog> dialog=new AtomicReference<>();
        AtomicReference<TextView> title=new AtomicReference<>(),name=new AtomicReference<>();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);
            scene.onActivity(a->{
                LinearLayout container=a.column();
                TextView heading=a.label("PRIVATE-CATALOG-FIXTURE",14,0xffff0000,true);
                heading.setTag("effect-catalog-title");heading.setSingleLine(true);heading.setEllipsize(null);
                container.addView(heading,new LinearLayout.LayoutParams(a.dp(50),a.dp(10)));
                TextView label=a.label("PRIVATE-EFFECT-FIXTURE",12,BlackIceTheme.TEXT,false);
                label.setTag("effect-name");label.setSingleLine(true);label.setEllipsize(null);label.setGravity(Gravity.START);
                container.addView(label,new LinearLayout.LayoutParams(a.dp(50),a.dp(10)));
                root.set(container);title.set(heading);name.set(label);
                dialog.set(new AlertDialog.Builder(a).setView(container).create());dialog.get().show();
            });
            h.inst.waitForIdleSync();
            scene.onActivity(a->{
                String report=UiGuardian.scanCatalog(root.get()).summary();
                assertTrue(report,report.contains("color differs"));
                assertTrue(report,report.contains("clipped vertically"));
                assertTrue(report,report.contains("clipped horizontally"));
                assertTrue(report,report.contains("not horizontally centered"));
                assertFalse("Diagnostics cannot contain private labels",report.contains("PRIVATE"));
                title.get().setTextColor(BlackIceTheme.ACCENT);
                title.get().setSingleLine(false);title.get().setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
                name.get().setGravity(Gravity.CENTER);name.get().setSingleLine(false);
                name.get().setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
            });
            h.inst.waitForIdleSync();
            scene.onActivity(a->{
                UiGuardian.Report corrected=UiGuardian.scanCatalog(root.get());
                assertEquals("The corrected native views must be rescanned: "+corrected.summary(),0,corrected.issues);
                dialog.get().dismiss();
            });
        }
    }
    @Test public void scansOverlapsAndSpacingWithoutCollectingPrivateLabels()throws Exception{
        WorkspaceV2Test h=new WorkspaceV2Test();
        AtomicReference<LinearLayout> root=new AtomicReference<>();
        AtomicReference<AlertDialog> dialog=new AtomicReference<>();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);
            scene.onActivity(a->{
                LinearLayout container=a.column();
                LinearLayout overlap=a.row(),tight=a.row();
                for(int i=0;i<2;i++){
                    TextView action=a.button("PRIVATE-FIXTURE-LABEL",v->{});
                    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(a.dp(52),a.dp(48));
                    if(i==1)lp.leftMargin=-a.dp(12);
                    overlap.addView(action,lp);
                    TextView next=a.button("PRIVATE-FIXTURE-LABEL",v->{});
                    tight.addView(next,new LinearLayout.LayoutParams(a.dp(52),a.dp(48)));
                }
                container.addView(overlap);container.addView(tight);
                TextView undersized=a.button("PRIVATE-FIXTURE-LABEL",v->{});
                container.addView(undersized,new LinearLayout.LayoutParams(a.dp(36),a.dp(32)));
                root.set(container);
                dialog.set(new AlertDialog.Builder(a).setView(container).create());
                dialog.get().show();
            });
            h.inst.waitForIdleSync();
            scene.onActivity(a->{
                assertTrue(root.get().getWidth()>0&&root.get().getHeight()>0);
                UiGuardian.Report report=UiGuardian.scan(root.get());
                String summary=report.summary();
                assertTrue(summary,summary.contains("Overlapping sibling bounds"));
                assertTrue(summary,summary.contains("Tight action spacing"));
                assertTrue(summary,summary.contains("Small touch target"));
                assertFalse("Reports must not include view text",summary.contains("PRIVATE-FIXTURE-LABEL"));
                assertTrue(report.nodes>=6);
                dialog.get().dismiss();
            });
        }
    }
}
