package com.blackice.bc1.editor;

import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES30;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.view.Surface;
import androidx.media3.common.C;
import androidx.media3.common.util.GlUtil;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Converts a single 10-bit PQ clip to an SDR H.264 intermediate for targets
 * where Media3 can only read it through forced-SDR platform YUV sampling (no
 * EXT_YUV_target; PqDisplayEffect route). Run 381 measured that sampling
 * expanding R and B to limited range but leaving G raw, tinting every HDR
 * Play and export. Here the decoder output is read as P010 bytes and converted
 * by our own shader (hdr-p010-sample.glsl spliced into pq-display.frag), so no
 * platform YUV sampling is involved. Play and export then use the intermediate
 * as an ordinary SDR source. The original audio track is copied unchanged.
 *
 * If conversion fails the project keeps the previous route: the caller logs it
 * and nothing is substituted.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class HdrSdrIntermediate {
    private static final String TAG = "BC1Hdr";
    private static final String DIRECTORY = "bc1-hdr-sdr-v3";
    private static final long TIMEOUT_US = 10_000;

    private HdrSdrIntermediate() {}

    /** Whether this project takes the PQ route this class replaces. Probes media: not on the UI thread. */
    public static boolean applies(Context context, EditProject project) {
        return Build.VERSION.SDK_INT >= 33 && CompositionFactory.softwarePqRoute(context, project);
    }

    /** The finished intermediate for the project's clip, or null. Only stats files. */
    static File ready(Context context, EditProject project) {
        if (project.clips.size() != 1) return null;
        File f = target(context, project.clips.get(0).uri);
        return f != null && f.isFile() && f.length() > 0 ? f : null;
    }

    /** A copy of the project reading its clip from the ready intermediate, or the project itself. */
    static EditProject substitute(Context context, EditProject project) {
        File f = ready(context, project);
        if (f == null) return project;
        EditProject copy = ProjectStore.snapshot(project);
        copy.clips.get(0).uri = Uri.fromFile(f).toString();
        return copy;
    }

    /**
     * Positive validation for the ICE Lite recovery path. Unlike generic HDR
     * detection, an unreadable track or unknown transfer is not evidence of SDR.
     * Called on the recovery worker with the substituted snapshot.
     */
    static boolean verifiedSdr(Context context, EditProject project) {
        if (project.clips.size() != 1) return false;
        MediaExtractor probe = new MediaExtractor();
        try {
            probe.setDataSource(context, Uri.parse(project.clips.get(0).uri), null);
            for (int i = 0; i < probe.getTrackCount(); i++) {
                MediaFormat format = probe.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("video/")) continue;
                if (!MediaFormat.MIMETYPE_VIDEO_AVC.equals(mime)
                        || !format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)
                        || format.getInteger(MediaFormat.KEY_COLOR_TRANSFER) != MediaFormat.COLOR_TRANSFER_SDR_VIDEO
                        || (format.containsKey(MediaFormat.KEY_COLOR_STANDARD)
                            && format.getInteger(MediaFormat.KEY_COLOR_STANDARD) != MediaFormat.COLOR_STANDARD_BT709)
                        || (format.containsKey(MediaFormat.KEY_COLOR_RANGE)
                            && format.getInteger(MediaFormat.KEY_COLOR_RANGE) != MediaFormat.COLOR_RANGE_LIMITED))
                    return false;
                probe.selectTrack(i);
                return probe.getSampleTime() >= 0;
            }
        } catch (Exception unreadable) {
            Log.w(TAG, "Could not validate SDR recovery intermediate", unreadable);
        } finally { probe.release(); }
        return false;
    }

    /**
     * Cheap check for UI-thread callers: whether {@link #prepare} should be tried on a
     * worker before building. The preview request owns its retry guard; a cancelled
     * or failed request must not suppress conversion for a replacement.
     */
    public static boolean needsAttempt(Context context, EditProject project) {
        if (Build.VERSION.SDK_INT < 33 || project.clips.size() != 1) return false;
        EditProject.Clip clip = project.clips.get(0);
        if (clip.image || clip.audioOnly || EditProject.audioTrack(clip.track)) return false;
        return ready(context, project) == null && com.blackice.bc1.engine.bc.HdrCheck.anyHdr(context, project);
    }

    /**
     * Blocking. Creates the intermediate if this project needs one. Returns true when
     * one is ready. Never throws for a conversion failure: the old route remains.
     */
    public static boolean prepare(Context context, EditProject project, AtomicBoolean cancel) {
        try {
            if (!applies(context, project)) return false;
            if (ready(context, project) != null) return true;
            String uri = project.clips.get(0).uri;
            File out = target(context, uri);
            if (out == null) return false;
            File partial = new File(out.getParentFile(), out.getName() + "." + java.util.UUID.randomUUID() + ".part");
            try {
                long started = System.nanoTime();
                int frames = convert(context, Uri.parse(uri), partial, cancel);
                if (!partial.renameTo(out)) throw new IOException("Could not save HDR intermediate");
                Log.i(TAG, "HDR intermediate " + out.getName() + " frames=" + frames + " ms="
                        + (System.nanoTime() - started) / 1_000_000);
                return true;
            } finally {
                if (partial.exists()) partial.delete();
            }
        } catch (CancellationException e) {
            return false;
        } catch (Throwable e) {
            Log.e(TAG, "HDR intermediate failed; keeping the previous HDR route", e);
            return false;
        }
    }

    private static File target(Context context, String uri) {
        try {
            long size = -1, modified = 0;
            Uri parsed = Uri.parse(uri);
            if ("file".equals(parsed.getScheme()) && parsed.getPath() != null) {
                File f = new File(parsed.getPath());
                size = f.length(); modified = f.lastModified();
            } else {
                try (ParcelFileDescriptor fd = context.getContentResolver().openFileDescriptor(parsed, "r")) {
                    if (fd != null) size = fd.getStatSize();
                }
            }
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((uri + "|" + size + "|" + modified).getBytes(StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder();
            for (int i = 0; i < 12; i++) name.append(String.format(Locale.ROOT, "%02x", digest[i] & 255));
            File dir = new File(context.getCacheDir(), DIRECTORY);
            if (!dir.isDirectory() && !dir.mkdirs()) return null;
            return new File(dir, name + ".mp4");
        } catch (Exception e) {
            return null;
        }
    }

    private static String readAsset(Context context, String path) throws IOException {
        try (InputStream in = context.getAssets().open(path)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static void check(AtomicBoolean cancel) {
        if (cancel != null && cancel.get()) throw new CancellationException();
    }

    private static int convert(Context context, Uri source, File output, AtomicBoolean cancel) throws Exception {
        MediaExtractor video = new MediaExtractor();
        MediaExtractor audio = new MediaExtractor();
        MediaCodec decoder = null, encoder = null;
        MediaMuxer muxer = null;
        Surface input = null;
        EGLDisplay display = null;
        EGLContext eglContext = null;
        EGLSurface eglSurface = null;
        Gl gl = null;
        boolean muxing = false;
        try {
            video.setDataSource(context, source, null);
            int videoTrack = -1, audioTrack = -1;
            MediaFormat videoFormat = null, audioFormat = null;
            for (int i = 0; i < video.getTrackCount(); i++) {
                MediaFormat f = video.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime == null) continue;
                if (videoTrack < 0 && mime.startsWith("video/")) { videoTrack = i; videoFormat = f; }
                else if (audioTrack < 0 && mime.startsWith("audio/")) { audioTrack = i; audioFormat = f; }
            }
            if (videoFormat == null) throw new IOException("No video track");
            video.selectTrack(videoTrack);
            int width = videoFormat.getInteger(MediaFormat.KEY_WIDTH);
            int height = videoFormat.getInteger(MediaFormat.KEY_HEIGHT);
            if ((width | height) % 2 != 0) throw new IOException("Odd HDR frame size " + width + "x" + height);
            int rate = videoFormat.containsKey(MediaFormat.KEY_FRAME_RATE)
                    ? Math.max(1, Math.round(frameRate(videoFormat))) : 30;
            int rotation = videoFormat.containsKey(MediaFormat.KEY_ROTATION)
                    ? videoFormat.getInteger(MediaFormat.KEY_ROTATION) : 0;

            String mime = videoFormat.getString(MediaFormat.KEY_MIME);
            int profile = videoFormat.containsKey(MediaFormat.KEY_PROFILE)
                    ? videoFormat.getInteger(MediaFormat.KEY_PROFILE) : -1;
            MediaCodecList codecs = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
            String decoderName = HdrDecoderSelection.find(mime, profile, candidate -> {
                MediaFormat query = MediaFormat.createVideoFormat(mime, width, height);
                if (candidate >= 0) query.setInteger(MediaFormat.KEY_PROFILE, candidate);
                return codecs.findDecoderForFormat(query);
            });
            if (decoderName == null) throw new IOException("No decoder for " + mime + " " + width + "x" + height
                    + " profile=" + profile);
            videoFormat.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUVP010);
            decoder = MediaCodec.createByCodecName(decoderName);
            decoder.configure(videoFormat, null, null, 0);

            MediaFormat encode = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
            encode.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            // Near-transparent quality: this file is an input to Play and export, not a deliverable.
            long bits = Math.min(80_000_000L, Math.max(8_000_000L, (long) width * height * rate / 2));
            encode.setInteger(MediaFormat.KEY_BIT_RATE, (int) bits);
            encode.setInteger(MediaFormat.KEY_FRAME_RATE, rate);
            encode.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            encode.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709);
            encode.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
            encode.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
            String encoderName = codecs.findEncoderForFormat(encode);
            if (encoderName == null) {
                // Some encoders reject color keys in the capability query only.
                MediaFormat plain = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
                plain.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
                plain.setInteger(MediaFormat.KEY_BIT_RATE, (int) bits);
                plain.setInteger(MediaFormat.KEY_FRAME_RATE, rate);
                encoderName = codecs.findEncoderForFormat(plain);
            }
            if (encoderName == null) throw new IOException("No H.264 surface encoder for " + width + "x" + height);
            encoder = MediaCodec.createByCodecName(encoderName);
            encoder.configure(encode, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            input = encoder.createInputSurface();

            display = GlUtil.getDefaultEglDisplay();
            eglContext = GlUtil.createEglContext(EGL14.EGL_NO_CONTEXT, display, 3, GlUtil.EGL_CONFIG_ATTRIBUTES_RGBA_8888);
            eglSurface = GlUtil.createEglSurface(display, input, C.COLOR_TRANSFER_SDR, true);
            GlUtil.focusEglSurface(display, eglContext, eglSurface, width, height);
            gl = new Gl(readAsset(context, "shaders/video.vert"),
                    HdrSdrShader.fragment(readAsset(context, "shaders/pq-display.frag"),
                            readAsset(context, "shaders/hdr-p010-sample.glsl")));

            muxer = new MediaMuxer(output.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            if (rotation != 0) muxer.setOrientationHint(rotation);
            decoder.start();
            encoder.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            MediaCodec.BufferInfo encoded = new MediaCodec.BufferInfo();
            int[] tracks = {-1, -1};
            boolean inputDone = false, decoded = false, encodedDone = false;
            int frames = 0, encodedFrames = 0;
            HdrTimestampLedger timestamps = new HdrTimestampLedger();
            short[] luma = new short[0], chroma = new short[0];
            while (!encodedDone) {
                check(cancel);
                if (!inputDone) {
                    int in = decoder.dequeueInputBuffer(TIMEOUT_US);
                    if (in >= 0) {
                        ByteBuffer data = HdrFrameIntegrity.requireInput(decoder.getInputBuffer(in));
                        int size = video.readSampleData(data, 0);
                        if (size < 0) {
                            decoder.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            decoder.queueInputBuffer(in, 0, size, video.getSampleTime(), 0);
                            video.advance();
                        }
                    }
                }
                if (!decoded) {
                    int out = decoder.dequeueOutputBuffer(info, TIMEOUT_US);
                    if (out >= 0) {
                        try {
                            if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                                    && (info.size > 0 || (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0)) {
                                Image image = decoder.getOutputImage(out);
                                if (HdrFrameIntegrity.useImage(info.size, image != null)) {
                                    try {
                                        if (image.getFormat() != ImageFormat.YCBCR_P010)
                                            throw new IOException("Decoder output is not P010: " + image.getFormat());
                                        Rect crop = image.getCropRect();
                                        int w = crop.width(), h = crop.height();
                                        if (w != width || h != height || ((crop.left | crop.top) & 1) != 0)
                                            throw new IOException("Unexpected P010 crop " + crop + " for " + width + "x" + height);
                                        Image.Plane[] planes = image.getPlanes();
                                        if (planes.length != 3) throw new IOException("P010 planes " + planes.length);
                                        if (luma.length != w * h) { luma = new short[w * h]; chroma = new short[w * h / 2]; }
                                        P010Unpack.plane(planes[0].getBuffer(), planes[0].getRowStride(), planes[0].getPixelStride(),
                                                crop.left, crop.top, w, h, luma, 0, 1);
                                        P010Unpack.plane(planes[1].getBuffer(), planes[1].getRowStride(), planes[1].getPixelStride(),
                                                crop.left / 2, crop.top / 2, w / 2, h / 2, chroma, 0, 2);
                                        P010Unpack.plane(planes[2].getBuffer(), planes[2].getRowStride(), planes[2].getPixelStride(),
                                                crop.left / 2, crop.top / 2, w / 2, h / 2, chroma, 1, 2);
                                    } finally { image.close(); }
                                    boolean full = decoder.getOutputFormat(out).containsKey(MediaFormat.KEY_COLOR_RANGE)
                                            && decoder.getOutputFormat(out).getInteger(MediaFormat.KEY_COLOR_RANGE)
                                                    == MediaFormat.COLOR_RANGE_FULL;
                                    gl.draw(luma, chroma, width, height, full);
                                    HdrFrameIntegrity.requireTimestamp(EGLExt.eglPresentationTimeANDROID(
                                            display, eglSurface, info.presentationTimeUs * 1000), info.presentationTimeUs);
                                    if (!EGL14.eglSwapBuffers(display, eglSurface))
                                        throw new IOException("eglSwapBuffers failed 0x" + Integer.toHexString(EGL14.eglGetError()));
                                    timestamps.submitted(info.presentationTimeUs);
                                    frames++;
                                }
                            }
                        } finally { decoder.releaseOutputBuffer(out, false); }
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            encoder.signalEndOfInputStream();
                            decoded = true;
                        }
                    }
                }
                // Drain the encoder after every step so the input surface never stalls.
                while (true) {
                    int out = encoder.dequeueOutputBuffer(encoded, decoded ? TIMEOUT_US : 0);
                    if (out == MediaCodec.INFO_TRY_AGAIN_LATER) break;
                    if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (muxing) throw new IOException("Encoder format changed twice");
                        tracks[0] = muxer.addTrack(encoder.getOutputFormat());
                        if (audioFormat != null) tracks[1] = muxer.addTrack(audioFormat);
                        muxer.start();
                        muxing = true;
                        continue;
                    }
                    if (out < 0) continue;
                    try {
                        if ((encoded.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) encoded.size = 0;
                        if (encoded.size > 0) {
                            if (!muxing) throw new IOException("Encoded frame before format");
                            ByteBuffer data = encoder.getOutputBuffer(out);
                            data.position(encoded.offset).limit(encoded.offset + encoded.size);
                            timestamps.encoded(encoded.presentationTimeUs);
                            muxer.writeSampleData(tracks[0], data, encoded);
                            encodedFrames++;
                        }
                    } finally { encoder.releaseOutputBuffer(out, false); }
                    if ((encoded.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) { encodedDone = true; break; }
                }
            }
            if (!muxing) throw new IOException("No HDR frames converted");
            HdrFrameIntegrity.complete(frames, encodedFrames);
            timestamps.complete();
            if (audioFormat != null) copyAudio(context, source, audio, audioTrack, audioFormat, muxer, tracks[1], cancel);
            muxer.stop();
            muxing = false;
            return frames;
        } finally {
            if (gl != null) try { gl.release(); } catch (Exception ignored) {}
            if (display != null) try { GlUtil.destroyEglContext(display, eglContext); } catch (Exception ignored) {}
            if (eglSurface != null && display != null) EGL14.eglDestroySurface(display, eglSurface);
            if (input != null) input.release();
            if (encoder != null) try { encoder.stop(); } catch (Exception ignored) {} finally { encoder.release(); }
            if (decoder != null) try { decoder.stop(); } catch (Exception ignored) {} finally { decoder.release(); }
            if (muxer != null) try { if (muxing) muxer.stop(); } catch (Exception ignored) {} finally { muxer.release(); }
            video.release();
            audio.release();
        }
    }

    private static float frameRate(MediaFormat f) {
        try { return f.getFloat(MediaFormat.KEY_FRAME_RATE); }
        catch (ClassCastException e) { return f.getInteger(MediaFormat.KEY_FRAME_RATE); }
    }

    private static void copyAudio(Context context, Uri source, MediaExtractor audio, int track, MediaFormat format,
                                  MediaMuxer muxer, int muxerTrack, AtomicBoolean cancel) throws IOException {
        audio.setDataSource(context, source, null);
        audio.selectTrack(track);
        int capacity = format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)
                ? Math.max(format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE), 64 * 1024) : 1024 * 1024;
        ByteBuffer buffer = ByteBuffer.allocateDirect(capacity);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            check(cancel);
            buffer.clear();
            int size = audio.readSampleData(buffer, 0);
            if (size < 0) break;
            info.set(0, size, audio.getSampleTime(),
                    (audio.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
            muxer.writeSampleData(muxerTrack, buffer, info);
            audio.advance();
        }
    }

    /** Minimal GLES3 program with two integer textures; Media3's GlProgram binds float samplers only. */
    private static final class Gl {
        private final int program, luma, chroma, vbo;
        private final int position, lumaUnit, chromaUnit, fullRange;
        private int lumaW = -1, lumaH = -1;

        Gl(String vertex, String fragment) throws IOException {
            int vs = compile(GLES30.GL_VERTEX_SHADER, vertex), fs = compile(GLES30.GL_FRAGMENT_SHADER, fragment);
            program = GLES30.glCreateProgram();
            GLES30.glAttachShader(program, vs);
            GLES30.glAttachShader(program, fs);
            GLES30.glLinkProgram(program);
            GLES30.glDeleteShader(vs);
            GLES30.glDeleteShader(fs);
            int[] ok = new int[1];
            GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, ok, 0);
            if (ok[0] == 0) throw new IOException("HDR intermediate link: " + GLES30.glGetProgramInfoLog(program));
            position = GLES30.glGetAttribLocation(program, "aPosition");
            lumaUnit = GLES30.glGetUniformLocation(program, "uLuma");
            chromaUnit = GLES30.glGetUniformLocation(program, "uChroma");
            fullRange = GLES30.glGetUniformLocation(program, "uFullRange");
            int[] ids = new int[2];
            GLES30.glGenTextures(2, ids, 0);
            luma = ids[0]; chroma = ids[1];
            for (int id : ids) {
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
            }
            float[] quad = GlUtil.getNormalizedCoordinateBounds();
            FloatBuffer vertices = ByteBuffer.allocateDirect(quad.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            vertices.put(quad).position(0);
            int[] buffers = new int[1];
            GLES30.glGenBuffers(1, buffers, 0);
            vbo = buffers[0];
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.length * 4, vertices, GLES30.GL_STATIC_DRAW);
            checkGl("HDR intermediate setup");
        }

        private static int compile(int type, String source) throws IOException {
            int shader = GLES30.glCreateShader(type);
            GLES30.glShaderSource(shader, source);
            GLES30.glCompileShader(shader);
            int[] ok = new int[1];
            GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, ok, 0);
            if (ok[0] == 0) throw new IOException("HDR intermediate shader: " + GLES30.glGetShaderInfoLog(shader));
            return shader;
        }

        void draw(short[] y, short[] uv, int width, int height, boolean full) throws IOException {
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 2);
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, luma);
            ShortBuffer yData = ShortBuffer.wrap(y), uvData = ShortBuffer.wrap(uv);
            if (width != lumaW || height != lumaH) {
                GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R16UI, width, height, 0,
                        GLES30.GL_RED_INTEGER, GLES30.GL_UNSIGNED_SHORT, yData);
            } else {
                GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, width, height,
                        GLES30.GL_RED_INTEGER, GLES30.GL_UNSIGNED_SHORT, yData);
            }
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, chroma);
            if (width != lumaW || height != lumaH) {
                GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RG16UI, width / 2, height / 2, 0,
                        GLES30.GL_RG_INTEGER, GLES30.GL_UNSIGNED_SHORT, uvData);
            } else {
                GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, width / 2, height / 2,
                        GLES30.GL_RG_INTEGER, GLES30.GL_UNSIGNED_SHORT, uvData);
            }
            lumaW = width; lumaH = height;
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glUseProgram(program);
            GLES30.glUniform1i(lumaUnit, 1);
            GLES30.glUniform1i(chromaUnit, 2);
            GLES30.glUniform1i(fullRange, full ? 1 : 0);
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
            GLES30.glEnableVertexAttribArray(position);
            GLES30.glVertexAttribPointer(position, 4, GLES30.GL_FLOAT, false, 0, 0);
            GLES30.glViewport(0, 0, width, height);
            GLES30.glDisable(GLES30.GL_BLEND);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
            checkGl("HDR intermediate draw");
        }

        void release() {
            GLES30.glDeleteProgram(program);
            GLES30.glDeleteTextures(2, new int[]{luma, chroma}, 0);
            GLES30.glDeleteBuffers(1, new int[]{vbo}, 0);
        }

        private static void checkGl(String what) throws IOException {
            int error = GLES30.glGetError();
            if (error != GLES30.GL_NO_ERROR) throw new IOException(what + " GL error 0x" + Integer.toHexString(error));
        }
    }
}
