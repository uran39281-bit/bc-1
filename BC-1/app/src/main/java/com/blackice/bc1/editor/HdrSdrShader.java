package com.blackice.bc1.editor;

/**
 * Builds the HDR intermediate's fragment shader from pq-display.frag, so the
 * PQ, gamut and tone-mapping steps stay identical to the existing PQ route.
 * Only the input changes: our own 10-bit Y'CbCr sampling replaces the texture.
 * Mirrored by .github/scripts/bc1-shader-smoke.py.
 */
final class HdrSdrShader {
    static final String SAMPLER = "uniform sampler2D uInput;\n";
    static final String SAMPLE = "texture(uInput, vUV)";
    static final String MAIN = "void main()";

    private HdrSdrShader() {}

    static String fragment(String pqDisplay, String p010Sample) {
        once(pqDisplay, SAMPLER);
        once(pqDisplay, SAMPLE);
        once(pqDisplay, MAIN);
        if (p010Sample.contains(MAIN)) throw new IllegalArgumentException("Sampler must not define main");
        return pqDisplay.replace(SAMPLER, "")
                .replace(SAMPLE, "bcSampleCode()")
                .replace(MAIN, p010Sample + MAIN);
    }

    private static void once(String source, String token) {
        int first = source.indexOf(token);
        if (first < 0 || first != source.lastIndexOf(token))
            throw new IllegalArgumentException("Expected exactly one '" + token.trim() + "' in pq-display.frag");
    }
}
