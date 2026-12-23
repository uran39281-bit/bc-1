package com.blackice.bc1.engine.bc;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.util.Log;
import com.blackice.bc1.core.AudioMixer;
import com.blackice.bc1.core.AudioPlan;
import com.blackice.bc1.core.ExportSpan;
import com.blackice.bc1.core.OutputSpec;
import com.blackice.bc1.core.Resampler;
import com.blackice.bc1.editor.EditProject;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

/** Per-export checks of the private file. Never adjusts the project, preview clock or clip gains. */
public final class ExportSync {
    private final Context context;
    private final AtomicBoolean cancelled;
    private SyncEvidence evidence;
    private SyncEvidence.Measurement preflight;
    private String status = "";
    private long reviewMs = -1;

    public ExportSync(Context context, AtomicBoolean cancelled) {
        this.context = context.getApplicationContext();
        this.cancelled = cancelled;
    }
    public String status() { return status; }
    public long reviewMs() { return reviewMs; }

    SyncEvidence start(AudioPlan plan, ExportSpan span) {
        if (plan.segments.isEmpty()) return null;
        long[] edges = new long[2 * plan.segments.size()];
        int n = 0;
        for (AudioPlan.Segment segment : plan.segments) {
            edges[n++] = segment.timelineStartMs - span.startMs;
            edges[n++] = segment.timelineEndMs() - span.startMs;
        }
        evidence = new SyncEvidence(span.durationMs(), edges);
        return evidence;
    }

    private void check() {
        if (cancelled.get()) throw new CancellationException();
    }

    // Measure the same AAC packets before spending time rendering video. Flush packets
    // are private and retained only as far as the measured delay needs them.
    void preflight(AudioEncoder.Encoded audio) {
        if (evidence == null) return;
        File probe = null;
        try {
            check();
            if (evidence.firstIncompleteMs() >= 0) return;
            if (audio.file.getUsableSpace() < audio.file.length() + 4_194_304L) return;
            probe = File.createTempFile("bc1-export-sync-", ".mp4", audio.file.getParentFile());
            MediaMuxer mux = new MediaMuxer(probe.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            try {
                int track = mux.addTrack(audio.format);
                mux.start();
                int capacity = 1;
                for (long[] entry : audio.samples) capacity = Math.max(capacity, (int)entry[2]);
                ByteBuffer buffer = ByteBuffer.allocateDirect(capacity);
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                while (audio.hasNext()) {
                    check();
                    audio.read(buffer, info);
                    mux.writeSampleData(track, buffer, info);
                }
                mux.stop();
            } finally { mux.release(); }
            preflight = measure(probe, 0);
        } catch (CancellationException stop) {
            throw stop;
        } catch (Exception ex) {
            Log.w("BC1Export", "Audio preflight unavailable, retaining original timing");
        } finally {
            audio.rewind();
            if (probe != null) probe.delete();
            long frames = evidence.durationMs * SyncEvidence.PER_MS;
            if (preflight != null && preflight.correctable()) frames += preflight.lag;
            // ICE Lite encodes AAC-LC at 1024 PCM frames per access unit.
            int keep = (int)Math.min(audio.samples.size(), (frames + 1023) / 1024);
            audio.samples.subList(keep, audio.samples.size()).clear();
        }
    }

    /** Also inspect compatibility exports. Their mixer can differ, so provide review only. */
    public void checkCompatibility(EditProject project, ExportSpan span, File output) {
        try {
            AudioPlan plan = AudioPlan.of(project, false).range(span);
            if (start(plan, span) == null) return;
            for (SyncEvidence.Window window : evidence.windows) {
                check();
                try (AudioMixer mix = BcExporter.mixer(context, plan)) {
                    mix.seek(span.startMs + window.startMs);
                    int frames = window.reference.length / 2;
                    if (mix.render(window.reference, frames) != frames) throw new IOException("Short reference");
                    window.markComplete();
                }
            }
            verify(output);
        } catch (CancellationException stop) {
            throw stop;
        } catch (Exception ex) {
            review("Audio timing could not be checked", 0);
        }
    }

    private void review(String reason, long marker) {
        status = reason + ". Original timing kept.";
        reviewMs = marker;
    }

    private void reportVerified(String message, SyncEvidence.Measurement measurement) {
        reviewMs = measurement.uncertainMs;
        status = message + (reviewMs >= 0 ? " Some audible checkpoints could not be verified." : "");
    }

    void verify(File output) {
        if (evidence == null) return;
        File candidate = null;
        long marker = 0;
        try {
            check();
            long incomplete = evidence.firstIncompleteMs();
            if (incomplete >= 0) {
                review("Audio reference incomplete", incomplete);
                return;
            }
            boolean audible = false;
            for (SyncEvidence.Window window : evidence.windows) if (window.audible()) {
                audible = true;
                marker = window.atMs;
                break;
            }
            if (!audible) {
                status = "No distinct audio at the sampled points.";
                return;
            }
            long originUs = videoOrigin(output);
            SyncEvidence.Measurement before = measure(output, originUs);
            marker = before.markerMs;
            if (before.aligned()) {
                reportVerified("Audio matched at " + before.count + " checkpoints.", before);
                return;
            }
            // The private AAC pass and the completed MP4 must independently agree.
            if (!evidence.corroborates(preflight, before)
                    || originUs != 0 || output.getUsableSpace() < output.length() + 4_194_304L) {
                review("Check audio sync", marker);
                return;
            }
            candidate = File.createTempFile("bc1-export-review-", ".mp4", output.getParentFile());
            if (!AudioEditList.write(output, candidate, before.lag, evidence.durationMs, cancelled::get)
                    || videoOrigin(candidate) != originUs) {
                review("Could not verify the audio correction", marker);
                return;
            }
            SyncEvidence.Measurement after = measure(candidate, originUs);
            if (!after.verifiesCorrection(preflight, before)) {
                review("Could not verify the audio correction", marker);
                return;
            }
            check();
            // Sibling files on the same filesystem. A failed atomic move keeps the original.
            Files.move(candidate.toPath(), output.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            Log.i("BC1Export", "Audio correction verified on the saved copy: " + before.lag + " frames");
            reportVerified(String.format(Locale.US, "Corrected %.1f ms of audio delay and rechecked %d points.",
                    before.lag / (double)SyncEvidence.PER_MS, after.count), after);
        } catch (CancellationException stop) {
            throw stop;
        } catch (Exception ex) {
            review("Audio timing could not be verified", marker);
        } finally {
            if (candidate != null) candidate.delete();
        }
    }

    private static long videoOrigin(File file) throws IOException {
        MediaExtractor reader = new MediaExtractor();
        try {
            reader.setDataSource(file.getPath());
            for (int i = 0; i < reader.getTrackCount(); i++) {
                String mime = reader.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) {
                    reader.selectTrack(i);
                    if (reader.getSampleTime() >= 0) return reader.getSampleTime();
                }
            }
            throw new IOException("Missing video clock");
        } finally { reader.release(); }
    }

    private SyncEvidence.Measurement measure(File file, long videoUs) throws Exception {
        int[] lags = new int[evidence.windows.size()];
        Arrays.fill(lags, SyncMatcher.UNKNOWN);
        String uri = Uri.fromFile(file).toString();
        for (int i = 0; i < lags.length; i++) {
            check();
            SyncEvidence.Window window = evidence.windows.get(i);
            if (!window.audible()) continue;
            int margin = SyncEvidence.MARGIN;
            long fromUs = videoUs + window.startMs * 1000L - margin * 1000L / SyncEvidence.PER_MS;
            float[] actual = new float[window.reference.length + 4 * margin];
            int offset = (int)Math.max(0, Math.round(-fromUs * .048));
            try (AudioDecoderSource decoder = AudioDecoderSource.openWindow(context, uri, Math.max(0, fromUs))) {
                Resampler resampler = new Resampler(decoder, decoder.sampleRate(), OutputSpec.AUDIO_RATE, 1);
                // Clip the check to this export range. Padding retained internally
                // by the codec is never a timeline landmark.
                long remaining = (evidence.durationMs - window.startMs) * SyncEvidence.PER_MS + margin - offset;
                int needed = (int)Math.min(remaining, actual.length / 2 - offset);
                float[] read = new float[needed * 2];
                int got = resampler.read(read, needed);
                if (got + offset < window.reference.length / 2) continue;
                System.arraycopy(read,0,actual,2 * offset,2 * got);
                // Missing in-range samples are not deliberate boundary padding.
                // A partial waveform can correlate strongly even after premature EOF.
                // A decoder can also return synthetic silence for timestamp gaps.
                // Never treat that as independently decoded evidence, even if correlation is high.
                lags[i] = SyncMatcher.lagDecoded(window.reference, actual, margin, needed, got,
                        decoder.synthesizedFrames());
            }
        }
        Log.d("BC1Export", "Audio checkpoint offsets in 48 kHz frames (MIN_VALUE means ambiguous, MAX_VALUE means conflicting channels) "
                + Arrays.toString(lags));
        return evidence.assess(lags);
    }
}
