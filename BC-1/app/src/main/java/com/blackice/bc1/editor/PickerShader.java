package com.blackice.bc1.editor;

import android.opengl.GLES30;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Shared color key for ICE Lite and Media3. A classic hue-only key continues to use
 * its original shipping program until the user explicitly samples a color.
 */
public final class PickerShader {
    public static final int MAX = 4, REMOVE = 0, KEEP = 1, REPLACE = 2;
    public static final int DEFAULT_DESTINATION = 0xff55bbff;
    public static final float RANGE = .10f, FEATHER = .06f, SPILL = .5f;
    private PickerShader() {}

    public static boolean active(EffectInstance e) {
        return e != null && e.type == 69 && e.settings != null && e.settings.optBoolean("picker")
                && e.settings.optJSONArray("samples") != null && e.settings.optJSONArray("samples").length() > 0;
    }

    /** Check imported/old .ice payloads before they reach the inspector. */
    public static void validate(JSONObject state) throws JSONException {
        state.remove("_maskReadback");
        if (!state.has("samples") && !state.optBoolean("picker")) return;
        JSONArray samples = state.getJSONArray("samples");
        if (samples.length() < 1 || samples.length() > MAX)
            throw new JSONException("A color key requires one to four samples.");
        for (int i=0; i<samples.length(); i++) {
            JSONObject item=samples.getJSONObject(i);
            item.getInt("color");
            for(String k : new String[]{"range","feather","light","spill"}) if (item.has(k)) {
                double value=item.getDouble(k);
                if (!Double.isFinite(value) || value<0 || value>1)
                    throw new JSONException("Invalid color sample setting.");
            }
        }
    }

    public static float unit(JSONObject state, String name, float fallback) {
        double value = state == null ? fallback : state.optDouble(name, fallback);
        return Double.isFinite(value) ? (float)Math.max(0, Math.min(1, value)) : fallback;
    }

    public static int mode(JSONObject state) {
        return Math.max(REMOVE,Math.min(REPLACE,state.optInt("action", REMOVE)));
    }

    public static JSONObject sample(int rgb) throws JSONException {
        int r = (rgb >>> 16) & 255, g = (rgb >>> 8) & 255, b = rgb & 255;
        boolean neutral = Math.max(r, Math.max(g,b)) - Math.min(r, Math.min(g,b)) < 24;
        return new JSONObject().put("color",rgb | 0xff000000).put("range",RANGE)
                .put("feather",FEATHER).put("spill",SPILL).put("light",neutral ? 0 : .25);
    }

    /** Uniform packing kept separate so malformed values can be validated off device. */
    static void pack(JSONObject settings, float[] colors, float[] bounds) {
        JSONArray samples = settings.optJSONArray("samples");
        for (int i = 0; i < MAX; i++) {
            JSONObject s = samples == null ? null : samples.optJSONObject(i);
            int rgb = s == null ? 0xff00ff00 : s.optInt("color",0xff00ff00);
            colors[4*i] = ((rgb>>>16)&255) / 255f;
            colors[4*i+1] = ((rgb>>>8)&255) / 255f;
            colors[4*i+2] = (rgb&255) / 255f;
            colors[4*i+3] = unit(s,"range",RANGE);
            bounds[4*i] = unit(s,"feather",FEATHER);
            bounds[4*i+1] = unit(s,"light",0);
            bounds[4*i+2] = unit(s,"spill",SPILL);
        }
    }

    private static final ThreadLocal<float[][]> BUFFER = ThreadLocal.withInitial(() -> new float[2][4*MAX]);
    public static void bind(int program, EffectInstance e) {
        JSONObject j = e.settings;
        float[][] data = BUFFER.get();
        pack(j, data[0], data[1]);
        GLES30.glUniform4fv(GLES30.glGetUniformLocation(program, "uPickColors[0]"), MAX, data[0], 0);
        GLES30.glUniform4fv(GLES30.glGetUniformLocation(program, "uPickBounds[0]"), MAX, data[1], 0);
        GLES30.glUniform4f(GLES30.glGetUniformLocation(program, "uPickMode"),
                Math.min(MAX,j.optJSONArray("samples").length()),mode(j),
                j.optBoolean("brightnessOnly") ? 1 : 0, j.optBoolean("shading",true) ? 1 : 0);
        int rgb = j.optInt("destination",DEFAULT_DESTINATION);
        GLES30.glUniform4f(GLES30.glGetUniformLocation(program,"uPickTarget"),
                ((rgb>>>16)&255)/255f,((rgb>>>8)&255)/255f,(rgb&255)/255f,
                j.optBoolean("_maskReadback") ? 1 : 0);
    }

    public static String source() {
        return """
                uniform vec4 uPickColors[4];
                uniform vec4 uPickBounds[4];
                uniform vec4 uPickMode;
                uniform vec4 uPickTarget;
                vec4 bcPicker(vec4 inputColor, float strength) {
                    const vec3 lumaWeights = vec3(.2126,.7152,.0722);
                    vec3 rgb = clamp(inputColor.rgb,0.0,1.0);
                    float y = dot(rgb,lumaWeights);
                    float match = 0.0, nearest = 2.0, keyLight = y, spill = 0.0;
                    vec3 keyChroma = vec3(0.0);
                    for (int i=0; i<4; i++) {
                        if (float(i)>=uPickMode.x) break;
                        vec4 key = uPickColors[i];
                        vec4 limits = uPickBounds[i];
                        float ky = dot(key.rgb,lumaWeights);
                        float lightDistance = abs(y-ky);
                        vec3 chroma = key.rgb-ky;
                        float colorDistance = .5 * length(rgb-y-chroma);
                        float distanceToKey = uPickMode.z>.5 ? lightDistance :
                            max(colorDistance,lightDistance-limits.y);
                        // One code value keeps a zero-width feather defined at exact matches.
                        float feather = max(limits.x,1.0/1024.0);
                        float amount = 1.0-smoothstep(key.a,key.a+feather,distanceToKey);
                        if (amount>match || (amount==match && distanceToKey<nearest)) {
                            match=amount;
                            nearest=distanceToKey;
                            keyChroma=chroma;
                            keyLight=ky;
                            spill=limits.z*(1.0-smoothstep(key.a,key.a+feather*2.0,distanceToKey));
                        }
                    }
                    if(uPickTarget.a>.5) return vec4(vec3(match),inputColor.a);
                    if(uPickMode.y>1.5) {
                        // Keep the shading offset relative to the closest sample. Exact matches
                        // always become the chosen destination, even for black and white.
                        vec3 destination=clamp(uPickTarget.rgb+(y-keyLight)*uPickMode.w,0.0,1.0);
                        return vec4(mix(rgb,destination,match*strength),inputColor.a);
                    }
                    float alpha=uPickMode.y>.5 ? match : 1.0-match;
                    if (uPickMode.y<.5 && uPickMode.z<.5 && dot(keyChroma,keyChroma)>.001) {
                        vec3 axis=normalize(keyChroma);
                        rgb -= axis*max(0.0,dot(rgb-y,axis))*spill*strength;
                    }
                    return vec4(clamp(rgb,0.0,1.0),inputColor.a*mix(1.0,alpha,strength));
                }
                """;
    }
}
