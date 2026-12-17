package com.blackice.bc1;

import android.graphics.Bitmap;
import android.view.PixelCopy;
import android.view.View;
import java.util.function.Consumer;

/** Capture only actual picture pixels, without editor controls, guides or the dimmed dialog backdrop. */
final class SampleFrame {
    private SampleFrame() { }

    /** Receives a private bounded-size bitmap or null on the main thread. */
    public static void capture(EditorActivity a, int maxEdge, Consumer<Bitmap> result) {
        a.pausePlayback();
        boolean live = a.liveView != null && a.liveView.isShown() && a.liveView.isAvailable();
        View picture = live ? a.liveView : a.surface;
        if (picture == null || !picture.isShown() || picture.getWidth() <= 0 || picture.getHeight() <= 0) {
            result.accept(null);
            return;
        }
        int w = picture.getWidth(), h = picture.getHeight();
        float ratio = Math.min(1f, Math.max(1, maxEdge) / (float) Math.max(w, h));
        int width = Math.max(1, Math.round(w * ratio)), height = Math.max(1, Math.round(h * ratio));
        Bitmap image;
        try {
            if (live) {
                image = a.liveView.getBitmap(width, height);
            } else {
                Bitmap destination = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                PixelCopy.request(a.surface, destination, status -> {
                    if (status != PixelCopy.SUCCESS || a.isDestroyed() || a.isFinishing()) {
                        destination.recycle();
                        result.accept(null);
                    } else result.accept(destination);
                }, a.main);
                return;
            }
        } catch (RuntimeException | OutOfMemoryError failure) {
            image = null;
        }
        result.accept(image);
    }
}
