package com.blackice.bc1.editor;

/** Portable, validated timeline operations. UI gestures commit one history entry. */
public final class TimelineEdits {
    private TimelineEdits() {}

    /** Convert to a frame index before stepping. Only the final absolute timestamp is rounded.
     * For Slip the source clock advances at clip speed for each project frame. */
    public static long stepFrames(long timeMs,int fps,int count,double speed) {
        if(fps<=0 || !Double.isFinite(speed) || speed<=0) throw new IllegalArgumentException("Invalid frame grid.");
        // Divide last so exact half-milliseconds round up even at repeating frame intervals.
        long frame=Math.round(timeMs*(double)fps/(1000d*speed));
        return Math.round((frame+count)*1000d*speed/fps);
    }

    /** Available logical pixels on each side of a centered playhead determine the limiting scale.
     * A long recording may need a fraction of a dp per second. */
    public static float fitScale(long start,long end,long playhead,float leftDp,float rightDp) {
        if(end<=start || leftDp<=0 || rightDp<=0) throw new IllegalArgumentException("Invalid timeline range.");
        double scale=2400;
        if(playhead>start) scale=Math.min(scale,1000d*leftDp/(playhead-start));
        if(playhead<end) scale=Math.min(scale,1000d*rightDp/(end-playhead));
        return (float)scale;
    }
    public static void duration(EditProject p,int index,long duration) {
        EditProject.Clip c=p.clips.get(index);
        if(duration<EditProject.MIN_CLIP_MS || duration>7_200_000_000L)
            throw new IllegalArgumentException("Duration must be at least 0.10 seconds.");
        p.trim(index,c.inMs,Math.addExact(c.inMs,Math.round(duration*(double)c.speed)));
    }
    public static void slip(EditProject p,int index,long sourceIn) {
        EditProject.Clip c=p.clips.get(index);
        if(c.image)throw new IllegalArgumentException("Still images have no source segment to slip.");
        p.trim(index,sourceIn,Math.addExact(sourceIn,c.outMs-c.inMs));
    }
    public static void edge(EditProject p,int index,boolean left,long deltaMs) {
        EditProject.Clip c=p.clips.get(index);
        long oldStart=c.startMs;
        // Main sequence trims ripple; independent tracks retain the opposite edge.
        if(left && c.track>0)c.startMs=Math.addExact(c.startMs,deltaMs);
        try {
            if(c.startMs<0)throw new IllegalArgumentException("A clip cannot start before zero.");
            if(c.image){long length=c.durationMs()+(left?-deltaMs:deltaMs);duration(p,index,length);}
            else p.trim(index,c.inMs+(left?Math.round(deltaMs*(double)c.speed):0),c.outMs+(left?0:Math.round(deltaMs*(double)c.speed)));
        }catch(RuntimeException e){c.startMs=oldStart;throw e;}
    }
    public static void speed(EditProject p,int index,float speed){
        EditProject.Clip c=p.clips.get(index);if(c.image||!Float.isFinite(speed)||speed<.25f||speed>4)throw new IllegalArgumentException("Use a video/audio speed from 0.25× to 4×.");
        float before=c.speed;long fadeIn=c.fadeInMs,fadeOut=c.fadeOutMs;c.speed=speed;c.fadeInMs=Math.min(fadeIn,c.durationMs());c.fadeOutMs=Math.min(fadeOut,c.durationMs());
        try{p.validate();}catch(RuntimeException e){c.speed=before;c.fadeInMs=fadeIn;c.fadeOutMs=fadeOut;throw e;}
    }
    /** New media has no source track. Never stage an independent clip on a locked
     * main sequence. Like place(), the editor wraps this in an undo transaction. */
    public static int insertMedia(EditProject p,EditProject.Clip asset,int track,long start) {
        if(track<0||track>=EditProject.TRACK_COUNT)throw new IllegalArgumentException("No such layer.");
        start=Math.max(0,start);
        int first=asset.audioOnly?EditProject.AUDIO_FIRST:1;
        int last=asset.audioOnly?EditProject.AUDIO_LAST:EditProject.LAST_LAYER;
        if(EditProject.audioTrack(track)!=asset.audioOnly)track=asset.audioOnly?first:0;
        long end=Math.addExact(start,asset.durationMs());
        if(p.tracks[track].locked||(track>0&&!LayerOps.free(p,track,start,end,-1))){
            track=first;
            while(track<=last&&(p.tracks[track].locked||!LayerOps.free(p,track,start,end,-1)))track++;
            if(track>last)throw new IllegalArgumentException(String.format(java.util.Locale.US,
                    "No free %s layer at %.2f s.",asset.audioOnly?"audio":"video",start/1000d));
        }
        EditProject.Clip c=asset.copy();
        c.track=track;c.gapMs=0;c.startMs=track==0?0:start;
        if(track==0){
            int at=p.lastBase()+1;
            p.clips.add(at,c);
            return place(p,at,0,start);
        }
        c.transition=-1;
        p.clips.add(c);
        try{p.validate();}catch(RuntimeException e){p.clips.remove(p.clips.size()-1);throw e;}
        return p.clips.size()-1;
    }

    /** Moves a clip to a track and timeline start, returning its new index. Layers 1–7 keep the exact start.
     * The main sequence (0) stays ordered: the clip is inserted by time with the empty space before it kept
     * as a gap; later main clips shift right only when it would otherwise overlap them. Every other
     * main-sequence clip keeps its timeline position. Callers restore a snapshot if this throws. */
    public static int place(EditProject p,int index,int track,long start) {
        EditProject.Clip c=p.clips.get(index);
        if(track<0||track>=EditProject.TRACK_COUNT)throw new IllegalArgumentException("No such layer.");
        if(p.tracks[c.track].locked||p.tracks[track].locked)
            throw new IllegalArgumentException("Unlock the source and destination layers before moving a clip.");
        if(EditProject.audioTrack(c.track)!=EditProject.audioTrack(track))throw new IllegalArgumentException(EditProject.audioTrack(c.track)?"Audio stays on audio layers.":"Video and pictures stay on visual layers.");
        start=Math.max(0,start);
        java.util.Map<EditProject.Clip,Long> kept=new java.util.IdentityHashMap<>();
        for(EditProject.Placement pl:p.placements())if(pl.clip.track==0&&pl.clip!=c)kept.put(pl.clip,pl.startMs);
        p.clips.remove(index);c.gapMs=0;c.track=track;c.startMs=track==0?0:start;
        int at=index;
        if(track==0){
            long center=start+c.durationMs()/2;at=-1;
            for(int i=0;i<p.clips.size();i++){EditProject.Clip m=p.clips.get(i);if(m.track==0&&center<=kept.get(m)+m.durationMs()/2){at=i;break;}}
            if(at<0){int last=p.lastBase();at=last<0?Math.min(index,p.clips.size()):last+1;}
            kept.put(c,start);
        }
        p.clips.add(at,c);
        regap(p,kept);
        p.validate();
        return at;
    }
    /** Rebuilds main-sequence gaps so each clip starts at its wanted time, or as soon after it as the clips
     * before allow (transitions still overlap clips that touch). */
    static void regap(EditProject p,java.util.Map<EditProject.Clip,Long> wanted) {
        long end=0;int previous=-1;
        for(int i=0;i<p.clips.size();i++){EditProject.Clip m=p.clips.get(i);if(m.track!=0)continue;
            Long want=wanted.get(m);m.gapMs=previous<0?Math.max(0,want==null?0:want):Math.max(0,(want==null?end:want)-end);
            long begin=m.gapMs>0||previous<0?end+m.gapMs:end-p.overlapAfter(previous);
            end=begin+m.durationMs();previous=i;}
    }
    /** Snaps to zero, the playhead, markers and clip edges; returns the input unchanged when none lies within the screen-space tolerance. */
    public static long snap(EditProject p,int excluded,long time,long tolerance) {
        long target=time,distance=tolerance+1;
        long[] fixed={0,p.playheadMs};
        for(long edge:fixed){long d=Math.abs(edge-time);if(d<=tolerance&&d<distance){target=edge;distance=d;}}
        for(EditProject.Landmark marker:p.landmarks){long edge=marker.timeMs,d=Math.abs(edge-time);if(d<=tolerance&&d<distance){target=edge;distance=d;}}
        for(long edge:p.markers){long d=Math.abs(edge-time);if(d<=tolerance&&d<distance){target=edge;distance=d;}}
        for(EditProject.Placement placement:p.placements())if(placement.index!=excluded)
            for(long edge:new long[]{placement.startMs,placement.endMs}){
                long d=Math.abs(edge-time);if(d<=tolerance&&d<distance){target=edge;distance=d;}
            }
        return target;
    }
    public static double rulerStep(double pixelsPerSecond,double minimumPixels) {return rulerStep(pixelsPerSecond,minimumPixels,30);}
    /** Coarse zoom labels whole seconds; closer views step to half seconds, then frames of the project rate. */
    public static double rulerStep(double pixelsPerSecond,double minimumPixels,int fps) {
        double[] steps={1d/fps,2d/fps,5d/fps,10d/fps,.5,1,2,5,10,15,30,60,120,300,600,1800,3600};
        for(double step:steps)if(step*pixelsPerSecond>=minimumPixels)return step;
        return 3600*Math.ceil(minimumPixels/pixelsPerSecond/3600);
    }
    /** "4.0s" / "1.5s" at second and half-second steps; "1s 12f" at frame steps; m:ss beyond a minute. */
    public static String rulerLabel(long ms,double stepSeconds,int fps) {
        if(stepSeconds>=60) return String.format(java.util.Locale.US,"%d:%02d",ms/60000,(ms/1000)%60);
        if(stepSeconds>=.5) return String.format(java.util.Locale.US,"%.1fs",ms/1000d);
        long frames=Math.round(ms*fps/1000.0);
        return frames%fps==0?(frames/fps)+"s":(frames/fps)+"s "+(frames%fps)+"f";
    }
}
