package com.blackice.bc1;

import android.app.Instrumentation;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.blackice.bc1.editor.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class PreviewProxyTest {
    private final Instrumentation inst=InstrumentationRegistry.getInstrumentation();
    private File prepare(PreviewProxy proxy,EditProject project)throws Exception{
        CountDownLatch done=new CountDownLatch(1);AtomicReference<File> result=new AtomicReference<>();AtomicReference<String> error=new AtomicReference<>();
        inst.runOnMainSync(()->proxy.prepare(project,new PreviewProxy.Listener(){
            public void onProgress(int percent){}
            public void onReady(File file){result.set(file);done.countDown();}
            public void onError(String message){error.set(message);done.countDown();}
        }));
        assertTrue("Preview preparation completes",done.await(90,TimeUnit.SECONDS));assertNull(error.get());assertNotNull(result.get());return result.get();
    }
    @Test public void cancellationCacheReuseAndEditInvalidation()throws Exception{
        EditProject project=new EditProject();project.previewHeight=360;
        File source=new File(inst.getTargetContext().getFilesDir(),"proxy-"+project.id+".png");
        Bitmap image=Bitmap.createBitmap(160,90,Bitmap.Config.ARGB_8888);image.eraseColor(0xFF2080E0);
        try(OutputStream out=new FileOutputStream(source)){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();
        EditProject.Clip clip=new EditProject.Clip();clip.name="Preview cache fixture";clip.image=true;clip.uri=Uri.fromFile(source).toString();clip.sourceDurationMs=1000;clip.outMs=1000;project.clips.add(clip);
        PreviewProxy proxy=new PreviewProxy(inst.getTargetContext());AtomicInteger staleCallbacks=new AtomicInteger();
        try{
            inst.runOnMainSync(()->{proxy.prepare(project,new PreviewProxy.Listener(){
                public void onProgress(int percent){staleCallbacks.incrementAndGet();}
                public void onReady(File file){staleCallbacks.incrementAndGet();}
                public void onError(String message){staleCallbacks.incrementAndGet();}
            });proxy.cancel();});
            File first=prepare(proxy,project);assertEquals("Cancelled work must not publish stale callbacks",0,staleCallbacks.get());
            try(MediaMetadataRetriever retriever=new MediaMetadataRetriever()){
                retriever.setDataSource(first.getAbsolutePath());
                assertTrue(Long.parseLong(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))>=900);
                Bitmap frame=retriever.getFrameAtTime(0);assertNotNull(frame);int pixel=frame.getPixel(frame.getWidth()/2,frame.getHeight()/2);frame.recycle();
                assertTrue("Prepared preview contains the source pixels",android.graphics.Color.blue(pixel)>180);
            }
            project.playheadMs=500;assertEquals("Seeking reuses the prepared file",first,prepare(proxy,project));
            clip.rotation=90;File edited=prepare(proxy,project);assertNotEquals("Editing invalidates the cached composition",first,edited);
        }finally{inst.runOnMainSync(proxy::close);source.delete();}
    }

    /** Run 50676526637: cancelling a surface encoder with a dequeued frame crashed CodecLooper. */
    @Test public void media3CancellationRetiresBeforeStartingLatestReplacement()throws Exception{
        EditProject project=new EditProject();project.previewHeight=360;
        File source=new File(inst.getTargetContext().getFilesDir(),"proxy-retire-"+project.id+".png");
        Bitmap image=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);image.eraseColor(0xFF46A0D8);
        try(OutputStream out=new FileOutputStream(source)){image.compress(Bitmap.CompressFormat.PNG,100,out);}finally{image.recycle();}
        for(int i=0;i<2;i++){EditProject.Clip clip=new EditProject.Clip();clip.name="Retirement "+i;clip.image=true;clip.uri=Uri.fromFile(source).toString();clip.sourceDurationMs=clip.outMs=3000;project.clips.add(clip);}
        // Two plain sequential stills use the Media3 prepared-preview route (a single still uses ICE Lite).
        assertTrue(PreviewProxy.required(project));
        PreviewProxy proxy=new PreviewProxy(inst.getTargetContext());
        CountDownLatch done=new CountDownLatch(1);AtomicReference<File> replacement=new AtomicReference<>();AtomicReference<String> error=new AtomicReference<>();AtomicBoolean superseded=new AtomicBoolean();AtomicInteger staleTerminal=new AtomicInteger();
        try{
            inst.runOnMainSync(()->proxy.prepare(project,new PreviewProxy.Listener(){
                public void onProgress(int percent){
                    if(percent<0||percent>=100||!superseded.compareAndSet(false,true))return;
                    proxy.cancel();project.clips.get(0).rotation=90;
                    proxy.prepare(project,new PreviewProxy.Listener(){
                        public void onProgress(int ignored){}
                        public void onReady(File file){replacement.set(file);done.countDown();}
                        public void onError(String message){error.set(message);done.countDown();}
                    });
                }
                public void onReady(File file){if(superseded.get())staleTerminal.incrementAndGet();}
                public void onError(String message){if(superseded.get())staleTerminal.incrementAndGet();}
            }));
            assertTrue("The actual Media3 encoder must reach cancellable progress",done.await(120,TimeUnit.SECONDS));
            assertTrue("The first encoder was superseded",superseded.get());assertNull(error.get());assertNotNull(replacement.get());
            assertEquals("The retired generation must not publish a terminal callback",0,staleTerminal.get());
            try(MediaMetadataRetriever retriever=new MediaMetadataRetriever()){
                retriever.setDataSource(replacement.get().getAbsolutePath());
                assertTrue("Replacement is a decoded six-second preview",Math.abs(Long.parseLong(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))-6000)<180);
                Bitmap frame=retriever.getFrameAtTime(500000,MediaMetadataRetriever.OPTION_CLOSEST);assertNotNull(frame);frame.recycle();
            }
        }finally{inst.runOnMainSync(proxy::close);source.delete();}
    }

    /** Explicit cancel followed by Play on the same project must not join the invalid generation. */
    @Test public void media3CancellationRequeuesUnchangedProjectAfterRetirement()throws Exception{
        EditProject project=new EditProject();project.previewHeight=360;
        File source=new File(inst.getTargetContext().getFilesDir(),"proxy-same-retry-"+project.id+".png");
        Bitmap image=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);image.eraseColor(0xFF9A54D0);
        try(OutputStream out=new FileOutputStream(source)){image.compress(Bitmap.CompressFormat.PNG,100,out);}finally{image.recycle();}
        for(int i=0;i<2;i++){EditProject.Clip clip=new EditProject.Clip();clip.name="Same retry "+i;clip.image=true;clip.uri=Uri.fromFile(source).toString();clip.sourceDurationMs=clip.outMs=2000;project.clips.add(clip);}
        PreviewProxy proxy=new PreviewProxy(inst.getTargetContext());CountDownLatch done=new CountDownLatch(1);
        AtomicReference<File> result=new AtomicReference<>();AtomicReference<String> error=new AtomicReference<>();
        AtomicBoolean cancelled=new AtomicBoolean();AtomicInteger staleTerminal=new AtomicInteger();
        try{
            inst.runOnMainSync(()->proxy.prepare(project,new PreviewProxy.Listener(){
                public void onProgress(int percent){
                    if(percent<0||percent>=100||!cancelled.compareAndSet(false,true))return;
                    proxy.cancel();
                    proxy.prepare(project,new PreviewProxy.Listener(){
                        public void onProgress(int ignored){}
                        public void onReady(File file){result.set(file);done.countDown();}
                        public void onError(String message){error.set(message);done.countDown();}
                    });
                }
                public void onReady(File file){if(cancelled.get())staleTerminal.incrementAndGet();}
                public void onError(String message){if(cancelled.get())staleTerminal.incrementAndGet();}
            }));
            assertTrue("Unchanged project is requeued after normal codec retirement",done.await(120,TimeUnit.SECONDS));
            assertTrue("The first Media3 generation reached cancellable progress",cancelled.get());assertNull(error.get());assertNotNull(result.get());
            assertEquals("Cancelled generation must not publish terminal callbacks",0,staleTerminal.get());
            try(MediaMetadataRetriever retriever=new MediaMetadataRetriever()){
                retriever.setDataSource(result.get().getAbsolutePath());
                assertTrue("Fresh retry is a decoded four-second preview",Math.abs(Long.parseLong(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))-4000)<180);
                Bitmap frame=retriever.getFrameAtTime(500000,MediaMetadataRetriever.OPTION_CLOSEST);assertNotNull(frame);
                int pixel=frame.getPixel(frame.getWidth()/2,frame.getHeight()/2);frame.recycle();
                assertTrue("Fresh retry contains the source frame",android.graphics.Color.red(pixel)>120&&android.graphics.Color.blue(pixel)>150);
            }
        }finally{inst.runOnMainSync(proxy::close);source.delete();}
    }

    /** User report: single still on visual track 1, opacity 0 -> 1 at 3883 ms. */
    @Test public void singleImageOpacityFadeSurvivesPreparedPlayback()throws Exception{
        EditProject project=new EditProject();project.previewHeight=360;project.frameRate=30;
        File source=new File(inst.getTargetContext().getFilesDir(),"opacity-fade-"+project.id+".png");
        Bitmap image=Bitmap.createBitmap(160,90,Bitmap.Config.ARGB_8888);image.eraseColor(0xFFFFFFFF);
        try(OutputStream out=new FileOutputStream(source)){image.compress(Bitmap.CompressFormat.PNG,100,out);}finally{image.recycle();}
        EditProject.Clip clip=new EditProject.Clip();clip.name="Synthetic fade fixture";clip.image=true;
        clip.uri=Uri.fromFile(source).toString();clip.sourceDurationMs=600000;clip.outMs=6743;clip.track=1;
        clip.opacity=0;clip.motion.put(Motion.OPACITY,new Motion.Key(0,0));clip.motion.put(Motion.OPACITY,new Motion.Key(3883,1));
        project.clips.add(clip);
        assertTrue(PreviewProxy.required(project));
        PreviewProxy proxy=new PreviewProxy(inst.getTargetContext());
        try{
            File file=prepare(proxy,project);
            try(MediaMetadataRetriever retriever=new MediaMetadataRetriever()){
                retriever.setDataSource(file.getAbsolutePath());
                int early=brightness(retriever,200),middle=brightness(retriever,1942),late=brightness(retriever,4500);
                assertTrue("Early fade must be near black: "+early,early<45);
                assertTrue("Midpoint must show partial opacity: "+middle,middle>80&&middle<175);
                assertTrue("End must show full white: "+late,late>215);
                assertTrue(early<middle&&middle<late);
            }
            // Reuse of the corrected cache must preserve the exact rendered file.
            project.playheadMs=1616;assertEquals(file,prepare(proxy,project));
            // Changing animation must replace the old cache, not just redraw a paused frame.
            clip.motion.put(Motion.OPACITY,new Motion.Key(3883,.25f));File edited=prepare(proxy,project);
            assertNotEquals(file,edited);
            try(MediaMetadataRetriever retriever=new MediaMetadataRetriever()){
                retriever.setDataSource(edited.getAbsolutePath());int late=brightness(retriever,4500);
                assertTrue("Updated curve must affect playback pixels: "+late,late>35&&late<100);
            }
        }finally{inst.runOnMainSync(proxy::close);source.delete();}
    }
    private static int brightness(MediaMetadataRetriever retriever,long ms){
        Bitmap frame=retriever.getFrameAtTime(ms*1000,MediaMetadataRetriever.OPTION_CLOSEST);
        assertNotNull("Playback video frame at "+ms,frame);
        try{return android.graphics.Color.red(frame.getPixel(frame.getWidth()/2,frame.getHeight()/2));}
        finally{frame.recycle();}
    }
}
