package com.blackice.bc1.engine.bc;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.opengl.GLES30;
import android.opengl.GLUtils;
import android.view.Surface;
import com.blackice.bc1.editor.HdrTimestampLedger;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/**
 * Writes a reversed copy of a trimmed video range as a new MP4 (H.264 + AAC) in app storage. The source file is
 * never touched.
 *
 * <p>Video: the actual presentation timestamps of the N frames in the range are read from the container, the
 * frames are fetched one by one (frame-accurate) and re-encoded in reverse order, frame i of the output being
 * source frame N-1-i, with the original spacing between frames mirrored, so variable-frame-rate sources keep their
 * rhythm and no endpoint is skipped or repeated. Audio: the same range is decoded to PCM, reversed sample by
 * sample and re-encoded, so it stays in step with the picture. If the source has audio and it cannot be
 * reversed, the whole job fails rather than silently dropping or leaving it forward.
 *
 * <p>Blocks; run off the UI thread. {@code cancelled} is polled between frames.
 */
public final class ReverseTranscoder {
    public static final class Result {
        public final long durationMs; public final int frames; public final boolean hasAudio;
        Result(long durationMs, int frames, boolean hasAudio) { this.durationMs = durationMs; this.frames = frames; this.hasAudio = hasAudio; }
    }

    /** Longest range that will be reversed (frames); longer ranges are refused with a message. */
    public static final int MAX_FRAMES = 3600;
    private static final int AUDIO_SHARE = 10;

    private ReverseTranscoder() { }

    public static Result reverse(Context context, String uri, long inMs, long outMs, File output, BooleanSupplier cancelled, IntConsumer progress) throws Exception {
        if (outMs <= inMs) throw new IllegalArgumentException("Nothing to reverse.");
        long inUs = inMs * 1000, outUs = outMs * 1000;
        List<Long> times = framesIn(context, uri, inUs, outUs);
        if (times.isEmpty()) throw new IllegalStateException("No video frames in the trimmed range.");
        if (times.size() > MAX_FRAMES) throw new IllegalArgumentException("Reversing supports up to " + MAX_FRAMES + " frames (about " + (MAX_FRAMES / 30) + " s at 30 fps). Trim the clip first.");
        File temp = new File(output.getParentFile(), output.getName() + ".part");
        boolean done = false;
        try {
            AudioPart audio = reverseAudio(context, uri, inUs, outUs, cancelled, p -> progress.accept(p * AUDIO_SHARE / 100));
            int frames = times.size();
            long spanUs = times.get(frames - 1) - times.get(0);
            long frameUs = frames > 1 ? Math.max(1, spanUs / (frames - 1)) : 33_333;
            progress.accept(AUDIO_SHARE);
            writeVideo(context, uri, times, frameUs, audio, true, -1, -1, -1, temp, cancelled, p -> progress.accept(AUDIO_SHARE + p * (100 - AUDIO_SHARE) / 100));
            if (!temp.renameTo(output)) throw new java.io.IOException("Could not save the reversed footage.");
            done = true;
            progress.accept(100);
            return new Result((spanUs + frameUs) / 1000, frames, audio != null);
        } finally {
            if (!done) { temp.delete(); output.delete(); }
        }
    }

    /** Presentation times (µs) of the video frames in [inUs, outUs), oldest first. */
    static List<Long> framesIn(Context context, String uri, long inUs, long outUs) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(context, Uri.parse(uri), null);
            int track = trackOf(extractor, "video/");
            if (track < 0) throw new IllegalArgumentException("This file has no video track.");
            extractor.selectTrack(track);
            extractor.seekTo(inUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            List<Long> times = new ArrayList<>();
            while (true) {
                long t = extractor.getSampleTime();
                if (t < 0 || t > outUs + 2_000_000L) break; // B-frames reorder by at most a couple of seconds
                if (t >= inUs && t < outUs) times.add(t);
                if (!extractor.advance()) break;
            }
            Collections.sort(times);
            return times;
        } finally { extractor.release(); }
    }

    private static int trackOf(MediaExtractor extractor, String prefix) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(prefix)) return i;
        }
        return -1;
    }

    /** Decodes real source frames to Bitmaps and writes an SDR H.264 proxy in source order.
     * Used only when an emulator's Main10 decoder cannot tone-map or expose P010 correctly. */
    public static Result transcodeSdr(Context context, String uri, long inMs, long outMs, File output,
                                      BooleanSupplier cancelled, IntConsumer progress) throws Exception {
        if (outMs <= inMs) throw new IllegalArgumentException("Nothing to transcode.");
        long inUs = inMs * 1000, outUs = outMs * 1000;
        List<Long> allTimes = framesIn(context, uri, 0, outUs);
        int firstIndex = HdrProxyTimeline.firstIndex(allTimes, inUs);
        List<Long> times = new ArrayList<>(allTimes.subList(firstIndex, allTimes.size()));
        if (times.isEmpty()) throw new IllegalStateException("No video frames in the trimmed range.");
        if (times.size() > MAX_FRAMES) throw new IllegalArgumentException(
                "The software HDR fallback supports up to " + MAX_FRAMES + " frames. Trim the clip or use a physical HDR device.");
        File temp = new File(output.getParentFile(), output.getName() + ".part");
        boolean done = false;
        try {
            long spanUs = times.get(times.size() - 1) - times.get(0);
            long frameUs = times.size() > 1 ? Math.max(1, spanUs / (times.size() - 1)) : 33_333;
            writeVideo(context, uri, times, frameUs, null, false, firstIndex, inUs, outUs - inUs, temp, cancelled, progress);
            if (!temp.renameTo(output)) throw new java.io.IOException("Could not save the SDR proxy.");
            done = true;
            progress.accept(100);
            return new Result(outMs - inMs, times.size(), false);
        } finally {
            if (!done) { temp.delete(); output.delete(); }
        }
    }

    static int firstAtOrAfter(List<Long> times, long targetUs) {
        int low = 0, high = times.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (times.get(mid) < targetUs) low = mid + 1; else high = mid;
        }
        return low;
    }

    // ---- Audio ----------------------------------------------------------------------------------------

    private static final class AudioPart {
        final MediaFormat format; final List<byte[]> data = new ArrayList<>(); final List<long[]> info = new ArrayList<>();
        AudioPart(MediaFormat format) { this.format = format; }
    }

    /** Decodes the range to PCM, reverses it by sample and encodes AAC. Null when the file has no audio track. */
    private static AudioPart reverseAudio(Context context, String uri, long inUs, long outUs, BooleanSupplier cancelled, IntConsumer progress) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null, encoder = null;
        try {
            extractor.setDataSource(context, Uri.parse(uri), null);
            int track = trackOf(extractor, "audio/");
            if (track < 0) return null;
            extractor.selectTrack(track);
            MediaFormat source = extractor.getTrackFormat(track);
            decoder = MediaCodec.createDecoderByType(source.getString(MediaFormat.KEY_MIME));
            decoder.configure(source, null, null, 0);
            decoder.start();
            extractor.seekTo(inUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            ByteArrayOutputStream pcm = new ByteArrayOutputStream();
            int rate = source.getInteger(MediaFormat.KEY_SAMPLE_RATE), channels = source.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false, outputDone = false;
            long deadline = System.currentTimeMillis() + 120_000;
            while (!outputDone) {
                if (cancelled.getAsBoolean()) throw new CancellationException("Reverse cancelled");
                if (System.currentTimeMillis() > deadline) throw new IllegalStateException("Audio decoder stalled.");
                if (!inputDone) {
                    int index = decoder.dequeueInputBuffer(10_000);
                    if (index >= 0) {
                        long t = extractor.getSampleTime();
                        if (t < 0 || t >= outUs) { decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true; }
                        else {
                            ByteBuffer buffer = decoder.getInputBuffer(index);
                            int size = extractor.readSampleData(buffer, 0);
                            decoder.queueInputBuffer(index, 0, Math.max(0, size), t, 0);
                            extractor.advance();
                        }
                    }
                }
                int out = decoder.dequeueOutputBuffer(info, 10_000);
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat f = decoder.getOutputFormat();
                    rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) != android.media.AudioFormat.ENCODING_PCM_16BIT)
                        throw new IllegalStateException("This audio format cannot be reversed yet.");
                } else if (out >= 0) {
                    if (info.size > 0) {
                        ByteBuffer data = decoder.getOutputBuffer(out);
                        data.position(info.offset); data.limit(info.offset + info.size);
                        // Keep only the samples inside [inUs, outUs).
                        int bytesPerFrame = 2 * channels;
                        long first = Math.round((inUs - info.presentationTimeUs) * (double) rate / 1_000_000L);
                        long last = Math.round((outUs - info.presentationTimeUs) * (double) rate / 1_000_000L);
                        int frames = info.size / bytesPerFrame;
                        int from = (int) Math.max(0, Math.min(frames, first)), to = (int) Math.max(from, Math.min(frames, last));
                        if (to > from) { byte[] chunk = new byte[(to - from) * bytesPerFrame]; data.position(info.offset + from * bytesPerFrame); data.get(chunk); pcm.write(chunk, 0, chunk.length); }
                    }
                    decoder.releaseOutputBuffer(out, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
                }
            }
            byte[] forward = pcm.toByteArray();
            int bytesPerFrame = 2 * channels;
            int frames = forward.length / bytesPerFrame;
            if (frames == 0) return null;
            byte[] reversed = new byte[frames * bytesPerFrame];
            for (int i = 0; i < frames; i++) System.arraycopy(forward, (frames - 1 - i) * bytesPerFrame, reversed, i * bytesPerFrame, bytesPerFrame);
            forward = null;
            // Encode AAC.
            MediaFormat target = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels);
            target.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            target.setInteger(MediaFormat.KEY_BIT_RATE, channels > 1 ? 128_000 : 96_000);
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            encoder.configure(target, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            AudioPart part = null;
            int offset = 0; boolean sentEnd = false, finished = false;
            long fed = 0;
            deadline = System.currentTimeMillis() + 120_000;
            while (!finished) {
                if (cancelled.getAsBoolean()) throw new CancellationException("Reverse cancelled");
                if (System.currentTimeMillis() > deadline) throw new IllegalStateException("Audio encoder stalled.");
                if (!sentEnd) {
                    int index = encoder.dequeueInputBuffer(10_000);
                    if (index >= 0) {
                        ByteBuffer buffer = encoder.getInputBuffer(index);
                        int count = Math.min(buffer.capacity(), reversed.length - offset);
                        count -= count % bytesPerFrame;
                        if (count <= 0) { encoder.queueInputBuffer(index, 0, 0, fed * 1_000_000L / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM); sentEnd = true; }
                        else {
                            buffer.clear(); buffer.put(reversed, offset, count);
                            encoder.queueInputBuffer(index, 0, count, fed * 1_000_000L / rate, 0);
                            offset += count; fed += count / bytesPerFrame;
                            progress.accept((int) (offset * 100L / reversed.length));
                        }
                    }
                }
                int out = encoder.dequeueOutputBuffer(info, 10_000);
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) part = new AudioPart(encoder.getOutputFormat());
                else if (out >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
                        if (part == null) part = new AudioPart(target);
                        ByteBuffer data = encoder.getOutputBuffer(out);
                        data.position(info.offset); data.limit(info.offset + info.size);
                        byte[] bytes = new byte[info.size]; data.get(bytes);
                        part.data.add(bytes); part.info.add(new long[]{info.presentationTimeUs, info.flags});
                    }
                    encoder.releaseOutputBuffer(out, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) finished = true;
                }
            }
            if (part == null || part.data.isEmpty()) throw new IllegalStateException("The audio could not be reversed.");
            return part;
        } finally {
            if (decoder != null) try { decoder.stop(); } catch (Exception ignored) { }
            if (decoder != null) decoder.release();
            if (encoder != null) try { encoder.stop(); } catch (Exception ignored) { }
            if (encoder != null) encoder.release();
            extractor.release();
        }
    }

    // ---- Video ----------------------------------------------------------------------------------------

    private static Bitmap decodedFrame(Context context, String uri, MediaMetadataRetriever shared,
                                       long timeUs, int frameIndex) {
        boolean indexed = FrameReadRetry.indexedAvailable(android.os.Build.VERSION.SDK_INT, frameIndex);
        for (int attempt = 0; attempt < FrameReadRetry.attempts(indexed); attempt++) {
            MediaMetadataRetriever reader = shared;
            boolean fresh = FrameReadRetry.fresh(attempt, indexed);
            try {
                if (fresh) {
                    reader = new MediaMetadataRetriever();
                    reader.setDataSource(context, Uri.parse(uri));
                }
                if (android.os.Build.VERSION.SDK_INT >= 28
                        && (FrameReadRetry.indexed(attempt, indexed) || FrameReadRetry.overlap(attempt, indexed))) {
                    boolean overlap = FrameReadRetry.overlap(attempt, indexed);
                    int start = overlap ? FrameReadRetry.overlapStart(frameIndex) : frameIndex;
                    int count = overlap ? FrameReadRetry.overlapCount(frameIndex) : 1;
                    int selected = overlap ? FrameReadRetry.overlapSelection(frameIndex) : 0;
                    List<Bitmap> exact = reader.getFramesAtIndex(start, count);
                    if (exact != null && exact.size() > selected) {
                        Bitmap frame = exact.get(selected);
                        for (int i = 0; i < exact.size(); i++)
                            if (i != selected && exact.get(i) != null) exact.get(i).recycle();
                        return frame;
                    }
                    if (exact != null) for (Bitmap frame : exact) if (frame != null) frame.recycle();
                } else {
                    Bitmap frame = reader.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST);
                    if (frame != null) return frame;
                }
            } catch (RuntimeException ignored) {
                // Keep the exact timestamp/index and isolate the next attempt from decoder state.
            } finally {
                if (fresh) try { reader.release(); } catch (Exception ignored) { }
            }
        }
        return null;
    }

    private static void writeVideo(Context context, String uri, List<Long> times, long frameUs, AudioPart audio, boolean reverse, int sourceFrameOffset, long sourceInUs, long videoEndUs, File output,
                                   BooleanSupplier cancelled, IntConsumer progress) throws Exception {
        int frames = times.size();
        long firstUs = times.get(0), lastUs = times.get(frames - 1);
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        MediaCodec encoder = null; Surface input = null; EglCore egl = null; Compositor compositor = null; MediaMuxer muxer = null;
        Bitmap first = null; List<Bitmap> sequence = null; boolean succeeded = false;
        try {
            retriever.setDataSource(context, Uri.parse(uri));
            first = decodedFrame(context, uri, retriever, reverse ? lastUs : firstUs, reverse ? -1 : sourceFrameOffset);
            if (first == null) throw new IllegalStateException("The video frames cannot be read on this device.");
            int width = first.getWidth() & ~1, height = first.getHeight() & ~1;
            if (width < 16 || height < 16) throw new IllegalStateException("Unsupported video size.");
            if (!reverse && sourceFrameOffset >= 0 && android.os.Build.VERSION.SDK_INT >= 28
                    && FrameReadRetry.sequentialBatchFits(frames, width, height)) {
                try {
                    List<Bitmap> candidate = retriever.getFramesAtIndex(sourceFrameOffset, frames);
                    if (candidate != null && candidate.size() == frames) {
                        sequence = candidate;
                        first.recycle();
                        first = null;
                    } else {
                        recycle(candidate);
                    }
                } catch (RuntimeException ignored) {
                    // The exact per-frame routes below remain available.
                }
            }
            int fps = (int) Math.max(1, Math.min(120, Math.round(1_000_000.0 / frameUs)));
            MediaFormat format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            format.setInteger(MediaFormat.KEY_BIT_RATE, (int) Math.max(2_000_000L, Math.min(60_000_000L, (long) (width * (double) height * fps * 0.2))));
            format.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            format.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709);
            format.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
            format.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            input = encoder.createInputSurface();
            encoder.start();
            egl = new EglCore(input);
            compositor = new Compositor(context, width, height);
            int texture = GlKit.texture2d();
            muxer = new MediaMuxer(output.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            HdrTimestampLedger ledger=reverse?null:new HdrTimestampLedger();
            Mux mux = new Mux(muxer, audio, ledger);
            Matrix flip = new Matrix();
            for (int i = 0; i < frames; i++) {
                if (cancelled.getAsBoolean()) throw new CancellationException("Reverse cancelled");
                long sourceTime = times.get(reverse ? frames - 1 - i : i);
                Bitmap frame = sequence != null ? sequence.get(i)
                        : i == 0 ? first : decodedFrame(context, uri, retriever, sourceTime, reverse ? -1 : sourceFrameOffset + i);
                if (frame == null) throw new IllegalStateException("A video frame could not be read (" + (i + 1) + " of " + frames + ").");
                // GL's origin is the bottom-left; flip so the picture ends up upright in the encoder.
                flip.reset(); flip.setScale(1, -1, frame.getWidth() / 2f, frame.getHeight() / 2f);
                Bitmap upright = Bitmap.createBitmap(frame, 0, 0, Math.min(frame.getWidth(), width), Math.min(frame.getHeight(), height), flip, false);
                if (sequence != null || frame != first) frame.recycle();
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture);
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, upright, 0);
                upright.recycle();
                compositor.beginFrame(false);
                if (!reverse && sourceFrameOffset >= 0) compositor.drawSdrProxy(texture);
                else compositor.drawPlain(texture);
                long outputTimeUs = reverse ? lastUs - sourceTime
                        : HdrProxyTimeline.outputUs(sourceTime, sourceInUs, i==0);
                if(ledger!=null)egl.setPresentationTimeChecked(outputTimeUs * 1000L);
                else egl.setPresentationTime(outputTimeUs * 1000L);
                egl.swap();
                if(ledger!=null)ledger.submitted(outputTimeUs);
                drain(encoder, mux, false);
                progress.accept((int) ((i + 1L) * 100 / frames));
            }
            encoder.signalEndOfInputStream();
            drain(encoder, mux, true);
            mux.finish(videoEndUs);
            muxer.stop();
            succeeded = true;
        } finally {
            if (first != null && !first.isRecycled()) first.recycle();
            recycle(sequence);
            retriever.release();
            if (compositor != null) try { compositor.release(); } catch (Exception ignored) { }
            if (egl != null) try { egl.close(); } catch (Exception ignored) { }
            if (input != null) input.release();
            if (encoder != null) { try { encoder.stop(); } catch (Exception ignored) { } encoder.release(); }
            if (muxer != null) try { muxer.release(); } catch (Exception ignored) { }
            if (!succeeded) output.delete();
        }
    }

    private static void recycle(List<Bitmap> frames) {
        if (frames == null) return;
        for (Bitmap frame : frames) if (frame != null && !frame.isRecycled()) frame.recycle();
    }

    private static void drain(MediaCodec encoder, Mux mux, boolean endOfStream) throws Exception {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long deadline = System.currentTimeMillis() + 30_000;
        while (true) {
            int index = encoder.dequeueOutputBuffer(info, endOfStream ? 10_000 : 0);
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream) return;
                if (System.currentTimeMillis() > deadline) throw new IllegalStateException("Video encoder did not finish");
                continue;
            }
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { mux.start(encoder.getOutputFormat()); continue; }
            if (index < 0) continue;
            deadline = System.currentTimeMillis() + 30_000;
            boolean config = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
            if (!config && info.size > 0) {
                if (!mux.started) throw new IllegalStateException("Video sample before the encoder format");
                ByteBuffer data = encoder.getOutputBuffer(index);
                data.position(info.offset); data.limit(info.offset + info.size);
                mux.writeVideo(data, info);
            }
            encoder.releaseOutputBuffer(index, false);
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
        }
    }

    /** One MP4 with a video track and an optional pre-encoded audio track, interleaved by timestamp. */
    private static final class Mux {
        final MediaMuxer muxer; final AudioPart audio; final HdrTimestampLedger ledger; boolean started; int videoTrack, audioTrack, nextAudio;
        Mux(MediaMuxer muxer, AudioPart audio, HdrTimestampLedger ledger) { this.muxer = muxer; this.audio = audio; this.ledger=ledger; }
        void start(MediaFormat videoFormat) {
            if (started) throw new IllegalStateException("Video format changed twice");
            videoTrack = muxer.addTrack(videoFormat);
            if (audio != null) audioTrack = muxer.addTrack(audio.format);
            muxer.start(); started = true;
        }
        void writeVideo(ByteBuffer data, MediaCodec.BufferInfo info) throws java.io.IOException {
            if (ledger != null) {
                ledger.encoded(info.presentationTimeUs);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    // Write the encoder's last picture before the explicit trim boundary.
                    MediaCodec.BufferInfo picture = new MediaCodec.BufferInfo();
                    picture.set(info.offset, info.size, info.presentationTimeUs,
                            info.flags & ~MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    info = picture;
                }
            }
            writeAudioUntil(info.presentationTimeUs);
            muxer.writeSampleData(videoTrack, data, info);
        }
        void writeAudioUntil(long timeUs) {
            if (audio == null) return;
            while (nextAudio < audio.data.size() && audio.info.get(nextAudio)[0] <= timeUs) {
                byte[] bytes = audio.data.get(nextAudio);
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                info.set(0, bytes.length, audio.info.get(nextAudio)[0], (int) audio.info.get(nextAudio)[1] & ~MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                muxer.writeSampleData(audioTrack, ByteBuffer.wrap(bytes), info);
                nextAudio++;
            }
        }
        void finish(long videoEndUs) throws java.io.IOException {
            if (!started) throw new IllegalStateException("Video encoder produced no output");
            if (ledger != null) {
                ledger.complete();
                // Specify the final picture's duration independently of the previous interval.
                // Otherwise MP4 can shorten a held frame or extend past the source Out.
                MediaCodec.BufferInfo end = new MediaCodec.BufferInfo();
                end.set(0, 0, videoEndUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                muxer.writeSampleData(videoTrack, ByteBuffer.allocateDirect(1), end);
            }
            writeAudioUntil(Long.MAX_VALUE);
        }
    }
}
