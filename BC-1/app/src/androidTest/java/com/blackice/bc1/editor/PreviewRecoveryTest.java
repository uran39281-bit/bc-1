package com.blackice.bc1.editor;

import android.content.Context;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import androidx.media3.transformer.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PreviewRecoveryTest {
    private final android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
    private final Context context=inst.getTargetContext();
    /** No samples are emitted, so the real watchdog expires after initialization without a timing race. */
    private AssetLoader.Factory stalledInput(){
        return (item,looper,listener,settings)->new AssetLoader(){
            public void start(){listener.onDurationUs(item.durationUs);}
            public int getProgress(ProgressHolder holder){return Transformer.PROGRESS_STATE_UNAVAILABLE;}
            public com.google.common.collect.ImmutableMap<Integer,String> getDecoderNames(){return com.google.common.collect.ImmutableMap.of();}
            public void release(){}
        };
    }
    private File prepare(PreviewProxy proxy,EditProject project)throws Exception{
        CountDownLatch done=new CountDownLatch(1);AtomicReference<File> file=new AtomicReference<>();AtomicReference<String> error=new AtomicReference<>();
        inst.runOnMainSync(()->proxy.prepare(project,new PreviewProxy.Listener(){
            public void onProgress(int percent){}
            public void onReady(File result){file.set(result);done.countDown();}
            public void onError(String message){error.set(message);done.countDown();}
        }));
        assertTrue("Recovery finishes",done.await(90,TimeUnit.SECONDS));assertNull(error.get());assertNotNull(file.get());return file.get();
    }
    @Test public void realMedia3WatchdogRecoversOnceWithCorrectFramesAndCache()throws Exception{
        EditProject project=new EditProject();project.previewHeight=360;
        java.util.List<File> sources=new java.util.ArrayList<>();PreviewProxy proxy=new PreviewProxy(context,1000,stalledInput());
        try{
            for(int color:new int[]{Color.RED,Color.BLUE}){
                File source=new File(context.getFilesDir(),"recovery-"+project.id+"-"+sources.size()+".png");sources.add(source);
                Bitmap image=Bitmap.createBitmap(160,90,Bitmap.Config.ARGB_8888);image.eraseColor(color);
                try(OutputStream out=new FileOutputStream(source)){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();
                EditProject.Clip clip=new EditProject.Clip();clip.name="Recovery image";clip.uri=Uri.fromFile(source).toString();clip.image=true;clip.sourceDurationMs=clip.outMs=1000;project.clips.add(clip);
            }
            File recovered=prepare(proxy,project);inst.runOnMainSync(()->assertEquals("Exactly one alternate-renderer recovery",1,proxy.timeoutRecoveries));
            try(MediaMetadataRetriever media=new MediaMetadataRetriever()){
                media.setDataSource(recovered.getPath());assertEquals(640,Integer.parseInt(media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)));
                assertEquals(360,Integer.parseInt(media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)));
                assertTrue(Math.abs(Long.parseLong(media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))-2000)<150);
                for(int i=0;i<2;i++){
                    Bitmap frame=media.getFrameAtTime(i*1000000L+300000,MediaMetadataRetriever.OPTION_CLOSEST);assertNotNull(frame);
                    int pixel=frame.getPixel(frame.getWidth()/2,frame.getHeight()/2);frame.recycle();
                    if(i==0)assertTrue("Recovered first clip is red",Color.red(pixel)>180&&Color.blue(pixel)<70);
                    else assertTrue("Recovered second clip is blue",Color.blue(pixel)>180&&Color.red(pixel)<70);
                }
            }
            project.playheadMs=1500;assertEquals("Recovered output remains seek-independent and cacheable",recovered,prepare(proxy,project));
        }finally{inst.runOnMainSync(proxy::close);for(File source:sources)source.delete();}
    }
    @Test public void cancelledRecoveryCannotAffectReplacementOfTheSameProject()throws Exception{
        EditProject project=new EditProject();project.previewHeight=360;
        File source=new File(context.getFilesDir(),"cancel-recovery-"+project.id+".png");
        Bitmap image=Bitmap.createBitmap(160,90,Bitmap.Config.ARGB_8888);image.eraseColor(Color.BLUE);
        try(OutputStream out=new FileOutputStream(source)){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();
        // A single still goes straight to ICE Lite. Two sequential stills must
        // first hit the injected Media3 stall, then recover on the actual encoder.
        EditProject.Clip clip=new EditProject.Clip();clip.name="Cancellation fixture";clip.uri=Uri.fromFile(source).toString();clip.image=true;clip.sourceDurationMs=clip.outMs=3000;
        project.clips.add(clip);
        project.clips.add(clip.copy());
        PreviewProxy proxy=new PreviewProxy(context,1000,stalledInput());
        java.util.concurrent.atomic.AtomicBoolean cancelled=new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.atomic.AtomicInteger late=new java.util.concurrent.atomic.AtomicInteger();
        CountDownLatch observed=new CountDownLatch(1);
        AtomicReference<String> outcome=new AtomicReference<>("no progress from the recovery encoder");
        try{
            assertEquals(6000,project.durationMs());
            assertFalse("Fixture must reach the Media3 watchdog",PreviewProxy.needsIceLite(project)
                    || PreviewProxy.preferIceLiteForSdrVisual(project));
            inst.runOnMainSync(()->proxy.prepare(project,new PreviewProxy.Listener(){
                public void onProgress(int p){
                    if(cancelled.get()){late.incrementAndGet();return;}
                    // Progress is delivered on the application thread. Observe and cancel in
                    // one turn, after ICE Lite has encoded frames but before it publishes.
                    if(p>0 && p<100 && proxy.timeoutRecoveries==1 && proxy.preparing()){
                        cancelled.set(true);
                        proxy.cancel();
                        observed.countDown();
                    }
                }
                private void terminal(String detail){
                    if(cancelled.get())late.incrementAndGet();
                    else outcome.set(detail+" (recoveries="+proxy.timeoutRecoveries+")");
                    observed.countDown();
                }
                public void onReady(File f){terminal("preview completed before cancellation");}
                public void onError(String e){terminal("preview error: "+e);}
            }));
            assertTrue("Recovery progress timed out",observed.await(15,TimeUnit.SECONDS));
            assertTrue("Cancel a real in-flight recovery: "+outcome.get(),cancelled.get());
            inst.runOnMainSync(()->{
                assertEquals("Exactly one Media3 recovery before cancellation",1,proxy.timeoutRecoveries);
                assertFalse("Cancelled render is detached",proxy.preparing());
            });
            File replacement=prepare(proxy,project);assertTrue(replacement.length()>0);
            try(MediaMetadataRetriever media=new MediaMetadataRetriever()){
                media.setDataSource(replacement.getPath());assertTrue(Math.abs(Long.parseLong(media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))-6000)<150);
                Bitmap frame=media.getFrameAtTime(1000000,MediaMetadataRetriever.OPTION_CLOSEST);assertNotNull(frame);
                int pixel=frame.getPixel(frame.getWidth()/2,frame.getHeight()/2);frame.recycle();assertTrue(Color.blue(pixel)>180);
            }
            inst.runOnMainSync(()->assertEquals("Cancelled generation cannot notify the replacement listener",0,late.get()));
        }finally{inst.runOnMainSync(proxy::close);source.delete();}
    }

}
