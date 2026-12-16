package com.blackice.bc1;

import android.app.AlertDialog;
import com.blackice.bc1.editor.AudioWaveform;
import com.blackice.bc1.editor.Beats;
import com.blackice.bc1.editor.EditProject;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;

/** Analyze a captured selection off the UI thread. A result never replaces existing cues. */
final class AudioCueTools {
    private enum Mode { BEAT, SILENCE, DUCK }
    private final EditorActivity a;
    private final EditProject.Clip clip;
    private final String uri,projectId;
    private final long revision,start,in,out;
    private final boolean loop;
    private final float speed;

    private AudioCueTools(EditorActivity a,EditProject.Clip c){
        this.a=a;
        projectId=a.project.id;
        revision=a.editRevision;
        clip=c;
        EditProject.Music music=a.project.music;
        uri=c==null?music.uri:c.uri;
        start=c==null?music.startMs:a.project.placements().get(a.project.clips.indexOf(c)).startMs;
        in=c==null?music.inMs:c.inMs;
        out=c==null?music.outMs:c.outMs;
        loop=c==null&&music.loop;
        speed=c==null?1:c.speed;
    }

    static void beats(EditorActivity a){
        if(!a.editable())return;
        if(a.clip()!=null&&!a.clip().image){new AudioCueTools(a,a.clip()).analyze(Mode.BEAT,0,0);return;}
        List<String> labels=new ArrayList<>();
        List<EditProject.Clip> items=new ArrayList<>();
        if(a.project.music!=null){items.add(null);labels.add("Music · "+a.project.music.name);}
        for(EditProject.Placement p:a.project.placements())if(!p.clip.image){
            items.add(p.clip);labels.add(EditorActivity.clock(p.startMs)+"  "+p.clip.name);
        }
        if(labels.isEmpty()){a.tell("Add an audio clip, video or music track first.");return;}
        new TraceDialogBuilder(a).setTitle("Detect beats from")
            .setItems(labels.toArray(new String[0]),(d,i)->{
                EditProject.Clip source=items.get(i);
                if(source==null?a.project.music!=null:a.project.clips.contains(source))
                    new AudioCueTools(a,source).analyze(Mode.BEAT,0,0);
            }).setNegativeButton("Cancel",null).show();
    }

    static void silence(EditorActivity a){
        if(!AudioToolsPanel.ready(a))return;
        new AudioCueTools(a,a.clip()).analyze(Mode.SILENCE,0,0);
    }

    static void duck(EditorActivity a){
        if(!AudioToolsPanel.ready(a))return;
        EditProject.Clip c=a.clip();
        AudioCueTools source=new AudioCueTools(a,c);
        String[] choices=c.audio.duckDb==0?new String[]{"Light · −6 dB","Medium · −12 dB","Strong · −18 dB"}:
            new String[]{"Light · −6 dB","Medium · −12 dB","Strong · −18 dB","Remove ducking",
                         c.audio.duckBypassed?"Restore ducking and listen":"Bypass and listen"};
        new TraceDialogBuilder(a).setTitle("Lower music under this clip")
            .setItems(choices,(d,i)->{
                if(!source.current() || !a.layerEditable())return;
                if(i==3){a.edit("Music ducking off",c.audio::clearDucking);return;}
                if(i==4){
                    a.edit(c.audio.duckBypassed?"Music ducking restored":"Music ducking bypassed",
                        ()->c.audio.duckBypassed=!c.audio.duckBypassed);
                    long local=Math.max(0,Math.round((c.audio.voiceWindows.length==0?0:
                        c.audio.voiceWindows[0]-c.inMs)/(double)c.speed));
                    a.seek(source.start+Math.max(0,Math.min(c.durationMs()-100,local-250)));
                    a.preparePreview(true);
                    return;
                }
                if(a.project.music==null){
                    new TraceDialogBuilder(a).setTitle("Add a music track first")
                        .setMessage("Choose a background track, then select the narration clip and turn on Music ducking.")
                        .setPositiveButton("Add music",(v,w)->a.pick(EditorActivity.MUSIC,"audio/*"))
                        .setNegativeButton("Cancel",null).show();
                    return;
                }
                new TraceDialogBuilder(a).setTitle("Return to full music volume")
                    .setItems(new String[]{"Fast · 150 ms","Normal · 350 ms","Slow · 750 ms"},
                        (v,j)->source.analyze(Mode.DUCK,(i+1)*6,new int[]{150,350,750}[j]))
                    .setNegativeButton("Cancel",null).show();
            }).setNegativeButton("Cancel",null).show();
    }

    private boolean current(){
        if(a.isDestroyed()||a.isFinishing()||!a.active)return false;
        if(!a.project.id.equals(projectId)||revision!=a.editRevision||
            clip!=null&&!a.project.clips.contains(clip)){
            a.tell("The project changed. Run the audio analysis again.");
            return false;
        }
        return true;
    }

    private void analyze(Mode mode,int attenuation,int release){
        if(!current()||!a.editable())return;
        a.pausePlayback();
        if(a.previewPending)a.releasePreview();
        String title=mode==Mode.BEAT?"Detecting beats":mode==Mode.SILENCE?"Finding pauses":"Analyzing narration";
        AlertDialog progress=new TraceDialogBuilder(a).setTitle(title).setMessage("Analyzing audio on this device…")
            .setCancelable(false).setNegativeButton("Cancel",null).show();
        Future<?> work=a.io.submit(()->{
            try{
                float[] peaks=AudioWaveform.analyze(a.getApplicationContext(),uri,in,out);
                long duration=out-in;
                Runnable action;
                if(mode==Mode.DUCK){
                    long[] windows=Beats.voiceWindows(peaks,duration,in);
                    action=()->{
                        if(windows.length==0){a.tell("No narration above −40 dBFS in this range.");return;}
                        if(a.clip()==clip&&a.layerEditable())a.edit("Music ducking enabled",()->{
                            clip.audio.duckBypassed=false;clip.audio.duckDb=attenuation;clip.audio.duckReleaseMs=release;
                            clip.audio.voiceWindows=windows;
                        });
                    };
                }else if(mode==Mode.SILENCE){
                    List<long[]> intervals=Beats.intervals(peaks,duration,.01f,true,Math.round(400*speed));
                    action=()->reviewSilence(intervals);
                }else{
                    List<Long> times=Beats.detect(peaks,duration,250);
                    action=()->reviewCues(times,"Beat markers");
                }
                a.main.post(()->{
                    if(!progress.isShowing())return;
                    progress.dismiss();
                    if(current())action.run();
                });
            }catch(Exception error){
                a.main.post(()->{
                    if(!progress.isShowing())return;
                    progress.dismiss();
                    if(current())a.tell("Audio analysis failed. "+error.getMessage());
                });
            }
        });
        a.audioAnalysis=progress;
        progress.setOnDismissListener(ignored->{
            work.cancel(true);
            if(a.audioAnalysis==progress)a.audioAnalysis=null;
        });
    }

    private void reviewSilence(List<long[]> spans){
        if(spans.isEmpty()){a.tell("No pauses of at least 0.4 s below −40 dBFS.");return;}
        int count=Math.min(500,spans.size());
        String[] labels=new String[count];
        List<Long> times=new ArrayList<>();
        for(int i=0;i<count;i++){
            long[] r=spans.get(i);
            labels[i]=EditorActivity.clock(start+Math.round(r[0]/(double)speed))+"  –  "+
                EditorActivity.clock(start+Math.round(r[1]/(double)speed));
            times.add(r[0]);
        }
        new TraceDialogBuilder(a).setTitle("Quiet ranges · "+count+" of "+spans.size())
            .setItems(labels,(d,i)->{if(current())a.seek(start+Math.round(times.get(i)/(double)speed));})
            .setPositiveButton("Mark starts",(d,i)->{if(current())reviewCues(times,"Pause starts");})
            .setNegativeButton("Close",null).show();
    }

    private void reviewCues(List<Long> local,String title){
        Beats.Merge result=Beats.merge(a.project.markers,local,start,out-in,speed,a.project.durationMs(),loop);
        String message=result.added+" new, "+a.project.markers.size()+" existing. "+
            (result.skipped==0?"":"Skipped "+result.skipped+" at the 500-cue limit. ")+
            "Existing cues will remain in place.";
        AlertDialog.Builder review=new TraceDialogBuilder(a).setTitle(title).setMessage(message)
            .setNegativeButton(result.added>0?"Cancel":"Close",null);
        if(result.added>0)review.setPositiveButton("Add "+result.added,(d,w)->{
            if(current())a.edit(title+" added ("+result.added+")",()->{
                a.project.markers.clear();a.project.markers.addAll(result.times);
            });
        });
        if(result.added>0){
            List<Long> proposed=new ArrayList<>(result.times);
            proposed.removeAll(a.project.markers);
            CueAudition audio=new CueAudition(a,uri,start,in,out,speed,proposed);
            review.setView(audio.controls(message));
            review.setMessage(null);
            AlertDialog dialog=review.show();
            a.audioAnalysis=dialog;
            dialog.setOnDismissListener(v->{
                audio.stop();
                if(a.audioAnalysis==dialog)a.audioAnalysis=null;
            });
        }else review.show();
    }
}
