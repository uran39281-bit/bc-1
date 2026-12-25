package com.blackice.bc1.engine.bc;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** Lossless priming correction for a completed, private ICE Lite MediaMuxer file. */
final class AudioEditList {
    private static final int EDIT_BYTES = 36;
    private static final int RATE = 48_000;

    private AudioEditList() {}

    /**
     * The caller measures the delay and checks the decoded copy before publication.
     * Never mutate src. The caller owns the empty temporary dest, even on failure.
     */
    static boolean write(File src, File dest, int lateFrames, long durationMs,
                         BooleanSupplier cancelled) throws IOException {
        if (lateFrames <= 0 || lateFrames > RATE / 10 || durationMs <= 0
                || durationMs > 0xffffffffL / 48 || dest.length() != 0) return false;
        check(cancelled);
        try (RandomAccessFile in = new RandomAccessFile(src, "r")) {
            long length = in.length();
            Box root = new Box(in, 0, length);
            Box movie = root.one("moov"), data = root.one("mdat");
            require(root.one("ftyp").start == 0 && data.size > 8);
            for (Box box : root.children()) {
                require(box.is("ftyp") || box.is("moov") || box.is("free") || box.is("mdat"));
            }
            // A front moov can only grow into adjacent free space. Never move mdat:
            // both 32-bit and 64-bit chunk offsets must continue to refer to the same bytes.
            Box padding = null;
            if (movie.start < data.start) {
                padding = root.one("free");
                require(padding.start == movie.end() && padding.size >= EDIT_BYTES + 8
                        && padding.end() == data.start && data.end() == length);
            } else require(movie.end() == length);
            require(movie.size <= 0xffffffffL - EDIT_BYTES && movie.optional("mvex") == null);

            Box audio = null, video = null;
            for (Box track : movie.children()) {
                if (!track.is("trak")) continue;
                require(track.optional("edts") == null);
                Box handler = track.one("mdia").one("hdlr");
                if (handler.typeAt(16, "soun") && audio == null) audio = track;
                else if (handler.typeAt(16, "vide") && video == null) video = track;
                else throw new Unsupported();
            }
            require(audio != null && video != null);
            Box mvhd = movie.one("mvhd"), at = audio.one("tkhd"), vt = video.one("tkhd");
            Box mdia = audio.one("mdia"), mdhd = mdia.one("mdhd");
            require(at.end() == mdia.start && mvhd.version() == 0 && at.version() == 0
                    && vt.version() == 0 && mdhd.version() == 0 && mdhd.uint(20) == RATE);
            long scale = mvhd.uint(20), videoTicks = vt.uint(28);
            // Require an exact conversion of the project duration into movie ticks.
            require(scale > 0 && scale <= 1_000_000 && durationMs * scale % 1000 == 0);
            long ticks = durationMs * scale / 1000;
            require(ticks <= videoTicks && videoTicks - ticks <= scale / 20
                    && mvhd.uint(24) == Math.max(videoTicks, at.uint(28)));
            long frames = mdhd.uint(24);
            require(frames >= durationMs * 48 + lateFrames
                    && frames - durationMs * 48 <= RATE / 5
                    && Math.abs(at.uint(28) * RATE - frames * scale) <= RATE);
            checkAac(mdia.one("minf").one("stbl"), frames);
            check(cancelled);
            try (RandomAccessFile out = new RandomAccessFile(dest, "rw")) {
                require(out.length() == 0);
                byte[] buffer = new byte[128 * 1024];
                in.seek(0);
                copy(in, out, buffer, mdia.start, cancelled);
                out.writeInt(EDIT_BYTES);
                out.writeBytes("edts");
                out.writeInt(EDIT_BYTES - 8);
                out.writeBytes("elst");
                out.writeInt(0); // version 0, flags 0
                out.writeInt(1); // one rate-1 edit
                out.writeInt((int) ticks); // segment duration in movie ticks
                out.writeInt(lateFrames); // media_time in audio samples
                out.writeInt(0x00010000);
                copy(in, out, buffer, movie.end() - mdia.start, cancelled);
                if (padding != null) {
                    out.writeInt((int) (padding.size - EDIT_BYTES));
                    out.writeBytes("free");
                    in.seek(out.getFilePointer());
                    copy(in, out, buffer, length - in.getFilePointer(), cancelled);
                }
                patch(out, movie.start, movie.size + EDIT_BYTES);
                patch(out, audio.start, audio.size + EDIT_BYTES);
                patch(out, at.start + 28, ticks);
                // Sometimes the audio track appears first. Account for any shifted mvhd.
                patch(out, mvhd.start + 24 + (mvhd.start >= mdia.start ? EDIT_BYTES : 0), videoTicks);
                check(cancelled);
            }
            return true;
        } catch (Unsupported e) {
            return false;
        }
    }

    private static void checkAac(Box table, long frames) throws IOException, Unsupported {
        Box stsd = table.one("stsd"), stts = table.one("stts"), stsz = table.one("stsz");
        require(stsd.uint(12) == 1 && stsd.uint(16) == stsd.size - 16
                && stsd.typeAt(20, "mp4a") && stsd.uint(48) == (long) RATE << 16
                && stsd.typeAt(56, "esds") && stsd.uint(52) == stsd.size - 52);
        // Android's compact ES_Descriptor, DecoderConfigDescriptor and AAC-LC 48k stereo ASC.
        require(stsd.uint(64) >>> 16 == 0x0319 && stsd.uint(69) == 0x04114015
                && stsd.uint(84) == 0x05021190);
        require(table.optional("ctts") == null && stts.size == 24 && stts.uint(12) == 1
                && stts.uint(20) == 1024 && stts.uint(16) * 1024 == frames
                && stsz.uint(16) == stts.uint(16));
    }

    private static void patch(RandomAccessFile out, long pos, long value) throws IOException {
        out.seek(pos);
        out.writeInt((int) value);
    }

    private static void copy(RandomAccessFile in, RandomAccessFile out, byte[] buffer, long left,
                             BooleanSupplier cancelled) throws IOException {
        while (left > 0) {
            check(cancelled);
            int n = (int) Math.min(left, buffer.length);
            in.readFully(buffer, 0, n);
            out.write(buffer, 0, n);
            left -= n;
        }
    }

    private static void check(BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) throw new CancellationException();
    }

    private static final class Unsupported extends Exception {}

    private static void require(boolean valid) throws Unsupported {
        if (!valid) throw new Unsupported();
    }

    /** Only walk box headers. Sample tables and media data are never buffered in full. */
    private static final class Box {
        final RandomAccessFile in;
        final long start, size;
        final String type;

        Box(RandomAccessFile in, long start, long size) {
            this.in = in;
            this.start = start;
            this.size = size;
            this.type = "";
        }

        Box(Box parent, long pos) throws IOException, Unsupported {
            this.in = parent.in;
            start = pos;
            require(parent.end() - pos >= 8);
            in.seek(pos);
            long n = Integer.toUnsignedLong(in.readInt());
            byte[] name = new byte[4];
            in.readFully(name);
            type = new String(name, StandardCharsets.US_ASCII);
            if (n == 1) {
                require(is("mdat") && parent.end() - pos >= 16);
                n = in.readLong();
                require(n >= 16);
            }
            require(n >= 8 && n <= parent.end() - pos);
            size = n;
        }

        long end() { return start + size; }
        boolean is(String name) { return type.equals(name); }

        long uint(int offset) throws IOException, Unsupported {
            require(offset + 4 <= size);
            in.seek(start + offset);
            return Integer.toUnsignedLong(in.readInt());
        }

        long version() throws IOException, Unsupported { return uint(8) >>> 24; }

        boolean typeAt(int offset, String name) throws IOException, Unsupported {
            require(offset + 4 <= size);
            in.seek(start + offset);
            for (int i = 0; i < 4; i++) if (in.read() != name.charAt(i)) return false;
            return true;
        }

        java.util.List<Box> children() throws IOException, Unsupported {
            java.util.List<Box> boxes = new java.util.ArrayList<>();
            long pos = type.isEmpty() ? start : start + 8;
            while (pos < end()) {
                require(boxes.size() < 64);
                Box child = new Box(this, pos);
                boxes.add(child);
                pos = child.end();
            }
            return boxes;
        }

        Box optional(String name) throws IOException, Unsupported {
            Box found = null;
            for (Box box : children()) {
                if (box.is(name)) {
                    require(found == null);
                    found = box;
                }
            }
            return found;
        }

        Box one(String name) throws IOException, Unsupported {
            Box box = optional(name);
            require(box != null);
            return box;
        }
    }
}
