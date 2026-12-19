package com.blackice.bc1.editor;

import android.media.MediaCodecInfo.CodecProfileLevel;
import android.media.MediaFormat;
import java.util.function.IntFunction;

/** Select a decoder by capability. Never rewrite the profile used to configure the decoder. */
final class HdrDecoderSelection {
    private HdrDecoderSelection() {}

    static String find(String mime, int profile, IntFunction<String> lookup) {
        String exact = lookup.apply(profile);
        if (exact != null || !MediaFormat.MIMETYPE_VIDEO_AV1.equals(mime)) return exact;
        // Some AV1 decoders expose Main10 without the HDR aliases but decode the
        // original HDR10 stream to P010. Only retry the capability lookup.
        if (profile == CodecProfileLevel.AV1ProfileMain10HDR10
                || profile == CodecProfileLevel.AV1ProfileMain10HDR10Plus) {
            return lookup.apply(CodecProfileLevel.AV1ProfileMain10);
        }
        return null;
    }
}
