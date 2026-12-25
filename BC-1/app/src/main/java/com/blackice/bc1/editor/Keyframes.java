package com.blackice.bc1.editor;

import java.util.*;

/** Keyframe editing on top of {@link Motion}. Times are the motion's own time base (clip source time or
 * overlay local time), so moving, trimming, splitting and duplicating keep animation attached to content. */
public final class Keyframes {
    private Keyframes() {}
    public static final int STATIC=0,ANIMATED=1,ON_KEY=2;
    public static final String[] EASINGS={"Linear","Ease In","Ease Out","Ease In/Out"};
    private static final float[][] CURVES={{0,0,1,1},{.42f,0,1,1},{0,0,.58f,1},{.42f,0,.58f,1}};

    /** Property state for the diamond indicator: unanimated, animated between keys, or on a key. */
    public static int state(Motion m,int property,long time,long tolerance) {
        List<Motion.Key> keys=m.curves.get(property);
        if(keys.isEmpty()) return STATIC;
        return keyAt(m,property,time,tolerance)!=null?ON_KEY:ANIMATED;
    }
    public static Motion.Key keyAt(Motion m,int property,long time,long tolerance) {
        // Imported or retimed curves can contain multiple authored keys inside
        // one UI hit tolerance. Select the nearest; an exact hit must win.
        Motion.Key best=null;long bestDistance=Long.MAX_VALUE;
        for(Motion.Key k:m.curves.get(property)){
            long distance=k.timeMs>=time?k.timeMs-time:time-k.timeMs;
            // A negative difference here is an overflow, not a valid hit.
            if(distance<0||distance>tolerance)continue;
            if(best==null||distance<bestDistance||(distance==bestDistance&&k.timeMs<best.timeMs)){
                best=k;bestDistance=distance;
                if(distance==0)break;
            }
        }
        return best;
    }
    /** Enables animation: the first key holds the current value at the playhead. */
    public static void enable(Motion m,int property,long time,float current) {
        if(m.curves.get(property).isEmpty()) m.put(property,new Motion.Key(time,current));
    }
    /** Disables animation; the returned value (at the playhead) becomes the static value. */
    public static float disable(Motion m,int property,long time,float fallback) {
        float value=m.value(property,time,fallback);m.curves.get(property).clear();return value;
    }
    /** Edits a property: changes the static value when unanimated (returns true so the caller stores it),
     * otherwise creates or updates the key at the playhead, keeping that key's easing. */
    public static boolean set(Motion m,int property,long time,float value,long tolerance) {
        if(!Motion.allowed(property,value)) throw new IllegalArgumentException(Motion.PROPERTIES[property]+" is out of range.");
        if(m.curves.get(property).isEmpty()) return true;
        Motion.Key existing=keyAt(m,property,time,tolerance);
        if(existing!=null){existing.value=value;return false;}
        Motion.Key key=new Motion.Key(time,value);
        m.put(property,key);return false;
    }
    private static Motion.Key previous(List<Motion.Key> keys,long time){Motion.Key found=null;for(Motion.Key k:keys)if(k.timeMs<=time)found=k;return found;}
    public static void toggle(Motion m,int property,long time,float current,long tolerance) {
        Motion.Key existing=keyAt(m,property,time,tolerance);
        if(existing!=null) m.curves.get(property).remove(existing);
        else m.put(property,new Motion.Key(time,current));
    }
    public static void move(Motion m,int property,long from,long to,long tolerance) {
        Motion.Key k=keyAt(m,property,from,tolerance);if(k==null) throw new IllegalArgumentException("No keyframe at the playhead.");
        checkDestination(m,property,k,to);
        relocate(m,property,k,to);
    }
    /** Key times must round-trip through the editor without losing milliseconds. */
    public static String seconds(long timeMs){return java.math.BigDecimal.valueOf(timeMs,3).toPlainString();}
    /** A null key represents a new key. Only its original owner may reuse a timestamp. */
    public static void checkDestination(Motion m,int property,Motion.Key key,long to){
        if(key!=null&&!m.curves.get(property).contains(key))
            throw new IllegalArgumentException("This keyframe has changed. Select it again.");
        if(to<0&&(key==null||to!=key.timeMs))throw new IllegalArgumentException("Keyframes cannot move before the start.");
        Motion.Key occupied=keyAt(m,property,to,0);
        if(occupied!=null&&occupied!=key)
            throw new IllegalArgumentException(Motion.PROPERTIES[property]+" already has a keyframe there. Choose another time.");
    }
    private static void relocate(Motion m,int property,Motion.Key key,long to){
        if(key.timeMs==to)return;
        Motion.Key moved=key.copy();moved.timeMs=to;
        m.curves.get(property).remove(key);m.put(property,moved);
    }
    public static void delete(Motion m,int property,long time,long tolerance) {
        Motion.Key k=keyAt(m,property,time,tolerance);if(k==null) throw new IllegalArgumentException("No keyframe at the playhead.");
        m.curves.get(property).remove(k);
    }
    public static void ease(Motion.Key k,int preset){if(preset<0||preset>=CURVES.length)throw new IllegalArgumentException("Unknown easing");k.easingToNext=preset;float[] c=CURVES[preset];k.x1=c[0];k.y1=c[1];k.x2=c[2];k.y2=c[3];}
    public static int easingOf(Motion.Key k){if(k.easingToNext>=0&&k.easingToNext<CURVES.length){float[] c=CURVES[k.easingToNext];if(k.x1==c[0]&&k.y1==c[1]&&k.x2==c[2]&&k.y2==c[3])return k.easingToNext;}return k.x1==k.y1&&k.x2==k.y2?0:-1;}
    /** Nearest key time strictly before / after across the listed properties; -1 when none. */
    public static long adjacent(Motion m,long time,boolean next,int... properties) {
        long best=-1;
        for(int p:properties) for(Motion.Key k:m.curves.get(p)) {
            if(next&&k.timeMs>time&&(best<0||k.timeMs<best)) best=k.timeMs;
            if(!next&&k.timeMs<time&&(best<0||k.timeMs>best)) best=k.timeMs;
        }
        return best;
    }
    public static int[] all(){int[] a=new int[Motion.COUNT];for(int i=0;i<a.length;i++)a[i]=i;return a;}

    /** Copied keys relative to the copy time, so they paste at any playhead. */
    public static final class Clip {
        public final Map<Integer,List<Motion.Key>> keys=new TreeMap<>();
        public boolean isEmpty(){return keys.isEmpty();}
    }
    /** Copies keys at the playhead for the given properties (or, when none sit there, every key of them). */
    public static Clip copy(Motion m,long time,long tolerance,int... properties) {
        Clip clip=new Clip();
        for(int p:properties){Motion.Key at=keyAt(m,p,time,tolerance);List<Motion.Key> list=new ArrayList<>();
            if(at!=null){Motion.Key k=at.copy();k.timeMs=0;list.add(k);}
            if(!list.isEmpty())clip.keys.put(p,list);}
        if(clip.isEmpty()) for(int p:properties){List<Motion.Key> list=new ArrayList<>();
            for(Motion.Key k:m.curves.get(p)){Motion.Key c=k.copy();c.timeMs=SourceClock.time(k.timeMs,time,0,1d);list.add(c);}
            if(!list.isEmpty())clip.keys.put(p,list);}
        return clip;
    }
    public static void paste(Motion m,Clip clip,long time) {
        Motion check=m.copy();
        for(Map.Entry<Integer,List<Motion.Key>> e:clip.keys.entrySet()) for(Motion.Key k:e.getValue()){
            // The previous endpoint may be before zero after a split. It still
            // determines the value and easing throughout the first visible interval.
            Motion.Key c=k.copy();
            c.id=UUID.randomUUID().toString();
            c.timeMs=SourceClock.time(k.timeMs,0,time,1d);
            check.put(e.getKey(),c);
        }
        check.validate();
        for(int p=0;p<Motion.COUNT;p++){m.curves.get(p).clear();m.curves.get(p).addAll(check.curves.get(p));}
    }
    /** Translate the original interval intact into the retained overlay's local time base.
     * Negative keys are retained interval endpoints, never generated baseline keys. */
    public static void splitAt(Motion m,long offset) {shift(m,-offset);}
    public static final String[] PRESETS={"Fade In","Fade Out","Pop In","Slide In Left","Slide In Right","Spin"};
    public static final String[] MOTION_LAB={"Zoom Pulse","Push In","Pull Out","Drift Up","Drift Down","Pan Left","Pan Right",
            "Roll In Left","Roll In Right","Dolly Zoom"};
    /** A preset should settle on the pose visible when it is applied, even
     * when the affected keys will be replaced. Resolve before mutating. */
    public static float[] motionLabValues(Motion motion,long at,float[] base,float linkedAspect){
        float[] values=base.clone();
        for(int p:new int[]{Motion.X,Motion.Y,Motion.ROTATION,Motion.SCALE,Motion.OPACITY})
            values[p]=motion.value(p,at,base[p]);
        float height=linkedAspect>0?values[Motion.SCALE]*linkedAspect:base[Motion.HEIGHT];
        values[Motion.HEIGHT]=motion.value(Motion.HEIGHT,at,height);
        return values;
    }

    /** Built-in animation in the motion's time base between start and end; current values are the targets. */
    public static void preset(Motion m,String name,long start,long end,float[] current) {
        // MIN_CLIP_MS limits timeline duration. At 0.25x a valid 100 ms
        // clip spans only 25 source ms. Never expand the authored interval.
        if(start<0||end<=start)throw new IllegalArgumentException("Invalid animation range.");
        long intro=Math.min(600,(end-start)/2);
        Motion check=m.copy();
        switch(name){
            case "Fade In":key(check,Motion.OPACITY,start,0,2);key(check,Motion.OPACITY,start+intro,current[Motion.OPACITY],2);break;
            case "Fade Out":key(check,Motion.OPACITY,end-intro,current[Motion.OPACITY],1);key(check,Motion.OPACITY,end,0,1);break;
            case "Pop In": {
                float width=current[Motion.SCALE];
                // Older callers supply only the original motion channels.
                float height=current.length>Motion.HEIGHT?current[Motion.HEIGHT]:width;
                float small=shrinkFactor(width,height,.2f);
                float peak=growFactor(width,height,1.1f);
                for(int property:new int[]{Motion.SCALE,Motion.HEIGHT}){
                    float target=property==Motion.SCALE?width:height;
                    key(check,property,start,target*small,2);
                    key(check,property,start+intro*2/3,target*peak,3);
                    key(check,property,start+intro,target,3);
                }
                break;
            }
            case "Slide In Left":case "Slide In Right":key(check,Motion.X,start,name.endsWith("Left")?-2:2,2);key(check,Motion.X,start+intro,current[Motion.X],2);break;
            case "Spin":key(check,Motion.ROTATION,start,current[Motion.ROTATION],3);key(check,Motion.ROTATION,end,current[Motion.ROTATION]+360,3);break;
            case "Zoom Pulse":case "Push In":case "Pull Out":case "Drift Up":
            case "Drift Down":case "Pan Left":case "Pan Right":
            case "Roll In Left":case "Roll In Right":case "Dolly Zoom":
                motionLab(check,name,start,end,current);break;
            default:throw new IllegalArgumentException("Unknown animation preset.");
        }
        check.validate();for(int p=0;p<Motion.COUNT;p++){m.curves.get(p).clear();m.curves.get(p).addAll(check.curves.get(p));}
    }
    // Division can round the shared factor outwards, so multiplying back
    // crosses a valid key limit. Keep both axes on the same side of the limit
    // with one common factor, including for non-uniform layer sizes.
    private static float shrinkFactor(float width,float height,float desired){
        float factor=Math.max(desired,Math.max(.05f/width,.0025f/height));
        return width*factor<.05f||height*factor<.0025f?Math.nextUp(factor):factor;
    }
    private static float growFactor(float width,float height,float desired){
        float factor=Math.min(desired,Math.min(Motion.MAX_SCALE/width,Motion.MAX_HEIGHT/height));
        return width*factor>Motion.MAX_SCALE||height*factor>Motion.MAX_HEIGHT?Math.nextDown(factor):factor;
    }
    /** Authored source-time curves with held endpoints. Replace keys only in
     * the affected channels within the selected source interval, preserving
     * out-of-trim keys and all other properties. The caller commits after validation. */
    private static void motionLab(Motion m,String name,long start,long end,float[] current){
        if(start<0||end<=start||end-start<4)throw new IllegalArgumentException("Layer range is too short.");
        long span=end-start, first=start+span/4, middle=start+span/2, last=end-span/4;
        switch(name){
            case "Drift Up":
                directional(m,Motion.Y,current[Motion.Y],.35f,start,first,last,end);return;
            case "Drift Down":
                directional(m,Motion.Y,current[Motion.Y],-.35f,start,first,last,end);return;
            case "Pan Left":
                directional(m,Motion.X,current[Motion.X],.35f,start,first,last,end);return;
            case "Pan Right":
                directional(m,Motion.X,current[Motion.X],-.35f,start,first,last,end);return;
            case "Roll In Left":
                directional(m,Motion.ROTATION,current[Motion.ROTATION],22f,start,first,last,end);return;
            case "Roll In Right":
                directional(m,Motion.ROTATION,current[Motion.ROTATION],-22f,start,first,last,end);return;
        }
        float width=current[Motion.SCALE];
        float height=current.length>Motion.HEIGHT?current[Motion.HEIGHT]:width;
        if(!Motion.allowed(Motion.SCALE,width)||!Motion.allowed(Motion.HEIGHT,height))
            throw new IllegalArgumentException("Invalid layer size.");
        if("Dolly Zoom".equals(name)){
            dollyZoom(m,width,height,start,first,last,end);
            return;
        }
        // Keep both axes proportional even when one reaches its range limit.
        float large=growFactor(width,height,1.4f);
        float small=shrinkFactor(width,height,.65f);
        if(("Push In".equals(name)?small>=.999f:large<=1.001f))
            throw new IllegalArgumentException("Layer size has no room for this preset.");
        for(int property:new int[]{Motion.SCALE,Motion.HEIGHT}){
            float target=property==Motion.SCALE?width:height;
            float from="Zoom Pulse".equals(name)?target:target*("Push In".equals(name)?small:large);
            replaceRange(m,property,start,end);
            key(m,property,start,from,0);key(m,property,first,from,3);
            if("Zoom Pulse".equals(name))key(m,property,middle,target*large,3);
            key(m,property,last,target,0);key(m,property,end,target,0);
        }
    }
    /** Two-plane dolly zoom. A separate, unlinked foreground stays fixed.
     * With focal length tracking subject distance d, the background four
     * units behind it projects at d/(d+4). Normalize to the final d=2.
     * Bake the perspective change into ordinary editable, portable keys. */
    private static void dollyZoom(Motion m,float width,float height,long start,long first,long last,long end){
        float peak=growFactor(width,height,1.5f);
        if(peak<=1.001f)throw new IllegalArgumentException("Layer size has no room for this preset.");
        int steps=(int)Math.min(8,last-first);
        for(int property:new int[]{Motion.SCALE,Motion.HEIGHT}){
            float size=property==Motion.SCALE?width:height;
            replaceRange(m,property,start,end);
            key(m,property,start,size*peak,0);
            for(int i=0;i<=steps;i++){
                double d=4-2*Motion.progress((double)i/steps,3);
                double projection=3*d/(d+4);
                float factor=(float)(1+(peak-1)*(projection-1)/.5);
                long at=first+(last-first)/steps*i+(last-first)%steps*i/steps;
                key(m,property,at,size*factor,0);
            }
            key(m,property,end,size,0);
        }
    }
    private static void directional(Motion motion,int axis,float target,float offset,
                                    long start,long first,long last,long end){
        double opening=(double)target+offset;
        boolean rotation=axis==Motion.ROTATION;
        if(!Motion.allowed(axis,target)||!Motion.allowed(axis,(float)opening)
                ||(rotation?(float)opening==target:Math.abs(opening)>100000))
            throw new IllegalArgumentException(rotation?"Rotation has no room for this preset."
                    :"Position is outside the motion range.");
        replaceRange(motion,axis,start,end);
        key(motion,axis,start,(float)opening,0);
        key(motion,axis,first,(float)opening,3);
        key(motion,axis,last,target,0);
        key(motion,axis,end,target,0);
    }
    private static void replaceRange(Motion motion,int property,long start,long end){
        motion.curves.get(property).removeIf(k->k.timeMs>=start&&k.timeMs<=end);
    }
    private static void key(Motion m,int property,long time,float value,int easing){Motion.Key k=new Motion.Key(Math.max(0,time),value);ease(k,easing);m.put(property,k);}
    /** Keys at the playhead (any property) moved to a new time together. */
    /** A snap is one edit. Check every destination before changing any curve. */
    public static int moveAll(Motion m,long from,long to,long tolerance){
        Motion.Key[] selected=new Motion.Key[Motion.COUNT];
        int count=0;
        for(int p=0;p<Motion.COUNT;p++){
            selected[p]=keyAt(m,p,from,tolerance);
            if(selected[p]==null)continue;
            checkDestination(m,p,selected[p],to);
            count++;
        }
        if(count==0)throw new IllegalArgumentException("No keyframe at the playhead.");
        for(int p=0;p<Motion.COUNT;p++)if(selected[p]!=null)relocate(m,p,selected[p],to);
        return count;
    }
    public static int deleteAll(Motion m,long time,long tolerance){int removed=0;for(int p=0;p<Motion.COUNT;p++){Motion.Key k=keyAt(m,p,time,tolerance);if(k!=null){m.curves.get(p).remove(k);removed++;}}return removed;}
    public static int easeAll(Motion m,long time,long tolerance,float[] curve){int changed=0;for(int p=0;p<Motion.COUNT;p++){Motion.Key k=keyAt(m,p,time,tolerance);if(k!=null){k.easingToNext=-1;for(int i=0;i<CURVES.length;i++)if(java.util.Arrays.equals(curve,CURVES[i]))k.easingToNext=i;k.x1=curve[0];k.y1=curve[1];k.x2=curve[2];k.y2=curve[3];changed++;}}return changed;}
    public static float[] curve(int preset){return CURVES[preset].clone();}
    /** Shifts every key (used when an animation preset is applied at a new start). */
    public static void shift(Motion m,long delta){for(List<Motion.Key> keys:m.curves)for(Motion.Key k:keys)k.timeMs+=delta;}
}
