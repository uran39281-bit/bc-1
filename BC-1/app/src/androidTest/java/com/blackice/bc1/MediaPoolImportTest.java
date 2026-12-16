package com.blackice.bc1;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectStore;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Native lifecycle tests use the real importer; a test-only queue barrier controls its start. */
@RunWith(AndroidJUnit4.class)
public class MediaPoolImportTest {
    private final WorkspaceV2Test h=new WorkspaceV2Test();
    private final Context context=h.inst.getTargetContext();

    @Test public void confirmedBatchSurvivesActivityReplacementAndCommitsExactlyOnce()throws Exception{
        File first=image("retained-import-amber.png",0xFFD59A54),second=image("retained-import-blue.png",0xFF347FA0);
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS)){
            EditProject project=project(fixtures,"Retained import QC");
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class);
                CopyBarrier barrier=new CopyBarrier()){
                h.waitLoaded(scene);AtomicReference<EditorActivity> original=new AtomicReference<>();
                scene.onActivity(a->{
                    original.set(a);ReleaseNotes.dismiss(a);stage(a,first,second);a.mediaImportWindow.confirm();
                    assertTrue(a.importing);assertTrue(a.mediaImportWindow.submitting);assertTrue(MediaPoolImport.pending(project.id));
                    assertEquals(0,a.project.library.size());assertEquals(0,a.undo.size());
                });
                scene.recreate();h.waitLoaded(scene);
                scene.onActivity(a->{
                    assertNotSame("A replacement Activity owns the same confirmed batch",original.get(),a);
                    assertTrue(MediaPoolImport.pending(project.id));assertTrue(a.importing);assertTrue(a.mediaImportWindow.submitting);
                    assertEquals(2,a.mediaImportWindow.selection.size());assertEquals(0,a.project.library.size());
                    a.mediaImportWindow.confirm(); // Busy state must reject duplicate submission.
                });
                barrier.release();waitImport(scene);
                scene.onActivity(a->{
                    assertEquals(a.message,2,a.project.library.size());assertEquals(1,a.undo.size());
                    assertEquals(0,a.redo.size());assertEquals(0,a.mediaImportWindow.selection.size());
                    assertFalse(MediaPoolImport.pending(project.id));assertTimelineEmpty(a);
                    a.undo(false);assertTrue(a.project.library.isEmpty());a.undo(true);
                    assertEquals("Redo restores the existing copies without importing again",2,a.project.library.size());
                    for(EditProject.Clip item:a.project.library)assertTrue(new File(Uri.parse(item.uri).getPath()).isFile());
                });
                scene.recreate();h.waitLoaded(scene);
                scene.onActivity(a->{assertEquals(2,a.project.library.size());assertFalse(a.importing);assertTimelineEmpty(a);});
            }
        }finally{first.delete();second.delete();}
    }

    @Test public void optionalTimelineAppendPreservesOrderWithOneUndo()throws Exception{
        File first=image("sequence-first.png",0xFF1155BB),second=image("sequence-second.png",0xFF22AA77);
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS)){
            project(fixtures,"Append selection QC");
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);scene.onActivity(a->{ReleaseNotes.dismiss(a);stage(a,first,second);});
                h.inst.waitForIdleSync();
                scene.onActivity(a->{
                    assertFalse(a.mediaImportWindow.append.isChecked());
                    a.mediaImportWindow.append.performClick();assertTrue(a.mediaImportWindow.appendToTimeline);
                    assertTimelineEmpty(a);a.mediaImportWindow.confirm();
                });
                waitImport(scene);
                scene.onActivity(a->{
                    assertEquals(2,a.project.library.size());assertEquals(2,a.project.clips.size());
                    assertEquals(a.project.library.get(0).uri,a.project.clips.get(0).uri);
                    assertEquals(a.project.library.get(1).uri,a.project.clips.get(1).uri);
                    assertEquals(a.project.placements().get(0).endMs,a.project.placements().get(1).startMs);
                    assertFalse(a.mediaImportWindow.appendToTimeline);
                    assertEquals(1,a.undo.size());a.undo(false);assertTimelineEmpty(a);assertTrue(a.project.library.isEmpty());
                });
            }
        }finally{first.delete();second.delete();}
    }

    @Test public void resultReceiptReconcilesAnOlderSavedDraftWithoutRepeatingTheImport()throws Exception{
        File source=image("saved-draft-import.png",0xFF4D8A68);
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS)){
            project(fixtures,"Saved import draft QC");Bundle saved=new Bundle();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class);
                CopyBarrier barrier=new CopyBarrier()){
                h.waitLoaded(scene);
                scene.onActivity(a->{
                    ReleaseNotes.dismiss(a);stage(a,source);a.mediaImportWindow.confirm();
                    a.mediaImportWindow.save(saved);MediaPoolImport.save(a,saved);
                    assertNotNull("Saved draft identifies its confirmed batch",saved.getString("confirmed-pool-import"));
                });
                barrier.release();waitImport(scene);
                // Android can save the draft, let the batch finish, then replace the Activity.
                // Restore that exact stale draft and its token to exercise receipt-only recovery.
                scene.onActivity(a->{
                    assertEquals(1,a.project.library.size());assertEquals(0,a.mediaImportWindow.selection.size());
                    String imported=a.project.library.get(0).uri;int undo=a.undo.size();
                    a.mediaImportWindow.restore(saved);assertEquals(1,a.mediaImportWindow.selection.size());
                    a.restoredPoolImport=saved.getString("confirmed-pool-import");MediaPoolImport.attach(a);
                    assertEquals("Completed sources are removed from the restored draft",0,a.mediaImportWindow.selection.size());
                    assertFalse(a.mediaImportWindow.restoreOpen);assertFalse(a.importing);
                    assertEquals(1,a.project.library.size());assertEquals(imported,a.project.library.get(0).uri);assertEquals(undo,a.undo.size());
                    MediaPoolImport.attach(a);assertEquals("The receipt is idempotent",1,a.project.library.size());assertTimelineEmpty(a);
                });
            }
        }finally{source.delete();}
    }

    @Test public void partialFailureKeepsOnlyFailedSourcesAndRetryPreservesRedo()throws Exception{
        File source=image("partial-import.png",0xFF8C639A),missing=new File(context.getCacheDir(),"missing-import-"+System.nanoTime()+".png");
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS)){
            project(fixtures,"Partial import QC");
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);scene.onActivity(a->{ReleaseNotes.dismiss(a);stage(a,source,missing);a.mediaImportWindow.confirm();});waitImport(scene);
                scene.onActivity(a->{
                    assertEquals(a.message,1,a.project.library.size());assertEquals(1,a.undo.size());assertTimelineEmpty(a);
                    assertEquals(1,a.mediaImportWindow.selection.size());assertTrue(a.mediaImportWindow.selection.contains(Uri.fromFile(missing).toString()));
                    assertFalse(a.mediaImportWindow.selection.contains(Uri.fromFile(source).toString()));
                    assertTrue(a.mediaImportWindow.showing());a.undo(false);assertEquals(0,a.undo.size());assertEquals(1,a.redo.size());
                    a.mediaImportWindow.confirm();
                });
                waitImport(scene);
                scene.onActivity(a->{
                    assertTrue("A failed retry must not change the project",a.project.library.isEmpty());assertEquals(0,a.undo.size());
                    assertEquals("A failed retry must not clear redo",1,a.redo.size());assertEquals(1,a.mediaImportWindow.selection.size());
                    a.undo(true);assertEquals(1,a.project.library.size());assertTimelineEmpty(a);
                });
            }
        }finally{source.delete();}
    }

    private EditProject project(ProjectFixtureScope fixtures,String name)throws Exception{
        EditProject project=fixtures.track(new EditProject());project.name=name;new ProjectStore(context).save(project);
        context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id).putString("mode","PHONE")
            .putBoolean("ui-locked",false).putBoolean("reduced-motion",true).commit();return project;
    }
    private static void stage(EditorActivity a,File...files){
        a.openMediaBrowser();
        for(File file:files)assertTrue(a.mediaImportWindow.selection.add(Uri.fromFile(file).toString(),file.getName(),"Image"));
    }
    private File image(String name,int color)throws Exception{
        File file=new File(context.getCacheDir(),name);Bitmap bitmap=Bitmap.createBitmap(160,90,Bitmap.Config.ARGB_8888);bitmap.eraseColor(color);
        try(FileOutputStream out=new FileOutputStream(file)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));}
        finally{bitmap.recycle();}return file;
    }
    private void waitImport(ActivityScenario<EditorActivity> scene)throws Exception{
        AtomicBoolean done=new AtomicBoolean();long end=SystemClock.elapsedRealtime()+20000;
        while(!done.get()&&SystemClock.elapsedRealtime()<end){scene.onActivity(a->done.set(!a.importing&&!a.mediaImportWindow.submitting));Thread.sleep(50);}
        assertTrue("Confirmed import completes",done.get());h.inst.waitForIdleSync();
    }
    private static void assertTimelineEmpty(EditorActivity a){assertTrue(a.project.clips.isEmpty());assertTrue(a.project.overlays.isEmpty());assertNull(a.project.music);}

    /** Block the existing worker before it begins, without production sleeps or test hooks. */
    private static final class CopyBarrier implements AutoCloseable {
        private final CountDownLatch release=new CountDownLatch(1);
        private final Future<?> future;
        CopyBarrier()throws Exception{
            Field field=MediaPoolImport.class.getDeclaredField("COPIER");field.setAccessible(true);
            ExecutorService copier=(ExecutorService)field.get(null);CountDownLatch entered=new CountDownLatch(1);
            future=copier.submit(()->{entered.countDown();try{if(!release.await(30,TimeUnit.SECONDS))throw new AssertionError("Import barrier timed out");}
                catch(InterruptedException error){Thread.currentThread().interrupt();throw new AssertionError(error);}});
            assertTrue("Importer queue barrier is active",entered.await(10,TimeUnit.SECONDS));
        }
        void release(){release.countDown();}
        @Override public void close()throws Exception{release();future.get(10,TimeUnit.SECONDS);}
    }
}
