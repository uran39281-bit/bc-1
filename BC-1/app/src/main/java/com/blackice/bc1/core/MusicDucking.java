package com.blackice.bc1.core;

import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.LayerOps;
import com.blackice.bc1.editor.Motion;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Source-time narration analysis, mapped to the current trim, placement and rate at render time. */
public final class MusicDucking {
    private static final int ATTACK_MS=60;
    private final List<Envelope> envelopes=new ArrayList<>();

    public static MusicDucking of(EditProject project,boolean preview){
        MusicDucking result=new MusicDucking();
        boolean solo=preview&&LayerOps.anySolo(project);
        for(EditProject.Placement p:project.placements()){
            EditProject.Clip c=p.clip;
            if(c.image || c.audio.duckDb==0 || c.audio.duckBypassed || c.unmutedVolume>=0
                || c.volume<=0 && c.motion.curves.get(Motion.VOLUME).isEmpty())continue;
            if((EditProject.audioTrack(c.track)||solo)&&!LayerOps.renders(project,c,preview))continue;
            Envelope e=new Envelope(p);
            if(e.count>0)result.envelopes.add(e);
        }
        return result;
    }

    public boolean enabled(){return !envelopes.isEmpty();}
    public float at(double timelineMs){
        float gain=1;
        for(int i=0;i<envelopes.size();i++)gain=Math.min(gain,envelopes.get(i).at(timelineMs));
        return gain;
    }

    private static final class Envelope {
        private final double[] windows;
        private final int releaseMs;
        private final float gain;
        private int count;

        Envelope(EditProject.Placement placement){
            EditProject.Clip c=placement.clip;
            gain=(float)Math.pow(10,-c.audio.duckDb/20d);
            releaseMs=c.audio.duckReleaseMs;
            long[] src=c.audio.voiceWindows;
            windows=new double[src.length];
            for(int i=0;i<src.length;i+=2){
                long start=Math.max(c.inMs,src[i]),end=Math.min(c.outMs,src[i+1]);
                if(end<=start)continue;
                windows[count++]=placement.startMs+(start-c.inMs)/(double)c.speed;
                windows[count++]=placement.startMs+(end-c.inMs)/(double)c.speed;
            }
        }

        float at(double t){
            if(t<windows[0]-ATTACK_MS || t>=windows[count-1]+releaseMs)return 1;
            int index=Arrays.binarySearch(windows,0,count,t);
            if(index>=0)return gain;
            int next=-1-index;
            if((next&1)==1)return gain;
            double fade=next==0?1:(t-windows[next-1])/releaseMs;
            if(next<count)fade=Math.min(fade,(windows[next]-t)/ATTACK_MS);
            return gain+(1-gain)*(float)Math.min(1,fade);
        }
    }
}
