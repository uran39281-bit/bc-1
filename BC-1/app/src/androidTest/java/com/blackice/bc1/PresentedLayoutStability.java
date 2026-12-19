package com.blackice.bc1;

/** Proves that the same native target was presented at unchanged bounds on consecutive frames. */
final class PresentedLayoutStability {
    private final int requiredFrames;
    private Object target;
    private int frames,left,top,right,bottom;

    PresentedLayoutStability(int requiredFrames){
        if(requiredFrames<1)throw new IllegalArgumentException("requiredFrames");
        this.requiredFrames=requiredFrames;
    }

    void reset(){target=null;frames=0;}

    boolean observe(Object current,boolean ready,int left,int top,int right,int bottom){
        if(current==null||!ready||right<=left||bottom<=top){reset();return false;}
        boolean unchanged=target==current&&this.left==left&&this.top==top
                &&this.right==right&&this.bottom==bottom;
        if(!unchanged)frames=0;
        target=current;this.left=left;this.top=top;this.right=right;this.bottom=bottom;
        return ++frames>=requiredFrames;
    }
}
