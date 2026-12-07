package com.blackice.bc1;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

/** A thin, keyboard-accessible splitter. Changes layout parameters without recreating the player. */
final class WorkspaceDivider extends View {
    interface Resize {
        int size();
        void change(int dp);
        void finish();
        default void begin() { }
        default void cancel(int initial) { change(initial); finish(); }
    }
    private final EditorActivity a;
    final boolean vertical;
    private final Resize resize;
    private final Runnable toggle;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float direction;
    private float origin;
    private int initial;
    private boolean moved, collapsed;

    WorkspaceDivider(EditorActivity activity, boolean vertical, float direction,
                     String description, Resize resize, Runnable toggle) {
        super(activity); a = activity; this.vertical = vertical; this.direction = direction;
        this.resize = resize; this.toggle = toggle;
        setBackground(a.splitter(vertical));
        setContentDescription(description);
        setTooltipText(description + (toggle == null ? ". Use arrow keys to resize." : ". Drag or use arrow keys to resize; click or press Enter to collapse or restore."));
        setFocusable(true); setFocusableInTouchMode(true); setClickable(true);
        setPointerIcon(PointerIcon.getSystemIcon(a, vertical ? PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW : PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW));
        setOnClickListener(v -> { if (!a.uiLocked && toggle != null) toggle.run(); });
    }

    void collapsed(boolean value, String description) {
        collapsed = value; setContentDescription(description); invalidate();
    }
    void direction(float value){direction=value;}

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (isFocused() || collapsed) {
            paint.setColor(BlackIceTheme.ACCENT);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            if (vertical) canvas.drawRoundRect(cx-a.dp(1), cy-a.dp(16), cx+a.dp(1), cy+a.dp(16), a.dp(1), a.dp(1), paint);
            else canvas.drawRoundRect(cx-a.dp(16), cy-a.dp(1), cx+a.dp(16), cy+a.dp(1), a.dp(1), a.dp(1), paint);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (a.uiLocked) return true;
        float coordinate = vertical ? event.getRawX() : event.getRawY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                requestFocus(); origin = coordinate; initial = resize.size(); moved = false;resize.begin();
                getParent().requestDisallowInterceptTouchEvent(true); return true;
            case MotionEvent.ACTION_MOVE:
                float delta = coordinate-origin;
                if (Math.abs(delta) > ViewConfiguration.get(a).getScaledTouchSlop()) moved = true;
                if (moved) resize.change(initial + Math.round(direction * delta / a.getResources().getDisplayMetrics().density));
                return true;
            case MotionEvent.ACTION_UP:
                getParent().requestDisallowInterceptTouchEvent(false);
                if (moved) resize.finish(); else performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);
                if (moved) resize.cancel(initial);
                return true;
            default: return super.onTouchEvent(event);
        }
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        boolean negative = vertical ? keyCode == KeyEvent.KEYCODE_DPAD_LEFT : keyCode == KeyEvent.KEYCODE_DPAD_UP;
        boolean positive = vertical ? keyCode == KeyEvent.KEYCODE_DPAD_RIGHT : keyCode == KeyEvent.KEYCODE_DPAD_DOWN;
        if (negative || positive) {
            if (!a.uiLocked) { resize.change(resize.size()+Math.round((positive?1:-1)*direction*(event.isShiftPressed()?4:16))); resize.finish(); }
            return true;
        }
        return super.onKeyDown(keyCode,event);
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            if (!a.uiLocked) { resize.change(resize.size()+(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD?16:-16)); resize.finish(); }
            return true;
        }
        return super.performAccessibilityAction(action,arguments);
    }
}
