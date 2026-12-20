package com.blackice.bc1.engine.bc;

/** Exact-frame retry order for retriever decoders whose internal state stops yielding frames. */
final class FrameReadRetry {
    private FrameReadRetry() {}

    static boolean indexedAvailable(int sdk, int frameIndex) { return sdk >= 28 && frameIndex >= 0; }
    static int attempts(boolean indexed) { return indexed ? 4 : 2; }
    static boolean fresh(int attempt, boolean indexed) { return attempt >= (indexed ? 2 : 1); }
    static boolean indexed(int attempt, boolean indexed) { return indexed && (attempt & 1) == 1; }
}
