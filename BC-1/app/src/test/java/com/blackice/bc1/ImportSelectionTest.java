package com.blackice.bc1;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ImportSelectionTest {
    @Test public void repeatedPickerUrisKeepOneOrderedSelection() {
        ImportSelection draft=new ImportSelection(100);
        assertTrue(draft.add("content://media/first","First.png","Image"));
        assertTrue(draft.add("content://media/second","Second.mp4","Video"));
        assertFalse(draft.add("content://media/first","Repeated.png","Image"));
        assertEquals(List.of("content://media/first","content://media/second"),draft.uris());
        assertEquals("First.png",draft.items().get(0).name);
    }

    @Test public void removingSuccessfulItemsLeavesFailuresAvailableForRetry() {
        ImportSelection draft=new ImportSelection(100);
        draft.add("good","Good.png","Image");draft.add("unreadable","Retry.mp4","Video");
        assertTrue(draft.remove("good"));
        assertEquals(List.of("unreadable"),draft.uris());
        assertFalse(draft.remove("good"));
        assertEquals(1,draft.size());
    }

    @Test public void lateMetadataCannotReselectADiscardedFile() {
        ImportSelection draft=new ImportSelection(100);
        draft.add("first",null,null);draft.add("second","Second","Audio");
        draft.remove("first");draft.metadata("first","Late name","Image");
        draft.metadata("second","Resolved name","Audio");
        assertEquals(List.of("second"),draft.uris());
        assertEquals("Resolved name",draft.items().get(0).name);
        draft.items().clear();draft.uris().clear();
        assertEquals("Snapshots cannot alter the draft",1,draft.size());
    }

    @Test public void boundedDraftCanBeClearedWithoutReplacingPriorChoices() {
        ImportSelection draft=new ImportSelection(2);
        assertFalse(draft.add(null,"Invalid","File"));
        assertFalse(draft.add(" ","Invalid","File"));
        assertTrue(draft.add("one","One","Image"));assertTrue(draft.add("two","Two","Audio"));
        assertFalse(draft.add("three","Three","Video"));
        assertEquals(List.of("one","two"),draft.uris());
        draft.clear();assertEquals(0,draft.size());assertTrue(draft.add("three","Three","Video"));
    }
}
