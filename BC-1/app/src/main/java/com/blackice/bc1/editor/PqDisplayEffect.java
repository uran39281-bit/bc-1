package com.blackice.bc1.editor;

import android.content.Context;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.opengl.GLES30;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;
import java.io.IOException;

/** An explicit PQ conversion for software AV1 decoding when external YUV sampling is absent. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class PqDisplayEffect implements GlEffect {
    // Limit the workaround to the decoder family that rejects Android's
    // color-transfer-request. Never apply it to HLG, SDR or a mixed project.
    static boolean supportedInput(Context context, EditProject project) {
        if (android.os.Build.VERSION.SDK_INT < 31 || project.clips.size() != 1) return false;
        EditProject.Clip clip = project.clips.get(0);
        if (clip.audioOnly || clip.image || EditProject.audioTrack(clip.track)) return false;
        MediaExtractor reader = new MediaExtractor();
        try {
            reader.setDataSource(context, Uri.parse(clip.uri), null);
            for (int i = 0; i < reader.getTrackCount(); i++) {
                MediaFormat f = reader.getTrackFormat(i);
                if (!"video/av01".equals(f.getString(MediaFormat.KEY_MIME))) continue;
                if (!f.containsKey(MediaFormat.KEY_COLOR_STANDARD)
                        || f.getInteger(MediaFormat.KEY_COLOR_STANDARD) != MediaFormat.COLOR_STANDARD_BT2020
                        || !f.containsKey(MediaFormat.KEY_COLOR_TRANSFER)
                        || f.getInteger(MediaFormat.KEY_COLOR_TRANSFER) != MediaFormat.COLOR_TRANSFER_ST2084
                        || !f.containsKey(MediaFormat.KEY_COLOR_RANGE)
                        || f.getInteger(MediaFormat.KEY_COLOR_RANGE) != MediaFormat.COLOR_RANGE_LIMITED) return false;
                MediaFormat query = MediaFormat.createVideoFormat("video/av01",
                        f.getInteger(MediaFormat.KEY_WIDTH), f.getInteger(MediaFormat.KEY_HEIGHT));
                query.setInteger(MediaFormat.KEY_PROFILE,
                        android.media.MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10);
                String decoder = new MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(query);
                return decoder != null && decoder.startsWith("c2.android.av1");
            }
        } catch (IOException | RuntimeException ignored) {
            // A failed capability probe must retain the standard HDR path.
        } finally { reader.release(); }
        return false;
    }

    @Override public GlShaderProgram toGlShaderProgram(Context context, boolean useHdr)
            throws VideoFrameProcessingException {
        if (useHdr) throw new VideoFrameProcessingException(
                new IllegalStateException("PQ conversion needs unmodified input code values"));
        return new Program(context);
    }

    private static final class Program extends BaseGlShaderProgram {
        private final GlProgram program;
        private int width, height;
        Program(Context context) throws VideoFrameProcessingException {
            super(false, 1);
            try {
                program = new GlProgram(context, "shaders/video.vert", "shaders/pq-display.frag");
                program.setBufferAttribute("aPosition", GlUtil.getNormalizedCoordinateBounds(), 4);
            } catch (IOException | GlUtil.GlException e) { throw new VideoFrameProcessingException(e); }
        }
        @Override public Size configure(int w, int h) { width = w; height = h; return new Size(w, h); }
        @Override public void drawFrame(int texture, long timeUs) throws VideoFrameProcessingException {
            boolean probe = GlStageProbe.active(timeUs);
            // QC only: the code values Media3 hands over, and this shader's result.
            if (probe) GlStageProbe.readTexture("pq-input", timeUs, texture, width, height);
            try {
                program.use();
                program.setSamplerTexIdUniform("uInput", texture, 0);
                program.bindAttributesAndUniforms();
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
                GlUtil.checkGlError();
                if (probe) GlStageProbe.readBound("pq-output", timeUs, width, height);
            } catch (GlUtil.GlException e) { throw new VideoFrameProcessingException(e, timeUs); }
        }
        @Override public void release() throws VideoFrameProcessingException {
            super.release();
            try { program.delete(); }
            catch (GlUtil.GlException e) { throw new VideoFrameProcessingException(e); }
        }
    }
}
