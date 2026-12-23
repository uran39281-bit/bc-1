#version 300 es
precision highp float;
uniform sampler2D uInput;
in vec2 vUV;
out vec4 fragColor;

// The raw decoded signal has PQ code values. Recover BT.2020 optical
// luminance in cd/m2 using ST 2084, before transforming to SDR primaries.
vec3 pqNits(vec3 x) {
    const float m1 = 2610.0 / 16384.0;
    const float m2 = 2523.0 / 32.0;
    const float c1 = 3424.0 / 4096.0;
    const float c2 = 2413.0 / 128.0;
    const float c3 = 2392.0 / 128.0;
    vec3 v = pow(clamp(x, 0.0, 1.0), vec3(1.0 / m2));
    return 10000.0 * pow(max(v - c1, vec3(0.0)) / (c2 - c3 * v), vec3(1.0 / m1));
}

void main() {
    vec4 sampleCode = texture(uInput, vUV);
    vec3 linear2020 = pqNits(sampleCode.rgb);
    // Linear BT.2020 to BT.709, D65. Column-major GLSL matrix.
    vec3 rgb = mat3(1.660491, -0.124550, -0.018151,
                   -0.587641,  1.132900, -0.100579,
                   -0.072850, -0.008350,  1.118730) * linear2020;
    // Global luminance Reinhard curve with a 100 nit diffuse reference.
    // Preserve hue by applying one exposure to all three linear channels.
    float y = dot(linear2020, vec3(0.2627, 0.6780, 0.0593));
    vec3 sdr = clamp(rgb / (100.0 + y), 0.0, 1.0);
    vec3 code = mix(4.5 * sdr, 1.099 * pow(sdr, vec3(0.45)) - 0.099,
                    greaterThanEqual(sdr, vec3(0.018)));
    fragColor = vec4(code, sampleCode.a);
}
