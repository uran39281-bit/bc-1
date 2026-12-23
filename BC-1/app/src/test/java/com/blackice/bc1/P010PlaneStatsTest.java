package com.blackice.bc1;

import java.nio.ByteBuffer;
import org.junit.Test;
import static org.junit.Assert.*;

public class P010PlaneStatsTest {
    private static void set(ByteBuffer b,int at,int code){
        b.put(at,(byte)(code<<6));b.put(at+1,(byte)(code>>>2));
    }
    @Test public void interleavedChromaRespectsPositionStrideAndDetectsStripe(){
        ByteBuffer b=ByteBuffer.allocate(80);b.position(3);b.limit(75);
        for(int y=0;y<4;y++)for(int x=0;x<4;x++){
            set(b,3+y*16+x*4,512);set(b,5+y*16+x*4,y==2?800:512);
        }
        P010PlaneStats u=P010PlaneStats.read(b,16,4,0,0,4,4);
        assertEquals(512,u.min);assertEquals(512,u.max);assertEquals(512,u.mean,0);
        ByteBuffer v=b.duplicate();v.position(5);
        P010PlaneStats cr=P010PlaneStats.read(v,16,4,0,0,4,4);
        assertEquals(512,cr.min);assertEquals(800,cr.max);assertEquals(584,cr.mean,0);
        assertEquals(800,cr.rowMin[2]);assertEquals(512,cr.rowMax[1]);assertEquals(5,v.position());
        assertEquals(800,P010PlaneStats.read(v,16,4,1,2,2,1).mean,0);
        set(b,3,1023);assertEquals(1023,P010PlaneStats.read(b,16,4,0,0,1,1).max);
    }
    @Test public void invalidPlaneGeometryFailsInsteadOfReadingPadding(){
        ByteBuffer b=ByteBuffer.allocate(80);
        for(int[] g:new int[][]{{16,4,5,4},{16,4,4,6},{16,1,4,4}}){
            try{P010PlaneStats.read(b,g[0],g[1],0,0,g[2],g[3]);fail("Invalid plane accepted");}
            catch(IllegalArgumentException expected){}
        }
    }
}
