package com.blackice.bc1.editor;

import java.util.*;

/** Approximate beat markers from decoded waveform peaks: local energy rises well above the running
 * average, at least a minimum spacing apart. Markers stay editable; this is a starting point. */
public final class Beats {
    private Beats() {}
    public static List<Long> detect(float[] peaks,long sourceDurationMs,long minSpacingMs) {
        List<Long> beats=new ArrayList<>();if(peaks==null||peaks.length<8||sourceDurationMs<=0)return beats;
        double mean=0;for(float p:peaks)mean+=p;mean/=peaks.length;double var=0;for(float p:peaks)var+=(p-mean)*(p-mean);double sd=Math.sqrt(var/peaks.length);
        long last=-minSpacingMs;
        for(int i=1;i<peaks.length-1;i++){
            double local=0;int from=Math.max(0,i-8),count=0;for(int j=from;j<i;j++){local+=peaks[j];count++;}local/=Math.max(1,count);
            boolean peak=peaks[i]>=peaks[i-1]&&peaks[i]>=peaks[i+1]&&peaks[i]>Math.max(mean+.5*sd,local*1.25);
            long t=Math.round((i+.5)*sourceDurationMs/(double)peaks.length);
            if(peak&&t-last>=minSpacingMs){beats.add(t);last=t;}
        }
        return beats;
    }

    public static final long WINDOW_MS=10;
    private static final int MAX_CUES=500;

    /** Local source intervals [start, end), in milliseconds. */
    public static List<long[]> intervals(float[] peaks,long duration,float threshold,
                                         boolean silence,long minMs) {
        List<long[]> spans=new ArrayList<>();
        int start=-1;
        for(int i=0;i<=peaks.length;i++) {
            if(i<peaks.length && (peaks[i]<=threshold)==silence) {
                if(start<0)start=i;
            }else if(start>=0){
                long begin=Math.round(start*(double)duration/peaks.length);
                long end=Math.round(i*(double)duration/peaks.length);
                if(end-begin>=minMs)spans.add(new long[]{begin,end});
                start=-1;
            }
        }
        return spans;
    }

    /** Merge short gaps within speech. Store source time so clip moves and splits stay in sync. */
    public static long[] voiceWindows(float[] peaks,long duration,long sourceStart) {
        List<long[]> merged=new ArrayList<>();
        for(long[] r:intervals(peaks,duration,.01f,false,20)) {
            long[] last=merged.isEmpty()?null:merged.get(merged.size()-1);
            if(last!=null&&r[0]-last[1]<=250)last[1]=r[1];
            else merged.add(r);
        }
        if(merged.size()>4096)throw new IllegalArgumentException("Trim the narration to a shorter range.");
        long[] output=new long[merged.size()*2];
        int i=0;
        for(long[] r:merged){output[i++]=sourceStart+r[0];output[i++]=sourceStart+r[1];}
        return output;
    }

    /** Only append new cues. Never displace a user edit when capacity is reached. */
    public static final class Merge {
        public final List<Long> times;
        public final int added, skipped;
        private Merge(TreeSet<Long> result,int initial,int skipped){
            this.times=new ArrayList<>(result);this.added=result.size()-initial;this.skipped=skipped;
        }
    }
    public static Merge merge(List<Long> existing,List<Long> local,long start,long length,
                              float speed,long duration,boolean loop){
        if(!(speed>0)||length<=0)throw new IllegalArgumentException("Invalid audio timing.");
        TreeSet<Long> times=new TreeSet<>(existing);
        int skipped=0;
        long step=Math.max(1,Math.round(length/(double)speed));
        for(long offset=start;offset<duration;offset+=step){
            for(long time:local) {
                long at=offset+Math.round(time/(double)speed);
                if(at<0||at>duration||times.contains(at))continue;
                if(times.size()>=MAX_CUES){skipped++; continue;}
                times.add(at);
            }
            if(!loop||local.isEmpty())break;
            if(times.size()>=MAX_CUES && offset+step<duration){
                // A repeated music bed can cover an arbitrarily long timeline.
                long full=(duration-offset-step)/step;
                skipped+=(int)Math.min(Integer.MAX_VALUE-skipped,full*local.size());
                offset+=full*step;
            }
        }
        return new Merge(times,existing.size(),skipped);
    }
}
