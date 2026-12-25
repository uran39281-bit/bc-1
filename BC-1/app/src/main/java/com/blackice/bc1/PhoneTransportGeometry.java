package com.blackice.bc1;

/** Pure pixel geometry for the phone transport; history never shifts the Play center. */
final class PhoneTransportGeometry {
    static final int UNDO=0,REDO=1,BACKWARD=2,PLAY=3,FORWARD=4,MARKER=5,COUNT=6;

    private PhoneTransportGeometry(){}

    static final class Bounds {
        final int left,top,right,bottom;
        Bounds(int x,int y,int size){left=x;top=y;right=x+size;bottom=y+size;}
    }

    static final class Layout {
        final int width,height,rows;
        final Bounds[] controls=new Bounds[COUNT];
        Layout(int width,int rowHeight,int rows){this.width=width;this.rows=rows;height=rowHeight*rows;}
    }

    /** Seven target widths allow three controls to precede the centered Play target. */
    static int rows(int width,int target){
        target=Math.max(1,target);width=Math.max(target,width);
        if(width>=7*target)return 1;
        return (width>=2*target?1:2)+(width>=3*target?1:4);
    }

    static int height(int width,int target,int rowHeight){
        return rows(width,target)*Math.max(target,rowHeight);
    }

    /**
     * The workspace reserves at least one complete target width. A transient narrower
     * measure is treated as that minimum; supported workspace widths are at least 144dp.
     * Bounds use the nearest whole-pixel center, at most half a pixel from the preview.
     */
    static Layout arrange(int width,int target,int rowHeight,int preferredGap){
        target=Math.max(1,target);width=Math.max(target,width);
        rowHeight=Math.max(target,rowHeight);preferredGap=Math.max(0,preferredGap);
        int rowCount=rows(width,target),playLeft=(width-target)/2;
        Layout result=new Layout(width,rowHeight,rowCount);
        int insetY=(rowHeight-target)/2;
        if(rowCount==1){
            int gap=Math.min(preferredGap,(playLeft-3*target)/3);
            for(int i=0;i<=FORWARD;i++)result.controls[i]=new Bounds(playLeft+(i-PLAY)*(target+gap),insetY,target);
            result.controls[MARKER]=new Bounds(width-target,insetY,target);
            return result;
        }

        int historyRows=width>=2*target?1:2;
        if(historyRows==1){
            int gap=Math.min(preferredGap,width-(width>=3*target?3:2)*target);
            result.controls[UNDO]=new Bounds(0,insetY,target);
            result.controls[REDO]=new Bounds(target+gap,insetY,target);
        }else{
            result.controls[UNDO]=new Bounds(playLeft,insetY,target);
            result.controls[REDO]=new Bounds(playLeft,rowHeight+insetY,target);
        }

        int firstMainY=historyRows*rowHeight+insetY;
        if(width>=3*target){
            result.controls[MARKER]=new Bounds(width-target,insetY,target);
            int gap=Math.min(preferredGap,(width-3*target)/2);
            result.controls[BACKWARD]=new Bounds(playLeft-target-gap,firstMainY,target);
            result.controls[PLAY]=new Bounds(playLeft,firstMainY,target);
            result.controls[FORWARD]=new Bounds(playLeft+target+gap,firstMainY,target);
        }else{
            // Extreme resized windows retain the actual 48dp controls, in reading order.
            for(int i=BACKWARD;i<=FORWARD;i++)
                result.controls[i]=new Bounds(playLeft,firstMainY+(i-BACKWARD)*rowHeight,target);
            result.controls[MARKER]=new Bounds(width-target,(rowCount-1)*rowHeight+insetY,target);
        }
        return result;
    }
}
