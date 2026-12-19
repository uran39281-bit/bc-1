package com.blackice.bc1.editor;

import android.media.MediaCodecInfo.CodecProfileLevel;
import android.media.MediaFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class HdrDecoderSelectionTest {
    private static final int HDR10 = CodecProfileLevel.AV1ProfileMain10HDR10;
    private static final int HDR10_PLUS = CodecProfileLevel.AV1ProfileMain10HDR10Plus;
    private static final int MAIN10 = CodecProfileLevel.AV1ProfileMain10;

    @Test public void preferExactMatchEvenWhenMain10Available() {
        List<Integer> calls = new ArrayList<>();
        assertEquals("exact", HdrDecoderSelection.find(MediaFormat.MIMETYPE_VIDEO_AV1, HDR10, p -> {
            calls.add(p);
            return p == HDR10 ? "exact" : "other";
        }));
        assertEquals(Arrays.asList(HDR10), calls);
    }

    @Test public void bothAv1HdrAliasesCanUseMain10Decoder() {
        for (int source : new int[]{HDR10, HDR10_PLUS}) {
            List<Integer> calls = new ArrayList<>();
            assertEquals("main10", HdrDecoderSelection.find(MediaFormat.MIMETYPE_VIDEO_AV1, source, p -> {
                calls.add(p);
                return p == MAIN10 ? "main10" : null;
            }));
            assertEquals(Arrays.asList(source, MAIN10), calls);
        }
    }

    @Test public void neverRetryOtherCodecsOrNonHdrProfiles() {
        for (int profile : new int[]{-1, CodecProfileLevel.AV1ProfileMain8, MAIN10, HDR10}) {
            String mime = profile == HDR10 ? MediaFormat.MIMETYPE_VIDEO_HEVC : MediaFormat.MIMETYPE_VIDEO_AV1;
            List<Integer> calls = new ArrayList<>();
            assertNull(HdrDecoderSelection.find(mime, profile, p -> { calls.add(p); return null; }));
            assertEquals(Arrays.asList(profile), calls);
        }
    }

    @Test public void missingTenBitSupportDoesNotFallBackToEightBit() {
        List<Integer> calls = new ArrayList<>();
        assertNull(HdrDecoderSelection.find(MediaFormat.MIMETYPE_VIDEO_AV1, HDR10, p -> {
            calls.add(p);
            return p == CodecProfileLevel.AV1ProfileMain8 ? "main8" : null;
        }));
        assertEquals(Arrays.asList(HDR10, MAIN10), calls);
    }
}
