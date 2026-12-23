package com.blackice.bc1.engine.bc;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCrypto;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.view.Surface;
import com.blackice.bc1.audio.PcmTimestampCursor;
import com.blackice.bc1.core.AudioMixer;
import com.blackice.bc1.core.AudioPlan;
import com.blackice.bc1.core.Resampler;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Map;

/** Recovered from the saved Black Ice Audio build. */
final class AudioDecoderSource implements Resampler.Source, AutoCloseable {
    private static final long WAIT_MS = 5000;
    private int channels, channelMask;
    private MediaCodec codec;
    private boolean closed;
    private boolean inputEos;
    private boolean outputEos;
    private int pendingFrames;
    private int pendingOffset;
    private long pendingSilence;
    // Timestamp gaps repaired for playback/mixing are not decoded PCM evidence.
    private long synthesizedFrames;
    private int rate;
    private final long startUs;
    private final MediaExtractor extractor = new MediaExtractor();
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private int encoding = 2;
    private float[] pending = new float[0];
    private final PcmTimestampCursor timestamps = new PcmTimestampCursor();

    static AudioMixer.Opened open(Context context, AudioPlan.Segment segment) throws Exception {
        return openAt(context, segment, 0L);
    }

    static AudioMixer.Opened openAt(Context context, AudioPlan.Segment segment, long localMs) throws Exception {
        long sourceUs = (segment.sourceInMs * 1000) + Math.round(localMs * 1000.0d * segment.speed);
        AudioDecoderSource source = new AudioDecoderSource(context, segment.uri, sourceUs);
        if (source.codec == null) {
            source.close();
            return null;
        }
        try {
            source.prime();
            if(segment.audio.preservePitch && Math.abs(segment.speed-1f)>.001f){
                long frames=Math.round(Math.max(0,segment.durationMs-localMs)*segment.speed*(double)source.rate/1000d);
                PitchSource stretched=new PitchSource(source,source.rate,segment.speed,frames);
                return new AudioMixer.Opened(stretched,source.rate,source,true);
            }
            return new AudioMixer.Opened(source, source.rate, source);
        } catch (Exception e) {
            source.close();
            throw e;
        }
    }

    static AudioDecoderSource openWindow(Context context, String uri, long startUs) throws Exception {
        AudioDecoderSource source = new AudioDecoderSource(context, uri, startUs, true);
        try {
            if (source.codec == null) throw new java.io.IOException("No audio in export");
            source.prime();
            return source;
        } catch (Exception failure) {
            source.close();
            throw failure;
        }
    }

    private AudioDecoderSource(Context context, String uri, long startUs) throws Exception {
        this(context, uri, startUs, false);
    }

    private AudioDecoderSource(Context context, String uri, long startUs, boolean inspectOutput) throws Exception {
        this.startUs = startUs;
        try {
            initialize(context, uri, inspectOutput);
        } catch (Exception | Error failure) {
            try { close(); }
            catch (RuntimeException | Error cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    private void initialize(Context context, String uri, boolean inspectOutput) throws Exception {
        this.extractor.setDataSource(context, Uri.parse(uri), (Map<String, String>) null);
        MediaFormat format = null;
        int track = -1;
        int i = 0;
        while (true) {
            if (i < this.extractor.getTrackCount()) {
                MediaFormat f = this.extractor.getTrackFormat(i);
                String mime = f.getString("mime");
                if (mime != null && mime.startsWith("audio/")) {
                    format = f;
                    track = i;
                    break;
                }
                i++;
            } else {
                break;
            }
        }
        if (track < 0) {
            return;
        }
        this.extractor.selectTrack(track);
        this.channels = format.getInteger("channel-count");
        if(format.containsKey(MediaFormat.KEY_CHANNEL_MASK)) channelMask=format.getInteger(MediaFormat.KEY_CHANNEL_MASK);
        this.rate = format.getInteger("sample-rate");
        if (inspectOutput && MediaFormat.MIMETYPE_AUDIO_AAC.equals(format.getString(MediaFormat.KEY_MIME))) {
            // A user's source decoder still honors gapless metadata. An inspection window
            // uses extractor presentation times and discards preroll itself. Holding the
            // end padding in MediaCodec can report that tail as delay on every seek.
            int pad = format.containsKey(MediaFormat.KEY_ENCODER_PADDING)
                    ? format.getInteger(MediaFormat.KEY_ENCODER_PADDING) : 0;
            int delay = format.containsKey(MediaFormat.KEY_ENCODER_DELAY)
                    ? format.getInteger(MediaFormat.KEY_ENCODER_DELAY) : 0;
            if (pad > 0) format.setInteger(MediaFormat.KEY_ENCODER_PADDING, 0);
            long firstUs = this.extractor.getSampleTime();
            if (delay > 0 && firstUs < -1 && Math.abs(Math.round(-firstUs * (double)rate / 1_000_000) - delay) <= 1) {
                // The extractor has already shifted this track by the edit. Do not
                // trim a second time when decoding a mid-track checkpoint.
                format.setInteger(MediaFormat.KEY_ENCODER_DELAY, 0);
            }
        }
        this.codec = MediaCodec.createDecoderByType(format.getString("mime"));
        this.codec.configure(format, (Surface) null, (MediaCrypto) null, 0);
        this.codec.start();
        // AAC uses overlapping transform windows. Starting a fresh decoder at
        // the packet containing a trim boundary loses its preceding overlap
        // state, even though AAC packets are marked sync samples. Decode a
        // bounded preroll, but keep startUs as the PCM timestamp origin:
        // PcmTimestampCursor discards all preroll before the requested trim.
        long seekUs = MediaFormat.MIMETYPE_AUDIO_AAC.equals(format.getString(MediaFormat.KEY_MIME))
                ? Math.max(0L, startUs - 100_000L) : startUs;
        this.extractor.seekTo(seekUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
    }

    private void prime() throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (this.pendingFrames == 0 && this.pendingSilence == 0 && !this.outputEos) {
            if (System.currentTimeMillis() > deadline) {
                throw new IllegalStateException("Audio decoder stalled");
            }
            decodeOnce();
        }
    }

    @Override // com.blackice.bc1.core.Resampler.Source
    public int read(float[] stereo, int maxFrames) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (this.pendingFrames == 0 && this.pendingSilence == 0) {
            if (this.outputEos) {
                return -1;
            }
            if (System.currentTimeMillis() > deadline) {
                throw new IllegalStateException("Audio decoder stalled");
            }
            decodeOnce();
        }
        if (this.pendingSilence > 0) {
            int n = (int) Math.min(maxFrames, this.pendingSilence);
            Arrays.fill(stereo, 0, n * 2, 0.0f);
            this.pendingSilence -= n;
            this.synthesizedFrames += n;
            return n;
        }
        int n2 = Math.min(maxFrames, this.pendingFrames);
        System.arraycopy(this.pending, this.pendingOffset * 2, stereo, 0, n2 * 2);
        this.pendingOffset += n2;
        this.pendingFrames -= n2;
        return n2;
    }

    private void decodeOnce() {
        int index;
        if (!this.inputEos && (index = this.codec.dequeueInputBuffer(2000L)) >= 0) {
            int size = this.extractor.readSampleData(this.codec.getInputBuffer(index), 0);
            if (size < 0) {
                this.codec.queueInputBuffer(index, 0, 0, 0L, 4);
                this.inputEos = true;
            } else {
                this.codec.queueInputBuffer(index, 0, size, this.extractor.getSampleTime(), 0);
                this.extractor.advance();
            }
        }
        int index2 = this.codec.dequeueOutputBuffer(this.info, 2000L);
        if (index2 == -2) {
            MediaFormat f = this.codec.getOutputFormat();
            this.channels = f.getInteger("channel-count");
            if(f.containsKey(MediaFormat.KEY_CHANNEL_MASK)) channelMask=f.getInteger(MediaFormat.KEY_CHANNEL_MASK);
            this.rate = f.getInteger("sample-rate");
            this.encoding = f.containsKey("pcm-encoding") ? f.getInteger("pcm-encoding") : 2;
            return;
        }
        if (index2 < 0) {
            return;
        }
        if ((this.info.flags & 4) != 0) {
            this.outputEos = true;
        }
        if (this.info.size > 0) {
            ByteBuffer b = this.codec.getOutputBuffer(index2).order(ByteOrder.LITTLE_ENDIAN);
            b.position(this.info.offset);
            b.limit(this.info.offset + this.info.size);
            boolean floats = this.encoding == 4;
            int frames = this.info.size / ((floats ? 4 : 2) * this.channels);
            float[] interleaved = new float[this.channels * frames];
            for (int i = 0; i < interleaved.length; i++) {
                interleaved[i] = floats ? b.getFloat() : b.getShort() / 32768.0f;
            }
            PcmTimestampCursor.Span span = this.timestamps.accept(this.info.presentationTimeUs, this.startUs, this.rate, frames);
            int skip = span.skip;
            int keep = span.keep;
            this.pendingSilence = span.silence;
            if (keep > 0) {
                if (this.pending.length < keep * 2) {
                    this.pending = new float[keep * 2];
                }
                float[] stereo = new float[frames * 2];
                Resampler.toStereo(interleaved, frames, this.channels, this.channelMask, stereo);
                System.arraycopy(stereo, skip * 2, this.pending, 0, keep * 2);
                this.pendingFrames = keep;
                this.pendingOffset = 0;
            }
        }
        this.codec.releaseOutputBuffer(index2, false);
    }

    long synthesizedFrames() { return synthesizedFrames; }

    int sampleRate() {
        return this.rate;
    }

    @Override // java.lang.AutoCloseable
    public void close() {
        if (closed) return;
        closed = true;
        try {
            if (this.codec != null) {
                try { this.codec.stop(); }
                catch (Exception ignored) { }
                finally {
                    MediaCodec owned = this.codec;
                    this.codec = null;
                    owned.release();
                }
            }
        } finally {
            this.extractor.release();
        }
    }
}
