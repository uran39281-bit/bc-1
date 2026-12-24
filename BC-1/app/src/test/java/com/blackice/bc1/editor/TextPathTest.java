package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public class TextPathTest {
    @Test public void bendDirectionAndAlignmentAreIndependent(){
        TextPath path=new TextPath(.8f,.25f,false);
        float[] left=path.points(200,20,30,0),center=path.points(200,20,30,1),right=path.points(200,20,30,2);
        assertEquals(300,left[4]-left[0],.001);assertEquals(100,left[2],.001);
        assertEquals(0,center[2],.001);assertEquals(-100,right[2],.001);
        assertEquals(-90,center[3],.001);
        float[] reverse=path.reversed().points(200,20,30,1);
        assertEquals(center[4],reverse[0],.001);assertEquals(center[0],reverse[4],.001);
        assertEquals(center[3],reverse[3],.001);assertEquals(.25f,path.reversed().offset,.001);
        assertEquals(150,path.bend(-.8f).points(200,20,30,1)[3],.001);
        assertFalse(path.reverse);
    }
    @Test public void offsetNeverClipsRun(){
        TextPath p=new TextPath(1,0,false);
        assertEquals(0,p.offset(-1).start(320,200),.001);
        assertEquals(60,p.start(320,200),.001);
        assertEquals(120,p.offset(1).start(320,200),.001);
        assertEquals(0,p.offset(1).start(190,200),.001);
        assertEquals(80,p.points(0,20,0,1)[4]-p.points(0,20,0,1)[0],.001);
    }
    @Test public void rejectsInvalidCoordinates(){
        for(float bad:new float[]{Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY,1.001f,-1.001f}){
            try{new TextPath(bad,0,false);fail("Accepted invalid bend");}catch(IllegalArgumentException expected){}
            try{new TextPath(0,bad,false);fail("Accepted invalid offset");}catch(IllegalArgumentException expected){}
        }
    }
}
