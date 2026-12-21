package com.blackice.bc1;

import java.io.File;
import java.util.function.Function;

/** Keep artifact bookkeeping out of the native-copy completion clock path. */
final class PlayProxyArtifact<T> {
    private final Function<T, File> resolver;
    private T item;

    PlayProxyArtifact(Function<T, File> resolver) { this.resolver = resolver; }

    // Called on the application thread immediately after submitting the copy.
    void remember(T capturedItem) { item = capturedItem; }

    // Called by the test thread after the decision latch publishes the snapshot.
    File resolve() {
        return item == null ? null : resolver.apply(item);
    }

    static File proxyFile(String scheme, String path, File cacheDir) {
        if (!"file".equals(scheme) || path == null) return null;
        File candidate = new File(path);
        return candidate.getParentFile() != null
                && candidate.getParentFile().equals(new File(cacheDir, "bc1-preview-v12"))
                ? candidate : null;
    }
}
