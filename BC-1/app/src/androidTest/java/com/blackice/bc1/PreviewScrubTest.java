package com.blackice.bc1;

import android.app.Instrumentation;
import android.net.Uri;
import android.os.SystemClock;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.blackice.bc1.editor.*;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Fast paused scrubbing (the ICE Lite live preview) must end on the last position and never leave the preview broken. */
@RunWith(AndroidJUnit4.class)
public class PreviewScrubTest {
    private final Instrumentation inst = InstrumentationRegistry.getInstrumentation();
    private final AtomicReference<EditorActivity> activeActivity = new AtomicReference<>();

    private String fixture(String name) throws Exception {
        File file = new File(inst.getTargetContext().getFilesDir(), name);
        try (InputStream in = inst.getContext().getAssets().open(name); OutputStream out = new FileOutputStream(file)) {
            byte[] bytes = new byte[8192]; int n;
            while ((n = in.read(bytes)) != -1) out.write(bytes, 0, n);
        }
        return Uri.fromFile(file).toString();
    }

    private void waitFor(ActivityScenario<EditorActivity> scenario, java.util.function.Predicate<EditorActivity> condition, long timeoutMs, String what) throws Exception {
        AtomicBoolean ok = new AtomicBoolean();
        long deadline = SystemClock.elapsedRealtime() + timeoutMs;
        while (!ok.get() && SystemClock.elapsedRealtime() < deadline) {
            // ActivityScenario waits for UI idleness, which can arrive only after short playback ends.
            inst.runOnMainSync(() -> ok.set(condition.test(activeActivity.get())));
            if (!ok.get()) Thread.sleep(50);
        }
        // On failure, report the preview's own state so the cause is visible without a device.
        java.util.concurrent.atomic.AtomicReference<String> state = new java.util.concurrent.atomic.AtomicReference<>("");
        if (!ok.get()) scenario.onActivity(a -> state.set(a.previewDebug()));
        assertTrue("Timed out waiting for " + what + " • " + state.get(), ok.get());
    }

    @Test public void fastScrubbingKeepsTheLivePreviewWorking() throws Exception {
        EditProject p = new EditProject(); p.name = "Scrub QA";
        EditProject.Clip c = new MediaImporter(inst.getTargetContext()).importClip(Uri.parse(fixture("red.mp4")), false);
        c.name = "red"; p.clips.add(c);
        new ProjectStore(inst.getTargetContext()).save(p);
        inst.getTargetContext().getSharedPreferences(EditorActivity.PREFS, 0).edit().putString("last-project", p.id).putBoolean("ui-locked", false).commit();
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(EditorActivity.class)) {
            scenario.onActivity(activeActivity::set);
            waitFor(scenario, a -> !a.loading && a.live != null && a.live.lastFrameMs() >= 0, 20_000, "the live preview's first frame");
            long duration = p.durationMs();
            // About 400 seeks in 2 seconds, sweeping back and forth like a fast finger on the timeline.
            long last = 0;
            for (int i = 0; i < 400; i++) {
                long target = Math.round((Math.sin(i / 9.0) * .5 + .5) * (duration - 1));
                last = target;
                scenario.onActivity(a -> a.seek(target));
                Thread.sleep(5);
            }
            final long expected = last;
            android.util.Log.i(EditorActivity.PREVIEW_LOG, "test: last scrub target " + expected);
            waitFor(scenario, a -> a.player == null && a.live.lastFrameMs() == Math.min(expected, a.project.durationMs())
                    && a.live.lastError() == null, 15_000, "the preview to settle on the last scrub position");
            scenario.onActivity(a -> assertEquals("Paused scrubbing never starts a player", null, a.player));
            AtomicReference<String> hint = new AtomicReference<>();
            scenario.onActivity(a -> { TextView v = a.emptyPreview; hint.set(v != null && v.getVisibility() == android.view.View.VISIBLE ? v.getText().toString() : ""); });
            assertFalse("Preview left broken: " + hint.get(), hint.get().contains("unavailable"));
        }
    }
    /** Exercise the visible line through the real timeline gesture handler, including player handoff. */
    @Test public void scrollingUnderCenteredPlayheadShowsPixelsWithoutPressingPlay() throws Exception {
        EditProject p=new EditProject();p.name="Visible playhead QA";
        for(String name:new String[]{"red.mp4","blue.mp4"})p.clips.add(new MediaImporter(inst.getTargetContext()).importClip(Uri.parse(fixture(name)),false));
        new ProjectStore(inst.getTargetContext()).save(p);
        inst.getTargetContext().getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",p.id).putString("mode","PHONE").putBoolean("ui-locked",false).commit();
        try(ActivityScenario<EditorActivity> scenario=ActivityScenario.launch(EditorActivity.class)){
            scenario.onActivity(activeActivity::set);
            waitFor(scenario,a->!a.loading&&a.project.id.equals(p.id),15000,"requested project");
            scenario.onActivity(a->a.seek(1000));waitForPixels(scenario,1000,false);
            scenario.onActivity(a->{int history=a.undo.size();long firstStart=a.project.placements().get(0).startMs,secondStart=a.project.placements().get(1).startMs;dragTimeline(a,4000);assertEquals(4000,a.project.playheadMs,2);assertEquals("Scrub does not edit clips",history,a.undo.size());assertEquals(2,a.project.clips.size());assertEquals(firstStart,a.project.placements().get(0).startMs);assertEquals(secondStart,a.project.placements().get(1).startMs);});
            waitForPixels(scenario,4000,true);
            inst.runOnMainSync(()->activeActivity.get().togglePlay());
            waitFor(scenario,a->a.player!=null&&a.player.isPlaying(),60000,"actual playback");
            inst.runOnMainSync(()->{EditorActivity a=activeActivity.get();a.pausePlayback();a.seek(4000);});waitForPixels(scenario,4000,true);
            scenario.onActivity(a->dragTimeline(a,1000));waitForPixels(scenario,1000,false);
            scenario.onActivity(a->{long time=a.project.playheadMs;float scale=a.timeline.timelineScale();a.zoomTimeline(1.5f,10);assertEquals("Zoom preserves current time",time,a.project.playheadMs);assertTrue(a.timeline.timelineScale()>scale);assertEquals(a.timeline.viewport()/2f,a.timeline.x(time)-a.timelineScroll.getScrollX(),1f);a.fitTimeline();assertEquals(time,a.project.playheadMs);assertTrue("Fit keeps the beginning outside the pinned header",a.timeline.x(0)-a.timelineScroll.getScrollX()>=a.timeline.headerWidth());assertTrue("Fit keeps the end visible",a.timeline.x(a.project.durationMs())-a.timelineScroll.getScrollX()<=a.timeline.viewport());assertNull("Scrubbing stays paused",a.player);assertEquals(android.view.View.INVISIBLE,a.surface.getVisibility());});
        }finally{inst.getTargetContext().getSharedPreferences(EditorActivity.PREFS,0).edit().putString("mode","AUTO").commit();}
    }
    private void dragTimeline(EditorActivity a,long target){
        float y=a.timeline.rowTopOfTrack(0)+a.dp(26),from=a.timeline.pad()+a.dp(20);
        float to=from-(target-a.project.playheadMs)/1000f*a.timeline.timelineScale();
        long now=SystemClock.uptimeMillis();
        int[] actions={android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_MOVE,android.view.MotionEvent.ACTION_UP};
        for(int i=0;i<3;i++){android.view.MotionEvent e=android.view.MotionEvent.obtain(now,now+i*40,actions[i],i==0?from:to,y,0);a.timelineScroll.dispatchTouchEvent(e);e.recycle();}
        assertEquals("Playhead stays centered while the timeline moves",a.timeline.viewport()/2f,a.timeline.x(a.project.playheadMs)-a.timelineScroll.getScrollX(),1f);
    }

    private void waitForPixels(ActivityScenario<EditorActivity> scenario,long expected,boolean blue)throws Exception{
        waitFor(scenario,a->{if(a.live.lastFrameMs()!=expected||a.liveView.getVisibility()!=android.view.View.VISIBLE)return false;
            android.graphics.Bitmap frame=a.liveView.getBitmap();if(frame==null)return false;
            int pixel=frame.getPixel(frame.getWidth()/3,frame.getHeight()/3);frame.recycle();
            return blue?android.graphics.Color.blue(pixel)>150&&android.graphics.Color.red(pixel)<100:android.graphics.Color.red(pixel)>150&&android.graphics.Color.blue(pixel)<100;
        },30000,"visible "+(blue?"blue":"red")+" video frame at "+expected);
        // Also sample the actual screen: a correct off-screen texture alone must not pass.
        inst.waitForIdleSync();int[] point=new int[2];scenario.onActivity(a->{a.liveView.getLocationOnScreen(point);point[0]+=a.liveView.getWidth()/3;point[1]+=a.liveView.getHeight()/3;});
        // Texture readback can precede SurfaceFlinger's next displayed frame. Wait for the actual
        // screen too, retaining the pixel assertion (not merely a successful offscreen render).
        long deadline=SystemClock.elapsedRealtime()+5000;int pixel=0;boolean displayed=false;
        do{android.graphics.Bitmap screen=inst.getUiAutomation().takeScreenshot();assertNotNull(screen);pixel=screen.getPixel(point[0],point[1]);
            displayed=blue?android.graphics.Color.blue(pixel)>150&&android.graphics.Color.red(pixel)<100:android.graphics.Color.red(pixel)>150&&android.graphics.Color.blue(pixel)<100;
            if(!displayed&&SystemClock.elapsedRealtime()>=deadline){java.io.File qa=new java.io.File(inst.getTargetContext().getFilesDir(),"qa");qa.mkdirs();try(java.io.OutputStream out=new java.io.FileOutputStream(new java.io.File(qa,"scrub-screen-failure.png"))){screen.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}}
            screen.recycle();if(!displayed)Thread.sleep(50);
        }while(!displayed&&SystemClock.elapsedRealtime()<deadline);
        assertTrue("Rendered video must be visible on screen at "+expected+"; pixel="+Integer.toHexString(pixel),displayed);
    }


    /** Verify the visible playing SurfaceView, not just the paused renderer or a prepared file. */
    @Test public void playButtonShowsAnimatedOpacityOnImage()throws Exception{
        EditProject p=new EditProject();p.name="Opacity playback QA";p.previewHeight=360;p.frameRate=30;
        File source=new File(inst.getTargetContext().getFilesDir(),"opacity-ui-"+p.id+".png");
        android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(160,90,android.graphics.Bitmap.Config.ARGB_8888);
        image.eraseColor(0xFFFFFFFF);
        try(OutputStream out=new FileOutputStream(source)){image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}finally{image.recycle();}
        EditProject.Clip c=new EditProject.Clip();c.name="Opacity test";c.image=true;c.uri=Uri.fromFile(source).toString();
        c.sourceDurationMs=600000;c.outMs=6743;c.track=1;c.opacity=0;
        c.motion.put(Motion.OPACITY,new Motion.Key(0,0));c.motion.put(Motion.OPACITY,new Motion.Key(3883,1));p.clips.add(c);
        ProjectStore store=new ProjectStore(inst.getTargetContext());store.save(p);
        inst.getTargetContext().getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",p.id).putString("mode","PHONE").putBoolean("ui-locked",false).commit();
        File qa=new File(inst.getTargetContext().getFilesDir(),"qa");assertTrue(qa.isDirectory()||qa.mkdirs());
        File export=new File(qa,"opacity-3883-ice-export.mp4");
        File receipt=new File(qa,"opacity-3883-measurements.json");
        // Never let a stale receipt or video from a prior invocation count as new evidence.
        for(File f:new File[]{export,receipt,new File(qa,"opacity-3883-play-early.png"),new File(qa,"opacity-3883-play-middle.png"),new File(qa,"opacity-3883-play-late.png")})
            if(f.exists())assertTrue("Remove stale opacity evidence",f.delete());
        org.json.JSONArray playback=new org.json.JSONArray(),decoded=new org.json.JSONArray();
        try {
        try(ActivityScenario<EditorActivity> scenario=ActivityScenario.launch(EditorActivity.class)){
            scenario.onActivity(activeActivity::set);
            waitFor(scenario,a->!a.loading&&a.project.id.equals(p.id)&&a.live.lastFrameMs()>=0,20000,"opacity project");
            scenario.onActivity(a->a.seek(1942));
            waitFor(scenario,a->a.live.lastFrameMs()==1942&&a.live.lastError()==null,20000,"midpoint scrub");
            // Initialize screen capture while paused, outside the 100..700 ms sample.
            // Only the three screenshots bracketed by live player times are evidence.
            android.app.UiAutomation capture=inst.getUiAutomation();
            android.graphics.Bitmap warmup=capture.takeScreenshot();
            assertNotNull(warmup);
            warmup.recycle();
            scenario.onActivity(a->a.seek(0));
            inst.runOnMainSync(()->activeActivity.get().togglePlay());
            // Keep one screen coordinate for the entire fade. Read it as soon
            // as the playing surface is ready, without another UI dispatch.
            int[] point=new int[2];
            waitFor(scenario,a->{
                if(a.player==null||!a.player.isPlaying()||a.liveView.getVisibility()==android.view.View.VISIBLE)return false;
                a.surface.getLocationOnScreen(point);
                point[0]+=a.surface.getWidth()/3;point[1]+=a.surface.getHeight()/3;
                return true;
            },90000,"playing surface");
            int early=playingBrightness(scenario,capture,point,100,700,new File(qa,"opacity-3883-play-early.png"),playback);
            int middle=playingBrightness(scenario,capture,point,1600,2350,new File(qa,"opacity-3883-play-middle.png"),playback);
            int late=playingBrightness(scenario,capture,point,4200,5500,new File(qa,"opacity-3883-play-late.png"),playback);
            assertTrue("Playing fade start "+early,early<65);
            assertTrue("Playing fade midpoint "+middle,middle>65&&middle<185);
            assertTrue("Playing fade endpoint "+late,late>215);
            assertTrue(early<middle&&late>middle+40);
            inst.runOnMainSync(()->activeActivity.get().pausePlayback());
        }
        // Encode a new deliverable MP4 using the production ICE Lite exporter (not
        // previewSemantics or the cached playback proxy), then decode real frames.
        new com.blackice.bc1.engine.bc.BcExporter(inst.getTargetContext(),ProjectStore.snapshot(p),
                360,new AtomicBoolean(),progress->{}).export(export);
        assertTrue("Fresh export is nonempty",export.length()>1000);
        try(android.media.MediaMetadataRetriever retriever=new android.media.MediaMetadataRetriever()){
            retriever.setDataSource(export.getAbsolutePath());
            long duration=Long.parseLong(retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION));
            assertTrue("Export duration "+duration,Math.abs(duration-6743)<150);
            int previous=-1;
            for(long ms:new long[]{200,1942,4500}){
                android.graphics.Bitmap frame=retriever.getFrameAtTime(ms*1000,android.media.MediaMetadataRetriever.OPTION_CLOSEST);
                assertNotNull("Decoded export frame "+ms,frame);
                int value;
                try{value=android.graphics.Color.red(frame.getPixel(frame.getWidth()/2,frame.getHeight()/2));}finally{frame.recycle();}
                double expected=255*Math.min(1,ms/3883.0);
                assertEquals("Export opacity at "+ms,expected,value,22);
                assertTrue("Decoded opacity must increase",value>previous);previous=value;
                decoded.put(new org.json.JSONObject().put("time_ms",ms).put("expected",expected).put("actual",value).put("tolerance",22));
            }
        }
        org.json.JSONObject measurements=new org.json.JSONObject().put("scenario","opacity-0-to-100-3883ms")
                .put("playback",playback).put("export",decoded).put("export_file",export.getName())
                .put("export_backend","ICE Lite production exporter");
        try(OutputStream out=new FileOutputStream(receipt)){out.write(measurements.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        }finally{inst.getTargetContext().getSharedPreferences(EditorActivity.PREFS,0).edit().putString("mode","AUTO").commit();source.delete();}
    }
    private int playingBrightness(ActivityScenario<EditorActivity> scenario,android.app.UiAutomation capture,int[] point,long min,long max,File evidence,org.json.JSONArray samples)throws Exception{
        java.util.concurrent.atomic.AtomicLong before=new java.util.concurrent.atomic.AtomicLong(),after=new java.util.concurrent.atomic.AtomicLong();
        // Use the successful poll as the pre-capture timestamp. An extra UI
        // dispatch here eats into the short capture window missed in run 604.
        waitFor(scenario,a->{
            if(a.player==null||!a.player.isPlaying()||a.liveView.getVisibility()==android.view.View.VISIBLE)return false;
            before.set(a.player.getCurrentPosition());
            return before.get()>=min;
        },15000,"playback timestamp "+min);
        android.graphics.Bitmap screen=capture.takeScreenshot();assertNotNull(screen);
        try{
            inst.runOnMainSync(()->{assertTrue(activeActivity.get().player.isPlaying());after.set(activeActivity.get().player.getCurrentPosition());});
            assertTrue("Screenshot within playback window: "+before+".."+after,before.get()>=min&&after.get()<=max&&after.get()>=before.get());
            long time=(before.get()+after.get())/2;
            int value=android.graphics.Color.red(screen.getPixel(point[0],point[1]));
            double expected=255*Math.min(1,time/3883.0);
            assertEquals("Displayed opacity at "+time,expected,value,38);
            try(OutputStream out=new FileOutputStream(evidence)){assertTrue(screen.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out));}
            samples.put(new org.json.JSONObject().put("time_ms",time).put("before_ms",before.get()).put("after_ms",after.get())
                    .put("expected",expected).put("actual",value).put("tolerance",38).put("x",point[0]).put("y",point[1]).put("file",evidence.getName()));
            return value;
        }finally{screen.recycle();}
    }
}
