// Spliced into pq-display.frag in place of its sampler (HdrSdrShader). Reads the
// decoder's 10-bit Y'CbCr codes directly, so no platform YUV sampling is involved:
// run 381 showed the emulator's external sampler expanding R and B to limited range
// but leaving G raw. Returns PQ-coded BT.2020 R'G'B' for the shared conversion.
uniform highp usampler2D uLuma;    // Y codes, 0..1023, full resolution
uniform highp usampler2D uChroma;  // Cb, Cr codes, 0..1023, 4:2:0 subsampled
uniform int uFullRange;

vec2 bcChroma(ivec2 p, ivec2 size) {
    return vec2(texelFetch(uChroma, clamp(p, ivec2(0), size - 1), 0).rg);
}

vec4 bcSampleCode() {
    // Texture row 0 is the top image row; vUV.y = 0 is the bottom of the target.
    vec2 st = vec2(vUV.x, 1.0 - vUV.y);
    ivec2 lumaSize = textureSize(uLuma, 0);
    ivec2 lp = clamp(ivec2(floor(st * vec2(lumaSize))), ivec2(0), lumaSize - 1);
    float y = float(texelFetch(uLuma, lp, 0).r);
    // Bilinear chroma from the half-resolution grid.
    ivec2 chromaSize = textureSize(uChroma, 0);
    vec2 cp = st * vec2(chromaSize) - 0.5;
    ivec2 c0 = ivec2(floor(cp));
    vec2 f = cp - vec2(c0);
    vec2 c = mix(mix(bcChroma(c0, chromaSize), bcChroma(c0 + ivec2(1, 0), chromaSize), f.x),
                 mix(bcChroma(c0 + ivec2(0, 1), chromaSize), bcChroma(c0 + ivec2(1, 1), chromaSize), f.x),
                 f.y);
    float yn, cb, cr;
    if (uFullRange == 1) {
        yn = y / 1023.0; cb = (c.x - 512.0) / 1023.0; cr = (c.y - 512.0) / 1023.0;
    } else {
        yn = (y - 64.0) / 876.0; cb = (c.x - 512.0) / 896.0; cr = (c.y - 512.0) / 896.0;
    }
    // BT.2020 non-constant luminance Y'CbCr to R'G'B'.
    vec3 rgb = vec3(yn + 1.4746 * cr,
                    yn - 0.16455 * cb - 0.57135 * cr,
                    yn + 1.8814 * cb);
    return vec4(clamp(rgb, 0.0, 1.0), 1.0);
}

