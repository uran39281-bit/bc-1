package com.blackice.bc1;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;

public class FrameIdentityTest {
    private int[] frame(int id) {
        int[] data=new int[160*90];
        for(int y=0;y<90;y++) for(int x=0;x<160;x++) {
            int cell=x/10;
            boolean light=((id>>(cell%8))&1)!=0;
            if(cell>=8)light=!light;
            data[y*160+x]=light?0xffd0d0d0:0xff181818;
        }
        return data;
    }
    @Test public void everyFrameHasItsOwnId() {
        for(int n=0;n<120;n++)assertEquals(n,FrameIdentity.decode(frame(n),160,90));
    }
    @Test public void rejectsMissingOrAmbiguousCounter() {
        int[] pixels=frame(65);
        Arrays.fill(pixels,0xff808080);
        try{FrameIdentity.decode(pixels,160,90);fail("Ambiguous accepted");}catch(IllegalArgumentException expected){}
        Arrays.fill(pixels,0xff000000);
        try{FrameIdentity.decode(pixels,160,90);fail("Missing accepted");}catch(IllegalArgumentException expected){}
        try{FrameIdentity.decode(frame(120),160,90);fail("Out of range accepted");}catch(IllegalArgumentException expected){}
    }
}
