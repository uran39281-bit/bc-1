package com.blackice.bc1.engine;

import android.graphics.SurfaceTexture;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.engine.bc.LivePreview;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class LivePreviewSurfaceTest {
    private static final class Texture extends SurfaceTexture {
        final AtomicInteger releases = new AtomicInteger();
        final CountDownLatch released = new CountDownLatch(1);
        Texture() { super(false); setDefaultBufferSize(32, 32); }
        @Override public void release() {
            releases.incrementAndGet();
            super.release();
            released.countDown();
        }
    }

    private static LivePreview preview() {
        return new LivePreview(InstrumentationRegistry.getInstrumentation().getTargetContext());
    }

    private static void showFrame(LivePreview live) throws InterruptedException {
        CountDownLatch presented = new CountDownLatch(1);
        live.setFrameListener((time, ms) -> presented.countDown());
        live.request(new EditProject(), 0);
        boolean done = presented.await(5, TimeUnit.SECONDS);
        assertTrue(live.debug(), done);
        assertNull(live.lastError());
    }

    @Test public void viewRetainsItsTextureAcrossPreviewShutdown() throws Exception {
        LivePreview live = preview();
        Texture texture = new Texture();
        try {
            live.onSurfaceTextureAvailable(texture, 32, 32);
            showFrame(live);
        } finally { live.release(); }
        assertFalse(texture.isReleased());
        assertFalse(live.onSurfaceTextureDestroyed(texture));
        assertEquals(1, texture.releases.get());
    }

    @Test public void lateDestructionOfOldWindowLeavesReplacementAttached() throws Exception {
        LivePreview live = preview();
        Texture first = new Texture(), next = new Texture();
        try {
            live.onSurfaceTextureAvailable(first, 32, 32);
            live.onSurfaceTextureAvailable(next, 32, 32);
            showFrame(live);
            assertFalse(first.isReleased());
            assertFalse(live.onSurfaceTextureDestroyed(first));
            assertTrue(first.released.await(5, TimeUnit.SECONDS));
            assertEquals(1, first.releases.get());
            assertFalse(next.isReleased());
            assertTrue(live.debug(), live.debug().contains("window=true"));
            assertFalse(live.onSurfaceTextureDestroyed(next));
        } finally { live.release(); }
        assertEquals(1, next.releases.get());
    }

    @Test public void interruptedShutdownDefersReleaseUntilGlFinishes() throws Exception {
        LivePreview live = preview();
        Texture texture = new Texture();
        CountDownLatch inFrame = new CountDownLatch(1), resume = new CountDownLatch(1);
        live.setFrameListener((time, ms) -> {
            inFrame.countDown();
            try { resume.await(10, TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
        try {
            live.onSurfaceTextureAvailable(texture, 32, 32);
            live.request(new EditProject(), 0);
            assertTrue(inFrame.await(5, TimeUnit.SECONDS));
            assertNull(live.lastError());
            Thread.currentThread().interrupt(); // exit the bounded wait while GL is still busy
            try { live.release(); }
            finally { Thread.interrupted(); }
            assertFalse(live.onSurfaceTextureDestroyed(texture));
            assertFalse(texture.isReleased());
        } finally { resume.countDown(); live.release(); }
        assertTrue(texture.released.await(5, TimeUnit.SECONDS));
        assertEquals(1, texture.releases.get());
    }
}
