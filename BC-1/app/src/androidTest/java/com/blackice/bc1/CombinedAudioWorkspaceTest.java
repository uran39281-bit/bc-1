package com.blackice.bc1;

import android.net.Uri;
import android.view.View;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.*;
import com.blackice.bc1.menu.RulerView;
import java.io.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CombinedAudioWorkspaceTest {
    @Test public void phoneAudioAndLayerCardsKeepRulersAndVerticalAccess() throws Exception {
        WorkspaceV2Test h = new WorkspaceV2Test();
        android.content.Context context = h.inst.getTargetContext();
        String size = h.override(h.shell("wm size")), density = h.override(h.shell("wm density"));
        File source = File.createTempFile("phone-tools-", ".mp4", context.getFilesDir());
        File imported = null;
        try (ProjectFixtureScope fixtures = new ProjectFixtureScope(context, EditorActivity.PREFS,
                DynamicWorkspace.PREFS, ReleaseNotes.PREFS)) {
            try (InputStream in = h.inst.getContext().getAssets().open("numbered.mp4");
                 OutputStream out = new FileOutputStream(source)) { in.transferTo(out); }
            EditProject project = fixtures.track(new EditProject());
            EditProject.Clip clip = new MediaImporter(context).importClip(Uri.fromFile(source), false);
            imported = new File(Uri.parse(clip.uri).getPath());
            project.clips.add(clip);
            new ProjectStore(context).save(project);
            assertTrue(context.getSharedPreferences(ReleaseNotes.PREFS, 0).edit()
                    .putLong(ReleaseNotes.ACK, ReleaseNotes.versionCode(context)).commit());
            assertTrue(context.getSharedPreferences(EditorActivity.PREFS, 0).edit()
                    .putString("last-project", project.id).putString("mode", "AUTO").putBoolean("ui-locked", false).commit());
            h.shell("wm size 824x1784");
            h.shell("wm density 320");
            try (ActivityScenario<EditorActivity> scene = ActivityScenario.launch(EditorActivity.class)) {
                h.waitLoaded(scene);
                scene.onActivity(a -> {
                    assertTrue(a.portraitPhone());
                    assertEquals(project.id, a.project.id);
                    a.selectClip(0, false);
                    a.panels.reset();
                    a.renderInspector();
                    assertTrue(WorkspaceV2Test.described(a.inspector, "Media Settings: Audio").performClick());
                });
                awaitCards(scene, "Reset Audio Settings");
                scene.onActivity(a -> {
                    assertTrue(WorkspaceV2Test.described(a.inspector, "Volume %") instanceof RulerView);
                    assertCards(a, 2, "Speech to Text", "Mute", "Noise reduction", "Equalizer",
                            "Loudness normalization", "Record voice-over", "Detect beats", "Find silence",
                            "Music ducking", "Audio visualizer",
                            "Keep pitch in ICE Lite · " + (a.clip().audio.preservePitch ? "On" : "Off"),
                            "Extract Audio", "Reset Audio Settings");
                    assertTrue(a.phoneDrawer.canScrollVertically(1));
                    a.phoneDrawer.scrollTo(0, a.inspector.getHeight());
                    android.graphics.Rect visible = new android.graphics.Rect();
                    TextView reset = WorkspaceV2Test.text(a.inspector, "Reset Audio Settings");
                    assertTrue(reset.getGlobalVisibleRect(visible));
                    assertEquals(reset.getHeight(), visible.height());
                    a.panels.back();
                    assertTrue(WorkspaceV2Test.described(a.inspector, "Media Settings: Layer Tools").performClick());
                });
                awaitCards(scene, "Joint Movement");
                scene.onActivity(a -> {
                    assertTrue(WorkspaceV2Test.described(a.inspector, "Speed ×") instanceof RulerView);
                    assertCards(a, 3, "Speed", "Reverse", "Screenshot", "Joint Movement", "Copy style");
                    int undo = a.undo.size();
                    for (String label : new String[]{"Reverse", "Screenshot", "Joint Movement", "Copy style", "Speed"}) {
                        assertTrue(WorkspaceV2Test.described(a.inspector, label + " tab").performClick());
                        assertNotNull(WorkspaceV2Test.described(a.inspector, label + ", selected tab"));
                    }
                    assertEquals(undo, a.undo.size());
                });
            }
        } finally {
            if (imported != null) imported.delete();
            source.delete();
            h.shell("wm size " + size);
            h.shell("wm density " + density);
        }
    }

    private static void awaitCards(ActivityScenario<EditorActivity> scene, String name) throws Exception {
        CountDownLatch drawn = new CountDownLatch(1);
        scene.onActivity(a -> {
            View card = WorkspaceV2Test.text(a.inspector, name);
            assertNotNull(name, card);
            if (card.isLaidOut() && !card.isLayoutRequested()) drawn.countDown();
            else card.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> drawn.countDown());
        });
        assertTrue(name + " must be laid out", drawn.await(5, TimeUnit.SECONDS));
    }

    private static void assertCards(EditorActivity a, int columns, String... labels) {
        assertSame(a.phoneDrawer, a.inspector.getParent());
        TextView first = WorkspaceV2Test.text(a.inspector, labels[0]);
        assertNotNull(first);
        int[] x = new int[columns], position = new int[2];
        int rowTop = 0;
        for (int i = 0; i < labels.length; i++) {
            TextView card = WorkspaceV2Test.text(a.inspector, labels[i]);
            assertNotNull(labels[i], card);
            assertTrue(labels[i], card.isShown() && card.isEnabled() && card.isClickable());
            assertNotNull(labels[i], card.getCompoundDrawables()[1]);
            assertTrue(labels[i], card.getHeight() >= a.dp(48));
            assertEquals(labels[i], first.getHeight(), card.getHeight());
            assertTrue(labels[i], Math.abs(first.getWidth() - card.getWidth()) <= 1);
            android.text.Layout text = card.getLayout();
            assertNotNull(labels[i], text);
            assertEquals(labels[i], labels[i].length(), text.getLineEnd(text.getLineCount() - 1));
            assertTrue(labels[i], text.getHeight() <= card.getHeight()
                    - card.getCompoundPaddingTop() - card.getCompoundPaddingBottom() + 1);
            for (int line = 0; line < text.getLineCount(); line++)
                assertEquals(labels[i], 0, text.getEllipsisCount(line));
            card.getLocationOnScreen(position);
            int column = i % columns;
            if (column == 0) {
                if (i > 0) assertTrue(labels[i], position[1] >= rowTop + first.getHeight());
                rowTop = position[1];
            } else {
                assertEquals(labels[i], rowTop, position[1]);
                assertTrue(labels[i], position[0] >= x[column - 1] + first.getWidth());
            }
            if (i < columns) x[column] = position[0];
            else assertEquals(labels[i], x[column], position[0]);
        }
    }

    @Test public void visualizerSourceDeletionIsAtomicAndUndoRestoresTheLink() throws Exception {
        WorkspaceV2Test h=new WorkspaceV2Test();
        android.content.Context context=h.inst.getTargetContext();
        File source=File.createTempFile("visualizer-delete-", ".mp4", context.getFilesDir());
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,
                DynamicWorkspace.PREFS,ReleaseNotes.PREFS)){
            try(InputStream in=h.inst.getContext().getAssets().open("red.mp4");
                OutputStream out=new FileOutputStream(source)){in.transferTo(out);}
            EditProject project=fixtures.track(new EditProject());
            EditProject.Clip clip=new MediaImporter(context).importClip(Uri.fromFile(source),false);
            project.clips.add(clip);
            EditProject.Overlay visualizer=AudioVisualizer.create(clip.id,0,clip.durationMs(),EditorActivity.CYAN);
            project.overlays.add(visualizer);
            new ProjectStore(context).save(project);
            assertTrue(context.getSharedPreferences(ReleaseNotes.PREFS,0).edit()
                    .putLong(ReleaseNotes.ACK,ReleaseNotes.versionCode(context)).commit());
            assertTrue(context.getSharedPreferences(EditorActivity.PREFS,0).edit()
                    .putString("last-project",project.id).putBoolean("ui-locked",false).commit());
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);
                scene.onActivity(a->{
                    assertEquals(project.id,a.project.id);
                    a.selectClip(0,false);
                    int before=a.undo.size();
                    a.deleteSelection();
                    assertEquals(before,a.undo.size());
                    assertEquals(0,a.selected);
                    assertEquals(clip.id,a.project.clips.get(0).id);
                    assertEquals(visualizer.id,a.project.overlays.get(0).id);
                    assertEquals(clip.id,a.project.overlays.get(0).visualizerClipId);
                    a.toggleMulti(-1,0);
                    a.deleteSelection();
                    assertTrue(a.project.clips.isEmpty());
                    assertTrue(a.project.overlays.isEmpty());
                    assertEquals(before+1,a.undo.size());
                    a.undo(false);
                    assertEquals(clip.id,a.project.clips.get(0).id);
                    assertEquals(visualizer.id,a.project.overlays.get(0).id);
                    assertEquals(clip.id,a.project.overlays.get(0).visualizerClipId);
                    assertTrue(PreviewProxy.required(a.project));
                });
            }
        }finally{source.delete();}
    }

    @Test public void audioAndCaptionsRemainReachableInBothWorkspaces()throws Exception{
        WorkspaceV2Test h=new WorkspaceV2Test();android.content.Context context=h.inst.getTargetContext();
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        File source=new File(context.getFilesDir(),"combined-audio-test.mp4");
        try(InputStream in=h.inst.getContext().getAssets().open("red.mp4");OutputStream out=new FileOutputStream(source)){in.transferTo(out);}
        EditProject project=new EditProject();project.name="Audio and workspace integration";
        EditProject.Clip clip=new MediaImporter(context).importClip(Uri.fromFile(source),false);clip.fadeInMs=200;clip.motion.put(Motion.VOLUME,new Motion.Key(0,.5f));project.clips.add(clip);project.addLandmark(500);
        new ProjectStore(context).save(project);
        context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id).putString("mode","AUTO").putBoolean("ui-locked",false).commit();
        try{for(boolean wide:new boolean[]{true,false}){
            h.shell("wm size "+(wide?"1920x1080":"1080x1920"));h.shell("wm density "+(wide?"160":"320"));
            try(ActivityScenario<EditorActivity> scenario=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scenario);
                scenario.onActivity(a->{a.selectClip(0,false);View audio=WorkspaceV2Test.described(a.inspector,"Media Settings: Audio");assertNotNull(audio);audio.performClick();
                    for(String name:new String[]{"Noise reduction","Equalizer","Loudness normalization","Record voice-over","Detect beats","Find silence","Music ducking","Audio visualizer"}){View button=WorkspaceV2Test.text(a.inspector,name);assertNotNull(button);assertTrue(button.isEnabled());}
                    assertNull(WorkspaceV2Test.text(a.inspector,"Fade In"));assertNull(WorkspaceV2Test.text(a.inspector,"Fade Out"));assertNull(WorkspaceV2Test.text(a.inspector,"Audio visualizer temporarily disabled"));
                    assertEquals(1,a.project.landmarks.size());assertEquals(1,a.clip().motion.curves.get(Motion.VOLUME).size());assertEquals(200,a.clip().fadeInMs);
                });Thread.sleep(400);h.capture(wide?"combined-landscape-audio":"combined-portrait-audio");
                scenario.onActivity(a->{a.selectClip(0,false);View visualizer=WorkspaceV2Test.text(a.inspector,"Audio visualizer");
                    if(visualizer==null){View settings=WorkspaceV2Test.described(a.inspector,"Media Settings: Audio");assertNotNull(settings);settings.performClick();visualizer=WorkspaceV2Test.text(a.inspector,"Audio visualizer");}
                    assertNotNull(visualizer);visualizer.performClick();assertEquals(1,a.project.overlays.size());EditProject.Overlay layer=a.project.overlays.get(0);
                    assertEquals(a.project.clips.get(0).id,layer.visualizerClipId);assertEquals(0f,layer.y,0);assertEquals(1f,layer.scale,0);assertTrue(PreviewProxy.required(a.project));});
                scenario.onActivity(a->{a.selectClip(0,false);WorkspaceV2Test.described(a.inspector,"Media Settings: Audio").performClick();WorkspaceV2Test.text(a.inspector,"Equalizer").performClick();});Thread.sleep(400);h.capture(wide?"combined-landscape-eq":"combined-portrait-eq");WorkflowControlsTest.click(h,"Cancel");
                scenario.onActivity(CaptionPanel::show);Thread.sleep(400);h.capture(wide?"combined-landscape-captions":"combined-portrait-captions");WorkflowControlsTest.click(h,"Close");
            }
        }}finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }
}
