package com.blackice.bc1.editor;

/**
 * Public compatibility code for intentionally shared archives. It provides no privacy.
 * Older .ice readers accept this exact text in their existing passphrase field.
 * Never substitute it for a private passphrase or retry with it on a failed import.
 */
public final class IceProjectCode {
    private IceProjectCode() {}
    public static final String SHARED = "BLACK-ICE-SHARE";

    /** Each transfer clears its own buffer after the document picker and I/O are done. */
    public static char[] shared() { return SHARED.toCharArray(); }
}
