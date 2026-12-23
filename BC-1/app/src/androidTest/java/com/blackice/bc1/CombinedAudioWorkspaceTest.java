package com.blackice.bc1;

import android.net.Uri;
import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.*;
import java.io.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CombinedAudioWorkspaceTest {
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
