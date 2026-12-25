package com.blackice.bc1.engine.bc;

import java.util.List;

/** Source presentation clock for a trimmed, forward SDR derivative of an HDR clip. */
final class HdrProxyTimeline {
    private HdrProxyTimeline() {}

    // When In is between samples, preserve the frame actually visible at In.
    // Keep the original frame index for the exact indexed-decoder fallback.
    static int firstIndex(List<Long> times, long inUs) {
        int low=0, high=times.size();
        while(low<high){
            int mid=(low+high)>>>1;
            if(times.get(mid)<inUs)low=mid+1;else high=mid;
        }
        if(low>0&&(low==times.size()||times.get(low)>inUs))return low-1;
        return low;
    }

    // The first retained picture fills the start of the derivative. Every later
    // picture retains its source displacement from the requested In, not from
    // the first sample after In. This also preserves variable-rate spacing.
    static long outputUs(long sourceUs,long inUs,boolean first) {
        return first?0:Math.max(0,sourceUs-inUs);
    }
}
