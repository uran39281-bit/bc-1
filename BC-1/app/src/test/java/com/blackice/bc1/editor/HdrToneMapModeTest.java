package com.blackice.bc1.editor;

import androidx.media3.transformer.Composition;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class HdrToneMapModeTest {
    @Test public void decoderToneMapperRequiresHdrAndApi31AndMissingGlExtension() {
        int gl = Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL;
        int decoder = Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_MEDIACODEC;
        assertEquals(decoder, CompositionFactory.toneMapMode(31, false, true));
        assertEquals(decoder, CompositionFactory.toneMapMode(35, false, true));
        assertEquals(gl, CompositionFactory.toneMapMode(35, true, true));
        assertEquals(gl, CompositionFactory.toneMapMode(35, false, false));
        assertEquals(gl, CompositionFactory.toneMapMode(30, false, true));
    }
}
