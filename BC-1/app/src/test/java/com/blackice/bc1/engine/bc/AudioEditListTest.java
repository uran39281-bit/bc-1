package com.blackice.bc1.engine.bc;

import org.junit.Test;
import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.CancellationException;

import static org.junit.Assert.*;

public class AudioEditListTest {
    @Test public void frontMovieUsesPaddingWithoutMovingSamples() throws Exception {
        byte[] src = fixture(true, 72);
        byte[] out = corrected(src, 1_600);
        assertNotNull(out);
        assertEquals(src.length, out.length);
        assertEquals(pos(src, "mdat"), pos(out, "mdat"));
        assertArrayEquals(Arrays.copyOfRange(src, pos(src, "mdat"), src.length),
                Arrays.copyOfRange(out, pos(out, "mdat"), out.length));
        int elst = pos(out, "elst");
        assertEquals(1, get(out, elst + 12));
        assertEquals(10_000, get(out, elst + 16)); // one second in movie units
        assertEquals(1_600, get(out, elst + 20)); // audio units
        assertEquals(0x10000, get(out, elst + 24));
        assertEquals(10_000, get(out, pos(out, "mvhd") + 24));
        assertEquals(10_000, get(out, pos(out, "tkhd") + 28));
        assertEquals(49 * 1_024, get(out, pos(out, "mdhd") + 24));
        assertEquals(36, get(out, pos(out, "free")));
        assertNull(corrected(out, 64)); // never stack edits
    }

    @Test public void trailingMovieCanGrowWithoutChangingData() throws Exception {
        byte[] src = fixture(false, 8);
        byte[] out = corrected(src, 1_024);
        assertNotNull(out);
        assertEquals(src.length + 36, out.length);
        int moov = pos(src, "moov");
        assertArrayEquals(Arrays.copyOf(src, moov), Arrays.copyOf(out, moov));
        assertEquals(get(src, moov) + 36, get(out, moov));
    }

    @Test public void rejectsUncoveredTailAndUnsafeDelays() throws Exception {
        byte[] src = fixture(true, 80);
        assertNotNull(corrected(src, 2_176)); // exactly 49 * 1024 - 48000
        for (int lag : new int[]{-1, 0, 2_177, 4_801, Integer.MAX_VALUE}) {
            assertNull(corrected(src, lag));
        }
    }

    @Test public void rejectsUnsupportedLayoutsAndInvalidSizes() throws Exception {
        assertNull(corrected(fixture(true, 43), 1_024));
        byte[] src = fixture(true, 80);
        assertNull(corrected(Arrays.copyOf(src, src.length - 1), 1_024));
        for (String box : new String[]{"moov", "trak", "stts", "stsd", "mdhd", "mdat"}) {
            byte[] invalid = src.clone();
            ByteBuffer.wrap(invalid).putInt(pos(invalid, box), 0);
            assertNull(corrected(invalid, 1_024));
        }
        ByteBuffer.wrap(src).putInt(pos(src, "mdhd") + 20, 44_100);
        assertNull(corrected(src, 1_024));
    }

    @Test public void cancellationAndNonemptyDestinationProtectOriginal() throws Exception {
        File src = File.createTempFile("ice-original", ".mp4");
        File dst = File.createTempFile("ice-edit", ".mp4");
        try {
            byte[] b = fixture(true, 80);
            Files.write(src.toPath(), b);
            assertFalse(AudioEditList.write(src, src, 1_024, 1_000, () -> false));
            try {
                AudioEditList.write(src, dst, 1_024, 1_000, () -> dst.length() > 0);
                fail("copy should have been cancelled");
            } catch (CancellationException expected) {
                assertTrue(dst.length() < src.length());
                assertArrayEquals(b, Files.readAllBytes(src.toPath()));
            }
        } finally {
            src.delete();
            dst.delete();
        }
    }

    private static byte[] corrected(byte[] b, int lag) throws Exception {
        File src = File.createTempFile("ice-original", ".mp4");
        File dst = File.createTempFile("ice-edit", ".mp4");
        try {
            Files.write(src.toPath(), b);
            boolean ok = AudioEditList.write(src, dst, lag, 1_000, () -> false);
            assertArrayEquals(b, Files.readAllBytes(src.toPath()));
            if (!ok) assertEquals(0, dst.length());
            return ok ? Files.readAllBytes(dst.toPath()) : null;
        } finally {
            src.delete();
            dst.delete();
        }
    }

    // Synthetic boxes matching MediaMuxer's timescales, AAC descriptor and padding.
    private static byte[] fixture(boolean front, int freeSize) throws Exception {
        byte[] esds = box("esds", 0, 0x03190000, 0x00041140, 0x15000300, 128000,
                128000, 0x05021190, new byte[]{6, 1, 2});
        byte[] entry = box("mp4a", 0, 1, 0, 0, 0x00020010, 0, 48_000 << 16, esds);
        byte[] table = box("stbl", box("stsd", 0, 1, entry), box("stts", 0, 1, 49, 1024),
                box("stsz", 0, 64, 49));
        byte[] audio = box("trak", box("tkhd", 7, 0, 0, 2, 0, 10_453),
                box("mdia", box("mdhd", 0, 0, 0, 48_000, 50_176), box("hdlr", 0, 0, "soun"),
                        box("minf", table)));
        byte[] video = box("trak", box("tkhd", 7, 0, 0, 1, 0, 10_000),
                box("mdia", box("hdlr", 0, 0, "vide")));
        byte[] moov = box("moov", box("mvhd", 0, 0, 0, 10_000, 10_453), video, audio);
        byte[] free = box("free", new byte[freeSize - 8]);
        byte[] mdat = box("mdat", new byte[8192], 0x10203040);
        return bytes(box("ftyp", "mp42"), front ? moov : free, front ? free : mdat,
                front ? mdat : moov);
    }

    private static int pos(byte[] bytes, String type) {
        int at = new String(bytes, StandardCharsets.ISO_8859_1).lastIndexOf(type);
        assertTrue(at >= 4);
        return at - 4;
    }

    private static int get(byte[] b, int at) { return ByteBuffer.wrap(b).getInt(at); }

    private static byte[] box(String type, Object... fields) throws Exception {
        byte[] payload = bytes(fields);
        return bytes(payload.length + 8, type, payload);
    }

    private static byte[] bytes(Object... fields) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(b);
        for (Object f : fields) {
            if (f instanceof Integer) out.writeInt((Integer) f);
            else if (f instanceof String) out.writeBytes((String) f);
            else out.write((byte[]) f);
        }
        return b.toByteArray();
    }
}
