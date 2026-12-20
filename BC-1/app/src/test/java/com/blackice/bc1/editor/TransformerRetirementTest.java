package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public final class TransformerRetirementTest {
    @Test public void replacementWaitsForNormalRetirementAndLatestWins(){
        TransformerRetirement<String> queue=new TransformerRetirement<>();
        queue.begin("old");
        assertTrue(queue.active());
        assertTrue(queue.canJoin("old"));
        queue.replace("first replacement");
        queue.replace("latest replacement");
        assertFalse(queue.canJoin("old"));
        assertEquals("latest replacement",queue.retired());
        assertFalse(queue.active());
    }

    @Test public void cancellationDropsReplacementButDoesNotInterruptActiveCodec(){
        TransformerRetirement<String> queue=new TransformerRetirement<>();
        queue.begin("active");
        queue.replace("obsolete");
        queue.abandonReplacement();
        assertTrue("The native session retires through its callback",queue.active());
        assertNull(queue.retired());
        assertFalse(queue.active());
    }
}
