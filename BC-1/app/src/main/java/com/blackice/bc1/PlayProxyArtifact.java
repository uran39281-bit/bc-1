package com.blackice.bc1;

import java.io.File;
import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.function.Function;

/** Keep artifact bookkeeping out of the native-copy completion and retry paths. */
final class PlayProxyArtifact<T> {
    private final Function<T, File> resolver;
    private final ArrayList<T> items = new ArrayList<>();

    PlayProxyArtifact(Function<T, File> resolver) { this.resolver = resolver; }

    // Called on the application thread immediately after submitting each copy.
    synchronized void remember(T capturedItem) {
        if (capturedItem != null) items.add(capturedItem);
    }

    // Called only after the sample's retries finish. Keep the last valid proxy,
    // including when a later attempt has no submission or a non-proxy item.
    File resolve() {
        final ArrayList<T> snapshot;
        synchronized (this) { snapshot = new ArrayList<>(items); }
        File last = null;
        for (T item : snapshot) {
            File candidate = resolver.apply(item);
            if (candidate != null) last = candidate;
        }
        return last;
    }

    boolean capture(PlayCaptureRetries.Attempt attempt, Consumer<String> log,
            Consumer<File> save) throws Exception {
        try {
            return PlayCaptureRetries.capture(attempt, log);
        } finally {
            // Never run file/URI work between completed ambiguous copies and
            // the next live request. Resolve even on a terminal test failure.
            File candidate = resolve();
            if (candidate != null) save.accept(candidate);
        }
    }

    static File proxyFile(String scheme, String path, File cacheDir) {
        if (!"file".equals(scheme) || path == null) return null;
        File candidate = new File(path);
        return candidate.getParentFile() != null
                && candidate.getParentFile().equals(new File(cacheDir, "bc1-preview-v12"))
                ? candidate : null;
    }
}
