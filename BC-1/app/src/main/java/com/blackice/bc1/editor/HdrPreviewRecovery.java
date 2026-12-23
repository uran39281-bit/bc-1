package com.blackice.bc1.editor;

import java.io.IOException;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/** ICE Lite may recover HDR Play only from an already tone-mapped SDR source. */
final class HdrPreviewRecovery {
    private HdrPreviewRecovery() {}

    static <T> T select(T original, Predicate<T> hdr, UnaryOperator<T> substitute,
            Predicate<T> verifiedSdr) throws IOException {
        if (!hdr.test(original)) return original;
        T converted = substitute.apply(original);
        // The original HDR clip must never reach ICE Lite, even if a metadata
        // probe fails or the conversion was absent, incomplete or evicted.
        if (converted == null || converted == original || !verifiedSdr.test(converted))
            throw new IOException("This HDR preview stalled. Lower preview quality and retry; your project is preserved.");
        return converted;
    }
}
