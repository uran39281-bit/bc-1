package com.blackice.bc1.editor;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.json.*;

/** Preview-only identity. Never use this to decide whether the document has been saved. */
public final class PreviewIdentity {
    public static final long PART_MS=8000;
    private final JSONObject base;
    private final JSONArray clips, overlays;
    private final List<EditProject.Placement> placed;
    private final boolean linked;
    private final long duration;
    public PreviewIdentity(EditProject p) throws JSONException {
        placed=p.placements();duration=p.durationMs();
        base=new JSONObject(ProjectStore.encode(p));
        // Invalidate proxies made before exact fractional-speed and HDR trim sampling.
        base.put("previewPipeline", 10);
        for(String k:new String[]{"library","markers","landmarks","playheadMs","loopInMs","loopOutMs","appliedCaptionJobId","name"})base.remove(k);
        JSONArray tracks=base.getJSONArray("tracks");
        clips=base.getJSONArray("clips"); overlays=base.getJSONArray("overlays");
        for(int i=0;i<tracks.length();i++){
            JSONObject t=tracks.getJSONObject(i);
            t.remove("locked");t.remove("collapsed");t.remove("name");t.remove("color");
        }
        boolean dependencies=false;
        for(int i=0;i<clips.length();i++){
            JSONObject c=clips.getJSONObject(i);EditProject.Placement pos=placed.get(i);
            identifyParameterRenderer(c,pos.clip);
            c.remove("name");c.remove("nestedSource");c.remove("forwardUri");c.remove("forwardName");
            c.put("startAt",pos.startMs).put("incoming",pos.incomingMs).put("outgoing",pos.outgoingMs);
            dependencies|=pos.clip.parentId!=null||pos.clip.audio.duckDb>0;
        }
        for(int i=0;i<overlays.length();i++){
            JSONObject o=overlays.getJSONObject(i);o.remove("locked");o.remove("name");
            EditProject.Overlay layer=p.overlays.get(i);
            identifyParameterRenderer(o,layer);
            dependencies|=layer.parentId!=null||layer.visualizerClipId!=null||layer.solo;
        }
        if(base.has("music"))base.getJSONObject("music").remove("name");
        linked=dependencies;
    }
    // Earlier builds could store the curves but bake static controls. Only
    // invalidate sections containing affected layers, leaving other caches intact.
    private static void identifyParameterRenderer(JSONObject state,EditProject.EffectLayer layer)throws JSONException{
        for(EffectInstance effect:layer.effects())if(effect.hasParameterAnimation()){
            state.put("parameterRenderer",1);
            return;
        }
    }
    public int count(){return (int)Math.max(1,(duration+PART_MS-EditProject.MIN_CLIP_MS)/PART_MS);}
    public long end(int index){return index==count()-1?duration:(index+1)*PART_MS;}
    public String whole()throws JSONException{return key(0,duration);}
    public String part(int index)throws JSONException{return key(index*PART_MS,end(index));}
    private String key(long start,long end)throws JSONException{
        JSONArray cc=clips,oo=overlays;
        // Keep all inputs for cross-layer dependencies. Never invalidate the wrong side of a dissolve.
        if(!linked&&(start!=0||end!=duration)){
            cc=new JSONArray();oo=new JSONArray();
            for(int i=0;i<placed.size();i++){
                EditProject.Placement p=placed.get(i);
                if(p.endMs>=start&&p.startMs<=end)cc.put(clips.get(i));
            }
            for(int i=0;i<overlays.length();i++){
                // Membership and effect state must come from the same snapshot.
                JSONObject o=overlays.getJSONObject(i);
                if(o.getLong("endMs")>=start&&o.getLong("startMs")<=end)oo.put(o);
            }
        }
        base.put("clips",cc).put("overlays",oo).put("fromMs",start).put("untilMs",end);
        return DocumentIdentity.hash(base.toString().getBytes(StandardCharsets.UTF_8));
    }
}
