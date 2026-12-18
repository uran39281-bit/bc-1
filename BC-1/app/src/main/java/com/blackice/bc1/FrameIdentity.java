package com.blackice.bc1;

/** Decodes the independent synthetic frame counter; never searches for a best matching image. */
final class FrameIdentity {
    private FrameIdentity() {}
    static int decode(int[] rgb, int width, int height) {
        if (width < 64 || height < 16 || rgb.length != (long)width * height)
            throw new IllegalArgumentException("Wrong frame grid");
        int id = 0;
        for (int bit = 0; bit < 8; bit++) {
            int a = cell(rgb,width,height,bit), b = cell(rgb,width,height,bit+8);
            if (a <= 100 && b >= 150) continue;
            if (a >= 150 && b <= 100) id |= 1 << bit;
            else throw new IllegalArgumentException("Unreadable frame counter bit " + bit + ": " + a + "/" + b);
        }
        if (id >= 120) throw new IllegalArgumentException("Frame counter outside fixture: " + id);
        return id;
    }
    private static int cell(int[] rgb,int w,int h,int cell) {
        int sum=0, n=0;
        int x0=(4*cell+1)*w/64, x1=(4*cell+3)*w/64;
        for (int y=h/4;y<3*h/4;y++) for(int x=x0;x<x1;x++) {
            int c=rgb[y*w+x];
            sum+=((c>>16&255)+(c>>8&255)+(c&255))/3; n++;
        }
        return sum/n;
    }
}
