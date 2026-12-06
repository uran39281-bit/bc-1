package com.blackice.bc1;

import android.app.AlertDialog;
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
