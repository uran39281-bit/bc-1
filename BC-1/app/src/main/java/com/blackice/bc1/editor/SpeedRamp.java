package com.blackice.bc1.editor;

import java.util.List;

/** A non-destructive ramp of editable rate segments. No baked media or hold frames. */
public final class SpeedRamp {
    private SpeedRamp() {}
    public enum Curve {
        LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT;
        double at(double x) {
            switch(this) {
                case EASE_IN: return x*x;
                case EASE_OUT: return x*(2-x);
                case EASE_IN_OUT: return x*x*(3-2*x);
                default: return x;
            }
        }
    }

    public static final class Plan {
        private final float[] rates;
        private final long[] source;
        public final long durationMs;

        private Plan(float[] rates,long[] source,long durationMs) {
            this.rates=rates; this.source=source; this.durationMs=durationMs;
        }
        public int size() { return rates.length; }
        public float speed(int i) { return rates[i]; }
    }

    /** Allocate source in proportion to each rate for equally spaced points in output time.
     * Round cumulative source offsets once and always use the original final trim point. */
    private static Plan sample(EditProject.Placement at,float start,float end,Curve curve,int count) {
        EditProject.Clip clip=at.clip;
        float[] rates=new float[count];
        long[] source=new long[count+1];
        double sum=0, weight=0;
        for(int i=0;i<count;i++) {
            rates[i]=i==count-1?end:(float)(start+((double)end-start)*curve.at((double)i/(count-1)));
            sum+=rates[i];
        }
        source[0]=clip.inMs;
        long duration=0;
        for(int i=0;i<count;i++) {
            weight+=rates[i];
            source[i+1]=i==count-1?clip.outMs:clip.inMs+Math.round((clip.outMs-clip.inMs)*weight/sum);
            long length=Math.round((source[i+1]-source[i])/(double)rates[i]);
            if(length<EditProject.MIN_CLIP_MS) return null;
            if(i==0 && length<Math.max(clip.fadeInMs,2*at.incomingMs)) return null;
            if(i==count-1 && length<Math.max(clip.fadeOutMs,2*at.outgoingMs)) return null;
            duration+=length;
        }
        return new Plan(rates,source,duration);
    }

    /** Cheap enough for live preview. Never modify the project when adjusting the dialog. */
    public static Plan plan(EditProject project,int index,float start,float end,Curve curve) {
        if(index<0 || index>=project.clips.size()) throw new IllegalArgumentException("Select one clip.");
        EditProject.Placement at=project.placements().get(index);
        EditProject.Clip clip=at.clip;
        if(project.tracks[clip.track].locked) throw new IllegalArgumentException("Unlock this layer first.");
        if(clip.image) throw new IllegalArgumentException("Choose a video or audio clip.");
        if(!Float.isFinite(start) || !Float.isFinite(end) || start<.25f || start>4 || end<.25f || end>4 || curve==null)
            throw new IllegalArgumentException("Choose speeds between 0.25× and 4×.");
        if(start==end) throw new IllegalArgumentException("Choose different start and end speeds.");
        for(EditProject.Clip c:project.clips) if(clip.id.equals(c.parentId))
            throw new IllegalArgumentException("Detach layers parented to this clip first.");
        for(EditProject.Overlay o:project.overlays) if(clip.id.equals(o.parentId) || clip.id.equals(o.visualizerClipId))
            throw new IllegalArgumentException("Detach overlays linked to this clip first.");
        if(project.clips.size()>=100) throw new IllegalArgumentException("Remove a clip to make room within the 100-clip limit.");
        for(int count=Math.min(16,101-project.clips.size());count>=2;count--) {
            Plan plan=sample(at,start,end,curve,count);
            if(plan==null) continue;
            if(clip.track!=0 && !LayerOps.free(project,clip.track,at.startMs,at.startMs+plan.durationMs,index))
                throw new IllegalArgumentException("The ramp would overlap the next clip on this layer.");
            return plan;
        }
        throw new IllegalArgumentException("Use a longer clip, slower speeds or shorter fades and transitions.");
    }

    /** Validate the whole result before replacing one clip. The first segment keeps the original ID. */
    public static void apply(EditProject project,int index,float start,float end,Curve curve) {
        Plan plan=plan(project,index,start,end,curve);
        EditProject trial=project.copy();
        EditProject.Clip original=project.clips.get(index);
        long position=original.startMs;
        for(int i=0;i<plan.size();i++) {
            EditProject.Clip part=i==0?trial.clips.get(index):original.copy();
            if(i!=0) trial.clips.add(index+i,part);
            part.inMs=plan.source[i]; part.outMs=plan.source[i+1]; part.speed=plan.speed(i);
            if(part.track!=0) part.startMs=position;
            if(i!=0) { part.gapMs=0; part.fadeInMs=0; }
            if(i!=plan.size()-1) { part.transition=-1; part.fadeOutMs=0; }
            position+=part.durationMs();
        }
        trial.validate();
        List<EditProject.Clip> segments=trial.clips.subList(index,index+plan.size());
        project.clips.remove(index);
        project.clips.addAll(index,segments);
        project.playheadMs=trial.playheadMs;
    }
}
