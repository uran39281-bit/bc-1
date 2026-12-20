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
        assertFalse("A request cannot join a generation whose listener was cancelled",queue.canJoin("active"));
        assertNull(queue.retired());
        assertFalse(queue.active());
    }

    /** A same-project prepare immediately after cancel used to join an invalid generation forever. */
    @Test public void cancelledGenerationQueuesSameIdentityInsteadOfJoining(){
        TransformerRetirement<String> queue=new TransformerRetirement<>();
        queue.begin("same project");
        assertTrue(queue.canJoin("same project"));
        queue.abandonReplacement();
        assertFalse(queue.canJoin("same project"));
        queue.replace("fresh request");
        assertEquals("fresh request",queue.retired());
    }
}
