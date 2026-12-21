package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public class PlayReceiptSingleScanTest {
    private static final long MS = 1_000_000L;

    private static PlayFrameReceipt.Frame released(List<PlayFrameReceipt.Frame> history, long now) {
        PlayFrameReceipt.Frame first = null;
        for (PlayFrameReceipt.Frame f : history) {
            if (f.queuedNs <= now && f.releaseNs <= now
                    && (first == null || f.releaseNs >= first.releaseNs)) first = f;
        }
        return first;
    }

    // Independent reference preserving the previous multi-pass gate ordering.
    private static long previous(List<PlayFrameReceipt.Frame> history, long clock, long now) {
        PlayFrameReceipt.Frame first = released(history, now);
        if (first == null || first.pts < 0) return -1;
        if (!PlayFrameReceipt.inWindow(first.pts, clock, 300, 880)) return -2;
        if (now - first.releaseNs > 12 * MS) return -3;
        PlayFrameReceipt.Frame again = released(history, now);
        if (again == null || again.pts != first.pts || now - again.releaseNs > 12 * MS) return -4;
        for (PlayFrameReceipt.Frame f : history) {
            if (f.queuedNs <= now && f.releaseNs > now && f.releaseNs - now < 15 * MS) return -4;
        }
        PlayFrameReceipt.Frame copied = null;
        for (PlayFrameReceipt.Frame f : history) if (f.queuedNs <= now) copied = f;
        if (copied == null || now - copied.queuedNs < 6 * MS) return -5;
        if (!PlayFrameReceipt.inWindow(copied.pts, clock, 300, 880)) return -2;
        return copied.pts;
    }

    @Test public void acceptedGateVisitsEachHistoryEntryOnce() {
        List<PlayFrameReceipt.Frame> frames = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            frames.add(new PlayFrameReceipt.Frame(300000 + i * 20000L,
                    (100 + i * 20) * MS, (90 + i * 20) * MS));
        }
        int[] visits = {0};
        Iterable<PlayFrameReceipt.Frame> counted = () -> new Iterator<PlayFrameReceipt.Frame>() {
            final Iterator<PlayFrameReceipt.Frame> delegate = frames.iterator();
            public boolean hasNext() { return delegate.hasNext(); }
            public PlayFrameReceipt.Frame next() { visits[0]++; return delegate.next(); }
        };
        assertEquals(600000L, PlayFrameReceipt.captureReadyResult(counted, 600, 300, 880, 405 * MS));
        assertEquals(16, visits[0]);
    }

    @Test public void gatePreservesAllReasonsAndFrameIdentityAcrossHistories() {
        Random random = new Random(522);
        for (int trial = 0; trial < 20000; trial++) {
            List<PlayFrameReceipt.Frame> frames = new ArrayList<>();
            long now = 500 * MS;
            long clock = 290 + random.nextInt(610);
            int count = random.nextInt(17);
            PlayFrameReceipt receipt = new PlayFrameReceipt();
            for (int i = 0; i < count; i++) {
                long queued = now + (random.nextInt(100) - 80) * MS;
                long release = queued + (random.nextInt(60) - 15) * MS;
                long pts = random.nextInt(12) == 0 ? -1 : (clock + random.nextInt(241) - 120) * 1000L;
                frames.add(new PlayFrameReceipt.Frame(pts, release, queued));
                receipt.record(pts, release, queued);
            }
            long expected = previous(frames, clock, now);
            assertEquals(expected, PlayFrameReceipt.captureReadyResult(frames, clock, 300, 880, now));
            assertEquals(expected, receipt.captureReadyResult(clock, 300, 880, now));
        }
    }
}
