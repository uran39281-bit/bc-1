package com.blackice.bc1.editor;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import androidx.media3.common.MimeTypes;
import androidx.media3.transformer.*;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;

/** Seekable preview of complex compositions, rendered by the same GLES graph as export.
 * Media3 1.11's live multi-input player cannot reliably render paused/seeking frames.
 * All calls and callbacks run on the application thread; codecs/GLES run asynchronously.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class PreviewProxy implements AutoCloseable {
    public interface Listener {
        void onProgress(int percent);
        void onReady(File file);
        default boolean acceptsSections(){return false;}
        default void onSections(File[] files){onError("Unsupported preview format.");}
        void onError(String message);
    }
    private static final long BUDGET=512L*1024*1024;
    private final Context context;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final File directory;
    private final long muxerTimeoutMs;
    private final AssetLoader.Factory assetLoaderFactory;
    // Main-thread diagnostics; a recovered request must never loop back into Media3.
    int timeoutRecoveries;
    private Transformer transformer;
    private boolean media3Started;
    private File partial;
    private int generation;
    private Runnable poll;
    private final TransformerRetirement<Pending> retirement=new TransformerRetirement<>();
    private static final class Pending {
        final EditProject project;final Listener listener;final boolean split;final String identity;
        Pending(EditProject project,Listener listener,boolean split,String identity){this.project=project;this.listener=listener;this.split=split;this.identity=identity;}
    }
    /** Cancels an ICE Lite preview render (used for compositions Media3 cannot decode at once). */
    private java.util.concurrent.atomic.AtomicBoolean coreStop;

    public PreviewProxy(Context context) {
        this(context,Transformer.DEFAULT_MAX_DELAY_BETWEEN_MUXER_SAMPLES_MS,null);
    }
    /** Package-visible injection lets device tests stall input while using the real Media3 watchdog. */
    PreviewProxy(Context context,long muxerTimeoutMs,AssetLoader.Factory assetLoaderFactory) {
        if(muxerTimeoutMs<=0)throw new IllegalArgumentException("A positive muxer deadline is required");
        this.context=context.getApplicationContext();this.muxerTimeoutMs=muxerTimeoutMs;this.assetLoaderFactory=assetLoaderFactory;
        directory=new File(context.getCacheDir(),"bc1-preview-v12");
    }
    public static boolean withoutVisualClips(EditProject project){for(EditProject.Clip c:project.clips)if(c.track<EditProject.AUDIO_FIRST)return false;return true;}
    /** MP4 has no alpha channel; ICE Lite composites transparency onto the project canvas. */
    public static boolean hasClipOpacity(EditProject project) {
        for (EditProject.Clip c : project.clips)
            if (!EditProject.audioTrack(c.track) && (c.opacity < 1f || !c.motion.curves.get(Motion.OPACITY).isEmpty())) return true;
        return false;
    }
    // The direct composition clock can outrun a cold video effect or transform.
    // Prepare moving visuals before starting the clock. Intensity belongs to its
    // effect slot, even when the first slot shares the clip's motion object.
    static boolean needsEffectPrerender(EditProject project) {
        for (EditProject.Clip clip : project.clips) {
            if (clip.image || clip.audioOnly || EditProject.audioTrack(clip.track)) continue;
            for (int k = 0; k < Motion.COUNT; k++) {
                if (k != Motion.VOLUME && k != Motion.INTENSITY && !clip.motion.curves.get(k).isEmpty())
                    return true;
            }
            for (EffectInstance effect : clip.effects()) {
                if (!effect.enabled || effect.mix <= 0f) continue;
                if (effect.hasParameterAnimation() || !effect.motion.curves.get(Motion.INTENSITY).isEmpty()) return true;
                // Mirror, Color Mixer, and shaders driven by source time.
                switch (effect.type) {
                    case 28: case 32: case 33: case 35: case 37: case 42: case 44: case 45: case 62:
                    case 70: case 71: case 72: case 73: case 74: case 75: case 76: case 77: case 81:
                        return true;
                }
            }
        }
        return false;
    }
    /** For a single still, use the same SDR compositor for Play and export.
     * Run 356 observed a color discrepancy on the Media3 still-image proxy path.
     * Keep mixed-media HDR routing and existing required/needsIceLite rules intact. */
    static boolean preferIceLiteForSdrVisual(EditProject project) {
        return hasClipOpacity(project) || needsEffectPrerender(project)
                || (project.clips.size() == 1 && project.clips.get(0).image
                    && !project.clips.get(0).audioOnly
                    && !EditProject.audioTrack(project.clips.get(0).track));
    }
    public static boolean required(EditProject project) {
        return hasClipOpacity(project) || needsEffectPrerender(project) || withoutVisualClips(project) || com.blackice.bc1.core.RenderPlan.usesIceAudio(project) || project.clips.stream().anyMatch(c->c.audio.active()||!c.motion.curves.get(Motion.VOLUME).isEmpty()) || !project.overlays.isEmpty() || project.clips.size()>1 || (!project.clips.isEmpty()&&project.clips.get(0).image) || com.blackice.bc1.core.RenderPlan.usesBlend(project);
    }
    /** The render in flight, by project key; a second request for the same project joins it instead of restarting. */
    private String runningKey;
    private Listener current;
    private final Listener relay=new Listener(){
        @Override public void onProgress(int percent){if(current!=null)current.onProgress(percent);}
        @Override public void onReady(File file){Listener l=current;runningKey=null;if(l!=null)l.onReady(file);}
        @Override public void onError(String message){Listener l=current;runningKey=null;if(l!=null)l.onError(message);}
    };
    /** Whether a render for this project is in flight or already cached (the editor prepares one in the background). */
    public boolean preparing(){return runningKey!=null;}
    public void prepare(EditProject project,Listener listener) { prepare(project,listener,listener.acceptsSections()); }
    private void prepare(EditProject project,Listener listener,boolean split) {
        try {
            EditProject snapshot=ProjectStore.snapshot(project);
            String key=new PreviewIdentity(snapshot).whole();
            boolean parts=split&&snapshot.durationMs()>=16000&&assetLoaderFactory==null;
            String identity=(parts?"sections/":"")+key;
            if(transformer!=null){
                if(retirement.canJoin(identity)){current=listener;runningKey=identity;return;}
                // MediaCodec surface-input cancellation can race a dequeued GraphicBuffer on API
                // 35. Retire this render normally, keep only the newest replacement, and start it
                // after Media3's listener callback has drained.
                generation++;retirement.replace(new Pending(snapshot,listener,split,identity));
                runningKey=identity;current=listener;if(poll!=null)main.removeCallbacks(poll);poll=null;
                return;
            }
            if(identity.equals(runningKey)&&coreStop!=null){current=listener;return;}
            cancel();final int request=generation;
            directory.mkdirs();
            File completed=new File(directory,key+".mp4");
            if(completed.isFile()&&completed.length()>0){completed.setLastModified(System.currentTimeMillis());listener.onReady(completed);return;}
            if(!parts)trimCache(null);
            if(directory.getUsableSpace()<64L*1024*1024)throw new IOException("Free some storage to prepare the preview.");
            runningKey=identity;current=listener;timeoutRecoveries=0;final Listener out=relay;
            if(parts){
                final java.util.concurrent.atomic.AtomicBoolean stop=new java.util.concurrent.atomic.AtomicBoolean();
                coreStop=stop;
                new Thread(()->{
                    try{
                        File[] files=PreviewSections.build(context,snapshot,directory,stop,
                            n->main.post(()->{if(request==generation)out.onProgress(n);}));
                        main.post(()->{
                            if(request!=generation)return;
                            Listener next=current;coreStop=null;runningKey=null;current=null;
                            if(next==null)return;
                            if(files!=null)next.onSections(files);else prepare(snapshot,next,false);
                        });
                    }catch(Exception e){
                        main.post(()->{if(request==generation&&!stop.get()&&current!=null){
                            android.util.Log.w("BC1Preview","Falling back to full preview",e);
                            Listener next=current;cancel();prepare(snapshot,next,false);
                        }});
                    }
                },"bc1-preview-sections").start();
                return;
            }
            // A cancelled ICE Lite worker may still be unwinding when the next request starts.
            // Never let its cleanup delete a newer render of the same composition.
            partial=new File(directory,key+"."+java.util.UUID.randomUUID()+".part.mp4");
            // Keep HDR tone mapping on Media3 for the new SDR parity routes.
            if(needsIceLite(snapshot)||(preferIceLiteForSdrVisual(snapshot)&&!com.blackice.bc1.engine.bc.HdrCheck.anyHdr(context,snapshot))){prepareWithIceLite(snapshot,completed,request,out);return;}
            final File media3Partial=partial;
            retirement.begin(identity);
            transformer=new Transformer.Builder(context)
                    .setMaxDelayBetweenMuxerSamplesMs(muxerTimeoutMs)
                    .setAssetLoaderFactory(assetLoaderFactory!=null?assetLoaderFactory:CompositionFactory.assetLoader(context))
                    .setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setPortraitEncodingEnabled(true)
                    .setVideoFrameProcessorFactory(CompositionFactory.frameProcessor())
                    .setEncoderFactory(new DefaultEncoderFactory.Builder(context).setEnableFallback(true)
                            .setRequestedVideoEncoderSettings(new VideoEncoderSettings.Builder().setBitrate(2_000_000).build()).build())
                    .addListener(new Transformer.Listener(){
                        @Override public void onCompleted(Composition composition,ExportResult result){
                            TransformerCleanupBarrier.afterCallback(()->media3Completed(request,media3Partial,completed,out));
                        }
                        @Override public void onError(Composition composition,ExportResult result,ExportException error){
                            android.util.Log.e("BC1Preview", "Playback proxy failed (request="+request+", generation="+generation+")", error);
                            TransformerCleanupBarrier.afterCallback(()->media3Failed(request,media3Partial,completed,snapshot,out,error));
                        }
                    }).build();
            ProgressHolder progress=new ProgressHolder();
            poll=new Runnable(){@Override public void run(){
                if(request!=generation||transformer==null)return;
                if(media3Partial.length()>BUDGET||directory.getUsableSpace()<16L*1024*1024){fail(request,out,"Preview cache is full. Shorten the project or free storage; the project is preserved.");return;}
                int state=transformer.getProgress(progress);
                out.onProgress(state==Transformer.PROGRESS_STATE_AVAILABLE?progress.progress:-1);
                main.postDelayed(this,500);
            }};
            transformer.start(CompositionFactory.build(context,snapshot,false),media3Partial.getAbsolutePath());
            media3Started=true;
            // A short export can finish before Media3 exposes polled progress. Publish a real
            // start event once start() succeeds so Play/cancel never depends on that race.
            out.onProgress(PreviewStartSignal.value());
            main.post(poll);
        }catch(Exception error){runningKey=null;cancel();listener.onError(error.getMessage()==null?"Preview preparation failed.":error.getMessage());}
    }
    private Pending finishMedia3(File output){
        if(poll!=null)main.removeCallbacks(poll);poll=null;
        transformer=null;media3Started=false;if(partial==output)partial=null;
        return retirement.retired();
    }
    private void startPending(Pending next){
        runningKey=null;current=null;prepare(next.project,next.listener,next.split);
    }
    private void media3Completed(int request,File output,File completed,Listener listener){
        Pending next=finishMedia3(output);
        boolean saved=output.isFile()&&output.length()>0&&output.renameTo(completed);
        if(!saved)output.delete();else trimCache(completed);
        if(next!=null){startPending(next);return;}
        if(request!=generation||timeoutRecoveries>0)return;
        if(!saved){fail(request,listener,"Could not save the prepared preview.");return;}
        listener.onReady(completed);
    }
    private void media3Failed(int request,File output,File completed,EditProject snapshot,Listener listener,ExportException error){
        Pending next=finishMedia3(output);output.delete();
        if(next!=null){startPending(next);return;}
        if(request!=generation||timeoutRecoveries>0)return;
        if(error.errorCode==ExportException.ERROR_CODE_MUXING_TIMEOUT){
            // Media3 has retired its codecs and the callback queue is now idle. Recover this one
            // request using the independent ICE Lite renderer without overlapping codec cleanup.
            timeoutRecoveries++;
            android.util.Log.w("BC1Preview","Recovering stalled playback proxy with ICE Lite");
            listener.onProgress(-1);
            try{partial=new File(directory,completed.getName()+"."+java.util.UUID.randomUUID()+".part.mp4");prepareWithIceLite(snapshot,completed,request,listener,true);}
            catch(RuntimeException recoveryError){android.util.Log.e("BC1Preview","Could not start playback recovery",recoveryError);fail(request,listener,recoveryError.getMessage());}
            return;
        }
        fail(request,listener,error.getMessage());
    }
    /** More simultaneous video layers than Media3 can open: ICE Lite renders the preview (in passes if needed). */
    static boolean needsIceLite(EditProject project){
        if(withoutVisualClips(project)||com.blackice.bc1.core.RenderPlan.usesIceAudio(project))return true;
        if(project.clips.isEmpty()&&!project.overlays.isEmpty())return true;
        if(com.blackice.bc1.core.RenderPlan.usesBlend(project)||com.blackice.bc1.core.RenderPlan.usesOverlayEffects(project))return true;
        int decoders=0;
        try{for(int d:new com.blackice.bc1.core.RenderPlan(project,true).decoderDemand())decoders+=d;}catch(IllegalArgumentException noVisual){return false;}
        return decoders>com.blackice.bc1.core.ExportEngine.MEDIA3_MAX_DECODERS;
    }
    private void prepareWithIceLite(EditProject snapshot,File completed,int request,Listener listener){
        prepareWithIceLite(snapshot,completed,request,listener,false);
    }
    private void prepareWithIceLite(EditProject snapshot,File completed,int request,Listener listener,boolean recovering){
        final File target=partial;final java.util.concurrent.atomic.AtomicBoolean stop=new java.util.concurrent.atomic.AtomicBoolean();coreStop=stop;
        new Thread(()->{
            try{
                // CompositionFactory has already prepared a tone-mapped source for
                // this emulator route. Recover only from the exact cached, positively
                // verified SDR intermediate; never send original HDR to ICE Lite.
                EditProject renderSource = recovering ? HdrPreviewRecovery.select(snapshot,
                        p -> com.blackice.bc1.engine.bc.HdrCheck.anyHdr(context,p),
                        p -> HdrSoftwareProxy.cached(context,p),
                        p -> HdrSoftwareProxy.verifiedSdr(context,p)) : snapshot;
                new com.blackice.bc1.engine.bc.BcExporter(context,renderSource,
                        com.blackice.bc1.core.ExportPlanner.fixed(snapshot.previewHeight,snapshot.frameRate,com.blackice.bc1.core.VideoCodec.H264,snapshot.ratioName()),
                        stop,p->{
                            if(target.length()>BUDGET||directory.getUsableSpace()<16L*1024*1024)
                                throw new IllegalStateException("Free more space for playback.");
                            main.post(()->{if(request==generation)listener.onProgress(p);});
                        }).previewSemantics(true).export(target);
                main.post(()->{
                    if(request!=generation){target.delete();return;}
                    coreStop=null;
                    if(!target.renameTo(completed)){fail(request,listener,"Could not save the prepared preview.");return;}
                    partial=null;trimCache(completed);listener.onReady(completed);
                });
            }catch(java.util.concurrent.CancellationException cancelled){target.delete();
            }catch(Throwable error){android.util.Log.e("BC1Preview","ICE Lite playback render failed",error);main.post(()->fail(request,listener,String.valueOf(error.getMessage())));}
        },"bc1-ice-preview").start();
    }
    private void fail(int request,Listener listener,String message){
        if(request!=generation)return;Listener target=listener==relay?current:listener;cancel();if(target!=null)target.onError(message==null?"Preview preparation failed.":message);
    }
    private void trimCache(File keep){
        File[] files=directory.listFiles((d,n)->n.endsWith(".mp4"));if(files==null)return;
        Arrays.sort(files,Comparator.comparingLong(File::lastModified));long bytes=0;
        for(File file:files)bytes+=file.length();
        for(File file:files)if(!file.equals(keep)&&(file.getName().endsWith(".part.mp4")||bytes>BUDGET/2)){
            long length=file.length();if(file.delete())bytes-=length;
        }
    }
    public void cancel(){
        generation++;runningKey=null;current=null;if(poll!=null)main.removeCallbacks(poll);poll=null;
        // Do not call Transformer.cancel() on an active surface encoder. API 35 can release the
        // GraphicBufferSource while CodecLooper still returns a dequeued frame (run 50676526637).
        // Its normal callback performs cleanup and may then start the latest queued request.
        if(transformer!=null&&media3Started)retirement.abandonReplacement();
        else if(transformer!=null){transformer=null;retirement.abortBeforeStart();}
        else if(retirement.active())retirement.abortBeforeStart();
        if(coreStop!=null){coreStop.set(true);coreStop=null;}
        if(transformer==null&&partial!=null){partial.delete();partial=null;}
    }
    @Override public void close(){cancel();}
}
