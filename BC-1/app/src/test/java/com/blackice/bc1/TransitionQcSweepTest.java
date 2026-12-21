package com.blackice.bc1;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class TransitionQcSweepTest {
    @Test public void healthySweepRunsEveryTypeOnce() throws Exception {
        List<Integer> attempted = new ArrayList<>();
        TransitionQcSweep.run(7, attempted::add);
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), attempted);
    }

    @Test public void watchdogFailureDoesNotHideLaterTypes() throws Exception {
        List<Integer> attempted = new ArrayList<>();
        AssertionError watchdog = new AssertionError("25 second watchdog");
        try {
            TransitionQcSweep.run(7, type -> {
                attempted.add(type);
                if (type == 0) throw watchdog;
            });
            fail("Watchdog failure must fail the suite");
        } catch (AssertionError failure) {
            assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), attempted);
            assertEquals(1, failure.getSuppressed().length);
            assertSame(watchdog, failure.getSuppressed()[0].getCause());
        }
    }

    @Test public void bothExportAndPixelFailuresRemainVisible() throws Exception {
        List<Integer> attempted = new ArrayList<>();
        IOException export = new IOException("Encoder error");
        AssertionError pixels = new AssertionError("Incorrect midpoint");
        try {
            TransitionQcSweep.run(7, type -> {
                attempted.add(type);
                if (type == 2) throw export;
                if (type == 5) throw pixels;
            });
            fail("Failed outputs must fail the suite");
        } catch (AssertionError failure) {
            assertEquals(List.of(0, 1, 2, 3, 4, 5, 6), attempted);
            assertEquals(2, failure.getSuppressed().length);
            assertSame(export, failure.getSuppressed()[0].getCause());
            assertSame(pixels, failure.getSuppressed()[1].getCause());
        }
    }

    @Test public void interruptionStopsRatherThanStartsMoreExports() throws Exception {
        List<Integer> attempted = new ArrayList<>();
        try {
            TransitionQcSweep.run(7, type -> {
                attempted.add(type);
                if (type == 0) throw new AssertionError("Earlier failure");
                if (type == 1) throw new InterruptedException("Stop");
            });
            fail("Interrupted sweep must not pass");
        } catch (InterruptedException failure) {
            assertEquals(List.of(0, 1), attempted);
            assertTrue(Thread.currentThread().isInterrupted());
            assertEquals(1, failure.getSuppressed().length);
        } finally {
            Thread.interrupted();
        }
    }
}
