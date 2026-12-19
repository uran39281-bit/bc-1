package com.blackice.bc1;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.blackice.bc1.core.EffectCatalog;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.EffectInstance;
import com.blackice.bc1.editor.MixerShader;

/** Additional controls for the three color cards. The existing rulers remain available for precision. */
final class ColorControls {
    private ColorControls() {}

    static boolean essentials(EffectInstance e) { return e != null && (e.type == 67 || e.type == 68); }
    private static int source(int i) { return i < 2 ? 67 : 68; }

    static EffectCatalog.Param paramDef(EffectInstance e, int i) {
        return EffectCatalog.params(source(i))[i % 2];
    }

    static float value(EffectInstance e, int i) {
        float[] p = e.modeParams(source(i));
        return p == null ? .5f : p[i % 2];
    }

    static float resetValue(EffectInstance e, int i) {
        return e.type == source(i) ? paramDef(e, i).def : .5f;
    }

    static void set(EffectInstance e, int i, double value) {
        float[] p = e.modeParams(source(i));
        // Missing controls in an older project start neutral when their sibling is first edited.
        if (p == null) p = new float[]{.5f,.5f};
        p[i % 2] = (float)Math.max(0, Math.min(1, value));
        e.setModeParams(source(i), p);
    }

    static boolean build(EditorActivity a, LinearLayout into, EffectInstance effect) {
        if (effect == null) return false;
        int t = effect.type;
        if (t == 21 || t == 58 || t >= 70 && t <= 77) {
            String hint = t == 21 ? "Strength rotates every hue. 50% is a half turn."
                    : t == 58 ? "Pick a hue. Strength widens the range of nearby colors."
                    : "Bands work together. Strength affects this band. Mix fades the whole grade.";
            into.addView(a.note(hint));
            if (t == 58) sample(a, into, effect, 0, "Pick target hue");
            if (t >= 70) neutralButton(a, into, effect, "Neutralize this band");
        } else if (t == 57) {
            into.addView(a.note("Raise Strength to blend split tones with your wheels."));
            sample(a, into, effect, 0, "Pick shadow hue");
            sample(a, into, effect, 1, "Pick highlight hue");
        } else if (t >= 78 && t <= 80) {
            into.addView(a.note("Drag around the wheel for hue and outward for amount. All three wheels work together."));
            Wheel wheel = new Wheel(a, effect);
            wheel.setEnabled(!a.uiLocked && !a.selectionLocked());
            into.addView(wheel, new LinearLayout.LayoutParams(-1, a.dp(174)));
            neutralButton(a, into, effect, "Neutralize this wheel");
        }
        return false;
    }

    /** Resolve the identity again when an asynchronous picker returns, including after Undo. */
    private static EffectInstance current(EditorActivity a, EffectInstance e) {
        EditProject.EffectLayer target = a.effectCatalog.target();
        if (target == null || a.uiLocked || a.selectionLocked()) return null;
        EffectInstance actual = target.effect(e.id);
        return actual != null && actual.type == e.type ? actual : null;
    }

    private static void neutralButton(EditorActivity a, LinearLayout into, EffectInstance effect, String label) {
        TextView reset = a.button(label, v -> a.transformPanel.commit(label, () -> {
            EffectInstance actual = current(a, effect);
            if (actual == null) return;
            EffectInstance neutral=new EffectInstance(actual.type);
            MixerShader.neutralizeNewMode(neutral);
            float[] values=java.util.Arrays.copyOf(neutral.resolved(),EffectCatalog.paramCount(actual.type));
            a.effectCatalog.target().editParameters(actual.id,a.panels.motionTime(),a.panels.tolerance(),values);
        }));
        reset.setEnabled(!a.uiLocked && !a.selectionLocked());
        into.addView(reset, new LinearLayout.LayoutParams(-1, -2));
    }

    private static void sample(EditorActivity a, LinearLayout into, EffectInstance e, int index, String label) {
        TextView sample = a.button(label, v -> {
            EffectInstance start = current(a, e);
            if (start == null || !a.layerEditable()) return;
            int initial = Color.HSVToColor(new float[]{start.resolvedAt(a.panels.motionTime())[index]*360f, 1, 1});
            UniversalColorPicker.choose(a, initial, color -> {
                if (a.isDestroyed() || a.isFinishing() || current(a,e) == null) return;
                float[] hsv = new float[3];
                Color.colorToHSV(color, hsv);
                if (hsv[1] < .03f) {
                    a.tell("Choose a more saturated color to sample a hue.");
                    return;
                }
                a.transformPanel.commit("Hue sampled", () -> {
                    EffectInstance actual = current(a, e);
                    if (actual == null) return;
                    actual.editParameter(actual.type,index,a.panels.motionTime(),a.panels.tolerance(),hsv[0]/360f);
                    a.effectCatalog.target().updateEffect(actual);
                });
            });
        });
        sample.setEnabled(!a.uiLocked && !a.selectionLocked());
        into.addView(sample, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Drag or use arrow keys. The axis under the marker reads the same values as the two rulers. */
    private static final class Wheel extends View {
        private final EditorActivity a;
        private final EffectInstance effect;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float cx, cy, radius;
        private SweepGradient hue;
        private RadialGradient amount;
        private int pointer = -1;

        Wheel(EditorActivity activity, EffectInstance effect) {
            super(activity);
            this.a = activity;
            this.effect = effect;
            setFocusable(true);
            setClickable(true);
            setContentDescription(EffectCatalog.name(effect.type) + ". Drag to adjust hue and amount. Arrow keys make fine changes.");
            setTooltipText("Left and right change hue. Up and down change amount.");
            setTag("balance-wheel");
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            cx = w * .5f;
            cy = h * .5f;
            radius = Math.max(1f, Math.min(cx, cy) - a.dp(10));
            hue = new SweepGradient(cx, cy, new int[]{Color.RED,Color.YELLOW,Color.GREEN,Color.CYAN,Color.BLUE,Color.MAGENTA,Color.RED}, null);
            amount = new RadialGradient(cx, cy, radius, Color.WHITE, 0x00FFFFFF, Shader.TileMode.CLAMP);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            EffectInstance actual = current(a, effect);
            float[] params = (actual == null ? effect : actual).resolvedAt(a.panels.motionTime());
            paint.setAlpha(isEnabled() ? 255 : 95);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(hue);
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setShader(amount);
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(isFocused() ? BlackIceTheme.ACCENT : BlackIceTheme.CONTROL_BORDER);
            paint.setStrokeWidth(a.dp(1));
            canvas.drawCircle(cx, cy, radius + a.dp(2), paint);
            double angle = params[0] * Math.PI * 2;
            float x = cx + radius * params[1] * (float)Math.cos(angle);
            float y = cy + radius * params[1] * (float)Math.sin(angle);
            paint.setColor(BlackIceTheme.BACKGROUND);
            paint.setStrokeWidth(a.dp(4));
            canvas.drawCircle(x, y, a.dp(6), paint);
            paint.setColor(Color.WHITE);
            paint.setStrokeWidth(a.dp(2));
            canvas.drawCircle(x, y, a.dp(6), paint);
        }

        private boolean begin() {
            if (!isEnabled() || a.liveBefore != null || current(a, effect) == null) return false;
            a.beginLiveAdjust();
            return a.liveBefore != null;
        }

        private void update(float angle, float distance) {
            EffectInstance actual = current(a, effect);
            if (actual == null || a.liveBefore == null) return;
            a.liveAdjust(() -> {
                a.effectCatalog.target().editParameters(actual.id,a.panels.motionTime(),a.panels.tolerance(),
                        (float)(angle-Math.floor(angle)),Math.max(0,Math.min(1,distance)));
            });
            a.transformPanel.menus.refresh();
            invalidate();
        }

        private void move(float x, float y) {
            float dx = x - cx, dy = y - cy;
            double distance = Math.hypot(dx, dy);
            update((float)(Math.atan2(dy, dx) / (Math.PI * 2)), (float)(distance / radius));
        }

        private void end(boolean commit) {
            pointer = -1;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            if (commit && current(a, effect) != null) a.endLiveAdjust("Color wheel changed", () -> {});
            else a.cancelLiveAdjust();
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (Math.hypot(event.getX() - cx, event.getY() - cy) > radius + a.dp(8) || !begin()) return false;
                pointer = event.getPointerId(0);
                getParent().requestDisallowInterceptTouchEvent(true);
            } else if (pointer < 0) return false;
            int index = event.findPointerIndex(pointer);
            if (action == MotionEvent.ACTION_CANCEL || index < 0 ||
                action == MotionEvent.ACTION_POINTER_UP && event.getActionIndex() == index) {
                end(false);
            } else if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
                move(event.getX(index), event.getY(index));
                if (action == MotionEvent.ACTION_UP) {
                    end(true);
                    performClick();
                }
            }
            return true;
        }

        @Override public boolean performClick() { super.performClick(); return true; }

        @Override protected void onDetachedFromWindow() {
            if (pointer >= 0) end(false);
            super.onDetachedFromWindow();
        }

        @Override public boolean onKeyDown(int code, KeyEvent key) {
            int h = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
            int s = code == KeyEvent.KEYCODE_DPAD_DOWN ? -1 : code == KeyEvent.KEYCODE_DPAD_UP ? 1 : 0;
            if ((h == 0 && s == 0) || !begin()) return super.onKeyDown(code, key);
            float[] p = current(a, effect).resolvedAt(a.panels.motionTime());
            float step = key.isShiftPressed() ? 10f : 1f;
            update(p[0] + h * step / 360f, p[1] + s * step / 100f);
            end(true);
            // Committing rebuilds the inspector. Preserve keyboard focus for consecutive nudges.
            if (a.inspector != null) {
                View next = a.inspector.findViewWithTag("balance-wheel");
                if (next != null) next.requestFocus();
            }
            return true;
        }
    }
}
