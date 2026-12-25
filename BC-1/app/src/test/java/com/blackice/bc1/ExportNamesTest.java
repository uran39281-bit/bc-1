package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public class ExportNamesTest {
    @Test public void fileTypeTracksTheSelectedTab(){
        assertEquals("Próject 🎬.mp4",ExportNames.complete("  Próject 🎬  ",false));
        assertEquals("Interview.v3.ice",ExportNames.complete("Interview.v3.MP4",true));
        assertEquals("Interview.v3.mp4",ExportNames.complete("Interview.v3.ICE",false));
        assertEquals("movie.mp4",ExportNames.complete("movie.MP4",false));
        assertEquals("archive.ice",ExportNames.complete("archive.ice",true));
    }

    @Test public void pickerNeverReceivesAPathOrEmptyName(){
        for(String raw:new String[]{null,"","  ", ".", "..", ".mp4", ".ICE", "a/b", "a\\b","a\nb","name\0.ice"}){
            for(boolean project:new boolean[]{false,true}){
                try{ExportNames.complete(raw,project);fail("Rejected name expected");}
                catch(IllegalArgumentException expected){assertFalse(expected.getMessage().isEmpty());}
            }
        }
    }

    @Test public void defaultsNeverCrashOnProjectNamesThatLookLikeExtensions(){
        assertEquals("BLACK ICE.ice",ExportNames.initial(".mp4",true));
        assertEquals("BLACK ICE.mp4",ExportNames.initial("..ice",false));
        assertEquals("BLACK ICE.mp4",ExportNames.initial(null,false));
        assertEquals("a_b_c.mp4",ExportNames.initial("a/b\\c",false));
    }
}
