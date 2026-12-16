package com.blackice.bc1;

import android.net.Uri;
import com.blackice.bc1.editor.*;
import com.blackice.bc1.engine.bc.BcExporter;
import com.blackice.bc1.engine.bc.HdrCheck;
import java.io.File;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** A compound clip contains a playable render and an editable, self-contained timeline snapshot. */
final class NestedTimelines {
    private NestedTimelines() {}
    static void show(EditorActivity a) {
        if (!a.editable()) return;
        EditProject.Clip c=a.clip();
        if(c!=null && c.nestedSource!=null){
            new TraceDialogBuilder(a).setTitle("Nested timeline").setItems(
                new String[]{"Open editable copy","Refresh from saved project…","Insert another timeline…"},
                (d,i)->{if(i==0)extract(a,c.nestedSource);else choose(a,i==1?c.id:null);}).show();
        }else choose(a,null);
    }
    private static void extract(EditorActivity a,String snapshot) {
        a.io.execute(()->{
            try{
                EditProject p=ProjectStore.decode(snapshot);
                p.id=UUID.randomUUID().toString();
                p.name=p.name.substring(0,Math.min(106,p.name.length()))+" (timeline)";
                a.store.save(p);
                a.main.post(()->{if(!a.isDestroyed()&&a.editable())a.openProject(p.id);});
            }catch(Exception ex){a.main.post(()->a.tell("Cannot open timeline. "+ex.getMessage()));}
        });
    }
    private static void choose(EditorActivity a,String replacement) {
        String parent=a.project.id;
        a.io.execute(()->{
            ArrayList<ProjectStore.Entry> items=new ArrayList<>(a.store.recent());
            items.removeIf(e->e.id.equals(parent));
            a.main.post(()->{
                if(a.isDestroyed()||!a.project.id.equals(parent))return;
                if(items.isEmpty()){a.tell("Save another project first to use it as a nested timeline.");return;}
                new TraceDialogBuilder(a).setTitle(replacement==null?"Insert saved timeline":"Refresh selected timeline")
                    .setItems(items.stream().map(e->e.name).toArray(String[]::new),(d,i)->{
                        String id=items.get(i).id;
                        new TraceDialogBuilder(a).setTitle("Render an editable copy?")
                            .setMessage("The saved timeline and its media stay available in the new clip. Select the clip and return to Nested timelines to edit a copy or refresh it. Changes to other projects never replace your cut automatically.")
                            .setNegativeButton("Cancel",null).setPositiveButton("Render",(dialog,b)->render(a,id,replacement)).show();
                    }).show();
            });
        });
    }
    static int availableTrack(EditProject p,long start,long duration) {
        outer:for(int t=1;t<=EditProject.LAST_LAYER;t++){
            if(p.tracks[t].locked||p.tracks[t].hidden)continue;
            for(EditProject.Placement pos:p.placements())if(pos.clip.track==t&&pos.startMs<start+duration&&pos.endMs>start)continue outer;
            return t;
        }
        throw new IllegalArgumentException("Free an unlocked visual track for this timeline.");
    }
    static void validateChild(EditProject child){
        if(child.durationMs()<EditProject.MIN_CLIP_MS)throw new IllegalArgumentException("The selected project is empty.");
        for(EditProject.Clip c:child.clips)if(c.nestedSource!=null)throw new IllegalArgumentException("Only one level of nesting is supported.");
    }
    private static void render(EditorActivity a,String id,String replacement) {
        if(!a.editable())return;
        if(replacement!=null&&(a.clip()==null||!replacement.equals(a.clip().id)||!a.layerEditable()))return;
        a.pausePlayback();a.releasePreview();a.previewProxy.cancel();a.main.removeCallbacks(a.warmPreview);
        String parent=a.project.id;long at=a.project.playheadMs;
        AtomicBoolean stop=new AtomicBoolean();
        android.app.AlertDialog progress=new TraceDialogBuilder(a).setTitle("Rendering timeline")
            .setMessage("Preparing media…").setNegativeButton("Cancel",(d,w)->stop.set(true))
            .setOnCancelListener(d->stop.set(true)).show();
        a.importing=true;
        a.io.execute(()->{
            File dir=new File(a.getFilesDir(),"media");
            File file=new File(dir,"timeline-"+UUID.randomUUID()+".mp4");
            try{
                EditProject child=a.store.load(id);validateChild(child);
                if(HdrCheck.anyHdr(a,child))throw new IllegalArgumentException("Use SDR media for nested timelines.");
                if(!dir.isDirectory()&&!dir.mkdirs())throw new java.io.IOException("No media storage.");
                String json=ProjectStore.encode(child);
                if(json.length()>2000000)throw new IllegalArgumentException("The nested project is too large.");
                BcExporter exporter=new BcExporter(a,child,1080,stop,p->{
                    if(a.isDestroyed())stop.set(true);
                    else a.main.post(()->{if(progress.isShowing())progress.setMessage("Rendering "+p+"%");});
                });
                exporter.export(file);
                a.main.post(()->{
                    a.importing=false;
                    if(!a.isDestroyed())progress.dismiss();
                    if(stop.get()||a.isDestroyed()||!parent.equals(a.project.id)){file.delete();return;}
                    String uri=Uri.fromFile(file).toString();
                    a.edit("Nested timeline ready",()->{
                        EditProject.Clip c=new EditProject.Clip();
                        if(replacement!=null){
                            c=a.clip();
                            if(c==null||!replacement.equals(c.id)||a.project.tracks[c.track].locked||c.reversed)
                                throw new IllegalArgumentException("Select the unlocked forward timeline before refreshing.");
                            if(c.outMs>child.durationMs())throw new IllegalArgumentException("The replacement is shorter than the current trim.");
                        }else{
                            c.startMs=at;c.outMs=child.durationMs();c.volume=1;
                            c.track=availableTrack(a.project,at,c.outMs);
                            a.project.clips.add(c);
                        }
                        c.uri=uri;c.nestedSource=json;c.name="Timeline • "+child.name;c.sourceDurationMs=child.durationMs();
                        c.width=exporter.spec().width;c.height=exporter.spec().height;
                    });
                    for(int i=0;i<a.project.clips.size();i++)if(uri.equals(a.project.clips.get(i).uri)){a.selectClip(i,false);return;}
                    file.delete();
                });
            }catch(Exception e){
                file.delete();
                a.main.post(()->{a.importing=false;if(!a.isDestroyed()){progress.dismiss();a.tell(stop.get()?"Timeline cancelled":"Timeline unavailable. "+e.getMessage());a.showLive();}});
            }
        });
    }
}
