package com.blackice.bc1.engine.bc;

import android.opengl.GLES30;
import com.blackice.bc1.core.LayerShader;
import com.blackice.bc1.editor.EffectInstance;
import com.blackice.bc1.editor.GradeLut;
import com.blackice.bc1.editor.MixerShader;
import com.blackice.bc1.editor.PickerShader;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

/**
 * The same full-frame effects stage runs in ICE Lite and Media3. The caller owns the
 * output surface and viewport. Each instance lives for one GL context only.
 */
public final class EffectPrograms {
    private static final int MIXER = -1, PICKER = -2, GRADE = -3, CURVE = -4;
    private static final int SCANLINES = 256;
    private static final int MAX_TABLES = 12;
    private final String vertex, fragment;
    private final GlKit.Quad quad;
    private final boolean ownsQuad;
    private final Map<Integer, GlKit.Program> programs = new HashMap<>();
    // RenderPlan holds a private project snapshot. The primary effect wrapper can
    // change on every frame, while the settings object is stable for that snapshot.
    private final LinkedHashMap<JSONObject, Table> textures = new LinkedHashMap<>(16,.75f,true);

    public EffectPrograms(String vertex, String fragment) {
        this(vertex, fragment, null);
    }
    EffectPrograms(String vertex, String fragment, GlKit.Quad shared) {
        this.vertex = vertex;
        this.fragment = fragment;
        ownsQuad = shared == null;
        quad = ownsQuad ? new GlKit.Quad() : shared;
    }

    public static boolean visible(EffectInstance e) {
        // Strength is an effect parameter, not a switch. For instance contrast
        // at zero is still an edit. Only Mix and visibility skip the whole pass.
        return e.enabled && e.mix > 0;
    }
    static boolean anyVisible(List<EffectInstance> effects) {
        for (EffectInstance e : effects) if (visible(e)) return true;
        return false;
    }
    /** One resolver is shared by ICE Lite preview and Media3 export. */
    static float[] resolvedParams(EffectInstance effect,long sourceMs) {
        return effect.resolvedAt(sourceMs);
    }
    private static boolean fadeMirror(EffectInstance e) {
        return e.type == 35 && e.settings != null && e.settings.optBoolean("mirrorFade");
    }
    static int variant(EffectInstance e) {
        if ((e.type == 11 || e.type == 20) && GradeLut.size(e) > 0) return e.type == 20 ? CURVE : GRADE;
        if (PickerShader.active(e)) return PICKER;
        if (MixerShader.active(e)) return MIXER;
        if (e.type >= 44 && e.type <= 46 && e.settings != null && e.settings.optBoolean("scanlines"))
            return SCANLINES + e.type;
        return e.type;
    }

    /** True if we must suppress the original single-effect slot in the base program. */
    public static boolean separate(List<EffectInstance> effects) {
        if (effects.isEmpty()) return false;
        EffectInstance e = effects.get(0);
        return effects.size() > 1 || !visible(e) || e.mix != 1f || fadeMirror(e) || variant(e) != e.type;
    }

    // Each channel is independent after evaluating the master curve. Sampling
    // all 256 codes retains even adjacent black and white point positions.
    private static final String CURVE_SOURCE = """
            uniform highp sampler2D uGrade;
            vec4 bcGrade(vec4 c,float k){
                ivec3 t=ivec3(clamp(c.rgb,0.0,1.0)*255.0+0.5);
                vec3 result=vec3(texelFetch(uGrade,ivec2(t.r,0),0).r,
                                 texelFetch(uGrade,ivec2(t.g,0),0).g,
                                 texelFetch(uGrade,ivec2(t.b,0),0).b);
                return vec4(mix(c.rgb,result,k),c.a);
            }
            """;
    private static final String GRADE_SOURCE = """
            uniform highp sampler3D uGrade;
            uniform float uEdge;
            vec4 bcGrade(vec4 c,float k){
                vec3 point=(clamp(c.rgb,0.0,1.0)*(uEdge-1.0)+0.5)/uEdge;
                return vec4(mix(c.rgb,texture(uGrade,point).rgb,k),c.a);
            }
            """;
    // Interpolate coverage and premultiplied light. Return straight RGBA to the
    // next stage so a transparent keyed pixel cannot introduce a dark fringe.
    private static final String MIX_SOURCE = """
            uniform float uMix;
            vec4 bcResult(vec4 c){
                c=clamp(c,0.0,1.0);
                if(uMix>=1.0)return c;
                vec4 old=texture(uInput,vUV);
                float alpha=mix(old.a,c.a,uMix);
                vec3 light=mix(old.rgb*old.a,c.rgb*c.a,uMix);
                return alpha>0.0?vec4(light/alpha,alpha):vec4(0.0);
            }
            """;
    private static final String SCAN_SOURCE = """
            uniform vec2 uScan;
            void bcScan(inout vec4 color){
                float line=sin(vUV.y/uTexel.y*BC_PI*.5*exp2((uScan.x-.5)*3.0))*.5+.5;
                color.rgb=clamp(color.rgb,0.0,1.0)*(1.0-uScan.y*.6*line);
            }
            """;

    static String source(String fragment, int key) {
        if (key < 0) {
            String base = LayerShader.forEffect(fragment,0);
            String helper = key == MIXER ? MixerShader.source() : key == PICKER ? PickerShader.source() :
                    key == CURVE ? CURVE_SOURCE : GRADE_SOURCE;
            String function = key == MIXER ? "bcMixer" : key == PICKER ? "bcPicker" : "bcGrade";
            return base.substring(0,base.indexOf("void main()")) + MIX_SOURCE + helper +
                    "\nvoid main(){fragColor=bcResult("+function+"(texture(uInput,vUV),uIntensity));}\n";
        }
        boolean scan = key >= SCANLINES;
        String pass = LayerShader.effectPass(fragment, scan ? key-SCANLINES : key);
        // Reuse the very same mode-specific implementation as the legacy shader.
        int main = pass.indexOf("void main()");
        int end = pass.lastIndexOf("fragColor=");
        if (main < 0 || end <= main) throw new IllegalStateException("Missing stack shader output");
        return pass.substring(0,main) + MIX_SOURCE + (scan ? SCAN_SOURCE : "") +
                pass.substring(main,end) + (scan ? "bcScan(a);" : "") +
                "fragColor=bcResult(vec4(a.rgb,a.a*inside));\n}\n";
    }

    public void draw(EffectInstance e, long sourceMs, int input, int width, int height) {
        int key = variant(e);
        GlKit.Program p = programs.get(key);
        if (p == null) {
            p = new GlKit.Program(vertex,source(fragment,key));
            programs.put(key,p);
        }
        GLES30.glDisable(GLES30.GL_BLEND);
        p.use();
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,input);
        p.set("uInput",0);
        p.set("uTexel",1f/width,1f/height);
        p.set("uAspect",(float)width/height);
        float strength = e.strength(sourceMs);
        p.set("uIntensity",strength);
        p.set("uMix",fadeMirror(e) ? e.mix*strength : e.mix);
        p.set("uTime",sourceMs/1000f);
        if (key == GRADE || key == CURVE) bindGrade(p,e);
        else if (key == MIXER) MixerShader.bind(p.id,e,sourceMs);
        else if (key == PICKER) PickerShader.bind(p.id,e);
        else {
            if (p.u("uParams") >= 0) {
                float[] params = resolvedParams(e,sourceMs);
                p.set("uParams",params[0],params[1],params[2],params[3]);
            }
            if (key >= SCANLINES) {
                boolean edited = e.hasMode(43);
                float[] scan=edited ? e.modeParamsAt(43,sourceMs) : null;
                p.set("uScan",scan == null ? .5f : scan[0],edited ? e.modeStrength(43,sourceMs) : .6f);
            }
        }
        quad.draw();
        if (key == GRADE || key == CURVE) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
            GLES30.glBindTexture(key == GRADE ? GLES30.GL_TEXTURE_3D : GLES30.GL_TEXTURE_2D,0);
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        }
        GlKit.check("effect pass");
    }

    private void bindGrade(GlKit.Program p, EffectInstance e) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
        try {
            Table table = textures.get(e.settings);
            if (table == null || table.type != e.type) {
                Table next = new Table(e);
                if (table != null) table.release();
                textures.put(e.settings,next);
                table = next;
                if (textures.size() > MAX_TABLES) {
                    JSONObject oldest = textures.keySet().iterator().next();
                    textures.remove(oldest).release();
                }
            } else GLES30.glBindTexture(table.target,table.texture);
            p.set("uGrade",1);
            p.set("uEdge",(float)table.edge);
        } finally {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        }
    }

    static byte[] channelTable(GradeLut.Curves curves) {
        byte[] bytes = new byte[256*4];
        for (int i=0;i<256;i++) {
            float value=i/255f;
            int rgb=curves.rgb(value,value,value);
            bytes[4*i]=(byte)(rgb>>16);
            bytes[4*i+1]=(byte)(rgb>>8);
            bytes[4*i+2]=(byte)rgb;
            bytes[4*i+3]=(byte)255;
        }
        return bytes;
    }

    /** Channel curves occupy 1 KiB. Tone and .cube use a native trilinear 3D texture. */
    private static final class Table {
        final int edge, texture, type, target;
        Table(EffectInstance e) {
            type = e.type;
            byte[] bytes;
            if (type == 20) {
                target = GLES30.GL_TEXTURE_2D;
                edge = 256;
                bytes = channelTable(GradeLut.Curves.read(GradeLut.grade(e).optJSONObject("curves")));
            } else {
                target = GLES30.GL_TEXTURE_3D;
                edge = GradeLut.size(e);
                if (edge < 2 || edge > 65) throw new IllegalArgumentException("Invalid color table size");
                bytes = GradeLut.rgba(e);
                if (bytes == null || bytes.length != edge*edge*edge*4)
                    throw new IllegalArgumentException("Incomplete color table");
            }
            ByteBuffer data = ByteBuffer.allocateDirect(bytes.length);
            data.put(bytes).flip();
            int[] ids = new int[1];
            GLES30.glGenTextures(1,ids,0);
            texture = ids[0];
            GLES30.glBindTexture(target,texture);
            GLES30.glTexParameteri(target,GLES30.GL_TEXTURE_MIN_FILTER,GLES30.GL_LINEAR);
            GLES30.glTexParameteri(target,GLES30.GL_TEXTURE_MAG_FILTER,GLES30.GL_LINEAR);
            GLES30.glTexParameteri(target,GLES30.GL_TEXTURE_WRAP_S,GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexParameteri(target,GLES30.GL_TEXTURE_WRAP_T,GLES30.GL_CLAMP_TO_EDGE);
            if (target == GLES30.GL_TEXTURE_2D) {
                GLES30.glTexImage2D(target,0,GLES30.GL_RGBA8,edge,1,0,
                        GLES30.GL_RGBA,GLES30.GL_UNSIGNED_BYTE,data);
            } else {
                GLES30.glTexParameteri(target,GLES30.GL_TEXTURE_WRAP_R,GLES30.GL_CLAMP_TO_EDGE);
                GLES30.glTexImage3D(target,0,GLES30.GL_RGBA8,edge,edge,edge,0,
                        GLES30.GL_RGBA,GLES30.GL_UNSIGNED_BYTE,data);
            }
        }
        void release() { GLES30.glDeleteTextures(1,new int[]{texture},0); }
    }

    public void release() {
        for (Table table : textures.values()) table.release();
        textures.clear();
        for (GlKit.Program p : programs.values()) p.release();
        programs.clear();
        if (ownsQuad) quad.release();
    }
}
