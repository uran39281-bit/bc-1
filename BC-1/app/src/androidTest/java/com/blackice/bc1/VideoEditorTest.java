package com.blackice.bc1;

import android.app.Instrumentation;
import android.content.Context;
import android.graphics.*;
import android.media.*;
import android.net.Uri;
import android.view.SurfaceView;
import androidx.media3.common.*;
import androidx.media3.effect.DebugTraceUtil;
import androidx.media3.effect.MultipleInputVideoGraph;
import androidx.media3.transformer.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.blackice.bc1.core.ExportEngine;
import com.blackice.bc1.editor.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@androidx.annotation.OptIn(markerClass = {androidx.media3.common.util.UnstableApi.class, androidx.media3.common.util.ExperimentalApi.class})
@RunWith(AndroidJUnit4.class)
public class VideoEditorTest {
    private final Instrumentation inst=InstrumentationRegistry.getInstrumentation();
    private final Context context=inst.getTargetContext();
    private String fixture(String name) throws Exception {
        File file=new File(context.getFilesDir(),name);
        try(InputStream in=inst.getContext().getAssets().open(name);OutputStream out=new FileOutputStream(file)){byte[] bytes=new byte[8192];int n;while((n=in.read(bytes))!=-1)out.write(bytes,0,n);}
        return Uri.fromFile(file).toString();
    }
    private EditProject project(int transition) throws Exception {
        EditProject p=new EditProject();p.name="BC-1 acceptance";
        for(String name:new String[]{"red.mp4","blue.mp4"}){
            EditProject.Clip c=new MediaImporter(context).importClip(Uri.parse(fixture(name)),false);c.name=name;assertTrue(c.sourceDurationMs>=2990);c.inMs=300;c.outMs=2300;c.transition=transition;c.easing=0;p.clips.add(c);
        }
        return p;
    }
    private File export(EditProject project,int height) throws Exception {
        File file=new File(context.getCacheDir(),"qa-"+System.nanoTime()+".mp4");CountDownLatch done=new CountDownLatch(1);AtomicReference<Throwable> error=new AtomicReference<>();AtomicReference<Transformer> running=new AtomicReference<>();
        inst.runOnMainSync(()->{try{
            Transformer transformer=new Transformer.Builder(context).setAssetLoaderFactory(CompositionFactory.assetLoader(context)).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setPortraitEncodingEnabled(true).setVideoFrameProcessorFactory(CompositionFactory.frameProcessor())
                    .addListener(new Transformer.Listener(){
                        @Override public void onCompleted(Composition c,ExportResult r){done.countDown();}
                        @Override public void onError(Composition c,ExportResult r,ExportException e){error.set(e);done.countDown();}
                    }).build();running.set(transformer);transformer.start(CompositionFactory.buildAtHeight(context,project,height),file.getPath());
        }catch(Exception e){error.set(e);done.countDown();}});
        if(!done.await(180,TimeUnit.SECONDS)){inst.runOnMainSync(()->{if(running.get()!=null)running.get().cancel();});fail("Export timed out");}
        if(error.get()!=null)throw new AssertionError("Export failed for transition "+project.clips.get(0).transition,error.get());assertTrue(file.length()>1000);return file;
    }
    private File serviceExport(EditProject project,boolean cancel) throws Exception {
        return serviceExport(project,cancel,false);
    }
    private File serviceExport(EditProject project,boolean cancel,boolean expectFailure) throws Exception {
        File snapshot=new File(context.getCacheDir(),"export-test-project.json");
        try(OutputStream out=new FileOutputStream(snapshot)){out.write(ProjectStore.encode(project).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        File destination=new File(context.getCacheDir(),"published-"+System.nanoTime()+".mp4");
        android.content.SharedPreferences prefs=context.getSharedPreferences(ExportService.PREFS,0);
        prefs.edit().remove("running").remove("status").remove("success").remove("finishedAt").commit();
        context.getSharedPreferences(EditorActivity.PREFS,0).edit().remove("last-project").commit();
        try(ActivityScenario<EditorActivity> scenario=ActivityScenario.launch(EditorActivity.class)) {
            scenario.onActivity(a->a.startForegroundService(new android.content.Intent(a,ExportService.class).putExtra("project",snapshot.getPath()).putExtra("destination",Uri.fromFile(destination).toString())));
            long deadline=System.currentTimeMillis()+180000;
            while(!prefs.contains("status")&&System.currentTimeMillis()<deadline)Thread.sleep(50);
            if(cancel)scenario.onActivity(a->a.startService(new android.content.Intent(a,ExportService.class).setAction(ExportService.ACTION_CANCEL)));
            while(prefs.getBoolean("running",false)&&System.currentTimeMillis()<deadline)Thread.sleep(100);
            assertFalse("Export service timed out",prefs.getBoolean("running",false));
            while(ExportService.isRunning()&&System.currentTimeMillis()<deadline)Thread.sleep(50);
            assertFalse("Finished export service releases its lifecycle",ExportService.isRunning());
            if(cancel){assertEquals("Export cancelled",prefs.getString("status",""));assertFalse(prefs.getBoolean("success",false));}
            else if(expectFailure){assertFalse("Broken source must fail",prefs.getBoolean("success",true));assertTrue(prefs.getString("status","").startsWith("Export failed:"));assertFalse(destination.exists());}
            else {assertTrue(prefs.getString("status","Export did not start"),prefs.getBoolean("success",false));assertTrue(destination.length()>1000);}
        }
        return destination;
    }
    @Test public void speedAndTextStyleSurviveReopenAndExport() throws Exception {
        EditProject p=project(-1);TimelineEdits.speed(p,0,2);TimelineEdits.speed(p,1,.5f);assertEquals(5000,p.durationMs());
        Motion.Key first=new Motion.Key(300,0);first.x1=0;first.y1=0;first.x2=1;first.y2=1;p.clips.get(0).motion.put(4,first);p.clips.get(0).motion.put(4,new Motion.Key(2300,1));
        EditProject.Overlay title=new EditProject.Overlay();title.text="ICE";title.font="monospace";title.color=Color.GREEN;title.alignment=0;title.x=-.8f;title.y=.5f;title.scale=1.5f;title.endMs=5000;p.overlays.add(title);
        ProjectStore store=new ProjectStore(context);store.save(p);p=store.load(p.id);assertEquals(2,p.clips.get(0).speed,0);assertEquals("monospace",p.overlays.get(0).font);assertEquals(Color.GREEN,p.overlays.get(0).color);assertEquals(0,p.overlays.get(0).alignment);
        File file=export(p,180);try(MediaMetadataRetriever r=new MediaMetadataRetriever()){
            r.setDataSource(file.getPath());long duration=Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));assertTrue("Speed changes video duration",Math.abs(duration-5000)<150);
            int middle=pixel(r,500),blue=pixel(r,2000);assertTrue("Speed preserves source-time opacity keys: "+Integer.toHexString(middle),Color.red(middle)>70&&Color.red(middle)<190);assertTrue(Color.blue(blue)>200&&Color.red(blue)<30);
            Bitmap frame=r.getFrameAtTime(2000000,MediaMetadataRetriever.OPTION_CLOSEST);int green=0;for(int y=0;y<frame.getHeight()/2;y++)for(int x=0;x<frame.getWidth()/2;x++){int color=frame.getPixel(x,y);if(Color.green(color)>140&&Color.red(color)<60&&Color.blue(color)<80)green++;}frame.recycle();assertTrue("Styled green left-aligned text is exported",green>15);
        }finally{File qa=new File(context.getFilesDir(),"qa");qa.mkdirs();java.nio.file.Files.copy(file.toPath(),new File(qa,"speed-180p.mp4").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);file.delete();}
        org.json.JSONObject old=new org.json.JSONObject(ProjectStore.encode(p));old.put("schema",2);for(int i=0;i<old.getJSONArray("clips").length();i++)old.getJSONArray("clips").getJSONObject(i).remove("speed");org.json.JSONObject overlay=old.getJSONArray("overlays").getJSONObject(0);overlay.remove("font");overlay.remove("color");overlay.remove("alignment");EditProject legacy=ProjectStore.decode(old.toString());assertEquals(1,legacy.clips.get(0).speed,0);assertEquals(Color.WHITE,legacy.overlays.get(0).color);
    }
    @Test public void foregroundExportCanBeCancelledWithoutPublishing() throws Exception {
        File file=serviceExport(project(0),true);assertFalse(file.exists());
    }
    // Compare PCM at the actual decoder boundary, before the export AAC encoder.
    // A cold AAC decoder starting on a sync packet can lose the overlap window.
    @Test public void trimmedAacDecoderPreservesFirstSamples() throws Exception {
        EditProject p=project(-1);
        p.clips.remove(1);
        EditProject.Clip clip=p.clips.get(0);
        clip.inMs=0;
        // Exercise the constructor failure path on a real Android extractor,
        // then reopen the same URI and check the decoded samples and repeat close.
        File restored=File.createTempFile("decoder-restore-", ".mp4", context.getCacheDir());
        assertTrue(restored.delete());
        java.lang.reflect.Method openWindow=Class.forName("com.blackice.bc1.engine.bc.AudioDecoderSource")
                .getDeclaredMethod("openWindow",Context.class,String.class,long.class);
        openWindow.setAccessible(true);
        String restoredUri=Uri.fromFile(restored).toString();
        try {
            for(int attempt=0;attempt<8;attempt++){
                try {
                    AutoCloseable unexpected=(AutoCloseable)openWindow.invoke(null,context,restoredUri,300000L);
                    unexpected.close();
                    fail("Missing audio source opened");
                } catch(java.lang.reflect.InvocationTargetException failure) {
                    assertTrue("Keep original missing-source exception",
                            failure.getCause() instanceof IOException);
                }
            }
            java.nio.file.Files.copy(new File(Uri.parse(clip.uri).getPath()).toPath(),restored.toPath());
            AutoCloseable reopened=(AutoCloseable)openWindow.invoke(null,context,restoredUri,300000L);
            try {
                float[] pcm=new float[960*2];
                int got=((com.blackice.bc1.core.Resampler.Source)reopened).read(pcm,960);
                assertTrue("Restored decoder produces samples",got>0);
                double energy=0;
                for(int i=0;i<got*2;i++)energy+=pcm[i]*pcm[i];
                assertTrue("Restored decoder produces audio",energy/(got*2)>.001);
            } finally { reopened.close(); reopened.close(); }
        } finally { restored.delete(); }
        float[] continuous=readTrimmedPcm(p, 48*1100);
        for (long trimMs : new long[]{300,500,1017}) {
            clip.inMs=trimMs;
            float[] trimmed=readTrimmedPcm(p, 48*80);
            int offset=(int)trimMs*48*2;
            double error=0, reference=0, later=0;
            for(int i=0;i<48*20*2;i++){
                double a=continuous[offset+i], delta=trimmed[i]-a;
                error+=delta*delta; reference+=a*a;
            }
            for(int i=48*50*2;i<48*80*2;i++){
                double delta=trimmed[i]-continuous[offset+i]; later+=delta*delta;
            }
            assertTrue("Expected source tone at "+trimMs, Math.sqrt(reference/(48*20*2))>.065);
            assertTrue("AAC trim loses initial PCM at "+trimMs+": "+Math.sqrt(error/(48*20*2)),
                    Math.sqrt(error/(48*20*2))<.025);
            assertTrue("AAC trim changes later PCM at "+trimMs, Math.sqrt(later/(48*30*2))<.025);
        }
    }

    private float[] readTrimmedPcm(EditProject p,int frames) throws Exception {
        com.blackice.bc1.core.AudioPlan.Segment segment=
                com.blackice.bc1.core.AudioPlan.of(p,false).segments.get(0);
        java.lang.reflect.Method open=Class.forName("com.blackice.bc1.engine.bc.AudioDecoderSource")
                .getDeclaredMethod("open",Context.class,com.blackice.bc1.core.AudioPlan.Segment.class);
        open.setAccessible(true);
        com.blackice.bc1.core.AudioMixer.Opened opened=
                (com.blackice.bc1.core.AudioMixer.Opened)open.invoke(null,context,segment);
        assertNotNull(opened);
        try {
            assertEquals(48000,opened.sampleRate);
            float[] result=new float[frames*2], block=new float[2048];
            int position=0;
            while(position<frames){
                int n=opened.source.read(block,Math.min(1024,frames-position));
                assertTrue("Premature decoder EOF at "+position,n>0);
                System.arraycopy(block,0,result,position*2,n*2);
                position+=n;
            }
            return result;
        } finally { opened.closer.close(); }
    }

    @Test public void audioProbeRetriesRestoredSourceAtSameUri() throws Exception {
        // Exercise the actual extractor and the same cache used by secondary visual audio.
        File restored=File.createTempFile("audio-probe-restore-",".mp4",context.getCacheDir());
        assertTrue(restored.delete());
        String uri=Uri.fromFile(restored).toString();
        java.lang.reflect.Method probe=CompositionFactory.class.getDeclaredMethod("hasAudio",Context.class,String.class);
        probe.setAccessible(true);
        try {
            assertEquals("Missing source is not a confirmed audio track",Boolean.FALSE,probe.invoke(null,context,uri));
            File valid=new File(Uri.parse(fixture("red.mp4")).getPath());
            assertTrue("Fixture contains actual audio",AudioWaveform.hasAudio(context,Uri.fromFile(valid).toString()));
            java.nio.file.Files.copy(valid.toPath(),restored.toPath());
            assertEquals("Restored source must be probed again",Boolean.TRUE,probe.invoke(null,context,uri));
            assertEquals("Successful probe remains available",Boolean.TRUE,probe.invoke(null,context,uri));
        } finally { restored.delete(); }
    }
    @Test public void missingMediaRecordsRedactedCauseAndNextExportRecovers() throws Exception {
        android.content.SharedPreferences prefs=context.getSharedPreferences(ExportService.PREFS,0);
        String previousEngine=prefs.getString(ExportEngine.PREF_KEY,null);
        boolean previousTracing=DebugTraceUtil.enableTracing;
        ExportEngine diagnosticEngine=null;String diagnosticPhase="setup";
        try{
            // Keep the bounded first/last Media3 events for this recovery test only. A codec
            // buffer-transfer failure must retain its blocked track without retrying the export.
            DebugTraceUtil.enableTracing=true;
            for(ExportEngine engine:new ExportEngine[]{ExportEngine.BC_CORE,ExportEngine.MEDIA3}){
                diagnosticEngine=engine;diagnosticPhase="missing-media";DebugTraceUtil.reset();
                // Exercise the missing preference/default route, then a deliberate compatibility choice.
                android.content.SharedPreferences.Editor setup=prefs.edit().remove(ExportService.LAST_FAILURE);
                if(engine==ExportEngine.BC_CORE)setup.remove(ExportEngine.PREF_KEY);else setup.putString(ExportEngine.PREF_KEY,engine.name());
                assertTrue(setup.commit());assertEquals(engine,ExportEngine.resolve(prefs.getString(ExportEngine.PREF_KEY,null),context.getPackageName()));
                EditProject broken=project(0);File missing=new File(context.getCacheDir(),"private-missing-video.mp4");assertFalse(missing.exists());
                broken.clips.get(0).uri=Uri.fromFile(missing).toString();serviceExport(broken,false,true);
                String report=prefs.getString(ExportService.LAST_FAILURE,"");
                assertTrue(report,report.contains("Stage: encoding"));
                if(engine==ExportEngine.BC_CORE){
                    assertTrue("ICE retains the extractor's IOException: "+report,report.contains("\nCauses:\n- java.io.IOException"));
                    assertTrue(report,report.contains("\nMedia3 error code: n/a\n"));assertFalse(report.contains("ExportException"));
                }else{
                    assertTrue(report,report.contains("\nCauses:\n- androidx.media3.transformer.ExportException"));
                    assertTrue("Media3 retains the missing-file cause: "+report,report.contains("\n- java.io.FileNotFoundException"));
                }
                assertFalse(report.contains("private-missing-video"));assertFalse(report.contains("file://"));
                File[] leftovers=context.getCacheDir().listFiles((d,n)->n.startsWith("bc1-export-")&&n.endsWith(".mp4"));
                assertNotNull(leftovers);assertEquals("Failed temporary export removed",0,leftovers.length);
                diagnosticPhase="valid-recovery";DebugTraceUtil.reset();
                File recovered=serviceExport(project(0),false);
                try{
                    assertEquals("Success preserves last failure for support",report,prefs.getString(ExportService.LAST_FAILURE,""));
                    File qa=new File(context.getFilesDir(),"qa");qa.mkdirs();
                    java.nio.file.Files.copy(recovered.toPath(),new File(qa,engine==ExportEngine.BC_CORE?"recovery-1080p.mp4":"recovery-media3-1080p.mp4").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }finally{recovered.delete();}
            }
        }catch(Exception|AssertionError failure){
            writeRecoveryFailure(diagnosticEngine,diagnosticPhase,prefs,failure);
            throw failure;
        }finally{
            DebugTraceUtil.enableTracing=previousTracing;
            android.content.SharedPreferences.Editor restore=prefs.edit();
            if(previousEngine==null)restore.remove(ExportEngine.PREF_KEY);else restore.putString(ExportEngine.PREF_KEY,previousEngine);
            assertTrue("Engine preference restored",restore.commit());
        }
    }
    private void writeRecoveryFailure(ExportEngine engine,String phase,android.content.SharedPreferences prefs,Throwable failure){
        String originalWatchdog=ExportService.takeWatchdogTraceForQc();
        try{
            File qa=new File(context.getFilesDir(),"qa");
            if(!qa.isDirectory()&&!qa.mkdirs())throw new IOException("Cannot create export recovery evidence directory");
            String evidence="Engine: "+engine+"\nPhase: "+phase+"\nService running: "+ExportService.isRunning()
                    +"\nStatus: "+prefs.getString("status","")+"\nPlan: "+prefs.getString("plan","")
                    +"\nRoute: "+prefs.getString("route","")+"\nLast failure:\n"+prefs.getString(ExportService.LAST_FAILURE,"")
                    +"\nTest failure:\n"+android.util.Log.getStackTraceString(failure)
                    +"\nOriginal watchdog trace (before teardown):\n"+(originalWatchdog==null?"Not captured":originalWatchdog)
                    +"\nMedia3 trace:\n"+DebugTraceUtil.generateTraceSummary()+"\n";
            java.nio.file.Files.write(new File(qa,"export-recovery-failure.txt").toPath(),evidence.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            android.util.Log.e("ExportRecoveryQC","Recovery evidence saved: engine="+engine+", phase="+phase);
        }catch(Exception diagnosticFailure){
            failure.addSuppressed(diagnosticFailure);
            android.util.Log.e("ExportRecoveryQC","Could not save recovery evidence",diagnosticFailure);
        }
    }
    @Test public void videoEffectsAndTimedImageOverlayReachTheExport() throws Exception {
        EditProject p=project(-1);p.clips.get(0).effect=4;p.clips.get(0).intensity=1;p.clips.get(1).opacity=0;
        File image=new File(context.getFilesDir(),"overlay-green.png");Bitmap bitmap=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.GREEN);
        try(OutputStream out=new FileOutputStream(image)){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}bitmap.recycle();
        EditProject.Overlay overlay=new EditProject.Overlay();overlay.imageUri=Uri.fromFile(image).toString();overlay.startMs=900;overlay.endMs=1500;overlay.x=0;overlay.y=0;p.overlays.add(overlay);
        File file=export(p,180);
        try(MediaMetadataRetriever r=new MediaMetadataRetriever()) {
            r.setDataSource(file.getPath());int gray=pixel(r,500),green=pixel(r,1200),black=pixel(r,3000);
            assertTrue(Math.abs(Color.red(gray)-Color.blue(gray))<8&&Color.red(gray)>20);
            assertTrue("Timed image overlay",Color.green(green)>200&&Color.red(green)<40);
            assertTrue("Independent clip opacity",Color.red(black)<10&&Color.blue(black)<10);
        }finally{file.delete();}
    }
    private int pixel(MediaMetadataRetriever retriever,long ms) {
        Bitmap frame=retriever.getFrameAtTime(ms*1000,MediaMetadataRetriever.OPTION_CLOSEST);assertNotNull(frame);
        int color=frame.getPixel(frame.getWidth()/2,frame.getHeight()/2);frame.recycle();return color;
    }
    // Compare healthy attempts with the watchdog snapshot, taken before codec teardown.
    // Media3 retains bounded first/last events. An absent event is unknown, not a zero PTS.
    private static void logTransitionFlow(int type, Throwable failure) {
        try {
            String source=failure==null?"complete":"failure";
            String trace=null;
            Throwable cause=failure;
            for(int i=0;i<8&&cause!=null;i++,cause=cause.getCause()) {
                String message=cause.getMessage();
                if(message==null||!message.startsWith("Abort: no output sample written"))continue;
                int start=message.indexOf("DebugTrace: ");
                if(start<0)continue;
                trace=message.substring(start+"DebugTrace: ".length());
                source="watchdog";
                break;
            }
            if(trace==null)trace=DebugTraceUtil.generateTraceSummary();
            int end=trace.indexOf("--- End of summary---");
            org.json.JSONObject components=new org.json.JSONObject(end<0?trace:trace.substring(0,end));
            StringBuilder summary=new StringBuilder("flow type=").append(type).append(" source=").append(source);
            for(String component:new String[]{"AudioDecoder","VideoDecoder","AudioEncoder","VideoEncoder","Muxer"}) {
                org.json.JSONObject events=components.optJSONObject(component);
                if(events==null)continue;
                summary.append(' ').append(component);
                for(String event:new String[]{"AcceptedInput","ProducedOutput","CanWriteSample","InputEnded"}) {
                    org.json.JSONObject entries=events.optJSONObject(event);
                    if(entries==null)continue;
                    summary.append(' ').append(event).append('=').append(entries.getInt("count"));
                    org.json.JSONArray tail=entries.optJSONArray("last");
                    if(tail==null)tail=entries.optJSONArray("first");
                    if(tail==null||tail.length()==0)continue;
                    // Expose timing and track decisions only. Omit format or path details.
                    String last=tail.getString(tail.length()-1);
                    int extra=last.indexOf('(');
                    String timing=extra<0?last:last.substring(0,extra);
                    if(timing.matches("(-?\\d+us|UNSET|EOS)@\\d+ms"))summary.append('/').append(timing);
                    if(extra>=0&&last.substring(extra).matches("\\((audio|video)(:(true|false))?\\)"))
                        summary.append(last.substring(extra));
                }
            }
            android.util.Log.i("TransitionQC",summary.toString());
        } catch(Exception diagnosticFailure) {
            android.util.Log.w("TransitionQC","Flow summary unavailable for direct transition "+type);
        }
    }
    @Test public void everyVideoTransitionExportsCorrectEndpointsAndMidpoint() throws Exception {
        TransitionQcSweep.run(7, type -> {
            File qa=new File(context.getFilesDir(),"qa");
            if(!qa.isDirectory()&&!qa.mkdirs())throw new IOException("Cannot create transition evidence directory");
            File evidenceFile=new File(qa,"transition-direct-"+type+".mp4");
            java.nio.file.Files.deleteIfExists(evidenceFile.toPath());
            java.nio.file.Files.deleteIfExists(new File(qa,"transition-"+type+"-failure.txt").toPath());
            // Trace the actual sample flow for each direct Transformer attempt. The
            // watchdog's exception then includes pre-stall events instead of "Tracing disabled".
            // Restore global tracing even if this attempt fails; do not retry or extend the timeout.
            boolean previousTracing=DebugTraceUtil.enableTracing;
            File file;
            try {
                DebugTraceUtil.enableTracing=true;
                DebugTraceUtil.reset();
                android.util.Log.i("TransitionQC","Direct Media3 transition "+type+" start");
                file=export(project(type),180);
                logTransitionFlow(type,null);
            } catch(Exception|AssertionError failure) {
                logTransitionFlow(type,failure);
                try {
                    String evidence="Direct Media3 transition "+type+"\n"
                            +android.util.Log.getStackTraceString(failure)+"\n"
                            +DebugTraceUtil.generateTraceSummary()+"\n";
                    java.nio.file.Files.write(new File(qa,"transition-"+type+"-failure.txt").toPath(),
                            evidence.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    android.util.Log.e("TransitionQC","Saved transition "+type+" sample-flow evidence");
                } catch(Exception diagnosticFailure) {
                    failure.addSuppressed(diagnosticFailure);
                }
                throw failure;
            } finally {
                DebugTraceUtil.enableTracing=previousTracing;
            }
            try {
                // Preserve the actual output, including a later pixel assertion failure,
                // for independent host decoding; never substitute a generated fixture.
                java.nio.file.Files.copy(file.toPath(),evidenceFile.toPath());
                try(MediaMetadataRetriever r=new MediaMetadataRetriever()){
                    r.setDataSource(file.getPath());int first=pixel(r,500),last=pixel(r,3000),middle=pixel(r,1750);
                    assertTrue("First source red, transition "+type,Color.red(first)>200&&Color.blue(first)<40);
                    assertTrue("Last source blue, transition "+type,Color.blue(last)>200&&Color.red(last)<40);
                    if(type==0||type==5)assertTrue("Overlap blends both sources: "+Integer.toHexString(middle),Color.red(middle)>60&&Color.blue(middle)>60);
                    if(type==6)assertTrue("Dip reaches black: "+Integer.toHexString(middle),Color.red(middle)<35&&Color.blue(middle)<35);
                    long duration=Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));assertTrue("Duration "+duration,Math.abs(duration-3500)<150);
                }
                android.util.Log.i("TransitionQC","Direct Media3 transition "+type+" PASS");
            }finally{file.delete();}
        });
    }
    @Test public void foregroundTransitionThreeExportsBothEngines() throws Exception {
        android.content.SharedPreferences prefs=context.getSharedPreferences(ExportService.PREFS,0);
        String previousEngine=prefs.getString(ExportEngine.PREF_KEY,null);
        boolean previousTracing=DebugTraceUtil.enableTracing;
        ExportEngine diagnosticEngine=null;
        try {
            DebugTraceUtil.enableTracing=true;
            for(ExportEngine engine:new ExportEngine[]{ExportEngine.BC_CORE,ExportEngine.MEDIA3}) {
                diagnosticEngine=engine;
                DebugTraceUtil.reset();
                android.content.SharedPreferences.Editor setup=prefs.edit();
                if(engine==ExportEngine.BC_CORE)setup.remove(ExportEngine.PREF_KEY);
                else setup.putString(ExportEngine.PREF_KEY,engine.name());
                assertTrue(setup.commit());
                assertEquals(engine,ExportEngine.resolve(prefs.getString(ExportEngine.PREF_KEY,null),context.getPackageName()));
                android.util.Log.i("TransitionQC","Foreground transition 3 "+engine+" start");
                File file=serviceExport(project(3),false);
                try {
                    assertEquals("Unexpected engine substitution", "",prefs.getString("route","missing"));
                    try(MediaMetadataRetriever r=new MediaMetadataRetriever()) {
                        r.setDataSource(file.getPath());
                        int first=pixel(r,500),last=pixel(r,3000);
                        assertTrue("First source red",Color.red(first)>200&&Color.blue(first)<40);
                        assertTrue("Last source blue",Color.blue(last)>200&&Color.red(last)<40);
                        long duration=Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                        assertTrue("Duration "+duration,Math.abs(duration-3500)<150);
                        assertEquals("yes",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
                    }
                    File qa=new File(context.getFilesDir(),"qa");qa.mkdirs();
                    java.nio.file.Files.copy(file.toPath(),new File(qa,engine==ExportEngine.BC_CORE
                            ?"transition3-service-ice.mp4":"transition3-service-media3.mp4").toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } finally {file.delete();}
            }
        } catch(Exception|AssertionError failure) {
            writeRecoveryFailure(diagnosticEngine,"foreground-transition-3",prefs,failure);
            throw failure;
        } finally {
            DebugTraceUtil.enableTracing=previousTracing;
            android.content.SharedPreferences.Editor restore=prefs.edit();
            if(previousEngine==null)restore.remove(ExportEngine.PREF_KEY);
            else restore.putString(ExportEngine.PREF_KEY,previousEngine);
            assertTrue("Engine preference restored",restore.commit());
        }
    }
    @Test public void projectRoundTripEditsMusicTextAnd1080pExport() throws Exception {
        EditProject p=project(0);p.split(0,1000);p.clips.get(0).effect=11;
        EditProject.Overlay title=new EditProject.Overlay();title.text="BLACK ICE";title.startMs=250;title.endMs=2000;p.overlays.add(title);
        EditProject.Music music=new EditProject.Music();music.uri=fixture("music.wav");music.name="test music";music.sourceDurationMs=1000;music.outMs=1000;music.startMs=500;p.music=music;
        ProjectStore store=new ProjectStore(context);store.save(p);EditProject restored=store.load(p.id);
        assertEquals(ProjectStore.encode(p),ProjectStore.encode(restored));assertEquals(3,restored.clips.size());
        // Repeated fresh foreground exports expose intermittent codec/muxer failures.
        // This is not a retry: every iteration must pass, and every output is decoded by CI.
        for(int iteration=0;iteration<3;iteration++){
        android.util.Log.i("BC1ExportTest","1080p service export iteration "+iteration);
        File file=serviceExport(restored,false);
        try(MediaMetadataRetriever r=new MediaMetadataRetriever()) {
            r.setDataSource(file.getPath());assertEquals("1920",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));assertEquals("1080",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            assertEquals("yes",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));assertTrue(Color.blue(pixel(r,3000))>200);
        }
        MediaExtractor extractor=new MediaExtractor();extractor.setDataSource(file.getPath());boolean audio=false,video=false;
        for(int i=0;i<extractor.getTrackCount();i++){String mime=extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);audio|="audio/mp4a-latm".equals(mime);video|="video/avc".equals(mime);}
        extractor.release();assertTrue(audio&&video);
        // Keep the acceptance export in test output for manual decoding / ffprobe checks.
        File report=new File(context.getFilesDir(),"qa");report.mkdirs();java.nio.file.Files.copy(file.toPath(),new File(report,"acceptance-1080p-"+iteration+".mp4").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);file.delete();
        }
    }
    @Test public void previewSeeksAfterTrimAcrossBothTracks() throws Exception {
        EditProject p=project(0);CountDownLatch ready=new CountDownLatch(1);AtomicReference<PlaybackException> error=new AtomicReference<>();AtomicReference<CompositionPlayer> ref=new AtomicReference<>();
        context.getSharedPreferences(EditorActivity.PREFS,0).edit().remove("last-project").commit();
        try(ActivityScenario<EditorActivity> scenario=ActivityScenario.launch(EditorActivity.class)) {
            scenario.onActivity(activity->{
                SurfaceView view=new SurfaceView(activity);activity.setContentView(view);
                CompositionPlayer player=new CompositionPlayer.Builder(activity).setVideoGraphFactory(new MultipleInputVideoGraph.Factory(CompositionFactory.frameProcessor())).build();
                ref.set(player);player.setVideoSurfaceView(view);player.addListener(new Player.Listener(){
                    @Override public void onPlaybackStateChanged(int state){if(state==Player.STATE_READY)ready.countDown();}
                    @Override public void onPlayerError(PlaybackException e){error.set(e);ready.countDown();}
                });player.setComposition(CompositionFactory.buildAtHeight(activity,p,180));player.prepare();
            });
            assertTrue(ready.await(45,TimeUnit.SECONDS));assertNull(error.get());
            inst.runOnMainSync(()->ref.get().seekTo(2600));Thread.sleep(1500);
            inst.runOnMainSync(()->{assertEquals(2600,ref.get().getCurrentPosition());ref.get().play();});Thread.sleep(1000);assertNull(error.get());
        }finally{inst.runOnMainSync(()->{if(ref.get()!=null)ref.get().release();});}
    }
    @Test public void corruptOrFutureProjectDoesNotReplaceSavedProject() throws Exception {
        EditProject p=project(0);String json=ProjectStore.encode(p);ProjectStore store=new ProjectStore(context);store.save(p);
        try{ProjectStore.decode(new org.json.JSONObject(json).put("schema",999).toString());fail("Unsupported schema must fail");}catch(org.json.JSONException expected){}
        assertEquals(json,ProjectStore.encode(store.load(p.id)));
    }
    @Test public void independentLayerKeyframesCompositeAndChromaKey() throws Exception {
        EditProject p=project(-1);EditProject.Clip upper=p.clips.get(1);upper.track=1;upper.startMs=500;upper.outMs=1300;upper.scale=.5f;
        Motion.Key first=new Motion.Key(300,0);first.x1=0;first.y1=0;first.x2=1;first.y2=1;upper.motion.put(4,first);upper.motion.put(4,new Motion.Key(1300,1));
        File file=export(p,180);try(MediaMetadataRetriever r=new MediaMetadataRetriever()){r.setDataSource(file.getPath());int before=pixel(r,200),early=pixel(r,750),late=pixel(r,1250),after=pixel(r,1750);assertTrue(Color.red(before)>200);assertTrue("Animated blue increases",Color.blue(late)>Color.blue(early)+60);assertTrue("Base returns after overlay ends",Color.red(after)>200&&Color.blue(after)<30);Bitmap frame=r.getFrameAtTime(1000000,MediaMetadataRetriever.OPTION_CLOSEST);int corner=frame.getPixel(280,140);assertTrue("Scaled layer leaves base visible",Color.red(corner)>200&&Color.blue(corner)<30);frame.recycle();}finally{file.delete();}
        File image=new File(context.getFilesDir(),"key-green.png");Bitmap b=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);b.eraseColor(Color.GREEN);try(OutputStream out=new FileOutputStream(image)){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();upper.uri=Uri.fromFile(image).toString();upper.image=true;upper.scale=1;upper.motion=new Motion();upper.chroma=true;
        file=export(p,180);try(MediaMetadataRetriever r=new MediaMetadataRetriever()){r.setDataSource(file.getPath());int center=pixel(r,1000);assertTrue("Green removed to reveal red base",Color.red(center)>200&&Color.green(center)<40);}finally{file.delete();}
    }
    @Test public void projectBundlesRoundTripMediaAndRejectTraversal() throws Exception {
        EditProject p=project(-1);p.clips.get(1).track=1;p.clips.get(1).startMs=500;p.clips.get(1).motion.put(0,new Motion.Key(0,.4f));ByteArrayOutputStream out=new ByteArrayOutputStream();ProjectBundle.write(context,p,out);EditProject restored=ProjectBundle.read(context,new ByteArrayInputStream(out.toByteArray()));assertNotEquals(p.id,restored.id);assertEquals(1,restored.clips.get(1).track);assertEquals(.4f,restored.clips.get(1).motion.value(0,0,0),0);assertTrue(new File(Uri.parse(restored.clips.get(0).uri).getPath()).isFile());
        out.reset();try(java.util.zip.ZipOutputStream zip=new java.util.zip.ZipOutputStream(out)){zip.putNextEntry(new java.util.zip.ZipEntry("../escape"));zip.write(1);zip.closeEntry();}try{ProjectBundle.read(context,new ByteArrayInputStream(out.toByteArray()));fail("Traversal must be rejected");}catch(IOException expected){}
        String legacy=ProjectStore.encode(project(-1)).replace("\"schema\": 3","\"schema\": 1");assertEquals(0,ProjectStore.decode(legacy).clips.get(0).track);
    }
    @Test public void audioWaveformDecodesRealPeaks() throws Exception {
        String uri=fixture("music.wav");float[] peaks=AudioWaveform.read(context,uri,1000);float max=0;for(float peak:peaks)max=Math.max(max,peak);assertTrue(max>.03f&&max<=1);assertTrue(AudioWaveform.hasAudio(context,uri));
    }
    @Test public void extractedAudioLayerOffsetsAndFadesInExport() throws Exception {
        EditProject p=project(-1);p.clips.remove(1);p.clips.get(0).volume=0;EditProject.Clip audio=p.clips.get(0).copy();audio.track=EditProject.AUDIO_FIRST;audio.startMs=500;audio.outMs=1300;audio.volume=1;audio.fadeInMs=300;audio.fadeOutMs=300;p.clips.add(audio);
        File file=export(p,180);float[] peaks=AudioWaveform.read(context,Uri.fromFile(file).toString(),2000);float middle=peaks[256],early=peaks[145],before=peaks[50],after=peaks[460];assertTrue("Independent audio begins after offset",before<.005f&&middle>.03f);assertTrue("Fade in attenuates the start",early<middle*.65f);assertTrue("Independent audio ends before base video",after<.005f);file.delete();
    }
}
