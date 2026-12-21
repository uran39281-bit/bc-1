package com.blackice.bc1.editor;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/** One-shot in-memory QA snapshot of Media3's original watchdog trace. */
final class ExportWatchdogEvidence {
    private static final String ABORT = "Abort: no output sample written";
    private static final String MARKER = "DebugTrace: ";
    private final AtomicReference<String> pending = new AtomicReference<>();

    void clear() { pending.set(null); }

    void record(boolean enabled, Throwable failure) {
        clear();
        if (!enabled) return;
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int depth = 0; failure != null && depth < 8 && seen.add(failure);
                depth++, failure = failure.getCause()) {
            String message = failure.getMessage();
            if (message == null || !message.startsWith(ABORT)) continue;
            int marker = message.indexOf(MARKER);
            if (marker < 0) continue;
            String trace = message.substring(marker + MARKER.length()).trim();
            // A disabled trace is not evidence. Preserve the original JSON and any
            // library footer verbatim rather than a possibly truncated logcat line.
            if (trace.startsWith("{")) {
                pending.set(trace);
                return;
            }
        }
    }

    String take() { return pending.getAndSet(null); }
}
