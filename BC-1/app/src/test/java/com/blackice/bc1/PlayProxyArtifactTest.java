package com.blackice.bc1;

import java.io.File;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayProxyArtifactTest {
    private static final File CACHE = new File("/cache");
    private static final File PROXY = new File(CACHE, "bc1-preview-v12/actual.mp4");

    @Test public void artifactPathResolutionCannotDelayCompletionClock() {
        AtomicLong clock = new AtomicLong(875);
        AtomicInteger resolutions = new AtomicInteger();
        PlayProxyArtifact<String> artifact = new PlayProxyArtifact<>(path -> {
            resolutions.incrementAndGet();
            clock.addAndGet(8);
            return PlayProxyArtifact.proxyFile("file", path, CACHE);
        });
        artifact.remember(PROXY.getPath());
        // A native completion has already posted its application-thread read.
        // The original inline path lookup can consume the remaining 5ms.
        long completedAt = clock.get();
        assertEquals(0, resolutions.get());
        File saved = artifact.resolve();
        assertEquals(875L, completedAt);
        assertEquals(883L, clock.get());
        assertEquals(1, resolutions.get());
        assertEquals(PROXY, saved);
    }

    @Test public void resolvesCapturedItemNotLaterReplacement() {
        PlayProxyArtifact<String> artifact = new PlayProxyArtifact<>(
                path -> PlayProxyArtifact.proxyFile("file", path, CACHE));
        String active = PROXY.getPath();
        artifact.remember(active);
        active = new File(CACHE, "bc1-preview-v12/next.mp4").getPath();
        assertEquals(PROXY, artifact.resolve());
        assertFalse(active.equals(PROXY.getPath()));
    }

    @Test public void noSubmissionOrMissingItemDoesNotInventProxy() {
        PlayProxyArtifact<String> artifact = new PlayProxyArtifact<>(
                path -> { throw new AssertionError("unexpected resolver"); });
        assertNull(artifact.resolve());
        artifact.remember(null);
        assertNull(artifact.resolve());
    }

    @Test public void onlyOriginalPreparedCacheDirectoryQualifies() {
        assertEquals(PROXY, PlayProxyArtifact.proxyFile("file", PROXY.getPath(), CACHE));
        assertNull(PlayProxyArtifact.proxyFile("content", PROXY.getPath(), CACHE));
        assertNull(PlayProxyArtifact.proxyFile("file", null, CACHE));
        assertNull(PlayProxyArtifact.proxyFile("file", "/cache/other/actual.mp4", CACHE));
        assertNull(PlayProxyArtifact.proxyFile("file", "/cache/bc1-preview-v12/nested/actual.mp4", CACHE));
        assertNull(PlayProxyArtifact.proxyFile("file", "actual.mp4", CACHE));
    }

    @Test public void retryRearmsBeforeResolvingArtifactPaths() throws Exception {
        AtomicLong age = new AtomicLong(8);
        java.util.ArrayList<File> saved = new java.util.ArrayList<>();
        PlayProxyArtifact<String> artifact = new PlayProxyArtifact<>(path -> {
            age.addAndGet(5);
            return PlayProxyArtifact.proxyFile("file", path, CACHE);
        });
        assertTrue(artifact.capture((index, diagnostic) -> {
            if (index == 0) {
                artifact.remember(PROXY.getPath());
                return false;
            }
            // The completed first copy leaves 4 ms of the existing 12 ms budget.
            assertTrue(age.get() < 12);
            assertTrue(saved.isEmpty());
            return true;
        }, ignored -> {}, saved::add));
        assertEquals(java.util.Collections.singletonList(PROXY), saved);
        assertEquals(13L, age.get());
    }

    @Test public void terminalFailureRetainsLastValidSubmittedProxy() throws Exception {
        File newer = new File(CACHE, "bc1-preview-v12/newer.mp4");
        java.util.ArrayList<File> saved = new java.util.ArrayList<>();
        PlayProxyArtifact<String> artifact = new PlayProxyArtifact<>(
                path -> PlayProxyArtifact.proxyFile("file", path, CACHE));
        Exception expected = new Exception("missed original window");
        try {
            artifact.capture((index, diagnostic) -> {
                if (index == 0) { artifact.remember(PROXY.getPath()); return false; }
                if (index == 1) { artifact.remember(newer.getPath()); return false; }
                artifact.remember("/cache/not-preview.mp4");
                throw expected;
            }, ignored -> {}, saved::add);
            fail("terminal failure swallowed");
        } catch (Exception actual) { assertSame(expected, actual); }
        assertEquals(java.util.Collections.singletonList(newer), saved);
    }

    @Test public void exhaustedAttemptsRetainEvidenceWithoutResolvingDuringRetries() throws Exception {
        AtomicInteger resolved = new AtomicInteger();
        java.util.ArrayList<File> saved = new java.util.ArrayList<>();
        PlayProxyArtifact<String> artifact = new PlayProxyArtifact<>(path -> {
            resolved.incrementAndGet();
            return PlayProxyArtifact.proxyFile("file", path, CACHE);
        });
        assertFalse(artifact.capture((index, diagnostic) -> {
            assertEquals(0, resolved.get());
            artifact.remember(PROXY.getPath());
            return false;
        }, ignored -> {}, saved::add));
        assertEquals(32, resolved.get());
        assertEquals(java.util.Collections.singletonList(PROXY), saved);
    }
}
