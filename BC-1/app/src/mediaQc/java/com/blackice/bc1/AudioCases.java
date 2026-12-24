package com.blackice.bc1;

import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;
import androidx.media3.common.C;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.Player;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.audio.TeeAudioProcessor;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.Transformer;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.blackice.bc1.editor.*;
import com.blackice.bc1.engine.bc.BcExporter;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import org.json.JSONArray;
import org.json.JSONObject;
import static org.junit.Assert.*;

/** Test-only audio evidence. PCM is tapped at the real preview sink, never read from the proxy file. */
final class AudioCases {
    private static final int DURATION = 2600;
    private static final int[] CENTERS = {220, 875, 1300, 1725, 2340};
    private static final int HALF_WINDOW = 75;
    private static final double MAX_ERROR = .075;

    static void run(String id, File destination) throws Exception {
        boolean trimmed = id.equals("keyframe/Volume/trim-seek-resume");
        boolean eased = id.equals("keyframe/Volume/easing");
        boolean reverse = id.equals("scenario/audio-volume");
        assertTrue("Unknown volume scenario " + id,
                trimmed || eased || reverse || id.equals("keyframe/Volume/linear"));
        Instrumentation inst = InstrumentationRegistry.getInstrumentation();
        Context context = inst.getTargetContext();
        File source = new File(destination, "sine.mp4");
        File nativeOut = new File(destination, "ice.mp4");
        File mediaOut = new File(destination, "media3.mp4");
        File pcm = new File(destination, "playing.s16le");
        File trace = new File(destination, "transport.json");
        File receipt = new File(destination, "case.json");
        for (File f : new File[]{source, nativeOut, mediaOut, pcm, trace, receipt})
            assertFalse("Old audio evidence " + f, f.exists());
        try (InputStream in = inst.getContext().getAssets().open("red.mp4");
                OutputStream out = new FileOutputStream(source)) {
            in.transferTo(out);
        }
        Pcm control = decode(source);
        double reference = control.rms(1500, 900);
        assertTrue("Expected 440 Hz sine fixture RMS, got " + reference, reference > .078 && reference < .099);

        EditProject p = new EditProject();
        p.name = "Volume QA";
        p.frameRate = 30;
        p.previewHeight = 360;
        EditProject.Clip clip = new MediaImporter(context).importClip(Uri.fromFile(source), false);
        clip.inMs = trimmed ? 350 : 0;
        clip.outMs = clip.inMs + DURATION;
        clip.volume = reverse ? 1 : 0;
        Motion.Key first = new Motion.Key(clip.inMs + 450, clip.volume);
        Keyframes.ease(first, eased ? 1 : 0);
        clip.motion.put(Motion.VOLUME, first);
        clip.motion.put(Motion.VOLUME, new Motion.Key(clip.inMs + 2150, reverse ? 0 : 1));
        p.clips.add(clip);
        assertEquals(DURATION, p.durationMs());
        new ProjectStore(context).save(p);

        Pcm playing = play(inst, p, trimmed, trace);
        write(pcm, playing.data);
        JSONObject playback = phase("running-surface-or-audio-capture", id, pcm, trace, source);
        playback.put("sample_rate", playing.rate).put("channels", playing.channels)
                .put("capture_point", "ExoPlayer DefaultAudioSink PCM before system output");
        JSONArray ps = new JSONArray();
        for (int ms : CENTERS) check(ps, "Play", playing, reference, ms, eased, reverse);
        playback.put("samples", ps);

        new BcExporter(context, ProjectStore.snapshot(p), 180, new AtomicBoolean(), n -> {}).export(nativeOut);
        Pcm ice = decode(nativeOut);
        mediaExport(inst, ProjectStore.snapshot(p), mediaOut);
        Pcm media = decode(mediaOut);
        JSONObject exported = phase("decoded-export", id, nativeOut, mediaOut, source);
        JSONArray es = new JSONArray();
        for (int ms : CENTERS) {
            check(es, "ICE Lite", ice, reference, ms, eased, reverse);
            check(es, "Media3", media, reference, ms, eased, reverse);
        }
        exported.put("samples", es);
        JSONObject row = new JSONObject().put("id", id).put("status", "PASS")
                .put("playback", playback).put("export", exported);
        write(receipt, row.toString(2).getBytes(StandardCharsets.UTF_8));
    }

    private static void check(JSONArray results, String engine, Pcm signal, double reference,
                              int center, boolean eased, boolean reverse) throws Exception {
        double expected = Math.max(0, Math.min(1, (center - 450) / 1700d));
        if (eased) expected *= expected; // Independent quadratic ease-in oracle.
        if (reverse) expected = 1 - expected;
        double measured = signal.rms(center, HALF_WINDOW) / reference;
        double limit = expected == 0 ? .025 : MAX_ERROR;
        assertEquals(engine + " gain at " + center + " ms", expected, measured, limit);
        results.put(new JSONObject().put("time_ms", center).put("engine", engine)
                .put("expected", expected).put("actual", measured).put("tolerance", limit)
                .put("half_window_ms", HALF_WINDOW).put("reference_rms", reference));
    }

    private static Pcm play(Instrumentation inst, EditProject p, boolean trimmed, File trace) throws Exception {
        SharedPreferences prefs = inst.getTargetContext().getSharedPreferences(EditorActivity.PREFS, 0);
        String mode = prefs.getString("mode", null);
        String last = prefs.getString("last-project", null);
        boolean locked = prefs.getBoolean("ui-locked", false);
        assertTrue(prefs.edit().putString("last-project", p.id).putString("mode", "PHONE")
                .putBoolean("ui-locked", false).commit());
        AtomicReference<EditorActivity> active = new AtomicReference<>();
        Tap tap = new Tap();
        JSONArray observed = new JSONArray();
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(EditorActivity.class)) {
            scenario.onActivity(active::set);
            EditorActivity a = active.get();
            await(inst, a, x -> !x.loading && x.project.id.equals(p.id) && x.live != null
                    && x.live.lastFrameMs() >= 0, 30000, "loading volume project");
            if (trimmed) {
                inst.runOnMainSync(a::togglePlay);
                await(inst, a, x -> x.player != null && x.player.isPlaying()
                        && x.player.getCurrentPosition() >= 950, 90000, "pre-seek playback");
                long[] previous = new long[1];
                inst.runOnMainSync(() -> {
                    previous[0] = a.player.getCurrentPosition();
                    a.pausePlayback();
                    a.seek(0);
                });
                assertTrue(previous[0] >= 950 && previous[0] < DURATION);
                observed.put(new JSONObject().put("paused_at_ms", previous[0]).put("seek_ms", 0));
                await(inst, a, x -> x.player == null && x.project.playheadMs == 0 &&
                        x.live.lastFrameMs() == 0, 20000, "trimmed seek to zero");
            }
            inst.runOnMainSync(() -> {
                a.proxyRenderersForTest = new DefaultRenderersFactory(a) {
                    @Override protected AudioSink buildAudioSink(Context context, boolean useFloat,
                                                                  boolean useOutputPlaybackParameters) {
                        return new DefaultAudioSink.Builder(context)
                                .setEnableFloatOutput(useFloat)
                                .setEnableAudioOutputPlaybackParameters(useOutputPlaybackParameters)
                                .setAudioProcessors(new AudioProcessor[]{new TeeAudioProcessor(tap)}).build();
                    }
                };
                a.togglePlay();
            });
            try {
                int firstCapture = -1;
                for (int target : new int[]{100, 1050, 2200}) {
                    long[] position = {-1};
                    await(inst, a, x -> {
                        if (x.player == null || !x.player.isPlaying() || x.player.getVolume() != 1f)
                            return false;
                        position[0] = x.player.getCurrentPosition();
                        return position[0] >= target;
                    }, target == 100 ? 90000 : 15000, "Play near " + target);
                    assertTrue("Missed running audio window " + target, position[0] < target + 600);
                    int captured = tap.bytes.size();
                    if (target == 100) firstCapture = captured;
                    if (target == 2200) assertTrue("PCM must advance while Play runs", captured > firstCapture);
                    observed.put(new JSONObject().put("playing_at_ms", position[0])
                            .put("observed_at_elapsed_ms", SystemClock.elapsedRealtime())
                            .put("captured_bytes", captured));
                }
                await(inst, a, x -> x.player != null && x.player.getPlayerError() == null &&
                        x.player.getPlaybackState() == Player.STATE_ENDED, 15000, "audio completion");
            } finally {
                inst.runOnMainSync(() -> { a.proxyRenderersForTest = null; a.releasePreview(); });
            }
        } finally {
            prefs.edit().putString("mode", mode).putString("last-project", last)
                    .putBoolean("ui-locked", locked).commit();
        }
        Pcm audio = tap.finish();
        assertEquals("Played PCM duration", DURATION, 1000d * audio.data.length / (2 * audio.rate * audio.channels), 125d);
        write(trace, new JSONObject().put("sample_rate", audio.rate).put("channels", audio.channels)
                .put("transport", observed).put("format", "s16le").toString(2).getBytes(StandardCharsets.UTF_8));
        return audio;
    }

    private static void await(Instrumentation inst, EditorActivity a, Predicate<EditorActivity> done,
                              long timeout, String reason) throws Exception {
        long end = SystemClock.elapsedRealtime() + timeout;
        AtomicBoolean ready = new AtomicBoolean();
        do {
            inst.runOnMainSync(() -> ready.set(done.test(a)));
            if (ready.get()) return;
            Thread.sleep(30);
        } while (SystemClock.elapsedRealtime() < end);
        AtomicReference<String> state = new AtomicReference<>();
        inst.runOnMainSync(() -> state.set(a.previewDebug()));
        fail(reason + " timed out: " + state.get());
    }

    private static final class Tap implements TeeAudioProcessor.AudioBufferSink {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int rate, channels;
        boolean invalid;
        @Override public synchronized void flush(int hz, int count, int encoding) {
            // The processor also flushes at EOS. Never clear already captured samples.
            invalid |= encoding != C.ENCODING_PCM_16BIT ||
                    (bytes.size() > 0 && (rate != hz || channels != count));
            rate = hz;
            channels = count;
        }
        @Override public synchronized void handleBuffer(ByteBuffer buffer) {
            if (bytes.size() + buffer.remaining() > 2_000_000) { invalid = true; return; }
            byte[] block = new byte[buffer.remaining()];
            buffer.duplicate().get(block);
            bytes.write(block, 0, block.length);
        }
        synchronized Pcm finish() {
            assertFalse("Unsupported or changing PCM format", invalid);
            return new Pcm(rate, channels, bytes.toByteArray());
        }
    }

    private static final class Pcm {
        final int rate, channels;
        final byte[] data;
        Pcm(int rate, int channels, byte[] data) {
            assertTrue("Unexpected sample format", rate > 0 && (channels == 1 || channels == 2));
            assertEquals(0, data.length % (2 * channels));
            this.rate = rate; this.channels = channels; this.data = data;
        }
        double rms(int ms, int halfWidth) {
            int begin = (ms - halfWidth) * rate / 1000;
            int end = (ms + halfWidth) * rate / 1000;
            assertTrue("Missing PCM at " + ms + " ms", begin >= 0 && end > begin &&
                    end * 2 * channels <= data.length);
            ByteBuffer raw = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            double sum = 0;
            for (int i = begin * channels; i < end * channels; i++) {
                double sample = raw.getShort(2 * i) / 32768d;
                sum += sample * sample;
            }
            return Math.sqrt(sum / ((end - begin) * channels));
        }
    }

    /** Independent decoded RMS, reused for the visualizer sine fixture. */
    static double fixtureRms(File file) throws Exception { return decode(file).rms(1500, 200); }

    /** Independent decoder for the source reference and both fresh deliverables. */
    private static Pcm decode(File file) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(file.getAbsolutePath());
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat candidate = extractor.getTrackFormat(i);
                if (candidate.getString(MediaFormat.KEY_MIME).startsWith("audio/")) {
                    extractor.selectTrack(i);
                    format = candidate;
                    break;
                }
            }
            assertNotNull("No audio track in " + file, format);
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            Tap samples = new Tap();
            boolean eos = false;
            long until = SystemClock.elapsedRealtime() + 20000;
            while (SystemClock.elapsedRealtime() < until) {
                if (!eos) {
                    int in = codec.dequeueInputBuffer(5000);
                    if (in >= 0) {
                        int size = extractor.readSampleData(codec.getInputBuffer(in), 0);
                        if (size < 0) {
                            codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            eos = true;
                        } else {
                            codec.queueInputBuffer(in, 0, size, extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }
                int out = codec.dequeueOutputBuffer(info, 5000);
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat fmt = codec.getOutputFormat();
                    samples.flush(fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE), fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                            fmt.containsKey(MediaFormat.KEY_PCM_ENCODING) ? fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            : AudioFormat.ENCODING_PCM_16BIT);
                } else if (out >= 0) {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        ByteBuffer buf = codec.getOutputBuffer(out);
                        buf.position(info.offset);
                        buf.limit(info.offset + info.size);
                        samples.handleBuffer(buf);
                    }
                    codec.releaseOutputBuffer(out, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return samples.finish();
                }
            }
            throw new AssertionError("PCM decode timeout for " + file);
        } finally {
            if (codec != null) codec.release();
            extractor.release();
        }
    }

    private static void mediaExport(Instrumentation inst, EditProject project, File output) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Transformer> ref = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Context context = inst.getTargetContext();
        inst.runOnMainSync(() -> {
            Transformer t = new Transformer.Builder(context)
                    .setAssetLoaderFactory(CompositionFactory.assetLoader(context))
                    .setVideoFrameProcessorFactory(CompositionFactory.frameProcessor())
                    .setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(new Transformer.Listener() {
                        @Override public void onCompleted(Composition c, ExportResult result) { done.countDown(); }
                        @Override public void onError(Composition c, ExportResult result, ExportException error) {
                            failure.set(error);
                            done.countDown();
                        }
                    }).build();
            ref.set(t);
            t.start(CompositionFactory.buildAtHeight(context, project, 180), output.getAbsolutePath());
        });
        try {
            assertTrue("Media3 export timed out", done.await(90, TimeUnit.SECONDS));
            assertNull("Media3 export failed " + failure.get(), failure.get());
        } finally {
            inst.runOnMainSync(() -> ref.get().cancel());
        }
    }

    private static void write(File file, byte[] bytes) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) { out.write(bytes); }
    }

    private static JSONObject phase(String method, String id, File... files) throws Exception {
        JSONArray evidence = new JSONArray();
        for (File f : files) {
            assertTrue("Missing media " + f, f.length() > 0);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (FileInputStream input = new FileInputStream(f)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = input.read(buf)) != -1) digest.update(buf, 0, n);
            }
            StringBuilder sha = new StringBuilder();
            for (byte b : digest.digest()) sha.append(Integer.toHexString(256 + (b & 255)).substring(1));
            evidence.put(new JSONObject().put("path", f.getName()).put("sha256", sha.toString()));
        }
        return new JSONObject().put("method", method).put("test_id", "AudioCases.run/" + id)
                .put("metric", "RMS gain relative to decoded source sine").put("evidence", evidence);
    }
}
