package com.blackice.bc1.menu;

/** Locks intent on the first decisive move. A scroll cannot turn into a delete. */
public final class RightSwipe {
    private float startX,startY,slop;
    private boolean tracking,claimed;
    public void start(float x,float y,float threshold){
        startX=x;startY=y;slop=threshold;tracking=true;claimed=false;
    }
    public void cancel(){tracking=claimed=false;}
    public boolean claimed(){return claimed;}
    public boolean move(float x,float y){
        if(!tracking||claimed)return claimed;
        float dx=x-startX,dy=Math.abs(y-startY);
        if(Math.max(Math.abs(dx),dy)>slop){
            if(dx>1.5f*dy)claimed=true;
            else tracking=false;
        }
        return claimed;
    }
    public boolean finish(float x,float y,float distance){
        boolean accept=claimed&&x-startX>=distance&&x-startX>1.5f*Math.abs(y-startY);
        cancel();return accept;
    }
}
