package com.blackice.bc1.editor;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

/** Host checks for the HDR intermediate's P010 unpacking and shader splice. */
public final class HdrSdrIntermediateUnitTest {
    private static void set(ByteBuffer b, int at, int code) {
        b.put(at, (byte) (code << 6));
        b.put(at + 1, (byte) (code >>> 2));
    }

    @Test public void unpacksLumaAndInterleavedChromaWithoutPadding() {
        // 4x2 luma, row stride 12 bytes (4 bytes padding), buffer position 3.
        ByteBuffer luma = ByteBuffer.allocate(40);
        luma.position(3);
        for (int r = 0; r < 2; r++) for (int c = 0; c < 4; c++) set(luma, 3 + r * 12 + c * 2, 64 + r * 100 + c);
        set(luma, 3 + 8, 1023); // padding must not be read
        short[] y = new short[8];
        P010Unpack.plane(luma, 12, 2, 0, 0, 4, 2, y, 0, 1);
        assertArrayEquals(new short[]{64, 65, 66, 67, 164, 165, 166, 167}, y);
        assertEquals(3, luma.position());

        // 2x1 chroma interleaved Cb,Cr with pixel stride 4; Cr plane starts 2 bytes later.
        ByteBuffer cb = ByteBuffer.allocate(16);
        set(cb, 0, 512); set(cb, 2, 300); set(cb, 4, 700); set(cb, 6, 1023);
        ByteBuffer cr = cb.duplicate();
        cr.position(2);
        short[] uv = new short[4];
        P010Unpack.plane(cb, 16, 4, 0, 0, 2, 1, uv, 0, 2);
        P010Unpack.plane(cr, 16, 4, 0, 0, 2, 1, uv, 1, 2);
        assertArrayEquals(new short[]{512, 300, 700, 1023}, uv);
    }

    @Test public void croppedPlaneStartsAtTheCropOrigin() {
        ByteBuffer b = ByteBuffer.allocate(32);
        for (int r = 0; r < 2; r++) for (int c = 0; c < 4; c++) set(b, r * 8 + c * 2, r * 10 + c);
        short[] out = new short[2];
        P010Unpack.plane(b, 8, 2, 1, 1, 2, 1, out, 0, 1);
        assertArrayEquals(new short[]{11, 12}, out);
    }

    @Test public void invalidGeometryFailsInsteadOfReadingOutsideThePlane() {
        ByteBuffer b = ByteBuffer.allocate(16);
        short[] out = new short[16];
        int[][] bad = {{8, 2, 5, 1}, {8, 2, 4, 3}, {8, 1, 4, 1}, {8, 2, 0, 1}};
        for (int[] g : bad) {
            try { P010Unpack.plane(b, g[0], g[1], 0, 0, g[2], g[3], out, 0, 1); fail("Accepted " + g[2] + "x" + g[3]); }
            catch (IllegalArgumentException expected) {}
        }
        try { P010Unpack.plane(b, 8, 2, 0, 0, 4, 2, new short[7], 0, 1); fail("Small destination"); }
        catch (IllegalArgumentException expected) {}
    }

    @Test public void shaderReusesPqDisplayExactlyAndOnlyReplacesItsInput() throws Exception {
        Path shaders = Paths.get("src/main/assets/shaders");
        if (!Files.isDirectory(shaders)) shaders = Paths.get("BC-1/app/src/main/assets/shaders");
        String pq = new String(Files.readAllBytes(shaders.resolve("pq-display.frag")), StandardCharsets.UTF_8);
        String sample = new String(Files.readAllBytes(shaders.resolve("hdr-p010-sample.glsl")), StandardCharsets.UTF_8);
        String fragment = HdrSdrShader.fragment(pq, sample);
        assertFalse(fragment.contains("uInput"));
        assertTrue(fragment.contains("vec4 sampleCode = bcSampleCode();"));
        assertEquals(1, fragment.split("void main\\(\\)", -1).length - 1);
        assertTrue(fragment.indexOf("vec4 bcSampleCode()") < fragment.indexOf("void main()"));
        // Every line of the PQ conversion other than its sampler survives unchanged.
        for (String line : pq.split("\n"))
            if (!line.contains("uInput")) assertTrue(line, fragment.contains(line));
        try { HdrSdrShader.fragment(pq + "\nuniform sampler2D uInput;\n", sample); fail("Duplicate sampler accepted"); }
        catch (IllegalArgumentException expected) {}
    }
}
