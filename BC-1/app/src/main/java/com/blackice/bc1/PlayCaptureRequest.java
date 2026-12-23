package com.blackice.bc1;

import java.util.function.Function;

/** An unused native request, scoped to one capture attempt and current surface/player. */
final class PlayCaptureRequest<S, R> {
    private S source;
    private Object player;
    private R request;

    R prepare(S currentSource, Object currentPlayer, Function<S, R> factory) {
        if (request == null || source != currentSource || player != currentPlayer) {
            clear();
            R prepared = java.util.Objects.requireNonNull(factory.apply(currentSource));
            source = currentSource;
            player = currentPlayer;
            request = prepared;
        }
        return request;
    }

    void clear() {
        source = null;
        player = null;
        request = null;
    }
}
