package com.blackice.bc1.editor;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class ExportMuxerWatchdogTest {
    private static final long MEDIA3_DEFAULT_MS=30_000;
    private static final long RUN_487_SAMPLE_GAP_MS=35_966;

    @Test public void run487HealthyEmulatorSampleSurvivesTheBoundedDeadline() {
        assertTrue("The retained failure exceeded Media3's unchanged default",
                RUN_487_SAMPLE_GAP_MS>MEDIA3_DEFAULT_MS);
        long corrected=ExportMuxerWatchdog.maxDelayBetweenSamples("ranchu",MEDIA3_DEFAULT_MS);
        assertEquals(120_000,corrected);
        assertTrue("The retained healthy sample remains inside the bounded emulator deadline",
                RUN_487_SAMPLE_GAP_MS<corrected);
    }

    @Test public void physicalDevicesKeepMedia3StallDetectionUnchanged() {
        assertEquals(MEDIA3_DEFAULT_MS,ExportMuxerWatchdog.maxDelayBetweenSamples("qcom",MEDIA3_DEFAULT_MS));
        assertEquals(MEDIA3_DEFAULT_MS,ExportMuxerWatchdog.maxDelayBetweenSamples("exynos",MEDIA3_DEFAULT_MS));
        assertEquals(MEDIA3_DEFAULT_MS,ExportMuxerWatchdog.maxDelayBetweenSamples(null,MEDIA3_DEFAULT_MS));
    }

    @Test public void bothKnownSoftwareEmulatorsUseTheSameBound() {
        assertEquals(120_000,ExportMuxerWatchdog.maxDelayBetweenSamples("RANCHU",MEDIA3_DEFAULT_MS));
        assertEquals(120_000,ExportMuxerWatchdog.maxDelayBetweenSamples("goldfish",MEDIA3_DEFAULT_MS));
    }

    @Test public void policyNeverShortensAnUpstreamDeadline() {
        assertEquals(240_000,ExportMuxerWatchdog.maxDelayBetweenSamples("ranchu",240_000));
        try{
            ExportMuxerWatchdog.maxDelayBetweenSamples("ranchu",0);
            throw new AssertionError("Non-positive deadline accepted");
        }catch(IllegalArgumentException expected){
            assertTrue(expected.getMessage().contains("positive"));
        }
    }
}
