package com.blackice.bc1.editor;

import com.blackice.bc1.core.EffectCatalog;
import java.util.*;
import org.json.*;

/** Independent source-time curves for an effect mode's named controls.
 * Uses the same interpolation, easing and validation as layer intensity.
 * Empty tracks are omitted from old project documents. */
public final class EffectParameterMotion {
    private final int type;
    private final Map<Integer,Motion> tracks = new TreeMap<>();

    public EffectParameterMotion(int type) {
        if (type <= 0 || !EffectCatalog.valid(type)) throw new IllegalArgumentException("Unknown effect");
        this.type=type;
    }
    private void check(int control) {
        if (control < 0 || control >= EffectCatalog.paramCount(type))
            throw new IllegalArgumentException("Unknown effect control");
    }
    public boolean animated() { return !tracks.isEmpty(); }
    public boolean animated(int control) { check(control); return tracks.containsKey(control); }
    /** Resolve a frame-quantized edit to the nearest authored key, preferring an
     * exact hit even if two keys share the same display frame. */
    Motion.Key near(int control,long sourceMs,long tolerance) {
        check(control);
        Motion track=tracks.get(control);
        if(track==null)return null;
        Motion.Key found=null;
        for(Motion.Key key:track.curves.get(Motion.INTENSITY)){
            long distance=Math.abs(sourceMs-key.timeMs);
            if(distance<=tolerance && (found==null||distance<Math.abs(sourceMs-found.timeMs)))found=key;
        }
        return found==null?null:found.copy();
    }
    public void put(int control, Motion.Key key) {
        check(control);
        Objects.requireNonNull(key);
        Motion next=tracks.containsKey(control)?tracks.get(control).copy():new Motion();
        next.put(Motion.INTENSITY,key.copy());
        next.validate(); // reject invalid or oversized changes atomically
        tracks.put(control,next);
    }
    public void remove(int control,long sourceMs) {
        check(control);
        Motion track=tracks.get(control);
        if(track==null)return;
        List<Motion.Key> keys=track.curves.get(Motion.INTENSITY);
        keys.removeIf(k->k.timeMs==sourceMs);
        if(keys.isEmpty())tracks.remove(control);
    }
    public List<Motion.Key> keys(int control) {
        check(control);
        List<Motion.Key> copies=new ArrayList<>();
        Motion track=tracks.get(control);
        if(track!=null)for(Motion.Key key:track.curves.get(Motion.INTENSITY))copies.add(key.copy());
        return Collections.unmodifiableList(copies);
    }
    public float[] resolve(float[] stored,long sourceMs) {
        float[] values=EffectCatalog.resolve(type,stored);
        for(Map.Entry<Integer,Motion> track:tracks.entrySet()){
            int control=track.getKey();
            values[control]=track.getValue().value(Motion.INTENSITY,sourceMs,values[control]);
        }
        return values;
    }
    public EffectParameterMotion copy() {
        EffectParameterMotion result=new EffectParameterMotion(type);
        for(Map.Entry<Integer,Motion> entry:tracks.entrySet())result.tracks.put(entry.getKey(),entry.getValue().copy());
        return result;
    }
    /** Map directly between source clocks. A key before zero can still shape
     * the visible interval, so keep the original endpoints and easing. */
    void remap(long fromMs, long toMs, double ratio) {
        if (ratio == 1d) {
            if (fromMs != toMs)
                for (Motion track : tracks.values()) Keyframes.shift(track, toMs - fromMs);
            return;
        }
        for (Map.Entry<Integer,Motion> entry : tracks.entrySet()) {
            Motion mapped = new Motion();
            for (Motion.Key key : entry.getValue().curves.get(Motion.INTENSITY)) {
                Motion.Key copy = key.copy();
                copy.timeMs = toMs + Math.round((key.timeMs - fromMs) * ratio);
                // At the destination's millisecond resolution the last key wins.
                mapped.put(Motion.INTENSITY, copy);
            }
            entry.setValue(mapped);
        }
    }
    JSONObject json() throws JSONException {
        JSONObject result=new JSONObject();
        for(Map.Entry<Integer,Motion> entry:tracks.entrySet())
            result.put(Integer.toString(entry.getKey()),ProjectStore.motion(entry.getValue()));
        return result;
    }
    static EffectParameterMotion read(int type,JSONObject json)throws JSONException {
        EffectParameterMotion result=new EffectParameterMotion(type);
        Iterator<String> names=json.keys();
        while(names.hasNext()){
            String name=names.next();
            int control;
            try { control=Integer.parseInt(name); result.check(control); }
            catch(IllegalArgumentException bad){ throw new JSONException("Unknown effect control: "+name); }
            if(!name.equals(Integer.toString(control)))throw new JSONException("Invalid control index");
            Motion motion=ProjectStore.motion(json.getJSONArray(name));
            motion.validate();
            for(int p=0;p<Motion.COUNT;p++)
                if(p!=Motion.INTENSITY&&!motion.curves.get(p).isEmpty())throw new JSONException("Unexpected parameter motion channel");
            if(motion.curves.get(Motion.INTENSITY).isEmpty())throw new JSONException("Empty parameter motion");
            result.tracks.put(control,motion);
        }
        return result;
    }
}
