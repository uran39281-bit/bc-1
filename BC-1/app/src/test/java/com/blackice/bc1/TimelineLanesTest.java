package com.blackice.bc1;

import com.blackice.bc1.editor.EditProject;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Keep destinations visible without renumbering saved tracks or adding blank labels. */
public final class TimelineLanesTest {
    private static List<Integer> tracks(EditProject p, boolean phone) {
        List<int[]> rows=new ArrayList<>();
        LayerOrderController.appendTracks(rows,p,phone);
        List<Integer> result=new ArrayList<>();
        for(int[] row:rows){
            assertEquals(0,row[0]);
            assertFalse("No duplicate lanes",result.contains(row[1]));
            result.add(row[1]);
        }
        return result;
    }

    private static void occupy(EditProject p,int index) {
        EditProject.Clip c=new EditProject.Clip();
        c.track=index;c.audioOnly=EditProject.audioTrack(index);p.clips.add(c);
    }

    @Test public void phoneAddsSpaceWhenTheLastIdleLaneFills() {
        EditProject p=new EditProject();
        assertEquals(List.of(3,2,1,0,8),tracks(p,true)); // Music supplies lane six.
        assertEquals(List.of(1,0,8),tracks(p,false));
        for(int i:new int[]{0,1,2,3,8})occupy(p,i);
        for(boolean phone:new boolean[]{true,false}){
            assertEquals(List.of(4,3,2,1,0,8,9),tracks(p,phone));
        }
    }

    @Test public void occupiedAndLockedTracksRemainVisibleWithOneFreeDestination() {
        EditProject p=new EditProject();
        occupy(p,1);occupy(p,8);p.tracks[2].locked=true;p.tracks[9].locked=true;
        for(boolean phone:new boolean[]{true,false}){
            assertEquals(List.of(3,2,1,0,8,9,10),tracks(p,phone));
        }
        for(int i=0;i<EditProject.TRACK_COUNT;i++)occupy(p,i);
        assertEquals(EditProject.TRACK_COUNT,tracks(p,true).size());
        assertEquals(EditProject.TRACK_COUNT,tracks(p,false).size());
    }
}
