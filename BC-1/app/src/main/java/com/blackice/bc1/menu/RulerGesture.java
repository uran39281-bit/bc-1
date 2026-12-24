package com.blackice.bc1.menu;

/** Incremental clamping consumes overscroll, so reversal responds on the next sample. */
public final class RulerGesture {
    // Until intent is clear, the parent ScrollView owns vertical scrolling.
    // A diagonal gesture is deliberately biased toward scrolling; once
    // classified, changing direction cannot accidentally open a new edit.
    enum Axis { PENDING, HORIZONTAL, VERTICAL }
    static final class Direction {
        private final double x,y,slop;
        private Axis axis=Axis.PENDING;
        Direction(double x,double y,double slop){this.x=x;this.y=y;this.slop=slop;}
        Axis move(double px,double py){
            if(axis!=Axis.PENDING)return axis;
            double dx=Math.abs(px-x),dy=Math.abs(py-y);
            if(dx>slop&&dx>1.5*dy)axis=Axis.HORIZONTAL;
            else if(dy>slop)axis=Axis.VERTICAL;
            return axis;
        }
    }
    private double value, pointer;
    public RulerGesture(double value,double pointer){this.value=value;this.pointer=pointer;}
    public double move(double x,double unitsPerPixel,double min,double max){
        value=Math.max(min,Math.min(max,value+(x-pointer)*unitsPerPixel));pointer=x;return value;
    }
}
