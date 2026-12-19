package com.blackice.bc1.editor;

/** Keeps no-op edit settings out of Media3's stateful processing pipelines. */
final class MediaItemPolicy {
    private MediaItemPolicy() {}

    static boolean needsSpeedProvider(float speed) {
        return Float.compare(speed, 1f) != 0;
    }
}
