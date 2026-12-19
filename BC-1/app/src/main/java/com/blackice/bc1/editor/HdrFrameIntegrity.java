package com.blackice.bc1.editor;

import java.io.IOException;
import java.nio.ByteBuffer;

/** Reject incomplete intermediates rather than cache a file with missing frames. */
final class HdrFrameIntegrity {
    private HdrFrameIntegrity() {}

    // A missing codec buffer is not end of input. Only the extractor can signal EOF.
    static ByteBuffer requireInput(ByteBuffer data) throws IOException {
        if (data == null) throw new IOException("HDR decoder input buffer unavailable");
        return data;
    }

    // Counting output frames alone cannot detect a failed timestamp assignment.
    static void requireTimestamp(boolean accepted, long timeUs) throws IOException {
        if (!accepted) throw new IOException("HDR encoder surface rejected timestamp " + timeUs + " us");
    }

    static boolean useImage(int size, boolean hasImage) throws IOException {
        if (!hasImage && size > 0) throw new IOException("HDR decoder returned no image for a nonempty output");
        return hasImage;
    }

    static void complete(int submitted, int encoded) throws IOException {
        if (submitted <= 0 || submitted != encoded)
            throw new IOException("HDR intermediate frame count mismatch: submitted=" + submitted + " encoded=" + encoded);
    }
}
