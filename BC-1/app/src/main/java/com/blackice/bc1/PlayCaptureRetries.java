package com.blackice.bc1;

import java.util.ArrayList;
import java.util.function.Consumer;

/** Re-arm promptly after a completed, rejected native copy. */
final class PlayCaptureRetries {
    private PlayCaptureRetries() {}

    interface Attempt {
        boolean capture(int index, Consumer<String> diagnostic) throws Exception;
    }

    static boolean capture(Attempt attempt, Consumer<String> log) throws Exception {
        ArrayList<String> diagnostics = new ArrayList<>();
        try {
            for (int index = 0; index < 32; index++) {
                // capture returns false only after native completion and clock
                // validation. Do not spend another release window on sleep or log I/O.
                if (attempt.capture(index, diagnostics::add)) return true;
            }
            return false;
        } finally {
            // Preserve every retry diagnostic even when the next attempt fails.
            for (String diagnostic : diagnostics) log.accept(diagnostic);
        }
    }
}
