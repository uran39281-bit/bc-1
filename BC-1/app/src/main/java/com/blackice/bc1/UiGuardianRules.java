package com.blackice.bc1;

/** Pure geometry rules, independent of Android and project state. */
final class UiGuardianRules {
    private UiGuardianRules() {}
    static boolean overlap(int al,int at,int ar,int ab,int bl,int bt,int br,int bb,int tolerance){
        return Math.min(ar,br)-Math.max(al,bl)>tolerance
            && Math.min(ab,bb)-Math.max(at,bt)>tolerance;
    }
    /** Positive or zero gap between adjacent controls sharing a row/column, excluding overlap. */
    static boolean tightGap(int al,int at,int ar,int ab,int bl,int bt,int br,int bb,boolean horizontal,int minimum){
        int aligned=horizontal?Math.min(ab,bb)-Math.max(at,bt):Math.min(ar,br)-Math.max(al,bl);
        int gap=horizontal?Math.max(al,bl)-Math.min(ar,br):Math.max(at,bt)-Math.min(ab,bb);
        return aligned>0&&gap>=0&&gap<minimum;
    }
    static boolean undersized(int w,int h,int target,int tolerance){
        return w>0&&h>0&&(w<target-tolerance||h<target-tolerance);
    }
    static boolean clippedText(int layoutHeight,int availableHeight,int tolerance){
        return availableHeight>=0&&layoutHeight>availableHeight+tolerance;
    }
}
