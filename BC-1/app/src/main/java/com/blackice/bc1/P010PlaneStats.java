package com.blackice.bc1;

import java.nio.ByteBuffer;

/** Inspect decoder P010 samples without treating padding or chroma interleave as pixels. */
final class P010PlaneStats {
    final int min, max;
    final double mean;
    final int[] rowMin, rowMax;
    private P010PlaneStats(int min,int max,double mean,int[] rowMin,int[] rowMax) {
        this.min=min;this.max=max;this.mean=mean;this.rowMin=rowMin;this.rowMax=rowMax;
    }
    static P010PlaneStats read(ByteBuffer data,int rowStride,int pixelStride,int x,int y,int width,int height) {
        if(data==null||rowStride<=0||pixelStride<2||x<0||y<0||width<=0||height<=0
                ||(x+(long)width-1)*pixelStride+2>rowStride)
            throw new IllegalArgumentException("Invalid plane geometry");
        long last=data.position()+(y+(long)height-1)*rowStride+(x+(long)width-1)*pixelStride+1;
        if(last>=data.limit())throw new IllegalArgumentException("Plane is truncated");
        int[] low=new int[height],high=new int[height];
        long sum=0;int min=1023,max=0;
        for(int r=0;r<height;r++) {
            low[r]=1023;
            for(int c=0;c<width;c++) {
                int at=(int)(data.position()+(y+(long)r)*rowStride+(x+(long)c)*pixelStride);
                int code=((data.get(at)&255)|((data.get(at+1)&255)<<8))>>>6;
                low[r]=Math.min(low[r],code);high[r]=Math.max(high[r],code);
                min=Math.min(min,code);max=Math.max(max,code);sum+=code;
            }
        }
        return new P010PlaneStats(min,max,sum/(double)((long)width*height),low,high);
    }
}
