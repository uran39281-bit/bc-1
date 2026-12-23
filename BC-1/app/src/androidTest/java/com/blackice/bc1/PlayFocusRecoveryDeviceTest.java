package com.blackice.bc1;

import android.content.Context;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectStore;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Exercise Android task promotion on an already running singleTop editor. */
@RunWith(AndroidJUnit4.class)
public final class PlayFocusRecoveryDeviceTest {
    @Test public void promotingLiveEditorRetainsFocusedInstanceAndProject() throws Exception {
        WorkspaceV2Test h = new WorkspaceV2Test();
        Context context = h.inst.getTargetContext();
        try (ProjectFixtureScope fixtures = new ProjectFixtureScope(context, EditorActivity.PREFS,
                DynamicWorkspace.PREFS, ReleaseNotes.PREFS)) {
            EditProject project = fixtures.track(new EditProject());
            project.name = "Existing editor task";
            new ProjectStore(context).save(project);
            assertTrue(context.getSharedPreferences(ReleaseNotes.PREFS, 0).edit()
                    .putLong(ReleaseNotes.ACK, ReleaseNotes.versionCode(context)).commit());
            assertTrue(context.getSharedPreferences(EditorActivity.PREFS, 0).edit()
                    .putString("last-project", project.id).putString("mode", "PHONE").commit());
            try (ActivityScenario<EditorActivity> scene = ActivityScenario.launch(EditorActivity.class)) {
                h.waitPresented(scene);
                EditorActivity[] original = new EditorActivity[1];
                scene.onActivity(a -> {
                    assertEquals(project.id, a.project.id);
                    original[0] = a;
                });
                long start = SystemClock.elapsedRealtime();
                VisualMediaCase.promoteExistingEditor(h.inst, original[0]);
                assertTrue("Promotion must return within the focus budget",
                        SystemClock.elapsedRealtime() - start < 10000);
                h.waitPresented(scene);
                scene.onActivity(a -> {
                    assertSame("Promotion must preserve the scenario editor", original[0], a);
                    assertEquals(project.id, a.project.id);
                    assertTrue(a.hasWindowFocus() && a.getWindow().getDecorView().isShown());
                });
            }
        }
    }
}
