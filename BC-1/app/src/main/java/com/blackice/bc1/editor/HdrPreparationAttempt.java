package com.blackice.bc1.editor;

import java.util.function.BooleanSupplier;

/** One HDR conversion attempt per logical preview request, including its continuations. */
final class HdrPreparationAttempt {
    private boolean attempted;

    boolean beginIfNeeded(BooleanSupplier needed) {
        if (attempted || !needed.getAsBoolean()) return false;
        attempted = true;
        return true;
    }
}
