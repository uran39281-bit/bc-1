package com.blackice.bc1;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class VisualFrameMetricsTest {
    private static int[] solid(int rgb) {
        int[] data = new int[VisualFrameMetrics.WIDTH * VisualFrameMetrics.HEIGHT];
        Arrays.fill(data, rgb);
        return data;
    }

    @Test public void constantRgbDistanceIsUnchanged() {
        int[] black = solid(0xff000000), gray = solid(0xff141414);
        assertEquals(0, VisualFrameMetrics.distance(gray, gray, false), 0);
        assertEquals(20, VisualFrameMetrics.distance(black, gray, false), 0);
        assertEquals(20, VisualFrameMetrics.distance(black, gray, true), 0);
        assertEquals(0, VisualFrameMetrics.distance(gray, solid(0x00141414), false), 0);
    }

    @Test public void perimeterCannotBeHiddenByInterior() {
        int w=VisualFrameMetrics.WIDTH, h=VisualFrameMetrics.HEIGHT;
        int[] black=solid(0xff000000), edge=black.clone();
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)
            if(x<2||x>=w-2||y<2||y>=h-2)edge[y*w+x]=0xff141414;
        assertEquals(0, VisualFrameMetrics.distance(black, edge, false), 0);
        assertEquals(20, VisualFrameMetrics.distance(black, edge, true), 0);
    }

    @Test public void singleChannelErrorAndSymmetry() {
        int[] black=solid(0xff000000), red=solid(0xff3c0000);
        double expected=Math.sqrt(3600.0/3);
        assertEquals(expected, VisualFrameMetrics.distance(black, red, false), 1e-10);
        assertEquals(expected, VisualFrameMetrics.distance(red, black, false), 1e-10);
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsInvalidGrid() {
        VisualFrameMetrics.distance(new int[1], solid(0), false);
    }
}
