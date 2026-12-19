package com.blackice.bc1.editor;

/** Decides when a Media3 audio sequence must materialize silence before its first item. */
final class AudioSequencePolicy {
    private AudioSequencePolicy() {}

    static boolean forceTrack(boolean audioOnly,long firstStartMs){
        return audioOnly&&firstStartMs>0;
    }
}
