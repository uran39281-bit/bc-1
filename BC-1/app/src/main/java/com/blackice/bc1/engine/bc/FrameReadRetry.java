package com.blackice.bc1.engine.bc;

/** Exact-frame retry order for retriever decoders whose internal state stops yielding frames. */
final class FrameReadRetry {
    private FrameReadRetry() {}

    static boolean indexedAvailable(int sdk, int frameIndex) { return sdk >= 28 && frameIndex >= 0; }
    static int attempts(boolean indexed) { return indexed ? 5 : 2; }
    static boolean fresh(int attempt, boolean indexed) { return attempt >= (indexed ? 2 : 1); }
    static boolean indexed(int attempt, boolean indexed) { return indexed && (attempt == 1 || attempt == 3); }
    static boolean overlap(int attempt, boolean indexed) { return indexed && attempt == 4; }
    static int overlapStart(int frameIndex) { return Math.max(0, frameIndex - 1); }
    static int overlapCount(int frameIndex) { return frameIndex - overlapStart(frameIndex) + 1; }
    static int overlapSelection(int frameIndex) { return frameIndex - overlapStart(frameIndex); }
}
