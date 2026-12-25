package com.blackice.bc1;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Movie;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.LruCache;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import com.blackice.bc1.core.EffectCatalog;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Small, pre-rendered effect demonstrations. One catalog owns one decoder worker and one clock;
 * the timeline's decoders and GL context are never involved. GIFs are decoded off the UI thread,
 * only visible cards keep Movies, and closing/rebuilding the catalog releases the entire owner.
 */
@SuppressWarnings("deprecation") // Movie keeps the same small GIF path on every supported API (26+).
final class EffectPreviewPlayer implements AutoCloseable {
    static final int WIDTH = 192, HEIGHT = 108, MAX_ANIMATED = 6;
    static final int POSTER_BUDGET_BYTES = 1024 * 1024;
    private static final long FRAME_INTERVAL_MS = 84; // GIFs are authored at 12 fps.
    private final AssetManager assets;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor decoder = new ThreadPoolExecutor(1, 1, 0L,
            TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(), work -> {
        Thread thread = new Thread(work, "effect-preview-decoder");
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private final LruCache<Integer, Bitmap> posters = new LruCache<Integer, Bitmap>(POSTER_BUDGET_BYTES) {
        @Override protected int sizeOf(Integer key, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };
    private final LinkedHashSet<Preview> views = new LinkedHashSet<>();
    private final Rect visibleRect = new Rect();
    private View viewport;
    private ViewTreeObserver observer;
    private boolean enabled, refreshPosted, tickPosted;
    private volatile boolean closed, trimmed;
    private final ViewTreeObserver.OnScrollChangedListener scrolling = this::visibilityChanged;
    private final ViewTreeObserver.OnGlobalLayoutListener layout = this::visibilityChanged;
    private final View.OnAttachStateChangeListener viewportAttachment = new View.OnAttachStateChangeListener() {
        @Override public void onViewAttachedToWindow(View view) {
            if (closed || view != viewport) return;
            observeViewport();
            visibilityChanged();
        }
        @Override public void onViewDetachedFromWindow(View view) {
            if (view != viewport) return;
            detachTreeObserver();
            for (Preview preview : new ArrayList<>(views)) preview.show(false, false);
            main.removeCallbacks(tick); tickPosted = false;
        }
    };
    private final Runnable refresh = () -> { refreshPosted = false; updateVisibility(); };
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            tickPosted = false;
            if (closed || trimmed || !enabled) return;
            boolean again = false;
            for (Preview view : new ArrayList<>(views)) {
                if (view.movie == null) continue;
                if (!visible(view)) { view.show(false, false); continue; }
                view.invalidate();
                again = true;
            }
            if (again) scheduleTick();
        }
    };

    EffectPreviewPlayer(Context context) { assets = context.getApplicationContext().getAssets(); }

    static String asset(int id, String extension) {
        if (!EffectCatalog.valid(id) || id == 0) throw new IllegalArgumentException("Effect has no preview: " + id);
        return String.format(Locale.ROOT, "effect-previews/effect-%03d.%s", id, extension);
    }

    void setViewport(View value) {
        if (closed) return;
        detachObserver();
        viewport = value;
        if (value != null) {
            value.addOnAttachStateChangeListener(viewportAttachment);
            observeViewport();
        }
        visibilityChanged();
    }

    void setEnabled(boolean value) {
        if (closed) return;
        enabled = value;
        if (!value) {
            main.removeCallbacks(tick);
            tickPosted = false;
            for (Preview view : new ArrayList<>(views)) view.show(false, false);
        }
        if (value) visibilityChanged();
        else refreshSoon();
    }

    Preview create(Context context, int effectId) { return new Preview(context, effectId); }

    private void attach(Preview view) { if (!closed) { views.add(view); visibilityChanged(); } }
    private void detach(Preview view) {
        views.remove(view); view.show(false, false);
        if (activeCount() == 0) { main.removeCallbacks(tick); tickPosted = false; }
        refreshSoon();
    }

    private void visibilityChanged() {
        if (closed) return;
        trimmed = false;
        refreshSoon();
    }

    void refreshSoon() {
        if (closed || trimmed || refreshPosted) return;
        refreshPosted = true;
        main.post(refresh);
    }

    private boolean visible(Preview view) {
        return !trimmed && enabled && viewport != null && viewport.hasWindowFocus() && view.isAttachedToWindow()
                && view.isShown() && view.getAlpha() > 0 && view.getWidth() > 0 && view.getHeight() > 0
                && view.getGlobalVisibleRect(visibleRect) && !visibleRect.isEmpty();
    }

    private void updateVisibility() {
        if (closed || trimmed) return;
        int animated = 0;
        boolean motion = ValueAnimator.areAnimatorsEnabled();
        for (Preview view : new ArrayList<>(views)) {
            boolean shown = visible(view);
            boolean animate = shown && motion && !view.reducedMotion && animated < MAX_ANIMATED;
            if (animate) animated++;
            view.show(shown, animate);
        }
        if (activeCount() == 0) { main.removeCallbacks(tick); tickPosted = false; }
        decoder.purge();
    }

    private void scheduleTick() {
        if (!tickPosted && !closed && !trimmed && enabled) {
            tickPosted = true;
            main.postDelayed(tick, FRAME_INTERVAL_MS);
        }
    }

    int activeCount() { int count = 0; for (Preview view : views) if (view.movie != null) count++; return count; }
    int registeredCount() { return views.size(); }
    int queuedCount() { return decoder.getQueue().size(); }
    int posterBytes() { return posters.size(); }
    boolean isClosed() { return closed; }

    /** Drop optional preview memory under pressure; wait for a new visibility/resume event. */
    void trim() {
        if (closed) return;
        trimmed = true;
        main.removeCallbacks(refresh); main.removeCallbacks(tick);
        refreshPosted = tickPosted = false;
        for (Preview view : new ArrayList<>(views)) view.show(false, false);
        decoder.purge();
        synchronized (posters) { posters.evictAll(); }
    }

    private void detachObserver() {
        if (viewport != null) viewport.removeOnAttachStateChangeListener(viewportAttachment);
        detachTreeObserver();
    }

    private void observeViewport() {
        detachTreeObserver();
        if (viewport == null) return;
        observer = viewport.getViewTreeObserver();
        observer.addOnScrollChangedListener(scrolling);
        observer.addOnGlobalLayoutListener(layout);
    }

    private void detachTreeObserver() {
        // A floating observer is killed when its listeners transfer to the window observer.
        // Remove from both identities, and remember the live one again after each attachment.
        ViewTreeObserver current = viewport == null ? null : viewport.getViewTreeObserver();
        if (observer != null && observer.isAlive()) {
            observer.removeOnScrollChangedListener(scrolling);
            observer.removeOnGlobalLayoutListener(layout);
        }
        if (current != null && current != observer && current.isAlive()) {
            current.removeOnScrollChangedListener(scrolling);
            current.removeOnGlobalLayoutListener(layout);
        }
        observer = null;
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        enabled = false;
        detachObserver();
        viewport = null;
        main.removeCallbacksAndMessages(null);
        for (Preview view : new ArrayList<>(views)) view.show(false, false);
        views.clear();
        decoder.shutdownNow();
        synchronized (posters) { posters.evictAll(); }
        refreshPosted = tickPosted = false;
    }

    /** This worker captures only its owner and a weak card reference, never the card/Activity. */
    private void decode(WeakReference<Preview> target, int token, int id, boolean animate) {
        Bitmap still = posters.get(id);
        Movie clip = null;
        try {
            if (closed || trimmed || Thread.currentThread().isInterrupted()) return;
            if (still == null) {
                try (InputStream stream = assets.open(asset(id, "webp"))) {
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inPreferredConfig = Bitmap.Config.RGB_565;
                    still = BitmapFactory.decodeStream(stream, null, options);
                }
                if (still != null && still.getWidth() == WIDTH && still.getHeight() == HEIGHT) {
                    synchronized (posters) {
                        if (!closed && !trimmed && !Thread.currentThread().isInterrupted()) posters.put(id, still);
                    }
                } else still = null;
            }
            if (animate && !closed && !trimmed && !Thread.currentThread().isInterrupted()) {
                try (InputStream stream = assets.open(asset(id, "gif"))) { clip = Movie.decodeStream(stream); }
                if (clip != null && (clip.width() != WIDTH || clip.height() != HEIGHT || clip.duration() <= 0)) clip = null;
            }
        } catch (IOException | RuntimeException ignored) {
            // A corrupt/missing preview never prevents applying the real effect; retain its poster.
        }
        if (closed || trimmed || Thread.currentThread().isInterrupted()) return;
        final Bitmap image = still;
        final Movie animation = clip;
        main.post(() -> {
            Preview view = target.get();
            if (closed || view == null || view.generation != token) return;
            // Settle a matching request even if scrolling/focus changed before this callback ran.
            // Otherwise pending=true can suppress every subsequent retry for this card.
            view.pending = false;
            view.request = null;
            if (!view.displayed || !visible(view)) { view.show(false, false); refreshSoon(); return; }
            view.poster = image;
            view.movie = animation;
            // Legacy Movie drawing requires a software canvas on older GPU drivers.
            view.setLayerType(animation==null?View.LAYER_TYPE_NONE:View.LAYER_TYPE_SOFTWARE,null);
            view.unavailable = image == null && animation == null;
            view.setTooltipText(view.unavailable ? "Preview unavailable" : "Preview of " + EffectCatalog.name(view.effectId));
            view.startedAt = SystemClock.uptimeMillis();
            view.invalidate();
            if (animation != null) scheduleTick();
        });
    }

    final class Preview extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF destination = new RectF();
        private int effectId, generation;
        private boolean displayed, animated, pending, unavailable, reducedMotion;
        private Bitmap poster;
        private Movie movie;
        private Future<?> request;
        private long startedAt, drawnFrames;

        Preview(Context context, int id) {
            super(context);
            setEffect(id);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setBackground(BlackIceTheme.surface(getResources().getDisplayMetrics().density, false));
            setClipToOutline(true);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            // View's tooltip consumes touch even on a non-clickable view. The card owns the tap.
            return false;
        }

        int effectId() { return effectId; }
        long drawnFrames() { return drawnFrames; }
        boolean animating() { return movie != null; }
        boolean ready() { return poster != null; }
        boolean unavailable() { return unavailable; }

        void setReducedMotion(boolean value) { if (reducedMotion != value) { reducedMotion = value; refreshSoon(); } }
        void setEffect(int id) {
            asset(id, "gif"); // Validate before replacing the current request.
            if (effectId == id) return;
            show(false, false);
            effectId = id;
            setContentDescription("Preview of " + EffectCatalog.name(id) + " at example settings");
            visibilityChanged();
            invalidate();
        }

        private void cancelRequest() {
            generation++;
            if (request != null) {
                request.cancel(true);
                if (request instanceof Runnable) decoder.remove((Runnable) request);
            }
            request = null;
            pending = false;
        }

        private void show(boolean shown, boolean animate) {
            if (!shown || closed || trimmed) {
                boolean hadContent = displayed || movie != null || poster != null;
                cancelRequest();
                displayed = animated = unavailable = false;
                movie = null;
                poster = null;
                if(getLayerType()==LAYER_TYPE_SOFTWARE)setLayerType(LAYER_TYPE_NONE,null);
                // Clear any recorded bitmap from a still-visible RenderNode after trim/pause.
                if (hadContent) invalidate();
                return;
            }
            if (displayed && animated == animate && (pending || poster != null || unavailable)) return;
            cancelRequest();
            displayed = true;
            animated = animate;
            unavailable = false;
            movie = null;
            final int token = generation, id = effectId;
            final WeakReference<Preview> target = new WeakReference<>(this);
            pending = true;
            EffectPreviewPlayer owner = EffectPreviewPlayer.this;
            try { request = decoder.submit(() -> owner.decode(target, token, id, animate)); }
            catch (RejectedExecutionException ignored) { pending = false; request = null; unavailable = true; }
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); attach(this); }
        @Override protected void onDetachedFromWindow() { detach(this); super.onDetachedFromWindow(); }
        @Override public void onVisibilityAggregated(boolean shown) { super.onVisibilityAggregated(shown); if (!shown) show(false, false); visibilityChanged(); }
        @Override public void onWindowFocusChanged(boolean focus) { super.onWindowFocusChanged(focus); if (!focus) show(false, false); visibilityChanged(); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float scale = Math.min(getWidth() / (float) WIDTH, getHeight() / (float) HEIGHT);
            float left = (getWidth() - WIDTH * scale) / 2f, top = (getHeight() - HEIGHT * scale) / 2f;
            destination.set(left, top, left + WIDTH * scale, top + HEIGHT * scale);
            if (movie != null && visible(this)) {
                int time=(int)((SystemClock.uptimeMillis()-startedAt)%movie.duration());
                movie.setTime(time);
                int saved = canvas.save();
                canvas.translate(left, top);
                canvas.scale(scale, scale);
                movie.draw(canvas, 0, 0, paint);
                // The source GIFs contain baked badges. Match the generator's 80/80/90 ms cadence.
                int frame=3*(time/250)+Math.min(2,(time%250)/80);
                boolean before=frame<5||frame>=33, after=frame>=12&&frame<26;
                String label=before?"Before":after?"After":"Before / After";
                float right=before?50:after?44:87;
                paint.setColor(BlackIceTheme.PRIMARY);
                canvas.drawRoundRect(2,2,right,20,3,3,paint);
                paint.setTextAlign(Paint.Align.LEFT);paint.setTextSize(10);
                paint.setColor(after?BlackIceTheme.ACCENT:BlackIceTheme.ICE);
                canvas.drawText(label,7,14,paint);
                canvas.restoreToCount(saved);
                drawnFrames++;
            } else if (poster != null) canvas.drawBitmap(poster, null, destination, paint);
            else {
                paint.setColor(BlackIceTheme.MUTED);
                // Small two-column thumbnails use a compact placeholder; the full effect name
                // and preview status remain in the card's accessibility description/tooltip.
                String placeholder=unavailable?"—":"";
                paint.setTextSize(Math.min(11 * getResources().getDisplayMetrics().scaledDensity,getHeight()*.5f));
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(placeholder, getWidth() / 2f,
                        getHeight() / 2f - (paint.ascent() + paint.descent()) / 2f, paint);
            }
        }
    }
}
