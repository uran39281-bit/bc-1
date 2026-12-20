package com.blackice.bc1.editor;

import java.util.Objects;

/**
 * Serializes replacements for a Media3 Transformer that is already encoding.
 *
 * <p>On API 35, cancelling a surface-input encoder while it owns a dequeued buffer can crash in
 * {@code HGraphicBufferSourceWrapper::onInputBufferEmptied}.  A superseded preview is therefore
 * allowed to retire through its normal completion/error callback.  Only the latest replacement is
 * retained and it starts after Media3's callback queue has drained.</p>
 */
final class TransformerRetirement<T> {
    private String activeKey;
    private T replacement;

    void begin(String key) {
        if (activeKey != null) throw new IllegalStateException("A Transformer is already active");
        activeKey = Objects.requireNonNull(key);
    }

    boolean canJoin(String key) {
        return activeKey != null && replacement == null && activeKey.equals(key);
    }

    void replace(T latest) {
        if (activeKey == null) throw new IllegalStateException("No Transformer to retire");
        replacement = Objects.requireNonNull(latest);
    }

    /** Drops a queued replacement without interrupting the active native codec session. */
    void abandonReplacement() { replacement = null; }

    /** Clears construction state when Transformer.start failed before a native session existed. */
    void abortBeforeStart() { activeKey = null; replacement = null; }

    /** Marks normal codec retirement and returns the newest request, if one superseded it. */
    T retired() {
        if (activeKey == null) throw new IllegalStateException("No Transformer to retire");
        activeKey = null;
        T next = replacement;
        replacement = null;
        return next;
    }

    boolean active() { return activeKey != null; }
}
