package com.blackice.bc1.engine.bc;

/**
 * Restricts the emulator HDR decoder workaround to the pale, bright magenta bias that the
 * software SDR route is designed to recover. Saturated colours, dark pixels and asymmetric
 * red/blue colours are deliberately left alone.
 */
final class HdrNeutralRecovery {
    static final String FRAGMENT =
            "precision highp float;\n" +
            "varying vec2 vTex;\n" +
            "uniform sampler2D uTex;\n" +
            "void main() {\n" +
            "  vec4 s=texture2D(uTex,vTex); vec3 c=s.rgb;\n" +
            "  float rb=(c.r+c.b)*0.5; float gap=max(0.0,rb-c.g);\n" +
            "  float symmetry=1.0-smoothstep(0.025,0.08,abs(c.r-c.b));\n" +
            "  float pale=1.0-smoothstep(0.16,0.24,gap/max(rb,0.001));\n" +
            "  float bright=smoothstep(0.55,0.80,rb);\n" +
            "  c.g=mix(c.g,rb,symmetry*pale*bright);\n" +
            "  gl_FragColor=vec4(c,s.a);\n" +
            "}\n";

    private HdrNeutralRecovery() { }

    static int correctedGreen(int red, int green, int blue) {
        double r = clamp(red) / 255.0, g = clamp(green) / 255.0, b = clamp(blue) / 255.0;
        double rb = (r + b) * 0.5;
        double gap = Math.max(0, rb - g);
        double symmetry = 1 - smoothstep(0.025, 0.08, Math.abs(r - b));
        double pale = 1 - smoothstep(0.16, 0.24, gap / Math.max(rb, 0.001));
        double bright = smoothstep(0.55, 0.80, rb);
        double recovery = symmetry * pale * bright;
        return (int) Math.round((g + (rb - g) * recovery) * 255);
    }

    private static int clamp(int value) { return Math.max(0, Math.min(255, value)); }

    private static double smoothstep(double low, double high, double value) {
        double t = Math.max(0, Math.min(1, (value - low) / (high - low)));
        return t * t * (3 - 2 * t);
    }
}
