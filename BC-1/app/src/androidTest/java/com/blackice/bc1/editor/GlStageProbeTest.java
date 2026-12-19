package com.blackice.bc1.editor;

import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES30;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real GLES3 regression: distinct read and draw FBOs must survive QC probes. */
public final class GlStageProbeTest {
    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLSurface surface = EGL14.EGL_NO_SURFACE;
    private final int[] textures = new int[3], fbos = new int[3];
    private float[] measured;
    private int calls;

    @Before public void setup() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        assertNotEquals(EGL14.EGL_NO_DISPLAY, display);
        int[] version = new int[2], count = new int[1];
        assertTrue(EGL14.eglInitialize(display, version, 0, version, 1));
        EGLConfig[] configs = new EGLConfig[1];
        assertTrue(EGL14.eglChooseConfig(display, new int[]{
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, 0x40,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE},
                0, configs, 0, 1, count, 0));
        assertTrue(count[0] > 0);
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE}, 0);
        surface = EGL14.eglCreatePbufferSurface(display, configs[0],
                new int[]{EGL14.EGL_WIDTH, 8, EGL14.EGL_HEIGHT, 8, EGL14.EGL_NONE}, 0);
        assertNotEquals(EGL14.EGL_NO_CONTEXT, context);
        assertNotEquals(EGL14.EGL_NO_SURFACE, surface);
        assertTrue(EGL14.eglMakeCurrent(display, surface, surface, context));
        GLES30.glGenTextures(3, textures, 0);
        GLES30.glGenFramebuffers(3, fbos, 0);
        for (int i = 0; i < 3; i++) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[i]);
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 8, 8, 0,
                    GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbos[i]);
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                    GLES30.GL_TEXTURE_2D, textures[i], 0);
            assertEquals(GLES30.GL_FRAMEBUFFER_COMPLETE,
                    GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER));
            GLES30.glClearColor(i == 0 ? 1 : 0, i == 1 ? 1 : 0, i == 2 ? 1 : 0, 1);
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
        }
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, fbos[0]);
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, fbos[1]);
        assertEquals(GLES30.GL_NO_ERROR, GLES30.glGetError());
        GlStageProbe.sink = new GlStageProbe.Sink() {
            @Override public boolean wants(long timeUs) { return true; }
            @Override public void record(String stage, long timeUs, float[] rgba, String readback) {
                calls++;
                measured = rgba;
            }
        };
    }

    @After public void cleanup() {
        GlStageProbe.sink = null;
        if (display != EGL14.EGL_NO_DISPLAY) {
            if (EGL14.eglGetCurrentContext().equals(context) && context != EGL14.EGL_NO_CONTEXT) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
                GLES30.glDeleteFramebuffers(3, fbos, 0);
                GLES30.glDeleteTextures(3, textures, 0);
            }
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface);
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
            EGL14.eglTerminate(display);
        }
    }

    @Test public void stageOutputReadsDrawTargetAndKeepsBothBindings() {
        GlStageProbe.readBound("output", 1000, 8, 8);
        assertEquals(1, calls);
        assertArrayEquals(new float[]{1, 0, 0, 1}, measured, 0.01f);
        assertBindings();
    }

    @Test public void inputTextureProbeKeepsBothBindings() {
        GlStageProbe.readTexture("input", 1000, textures[2], 8, 8);
        assertEquals(1, calls);
        assertArrayEquals(new float[]{0, 0, 1, 1}, measured, 0.01f);
        assertBindings();
    }

    private void assertBindings() {
        int[] actual = new int[1];
        GLES30.glGetIntegerv(GLES30.GL_DRAW_FRAMEBUFFER_BINDING, actual, 0);
        assertEquals(fbos[0], actual[0]);
        GLES30.glGetIntegerv(GLES30.GL_READ_FRAMEBUFFER_BINDING, actual, 0);
        assertEquals(fbos[1], actual[0]);
        assertEquals(GLES30.GL_NO_ERROR, GLES30.glGetError());
    }
}
