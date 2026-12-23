package com.blackice.bc1.core;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;
import static org.junit.Assert.*;

/** Guards the layer shader against constructs that mobile GLSL compilers reject. */
public class ShaderSourceTest {
    private static String shader() throws Exception {
        for (String path : new String[]{"src/main/assets/shaders/video.frag", "main/assets/shaders/video.frag", "app/src/main/assets/shaders/video.frag"}) {
            File f = new File(path);
            if (f.isFile()) return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        }
        throw new AssertionError("video.frag not found from " + new File(".").getAbsolutePath());
    }

    @Test public void noDeepIfElseChains() throws Exception {
        // A 34-deep else-if chain exhausted the emulator's GLSL parser ("memory exhausted"). Keep chains short.
        int longest = 0, run = 0;
        for (String line : shader().split("\n")) {
            if (line.trim().startsWith("else if")) longest = Math.max(longest, ++run);
            else if (line.trim().startsWith("if(") || line.trim().startsWith("if (")) run = 0;
        }
        assertTrue("Longest else-if chain: " + longest, longest <= 6);
    }

    @Test public void everyCatalogEffectIsHandled() throws Exception {
        String s = shader();
        for (int id = 12; id < EffectCatalog.count(); id++)
            assertTrue("Effect " + id + " (" + EffectCatalog.name(id) + ") has no shader branch", s.contains("e==" + id + ")"));
        assertTrue(s.contains("uniform float uTime;"));
    }

    /** Each effect compiles alone (BC_EFFECT) so a clip's program only pays for its own effect. */
    @Test public void everyEffectBlockIsGuardedForSpecialisation() throws Exception {
        String s = shader();
        for (int id = 12; id < EffectCatalog.count(); id++) {
            String guard = "#if !defined(BC_EFFECT) || BC_EFFECT == " + id + "\n";
            int at = s.indexOf(guard);
            assertTrue("Effect " + id + " has no BC_EFFECT guard", at >= 0);
            int end = s.indexOf("#endif", at);
            assertTrue("Effect " + id + "'s code sits inside its guard", s.substring(at, end).contains("e==" + id + ")"));
        }
        assertEquals("Guards balance", s.split("\n#if ", -1).length, s.split("\n#endif", -1).length);
        String specialised = LayerShader.forEffect(s, 21);
        assertTrue(specialised.startsWith("#version 300 es\n#define BC_EFFECT 21\n"));
        assertTrue(LayerShader.forEffect(s, 999).contains("#define BC_EFFECT 0\n"));
    }

    /** The live preview applies effects 12+ in a small pass of their own; it keeps the effect code and drops the layer main. */
    @Test public void effectPassKeepsOnlyTheEffect() throws Exception {
        String s = shader();
        String pass = LayerShader.effectPass(s, 25);
        assertTrue(pass.startsWith("#version 300 es\n#define BC_EFFECT 25\n"));
        assertEquals("One main", 1, pass.split("void main\\(\\)", -1).length - 1);
        assertFalse("No transform, keying or opacity in the pass", pass.contains("uTransform.w") || pass.contains("uChroma.x") || pass.contains("uOpacity)"));
        assertTrue("Pass opcode is fixed so unrelated branches can be discarded before the first draw",pass.contains("a=bcEffect(25,uv,a,k);") && pass.contains("uv=bcDistort(25,uv,k);"));
        assertFalse("No dynamic opcode in the pass main",pass.substring(pass.indexOf("void main()")).contains("uEffect"));
        assertTrue("Shorter than the layer shader", pass.length() < LayerShader.forEffect(s, 25).length());
        assertFalse(LayerShader.separable(11));
        assertTrue(LayerShader.separable(12));
        String basic=LayerShader.effectPass(s,4);assertTrue("Stack passes support the legacy grayscale effect",basic.contains("if(4==4)"));assertFalse(basic.contains("uTransform.w"));
        String tile=LayerShader.effectPass(s,81);
        assertTrue("Motion Tile pass keeps its wrapped source-time coordinate transform",
                tile.contains("if(bcMotionTileEffect(81) && k>0.0)") &&
                tile.contains("uv=bcMotionTile(uv,k)") && tile.contains("uTime*.5"));
        assertEquals("Motion Tile pass has one main",1,tile.split("void main\\(\\)",-1).length-1);
        assertFalse("Motion Tile pass excludes layer transforms and opacity",
                tile.contains("uTransform.w") || tile.contains("uOpacity)"));
        for(int invalid:new int[]{0,999})try{LayerShader.effectPass(s,invalid);fail("Unsupported pass "+invalid);}catch(IllegalArgumentException expected){}
    }

    @Test public void motionLabPassesTransformTheSourceBeforeSampling() throws Exception {
        String source = shader();
        for (int id = 86; id <= 95; id++) {
            String pass = LayerShader.effectPass(source, id);
            assertTrue(pass.startsWith("#version 300 es\n#define BC_EFFECT " + id + "\n"));
            String main = pass.substring(pass.indexOf("void main()"));
            int transform = main.indexOf("uv=bcMotionLab(" + id + ",uv,k)");
            int sample = main.indexOf("texture(uInput,coord)");
            assertTrue("Motion Lab " + id + " transforms before sampling", transform >= 0 && transform < sample);
            assertFalse("Pass uses a fixed effect id", main.contains("uEffect"));
        }
    }

    @Test public void motionTileDefaultStaysInsideEncodedExportBandwidth() throws Exception {
        String s=shader();
        int at=s.indexOf("vec2 bcMotionTile(");
        int end=s.indexOf("#endif",at);
        assertTrue("Motion Tile must keep its normal-strength density export-safe",
                at>=0 && end>at && s.substring(at,end).contains("mix(1.0,3.0,k)"));
        assertFalse("The six-repeat default exceeded the unchanged decoded-export error limit",
                s.substring(at,end).contains("mix(1.0,6.0,k)"));
        assertEquals(.5f,EffectCatalog.resolve(81,null)[0],0f);
    }

    @Test public void shapeAndGradientMasksMultiplyAlphaWithoutReplacingColor() throws Exception {
        String s=shader();
        assertTrue(s.contains("if(e==82){") && s.contains("mix(length(d),max(abs(d.x),abs(d.y)),step(.5,uParams.x))"));
        assertTrue(s.contains("if(e==83){") && s.contains("smoothstep(position-feather,position+feather,dot(d,direction))"));
        for(int id:new int[]{82,83}) {
            int at=s.indexOf("if(e=="+id+"){");
            int end=s.indexOf("#endif",at);
            String block=s.substring(at,end);
            assertTrue("Mask " + id + " attenuates source alpha",block.contains("a.a*=mix(1.0,matte,k)"));
            assertFalse("Mask " + id + " must preserve source RGB",block.contains("a.rgb="));
        }
        assertArrayEquals(new float[]{0f,.55f,.5f,.5f},EffectCatalog.resolve(82,null),0f);
        assertArrayEquals(new float[]{0f,.5f,.35f,0f},EffectCatalog.resolve(83,null),0f);
    }

    @Test public void echoAndTrailsUseBoundedSourceSamplesAndPreserveAlpha() throws Exception {
        String s=shader();
        for(int id:new int[]{84,85}) {
            int at=s.indexOf("if(e=="+id+"){"),end=s.indexOf("#endif",at);
            assertTrue("Effect " + id + " has a guarded branch",at>=0 && end>at);
            String block=s.substring(at,end);
            assertTrue("Effect " + id + " must sample the shipping input",block.contains("texture(uInput,clamp(uv-"));
            assertTrue("Effect " + id + " must keep samples inside the source",block.contains("vec2(0.0),vec2(1.0)"));
            assertFalse("Effect " + id + " must preserve source alpha",block.contains("a.a="));
        }
        assertArrayEquals(new float[]{.55f,.08f,.5f,.55f},EffectCatalog.resolve(84,null),0f);
        assertArrayEquals(new float[]{.65f,0f,.5f,.7f},EffectCatalog.resolve(85,null),0f);
    }

    @Test public void echoCopiesRemainVisibleWhenFadeIsAtMinimum() throws Exception {
        String s=shader();
        int at=s.indexOf("if(e==84){"),end=s.indexOf("#endif",at);
        String block=s.substring(at,end);
        assertTrue("Extra copies must not decay below the device pixel threshold when Fade is zero",
                block.contains("fade=mix(.55,.92,uParams.w)"));
        assertTrue("Copies must retain the full two-to-six authored range",
                block.contains("copies=floor(mix(2.0,6.0,uParams.z)+.5)"));
    }
}
