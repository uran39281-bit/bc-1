package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class PreviewStartSignalTest {
    @Test public void startIsObservableBeforeMedia3MakesPolledProgressAvailable() {
        assertEquals(0, PreviewStartSignal.value());
    }
}
