package com.blackice.bc1;

import android.Manifest;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.SystemClock;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.LayerOps;
import java.io.File;
import java.io.IOException;
import java.util.UUID;

/** A foreground-only take. Microphone access starts after an explicit countdown. */
final class VoiceOver {
    static final int REQUEST=731;
    private final EditorActivity a;
    private AlertDialog status;
    private MediaRecorder mic;
    private File recording;
    private String projectId;
    private long at, countdownEnd, started;

    VoiceOver(EditorActivity owner){a=owner;}

    void request(long position){
        if(!a.editable()||status!=null)return;
        if(a.project.clips.size()>=100||a.project.library.size()>=EditProject.LIBRARY_LIMIT){
            a.tell(a.project.clips.size()>=100?"Free a timeline clip slot before recording.":"Free a Project Media slot before recording.");return;
        }
        projectId=a.project.id;
        at=Math.max(0,position);
        if(findLane(EditProject.MIN_CLIP_MS)<0){
            a.tell("Choose a point with room on an unlocked, unmuted audio lane.");return;
        }
        a.pausePlayback();
        if(a.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQUEST);
            return;
        }
        confirm();
    }

    void permissionResult(){
        if(a.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED){
            confirm();
        }else{
            new TraceDialogBuilder(a).setTitle("Allow the microphone for voice-over")
                .setMessage("You can keep editing without microphone access.")
                .setPositiveButton("App settings",(d,w)->a.openAppSettings())
                .setNegativeButton("Close",null).show();
        }
    }

    private void confirm(){
        if(!a.project.id.equals(projectId)||!a.editable()||a.isFinishing())return;
        new TraceDialogBuilder(a).setTitle("Record voice-over")
            .setMessage("The take starts at "+EditorActivity.clock(at)+". Recording begins after three seconds. Playback stays paused. Leaving the editor discards an unfinished take.")
            .setPositiveButton("Start countdown",(d,w)->countdown())
            .setNegativeButton("Cancel",null).show();
    }

    private void countdown(){
        if(status!=null||!a.active||!a.editable()||!a.project.id.equals(projectId))return;
        a.releasePreview();
        countdownEnd=SystemClock.elapsedRealtime()+3000;
        status=new TraceDialogBuilder(a).setTitle("Voice-over").setMessage("Starting in 3…")
            .setCancelable(false).setNegativeButton("Discard",(d,w)->discard())
            .setPositiveButton("Stop and keep",(d,w)->keep()).show();
        status.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        status.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        a.main.post(tick);
    }

    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(status==null)return;
            if(!a.active||!a.project.id.equals(projectId)){discard();return;}
            long now=SystemClock.elapsedRealtime();
            if(mic==null && now<countdownEnd){
                status.setMessage("Starting in "+((countdownEnd-now+999)/1000)+"…");
            }else{
                if(mic==null&&!begin())return;
                long elapsed=Math.max(0,SystemClock.elapsedRealtime()-started);
                status.setMessage("Recording   "+EditorActivity.clock(elapsed)+"\nAt "+EditorActivity.clock(at));
                status.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(elapsed>=500);
            }
            a.main.postDelayed(this,100);
        }
    };

    @SuppressWarnings("deprecation")
    private boolean begin(){
        try {
            if(a.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                throw new IOException("Microphone access is off.");
            File folder=new File(a.getFilesDir(),"media");
            if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("Cannot create media folder.");
            long room=folder.getUsableSpace()-64L*1024*1024;
            if(room<1024*1024)throw new IOException("Free storage before recording.");
            recording=new File(folder,UUID.randomUUID()+".source");
            mic=new MediaRecorder();
            mic.setAudioSource(MediaRecorder.AudioSource.MIC);
            mic.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mic.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mic.setAudioChannels(1);
            mic.setAudioSamplingRate(48000);
            mic.setAudioEncodingBitRate(128000);
            mic.setOutputFile(recording.getAbsolutePath());
            mic.setMaxFileSize(room);
            mic.setOnInfoListener((r,what,extra)->{
                if(r==mic&&what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED){
                    finishTake(true);a.tell("Recording stopped at the storage limit.");
                }
            });
            mic.setOnErrorListener((r,what,extra)->{
                if(r==mic){discard();a.tell("Microphone recording interrupted.");}
            });
            mic.prepare();
            mic.start();
            started=SystemClock.elapsedRealtime();
            return true;
        }catch(IOException|RuntimeException error){
            discard();a.tell("Cannot start microphone. "+error.getMessage());return false;
        }
    }

    void discard(){
        if(status==null&&mic==null&&recording==null)return;
        closeRecorder();
        if(recording!=null){recording.delete();recording=null;}
    }

    private void closeRecorder(){
        a.main.removeCallbacks(tick);
        if(mic!=null){
            try{mic.release();}catch(RuntimeException ignored){}
            mic=null;
        }
        if(status!=null){status.dismiss();status=null;}
    }

    private void keep(){finishTake(false);}

    private void finishTake(boolean automaticStop){
        if(mic==null||recording==null)return;
        try{mic.stop();}
        catch(RuntimeException failed){
            // A recorder may already have finalized when it reaches its file limit.
            if(!automaticStop){
                discard();a.tell("Could not finish the take. Try a longer recording.");return;
            }
        }
        closeRecorder();
        File file=recording;
        recording=null;
        a.importing=true;
        a.io.execute(()->{
            try{
                long duration;
                try(MediaMetadataRetriever reader=new MediaMetadataRetriever()){
                    reader.setDataSource(file.getAbsolutePath());
                    duration=Long.parseLong(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                    if(duration<EditProject.MIN_CLIP_MS)throw new IOException("The take was too short.");
                }
                a.main.post(()->insert(file,duration));
            }catch(Exception error){
                file.delete();
                a.main.post(()->{a.importing=false;if(!a.isDestroyed())a.tell("Recording unavailable. "+error.getMessage());});
            }
        });
    }

    private int findLane(long duration){
        for(int t=EditProject.AUDIO_FIRST;t<=EditProject.AUDIO_LAST;t++){
            if(!a.project.tracks[t].locked&&!a.project.tracks[t].muted&&
                LayerOps.free(a.project,t,at,at+duration,-1))return t;
        }
        return -1;
    }

    private void insert(File file,long duration){
        a.importing=false;
        if(a.isDestroyed()||a.isFinishing()||!a.project.id.equals(projectId)){file.delete();return;}
        EditProject.Clip c=new EditProject.Clip();
        c.uri=Uri.fromFile(file).toString();
        c.name="Voice-over "+EditorActivity.clock(at);
        c.audioOnly=true;c.volume=1;c.outMs=c.sourceDurationMs=duration;
        c.startMs=at;c.track=findLane(duration);
        boolean place=c.track>=0;
        a.edit(place?"Voice-over recorded":"Audio lanes occupied. Voice-over saved to Project Media.",()->{
            if(place)a.project.clips.add(c);
            else a.project.library.add(EditProject.asset(c));
        });
        if(a.project.clips.contains(c)){
            a.selectClip(a.project.clips.indexOf(c),false);
            a.loadWaveform(c,true);
        }else if(a.project.libraryIndex(c.uri)<0)file.delete();
    }
}
