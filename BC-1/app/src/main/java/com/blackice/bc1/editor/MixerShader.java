package com.blackice.bc1.editor;

import android.opengl.GLES30;
import com.blackice.bc1.core.EffectCatalog;
import java.util.Arrays;

/**
 * One pass per color card. HSL weights and wheel masks are always computed from the input color.
 * The active editing tab therefore has no influence on either the order or the output.
 */
public final class MixerShader {
    private MixerShader() {}

    private static boolean isBand(int t) { return t >= 70 && t <= 77; }
    private static boolean isWheel(int t) { return t >= 78 && t <= 80; }

    /** Preserve the exact original shader for single-mode grades from earlier projects. */
    public static boolean active(EffectInstance e) {
        int t = e.type;
        if (t == 67 || t == 68) return e.hasMode(t == 67 ? 68 : 67);
        if (isBand(t) && e.settings != null && e.settings.optBoolean("mixerV2")) return true;
        return (t == 21 || t == 57 || t == 58 || isBand(t) || isWheel(t)) && e.hasOtherModes();
    }

    /** Opening a second band or wheel for inspection must not apply its preview preset. */
    public static void neutralizeNewMode(EffectInstance e) {
        int t = e.type;
        if (isBand(t)) {
            e.params = new float[]{.5f, .5f, .5f};
        } else if (isWheel(t)) {
            e.params = new float[]{EffectCatalog.params(t)[0].def, 0f, .5f};
        } else if (t == 58) {
            e.params = new float[]{0f, .5f, .5f, .5f};
        } else if (t == 21 || t == 57) {
            e.intensity = 0f;
        } else if (t == 67 || t == 68) {
            e.params = new float[]{.5f, .5f};
        }
    }

    // A single upload for all active bands. Each render thread owns its staging buffer.
    private static final ThreadLocal<float[]> STAGING = ThreadLocal.withInitial(() -> new float[40]);
    public static void bind(int program, EffectInstance effect, long sourceTimeMs) {
        float[] values = STAGING.get();
        pack(effect, sourceTimeMs, values);
        GLES30.glUniform4fv(GLES30.glGetUniformLocation(program, "uMixerData[0]"), 10, values, 0);
    }

    private static void slot(EffectInstance e, long time, int type, int index, float[] dst) {
        float[] p = e.modeParamsAt(type,time);
        if (p == null) return;
        System.arraycopy(p, 0, dst, index * 4, 3);
        dst[index * 4 + 3] = e.modeStrength(type, time);
    }

    /** Slots 0…7 hold a mode's three controls and its own evaluated strength. */
    static void pack(EffectInstance e, long time, float[] dst) {
        Arrays.fill(dst, 0f);
        if (e.type == 67 || e.type == 68) {
            // A single Essentials strength controls all four visible rulers.
            float[] white = e.modeParamsAt(67,time), saturation = e.modeParamsAt(68,time);
            dst[0] = white == null ? .5f : white[0];
            dst[1] = white == null ? .5f : white[1];
            dst[2] = saturation == null ? .5f : saturation[0];
            dst[3] = saturation == null ? .5f : saturation[1];
            dst[39] = 1f;
        } else if (e.type == 57 || isWheel(e.type)) {
            for (int i = 0; i < 3; i++) slot(e, time, 78 + i, i, dst);
            slot(e, time, 57, 3, dst);
            dst[39] = 2f;
        } else {
            for (int i = 0; i < 8; i++) slot(e, time, 70 + i, i, dst);
            float[] picked = e.modeParamsAt(58,time);
            if (picked != null) {
                System.arraycopy(picked, 0, dst, 32, 4);
                dst[37] = e.modeStrength(58, time);
                dst[38] = 1f;
            }
            dst[36] = e.modeStrength(21, time);
            dst[39] = 3f;
        }
    }

    public static String source() {
        return """
            uniform vec4 uMixerData[10];

            vec3 bcEssentials(vec3 c, vec4 p, float strength) {
                vec2 shift = (p.xy - .5) * 2.0;
                vec3 balanced = c * (1.0 + shift.x * vec3(.4,.05,-.4))
                                  * (1.0 + shift.y * vec3(.16,-.35,.16));
                vec3 sat = mix(vec3(bcLuma(balanced)), balanced, p.z * 2.0);
                float span = max(sat.r,max(sat.g,sat.b)) - min(sat.r,min(sat.g,sat.b));
                float vibrance = (1.0 - clamp(span,0.0,1.0)) * (p.w - .5) * 3.2;
                return mix(c, mix(vec3(bcLuma(sat)), sat, 1.0 + vibrance), strength);
            }

            vec3 bcWheels(vec3 c) {
                float l = clamp(bcLuma(c), 0.0, 1.0);
                vec4 split = uMixerData[3];
                vec3 shadow = bcHsv2Rgb(vec3(split.x,1.0,1.0));
                vec3 highlight = bcHsv2Rgb(vec3(split.y,1.0,1.0));
                vec3 tint = mix(shadow, highlight, smoothstep(split.z-.4, split.z+.4, l));
                vec3 result = mix(c, c*(.55+.9*tint), split.w*.85) + (tint-.5)*split.w*.06;
                result += bcWheel(vec3(0), uMixerData[0], (1.0-l)*(1.0-l)*uMixerData[0].w);
                result += bcWheel(vec3(0), uMixerData[1], 4.0*l*(1.0-l)*uMixerData[1].w);
                result += bcWheel(vec3(0), uMixerData[2], l*l*uMixerData[2].w);
                return result;
            }

            vec3 bcCombinedHsl(vec3 c) {
                vec3 h = bcRgb2Hsv(clamp(c, 0.0, 1.0));
                // The last interval wraps through pink (330°) to red. Each adjacent pair
                // shares the exact same interval and the two smooth weights sum to one.
                const float centers[9] = float[9](0.,30.,60.,120.,180.,240.,270.,300.,360.);
                float degreesIn = h.x * 360.0;
                int left = 0;
                for (int i=1; i<8; i++) if (degreesIn >= centers[i]) left=i;
                int right = (left + 1) % 8;
                float blend = smoothstep(centers[left], centers[left+1], degreesIn);
                vec4 a = uMixerData[left], b = uMixerData[right];
                vec3 delta = mix((a.xyz-.5)*a.w, (b.xyz-.5)*b.w, blend) * smoothstep(.04,.2,h.y);
                vec4 picked = uMixerData[8], global = uMixerData[9];
                float d = abs(h.x - picked.x);
                float width = mix(.03,.25,global.y);
                float w = (1.0-smoothstep(width*.5,width,min(d,1.0-d))) * step(.05,h.y) * global.z;
                h.x = fract(h.x + global.x + delta.x/6.0 + (picked.y-.5)*.5*w);
                h.y = clamp(h.y*(1.0+delta.y*2.0)*mix(1.0,picked.z*2.0,w), 0.0, 1.0);
                h.z *= mix(1.0,picked.w*2.0,w);
                vec3 outColor = bcHsv2Rgb(h);
                return mix(outColor, delta.z>0.0 ? vec3(1.0) : vec3(0.0), abs(delta.z)*1.2);
            }

            vec4 bcMixer(vec4 inputColor, float strength) {
                float family = uMixerData[9].w;
                vec3 c = inputColor.rgb;
                if (family < 1.5) c = bcEssentials(c, uMixerData[0], strength);
                else if (family < 2.5) c = bcWheels(c);
                else c = bcCombinedHsl(c);
                return vec4(c, inputColor.a);
            }
            """;
    }
}
