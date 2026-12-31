package com.blackice.bc1;

/** Requires one target with unchanged, fully app-visible bounds before a native pointer is injected. */
final class NativeHitStability {
    private final int requiredSamples;
    private final long quietMs;
    private long firstClearMs;
    private int samples;
    private Object sampledTarget;
    private int left,top,right,bottom,safeLeft,safeTop,safeRight,safeBottom;

    NativeHitStability(int requiredSamples){
        this(requiredSamples,0);
    }

    NativeHitStability(int requiredSamples,long quietMs){
        if(requiredSamples<1||quietMs<0)throw new IllegalArgumentException("stability threshold");
        this.requiredSamples=requiredSamples;this.quietMs=quietMs;
    }

    void reset(){
        sampledTarget=null;
        samples=0;firstClearMs=0;
    }

    boolean observe(Object target,boolean ready,int left,int top,int right,int bottom,
            int safeLeft,int safeTop,int safeRight,int safeBottom){
        return observe(target,ready,left,top,right,bottom,safeLeft,safeTop,safeRight,safeBottom,new int[0][]);
    }

    // Insets describe the app's layout, not necessarily the currently touchable
    // system windows. An animated taskbar may occupy a larger region.
    static int obscuredBottom(int left,int top,int right,int bottom,int[][] windows){
        int covered=0;
        for(int[] w:windows){
            if(left<w[2]&&right>w[0]&&top<w[3]&&bottom>w[1])
                covered=Math.max(covered,bottom-w[1]);
        }
        return covered;
    }

    // The bottom system inset can grow after a drawer scroll even when
    // InputDispatcher has no touchable taskbar. The two regions can overlap.
    static int bottomReveal(int bottom,int safeBottom,int covered){
        return Math.max(covered,Math.max(0,bottom-safeBottom));
    }

    boolean observe(Object target,boolean ready,int left,int top,int right,int bottom,
            int safeLeft,int safeTop,int safeRight,int safeBottom,int[][] higherWindows){
        return observeAt(target,ready,left,top,right,bottom,safeLeft,safeTop,safeRight,safeBottom,
                higherWindows,System.nanoTime()/1_000_000L);
    }

    boolean observeAt(Object target,boolean ready,int left,int top,int right,int bottom,
            int safeLeft,int safeTop,int safeRight,int safeBottom,int[][] higherWindows,long nowMs){
        boolean inside=left>=safeLeft&&top>=safeTop&&right<=safeRight&&bottom<=safeBottom
                &&right>left&&bottom>top&&safeRight>safeLeft&&safeBottom>safeTop;
        if(target==null||!ready||!inside||obscuredBottom(left,top,right,bottom,higherWindows)>0){reset();return false;}
        // A drawer rebuild may replace a view without moving its rectangle.
        boolean unchanged=matches(target,left,top,right,bottom,safeLeft,safeTop,safeRight,safeBottom);
        if(!unchanged||nowMs<firstClearMs){samples=0;firstClearMs=nowMs;}
        sampledTarget=target;
        this.left=left;this.top=top;this.right=right;this.bottom=bottom;
        this.safeLeft=safeLeft;this.safeTop=safeTop;this.safeRight=safeRight;this.safeBottom=safeBottom;
        return ++samples>=requiredSamples&&nowMs-firstClearMs>=quietMs;
    }
    // The last native routing check must still correspond to the app frame that settled.
    boolean matches(Object target,int left,int top,int right,int bottom,
            int safeLeft,int safeTop,int safeRight,int safeBottom){
        return target!=null&&sampledTarget==target&&this.left==left&&this.top==top&&this.right==right&&this.bottom==bottom
                &&this.safeLeft==safeLeft&&this.safeTop==safeTop&&this.safeRight==safeRight&&this.safeBottom==safeBottom;
    }
}
