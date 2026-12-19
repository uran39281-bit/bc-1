package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public final class AudioSequencePolicyTest {
    @Test public void initialAudioGapForcesSilenceTrack(){
        assertTrue(AudioSequencePolicy.forceTrack(true,500));
    }

    @Test public void audioStartingAtZeroNeedsNoForcedTrack(){
        assertFalse(AudioSequencePolicy.forceTrack(true,0));
    }

    @Test public void visualSequenceNeverUsesAudioOnlyGapPolicy(){
        assertFalse(AudioSequencePolicy.forceTrack(false,500));
    }
}
