package com.blackice.bc1.editor;

/** Immutable, normalized quadratic title baseline. A null instance keeps the legacy flat renderer. */
public final class TextPath {
    public final float bend, offset;
    public final boolean reverse;
    public TextPath(float bend,float offset,boolean reverse){
        if(!Float.isFinite(bend)||Math.abs(bend)>1||!Float.isFinite(offset)||Math.abs(offset)>1)
            throw new IllegalArgumentException("Text path controls must be between -100% and 100%.");
        this.bend=bend;this.offset=offset;this.reverse=reverse;
    }
    public TextPath bend(float value){return new TextPath(value,offset,reverse);}
    public TextPath offset(float value){return new TextPath(bend,value,reverse);}
    public TextPath reversed(){return new TextPath(bend,offset,!reverse);}
    /** Baseline endpoints and control point in local pixels. Extra room permits sliding without clipping. */
    public float[] points(float advance,float size,float y,int alignment){
        float span=Math.max(advance*1.5f,size*4);
        float center=alignment==0?advance/2:alignment==2?-advance/2:0;
        float left=center-span/2,right=center+span/2;
        return new float[]{reverse?right:left,y,center,y-bend*span*.5f,reverse?left:right,y};
    }
    /** Keep the entire shaped run on the path even at either extreme of the offset. */
    public float start(float length,float advance){
        return Math.max(0,length-advance)*(offset+1)/2;
    }
}
