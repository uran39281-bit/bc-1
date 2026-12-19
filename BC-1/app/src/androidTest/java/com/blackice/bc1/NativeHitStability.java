package com.blackice.bc1;

/** Requires unchanged, fully app-visible bounds before a native pointer is injected. */
final class NativeHitStability {
    private final int requiredSamples;
    private int samples;
    private int left,top,right,bottom,safeLeft,safeTop,safeRight,safeBottom;

    NativeHitStability(int requiredSamples){
        if(requiredSamples<1)throw new IllegalArgumentException("requiredSamples");
        this.requiredSamples=requiredSamples;
    }

    boolean observe(boolean ready,int left,int top,int right,int bottom,
            int safeLeft,int safeTop,int safeRight,int safeBottom){
        boolean inside=left>=safeLeft&&top>=safeTop&&right<=safeRight&&bottom<=safeBottom
                &&right>left&&bottom>top&&safeRight>safeLeft&&safeBottom>safeTop;
        if(!ready||!inside){samples=0;return false;}
        boolean unchanged=samples>0&&this.left==left&&this.top==top&&this.right==right&&this.bottom==bottom
                &&this.safeLeft==safeLeft&&this.safeTop==safeTop&&this.safeRight==safeRight&&this.safeBottom==safeBottom;
        if(!unchanged)samples=0;
        this.left=left;this.top=top;this.right=right;this.bottom=bottom;
        this.safeLeft=safeLeft;this.safeTop=safeTop;this.safeRight=safeRight;this.safeBottom=safeBottom;
        return ++samples>=requiredSamples;
    }
}
