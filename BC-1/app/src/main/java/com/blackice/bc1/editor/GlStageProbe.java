package com.blackice.bc1.editor;

import android.opengl.GLES30;
import androidx.media3.common.util.GlUtil;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * QC-only readback of one centre pixel at named stages of the Media3 GL graph.
 * {@link #sink} is null outside instrumentation, so production frames do no
 * readback. A probe only records values; it never changes a frame or a result.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class GlStageProbe {
    public interface Sink {
        /** Presentation time of a frame worth reading back. */
        boolean wants(long timeUs);
        /** RGBA in 0..1, or null with a reason when the pixel could not be read. */
        void record(String stage, long timeUs, float[] rgba, String readback);
    }

    public static volatile Sink sink;

    private GlStageProbe() {}

    static boolean active(long timeUs) {
        Sink s = sink;
        return s != null && s.wants(timeUs);
    }

    /** Read the centre of the framebuffer the caller has bound (the stage output). */
    static void readBound(String stage, long timeUs, int width, int height) {
        Sink s = sink;
        if (s == null || width <= 0 || height <= 0) return;
        String[] how = new String[1];
        float[] rgba = readCentre(width, height, how);
        s.record(stage, timeUs, rgba, how[0]);
    }

    /** Read the centre of an input texture, then restore the caller's framebuffer. */
    static void readTexture(String stage, long timeUs, int texture, int width, int height) {
        Sink s = sink;
        if (s == null || width <= 0 || height <= 0) return;
        int[] previous = new int[1];
        GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING, previous, 0);
        int fbo = 0;
        try {
            fbo = GlUtil.createFboForTexture(texture);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo);
            String[] how = new String[1];
            float[] rgba = readCentre(width, height, how);
            s.record(stage, timeUs, rgba, how[0]);
        } catch (GlUtil.GlException | RuntimeException e) {
            s.record(stage, timeUs, null, "error " + e);
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, previous[0]);
            if (fbo != 0) {
                try { GlUtil.deleteFbo(fbo); } catch (GlUtil.GlException ignored) {}
            }
            while (GLES30.glGetError() != GLES30.GL_NO_ERROR) {}
        }
    }

    private static float[] readCentre(int width, int height, String[] how) {
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) {}
        int x = width / 2, y = height / 2;
        ByteBuffer bytes = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
        GLES30.glReadPixels(x, y, 1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, bytes);
        if (GLES30.glGetError() == GLES30.GL_NO_ERROR) {
            how[0] = "RGBA/UNSIGNED_BYTE";
            return new float[]{(bytes.get(0) & 255) / 255f, (bytes.get(1) & 255) / 255f,
                    (bytes.get(2) & 255) / 255f, (bytes.get(3) & 255) / 255f};
        }
        // Half-float targets (HDR intermediates) only allow a float readback.
        ByteBuffer floats = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
        GLES30.glReadPixels(x, y, 1, 1, GLES30.GL_RGBA, GLES30.GL_FLOAT, floats);
        int error = GLES30.glGetError();
        if (error == GLES30.GL_NO_ERROR) {
            how[0] = "RGBA/FLOAT";
            return new float[]{floats.getFloat(0), floats.getFloat(4), floats.getFloat(8), floats.getFloat(12)};
        }
        how[0] = "glReadPixels error 0x" + Integer.toHexString(error);
        return null;
    }
}
