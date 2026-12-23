package com.blackice.bc1;

import java.util.ArrayDeque;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmRetrySeedTest {
    private static long ms(long value) { return value * 1_000_000L; }

    @Test public void retryRestoresOriginalReleaseDeadlineWithoutChangingNativeGates() {
        PlayFrameReceipt receipt = new PlayFrameReceipt();
        receipt.record(400000, ms(400), ms(380));
        PlayArmWindow sample = new PlayArmWindow(300, 880, () -> {});
        ArrayDeque<Runnable> plans = new ArrayDeque<>();
        PlayFrameReceipt.Frame seed = receipt.latestArmCandidate(ms(386), 300, 880);
        assertNotNull(seed);
        assertEquals(ms(380), seed.queuedNs);
        assertEquals(ms(400), seed.releaseNs);
        long[] due = {-1};
        assertTrue(sample.deferLatestPlan(receipt, seed.pts, seed.queuedNs, () -> sample,
                plans::offer, () -> due[0] = seed.queuedNs + ms(
                        receipt.captureCheckDelaysWithRecoveryMs(seed.releaseNs, seed.queuedNs)[0])));
        plans.remove().run();
        assertEquals(ms(400), due[0]);
        assertEquals(14, PlayFrameReceipt.remainingArmDelayMs(seed.queuedNs, 20, ms(386)));
        assertEquals(400000, receipt.captureReadyPts(400, 300, 880, ms(400)));
        assertTrue(receipt.captureReadyPts(386, 300, 880, ms(386)) < 0);
        assertTrue(receipt.captureReadyPts(413, 300, 880, ms(413)) < 0);
        assertNull(receipt.latestArmCandidate(ms(413), 300, 880));
        assertNull(receipt.latestArmCandidate(ms(386), 401, 880));
        assertNull(new PlayFrameReceipt().latestArmCandidate(ms(386), 300, 880));
        receipt.record(433333, ms(433), ms(420));
        assertEquals(PlayFrameReceipt.CopyState.QUEUE_CHANGED,
                receipt.copyState(400000, ms(400), ms(425)));
        assertEquals(PlayFrameReceipt.CopyState.BOTH_CHANGED,
                receipt.copyState(400000, ms(400), ms(435)));
        assertEquals(PlayFrameReceipt.CopyState.STABLE,
                receipt.copyState(400000, ms(400), ms(410)));
        assertTrue(receipt.captureReadyPts(881, 300, 880, ms(433)) < 0);
    }

    @Test public void seedAndLiveCallbackCannotDuplicateOrReplayAnOlderPlan() {
        PlayFrameReceipt receipt = new PlayFrameReceipt();
        PlayArmWindow sample = new PlayArmWindow(300, 880, () -> {});
        ArrayDeque<Runnable> plans = new ArrayDeque<>();
        int[] runs = {0};
        Runnable plan = () -> runs[0]++;
        assertTrue(sample.deferLatestPlan(receipt, 400000, ms(380), () -> sample, plans::offer, plan));
        assertFalse(sample.deferLatestPlan(receipt, 400000, ms(380), () -> sample, plans::offer, plan));
        plans.remove().run();
        assertEquals(1, runs[0]);
        assertTrue(sample.deferLatestPlan(receipt, 433333, ms(410), () -> sample, plans::offer, plan));
        assertFalse(sample.deferLatestPlan(receipt, 400000, ms(380), () -> sample, plans::offer, plan));
        plans.remove().run();
        assertEquals(2, runs[0]);
        assertTrue(plans.isEmpty());
        assertTrue(sample.deferLatestPlan(new PlayFrameReceipt(), 400000, ms(380),
                () -> sample, plans::offer, plan));
    }

    @Test public void failedPostMayBeRetriedButRetiredAttemptCannotPost() {
        PlayFrameReceipt receipt = new PlayFrameReceipt();
        PlayArmWindow sample = new PlayArmWindow(300, 880, () -> {});
        PlayArmWindow other = new PlayArmWindow(300, 880, () -> {});
        ArrayDeque<Runnable> plans = new ArrayDeque<>();
        assertFalse(sample.deferLatestPlan(receipt, 400000, ms(380), () -> sample, r -> false, () -> {}));
        assertTrue(sample.deferLatestPlan(receipt, 400000, ms(380), () -> sample, plans::offer, () -> {}));
        assertFalse(sample.deferLatestPlan(receipt, 433333, ms(410), () -> other, plans::offer, () -> {}));
        assertEquals(1, plans.size());
    }
}
