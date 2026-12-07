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
    static boolean clippedTextWidth(float lineWidth,int availableWidth,int tolerance){
        return availableWidth>=0&&lineWidth>availableWidth+tolerance;
    }
    static boolean outside(int left,int top,int right,int bottom,
            int outerLeft,int outerTop,int outerRight,int outerBottom,int tolerance){
        return left<outerLeft-tolerance||top<outerTop-tolerance
            ||right>outerRight+tolerance||bottom>outerBottom+tolerance;
    }
    static boolean unequalSize(int width,int height,int referenceWidth,int referenceHeight,int tolerance){
        return Math.abs(width-referenceWidth)>tolerance||Math.abs(height-referenceHeight)>tolerance;
    }
    /** Compare in pixels so integer rounding at small thumbnail sizes is tolerated. */
    static boolean distortedAspect(int width,int height,int aspectWidth,int aspectHeight,int tolerance){
        return width<=0||height<=0||aspectWidth<=0||aspectHeight<=0
            ||Math.abs(height-width*(double)aspectHeight/aspectWidth)>tolerance;
    }
}
