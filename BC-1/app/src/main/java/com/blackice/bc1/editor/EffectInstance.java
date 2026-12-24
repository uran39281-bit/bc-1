package com.blackice.bc1.editor;

import com.blackice.bc1.core.EffectCatalog;
import com.blackice.bc1.core.EffectGroups;
import java.util.*;
import org.json.*;

/** A stack slot. Mix and bypass apply to the slot. Each mode owns its controls and strength keys. */
public final class EffectInstance {
    public String id;
    public int type;
    public float intensity, mix=1f;
    public float[] params;
    public Motion motion;
    private EffectParameterMotion parameterMotion;
    public boolean enabled=true;
    public JSONObject settings=new JSONObject();
    private Map<Integer,EffectInstance> modes=Collections.emptyMap();

    public EffectInstance(int type){
        this(UUID.randomUUID().toString(),type,EffectCatalog.defaultStrength(type),null,new Motion(),true);
        try{
            if(type>=70 && type<=77)settings.put("mixerV2",true);
            if(type==35)settings.put("mirrorFade",true);
        }
        catch(JSONException impossible){throw new IllegalStateException(impossible);}
    }
    EffectInstance(String id,int type,float intensity,float[] params,Motion motion,boolean enabled){
        this.id=id;this.type=type;this.intensity=intensity;this.params=params;this.motion=motion;this.enabled=enabled;
        if(type>0&&EffectCatalog.valid(type))parameterMotion=new EffectParameterMotion(type);
    }
    public float[] resolved(){return EffectCatalog.resolve(type,params);}
    public EffectParameterMotion parameterMotion(){
        if(parameterMotion==null)throw new IllegalStateException("No effect selected");
        return parameterMotion;
    }
    public float[] resolvedAt(long sourceMs){return parameterMotion==null?resolved():parameterMotion.resolve(params,sourceMs);}
    boolean hasParameterAnimation(){
        if(parameterMotion!=null && parameterMotion.animated())return true;
        for(EffectInstance saved:modes.values())if(saved.hasParameterAnimation())return true;
        return false;
    }
    void remapParameters(long fromMs,long toMs,double ratio){
        SourceClock.checkRatio(ratio);
        Map<EffectParameterMotion,EffectParameterMotion> staged=new IdentityHashMap<>();
        stageParameterRemap(fromMs,toMs,ratio,staged);
        for(Map.Entry<EffectParameterMotion,EffectParameterMotion> entry:staged.entrySet())
            entry.getKey().replaceWith(entry.getValue());
    }
    private void stageParameterRemap(long fromMs,long toMs,double ratio,
                                     Map<EffectParameterMotion,EffectParameterMotion> staged){
        if(parameterMotion!=null){
            EffectParameterMotion mapped=parameterMotion.copy();
            mapped.remap(fromMs,toMs,ratio);
            staged.put(parameterMotion,mapped);
        }
        for(EffectInstance saved:modes.values())saved.stageParameterRemap(fromMs,toMs,ratio,staged);
    }
    public float strength(long sourceMs){return motion.value(Motion.INTENSITY,sourceMs,intensity);}
    public boolean hasMode(int mode){return mode==type||modes.containsKey(mode);}
    public boolean hasOtherModes(){return !modes.isEmpty();}
    public float[] modeParams(int mode){
        EffectInstance e=mode==type?this:modes.get(mode);
        return e==null?null:e.resolved();
    }
    /** Evaluated controls for one saved mode at the clip source time. */
    public float[] modeParamsAt(int mode,long sourceMs){
        EffectInstance e=mode==type?this:modes.get(mode);
        return e==null?null:e.resolvedAt(sourceMs);
    }
    /** A combined card can expose a control before its sibling mode exists.
     * Reading a control must never create a mode or change the rendered grade. */
    public int parameterState(int mode,int control,long sourceMs,long tolerance){
        EffectInstance e=mode==type?this:modes.get(mode);
        if(e==null||!e.parameterMotion().animated(control))return Keyframes.STATIC;
        return e.parameterMotion().near(control,sourceMs,tolerance)==null?Keyframes.ANIMATED:Keyframes.ON_KEY;
    }
    private EffectInstance editableMode(int mode,int control){
        requireSibling(mode);
        if(control<0||control>=EffectCatalog.paramCount(mode))throw new IllegalArgumentException("Unknown effect control");
        if(mode==type)return this;
        if(!modes.containsKey(mode)){
            EffectInstance sibling=new EffectInstance(mode);
            MixerShader.neutralizeNewMode(sibling);
            if(modes.isEmpty())modes=new TreeMap<>();
            modes.put(mode,sibling);
        }
        return modes.get(mode);
    }
    public void toggleParameter(int mode,int control,long sourceMs,long tolerance){
        EffectInstance e=editableMode(mode,control);
        EffectParameterMotion track=e.parameterMotion();
        Motion.Key key=track.near(control,sourceMs,tolerance);
        if(key==null){
            track.put(control,new Motion.Key(sourceMs,e.resolvedAt(sourceMs)[control]));
        }else{
            track.remove(control,key.timeMs);
            if(!track.animated(control)){
                e.params=e.resolved();
                e.params[control]=key.value;
            }
        }
    }
    /** A ruler edits static values until keyed. Keep the key's identity, exact
     * time and interpolation when adjusting it within half a display frame. */
    public void editParameter(int mode,int control,long sourceMs,long tolerance,float value){
        if(!Motion.allowed(Motion.INTENSITY,value))throw new IllegalArgumentException("Invalid effect value");
        EffectInstance e=editableMode(mode,control);
        EffectParameterMotion track=e.parameterMotion();
        if(!track.animated(control)){
            e.params=e.resolved();
            e.params[control]=value;
            return;
        }
        Motion.Key key=track.near(control,sourceMs,tolerance);
        if(key==null)key=new Motion.Key(sourceMs,value);
        else key.value=value;
        track.put(control,key);
    }
    public float modeStrength(int mode,long sourceMs){
        EffectInstance e=mode==type?this:modes.get(mode);
        return e==null?0:e.strength(sourceMs);
    }
    public void setModeParams(int mode,float[] values){
        requireSibling(mode);
        EffectInstance e=this;
        if(mode!=type){
            if(modes.isEmpty())modes=new TreeMap<>();
            e=modes.computeIfAbsent(mode,EffectInstance::new);
        }
        e.params=values==null?null:values.clone();
    }
    private void requireSibling(int mode){
        if(mode<=0||!EffectCatalog.valid(mode)||EffectGroups.entry(mode)!=EffectGroups.entry(type))
            throw new IllegalArgumentException("Choose a mode from this effect.");
    }
    Collection<EffectInstance> savedModes(){return modes.values();}

    /** First slot mirrors the original clip fields without copying LUTs or keys on every frame. */
    EffectInstance primaryView(String identity,int mode,float value,float[] controls,Motion layerMotion,boolean active){
        EffectInstance view=new EffectInstance(identity,mode,value,controls,layerMotion,active);
        if(mode==type){view.mix=mix;view.settings=settings;view.modes=modes;view.parameterMotion=parameterMotion;}
        return view;
    }

    static Motion strengthTrack(Motion from){
        Motion result=new Motion();
        transferStrength(from,result);
        return result;
    }
    static void transferStrength(Motion from,Motion to){
        if(from==to)return;
        List<Motion.Key> keys=to.curves.get(Motion.INTENSITY);
        keys.clear();
        for(Motion.Key key:from.curves.get(Motion.INTENSITY))keys.add(key.copy());
    }
    /** Clone mutable JSON containers, sharing immutable strings such as a large encoded cube. */
    private static Object detached(Object value)throws JSONException{
        if(value instanceof JSONObject){
            JSONObject obj=(JSONObject)value,copy=new JSONObject();
            Iterator<String> names=obj.keys();
            while(names.hasNext()){String k=names.next();copy.put(k,detached(obj.get(k)));}
            return copy;
        }
        if(value instanceof JSONArray){
            JSONArray a=(JSONArray)value,b=new JSONArray();
            for(int i=0;i<a.length();i++)b.put(detached(a.get(i)));
            return b;
        }
        return value;
    }
    private EffectInstance modeCopy(String identity){
        EffectInstance out=new EffectInstance(identity,type,intensity,params==null?null:params.clone(),strengthTrack(motion),true);
        if(parameterMotion!=null)out.parameterMotion=parameterMotion.copy();
        try{if(settings.length()>0)out.settings=(JSONObject)detached(settings);}
        catch(JSONException bad){throw new IllegalArgumentException("Invalid effect settings",bad);}
        return out;
    }
    private Map<Integer,EffectInstance> copyModes(String identity){
        Map<Integer,EffectInstance> result=new TreeMap<>();
        for(EffectInstance saved:modes.values())result.put(saved.type,saved.modeCopy(identity));
        return result;
    }
    public EffectInstance copy(boolean newIdentity){
        String identity=newIdentity?UUID.randomUUID().toString():id;
        EffectInstance out=modeCopy(identity);
        out.mix=mix;out.enabled=enabled;
        if(!modes.isEmpty())out.modes=copyModes(identity);
        return out;
    }
    EffectInstance switched(int mode){
        if(mode==type)return this;
        requireSibling(mode);
        // An earlier editor view may still hold siblings other than the chosen
        // mode. Detach their mutable keys and settings on every mode switch.
        Map<Integer,EffectInstance> next=copyModes(id);
        next.put(type,modeCopy(id));
        EffectInstance chosen=next.remove(mode);
        if(chosen==null){
            chosen=new EffectInstance(mode);
            MixerShader.neutralizeNewMode(chosen);
        }
        chosen.id=id;chosen.modes=next;chosen.mix=mix;chosen.enabled=enabled;
        return chosen;
    }
    EffectInstance reset(){
        EffectInstance fresh=new EffectInstance(type);
        fresh.id=id;fresh.enabled=enabled;
        if(type!=67 && type!=68&&!modes.isEmpty())fresh.modes=copyModes(id);
        return fresh;
    }

    public void validate(){
        if(id==null||id.isEmpty()||id.length()>80||type==0||!EffectCatalog.valid(type)
                ||!Motion.allowed(Motion.INTENSITY,intensity)||!Motion.allowed(Motion.INTENSITY,mix))
            throw new IllegalArgumentException("Invalid effect instance. Original project preserved.");
        if(params!=null){
            if(params.length>EffectCatalog.MAX_PARAMS)throw new IllegalArgumentException("Invalid effect parameters");
            for(float n:params)if(!Float.isFinite(n)||n<0||n>1)throw new IllegalArgumentException("Invalid effect parameter");
        }
        motion.validate();
        for(EffectInstance e:modes.values()){requireSibling(e.type);e.validate();}
    }
    private JSONObject modeJson()throws JSONException{
        JSONArray values=new JSONArray();if(params!=null)for(float v:params)values.put(v);
        JSONObject out=new JSONObject().put("type",type).put("intensity",intensity)
            .put("params",params==null?null:values).put("motion",ProjectStore.motion(strengthTrack(motion)))
            .put("settings",settings.length()==0?null:settings);
        if(parameterMotion!=null&&parameterMotion.animated())out.put("parameterMotion",parameterMotion.json());
        return out;
    }
    JSONObject json()throws JSONException{
        JSONObject item=modeJson().put("id",id).put("enabled",enabled).put("mix",mix);
        if(!modes.isEmpty()){
            JSONArray saved=new JSONArray();
            for(EffectInstance mode:modes.values())saved.put(mode.modeJson());
            item.put("modes",saved);
        }
        return item;
    }
    private static EffectInstance readMode(JSONObject j,String id)throws JSONException{
        int type=j.getInt("type");
        if(type<=0||!EffectCatalog.valid(type))throw new JSONException("Unknown effect");
        EffectInstance e=new EffectInstance(id,type,(float)j.getDouble("intensity"),null,
                strengthTrack(ProjectStore.motion(j.optJSONArray("motion"))),true);
        JSONArray p=j.optJSONArray("params");
        if(p!=null){
            if(p.length()>EffectCatalog.MAX_PARAMS)throw new JSONException("Too many effect parameters");
            e.params=new float[p.length()];
            for(int i=0;i<p.length();i++)e.params[i]=(float)p.getDouble(i);
        }
        if(j.has("parameterMotion"))e.parameterMotion=EffectParameterMotion.read(type,j.getJSONObject("parameterMotion"));
        if(j.has("settings")){
            JSONObject obj=j.getJSONObject("settings");
            if(obj.toString().length()>262144)throw new JSONException("Effect settings are too large.");
            e.settings=(JSONObject)detached(obj);
            if(e.settings.has("grade"))GradeLut.validate(e);
            if(e.type==69)PickerShader.validate(e.settings);
        }
        return e;
    }
    static EffectInstance read(JSONObject j)throws JSONException{
        EffectInstance e=readMode(j,j.getString("id"));
        e.enabled=j.optBoolean("enabled",true);e.mix=(float)j.optDouble("mix",1);
        if(j.has("modes")){
            JSONArray saved=j.getJSONArray("modes");
            if(saved.length()>16)throw new JSONException("Too many effect modes");
            e.modes=new TreeMap<>();
            for(int i=0;i<saved.length();i++){
                JSONObject data=saved.getJSONObject(i);
                if(data.has("modes"))throw new JSONException("Nested effect modes are unsupported");
                EffectInstance mode=readMode(data,e.id);
                if(e.hasMode(mode.type))throw new JSONException("Duplicate effect mode");
                e.requireSibling(mode.type);e.modes.put(mode.type,mode);
            }
        }
        e.validate();return e;
    }
}
