package com.blackice.bc1;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Layout;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A measured desktop header: text keeps its scale and actions wrap before they collide. */
final class DesktopHeader extends ViewGroup {
    private final EditorActivity a;
    final View back;
    final ImageView logo;
    final LinearLayout brand;
    final TextView wordmark, title, clock, save, status, settings, export;
    private final int gap, rowGap, inset;
    private int rows, navigationHeight, actionsHeight, finalRowHeight, navigationWidth;

    DesktopHeader(EditorActivity activity) {
        super(activity);
        a = activity;
        setTag("desktop-header-controls");
        gap = a.dp(8); rowGap = a.dp(4); inset = a.dp(4);
        back = a.headerIcon("Back", "Back to Projects", v -> a.saveAndProjects());
        back.setTag("desktop-header-back");
        add(back);
        logo = new ImageView(a);
        logo.setImageResource(R.drawable.ic_black_ice);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setContentDescription("BLACK ICE BI logo");
        add(logo);
        brand = a.column();
        brand.setTag("desktop-header-project");
        brand.setGravity(Gravity.CENTER_VERTICAL);
        brand.setPadding(a.dp(4), 0, a.dp(4), 0);
        wordmark = a.label("BLACK ICE", 17, BlackIceTheme.TEXT, true);
        wordmark.setTag("desktop-header-brand");
        wordmark.setLetterSpacing(.22f);
        wordmark.setSingleLine(true);
        brand.addView(wordmark, new LinearLayout.LayoutParams(-1, -2));
        title = a.projectLabel = a.label(a.project.name + (a.dirty ? " •" : "") + "  ▾", 12, BlackIceTheme.MUTED, false);
        title.setTag("desktop-header-title");
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        brand.addView(title, new LinearLayout.LayoutParams(-1, -2));
        brand.setMinimumHeight(a.dp(48));
        brand.setFocusable(true);
        brand.setContentDescription("Project menu: " + a.project.name);
        brand.setTooltipText(a.project.name + " • project menu");
        brand.setOnClickListener(v -> a.projectsMenu());
        StateListDrawable feedback = new StateListDrawable();
        for (int state : new int[]{android.R.attr.state_pressed, android.R.attr.state_focused, android.R.attr.state_hovered})
            feedback.addState(new int[]{state}, BlackIceTheme.surface(getResources().getDisplayMetrics().density, false));
        feedback.addState(new int[]{}, new ColorDrawable(android.graphics.Color.TRANSPARENT));
        brand.setBackground(feedback);
        add(brand);

        clock = a.workClockView();
        clock.setTag("desktop-header-clock");
        clock.setFocusable(false);
        add(clock);
        save = a.labelledIcon("Save", "Save", "Save project", v -> { a.saveNow(); a.tell("Saving project…"); });
        save.setTag("desktop-header-save");
        add(save); // Keep the existing clock -> Save traversal relationship.
        status = a.saveStatusView();
        status.setTag("desktop-header-save-status");
        status.setFocusable(false);
        add(status);
        settings = a.labelledIcon("Settings", "Settings", "Settings", v -> a.showSettingsWindow());
        settings.setTag("desktop-header-settings");
        add(settings);
        export = a.exportButton = a.button("Export", v -> a.exportMenu());
        export.setTag("desktop-header-export");
        export.setTextSize(14);
        export.setSingleLine(true);
        export.setPadding(a.dp(22), a.dp(4), a.dp(22), a.dp(4));
        export.setTextColor(BlackIceTheme.ON_ACCENT);
        export.setBackground(BlackIceTheme.primary(getResources().getDisplayMetrics().density));
        add(export);
        for (TextView action : new TextView[]{save, settings, export}) {
            action.setSingleLine(true);
            action.setMinHeight(a.dp(48));
        }
    }

    private void add(View child) { addView(child, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)); }
    private int naturalHeight(View child) { return Math.max(a.dp(48), child.getMeasuredHeight()); }
    private void natural(View child, int maximumWidth) {
        child.measure(MeasureSpec.makeMeasureSpec(Math.max(1, maximumWidth), MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }
    private int width(View... children) {
        int result = gap * Math.max(0, children.length - 1);
        for (View child : children) result += child.getMeasuredWidth();
        return result;
    }
    private int height(View... children) {
        int result = a.dp(48);
        for (View child : children) result = Math.max(result, naturalHeight(child));
        return result;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int available = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? a.dp(Math.max(600, getResources().getConfiguration().screenWidthDp)) : MeasureSpec.getSize(widthSpec);
        available = Math.max(1, available);
        back.measure(MeasureSpec.makeMeasureSpec(a.dp(48), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(a.dp(48), MeasureSpec.EXACTLY));
        logo.measure(MeasureSpec.makeMeasureSpec(a.dp(38), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(a.dp(38), MeasureSpec.EXACTLY));
        for (View action : new View[]{clock, save, settings, export}) natural(action, available);
        natural(status, Math.min(available, a.dp(160 * Math.max(1f, getResources().getConfiguration().fontScale))));
        int brandMinimum = Math.max(a.dp(128), (int)Math.ceil(Layout.getDesiredWidth(wordmark.getText(), wordmark.getPaint()))
                + brand.getPaddingLeft() + brand.getPaddingRight());
        int navigationMinimum = back.getMeasuredWidth() + logo.getMeasuredWidth() + brandMinimum + 2 * gap;
        int allActions = width(clock, save, status, settings, export);
        rows = navigationMinimum + gap + allActions <= available ? 1 : allActions <= available ? 2 : 3;
        if (rows == 3) {
            // A changing save status shares its row with the clock and Save. Measure
            // it in that remaining space so a longer status cannot cross the edge.
            natural(status, Math.max(1, available - width(clock, save) - gap));
        }
        navigationWidth = rows == 1 ? available - allActions - gap : available;
        int brandWidth = Math.max(1, navigationWidth - back.getMeasuredWidth() - logo.getMeasuredWidth() - 2 * gap);
        brand.measure(MeasureSpec.makeMeasureSpec(brandWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        navigationHeight = height(back, logo, brand);
        actionsHeight = rows < 3 ? height(clock, save, status, settings, export) : height(clock, save, status);
        finalRowHeight = rows == 3 ? height(settings, export) : 0;
        int desired = 2 * inset + (rows == 1 ? Math.max(navigationHeight, actionsHeight)
                : navigationHeight + rowGap + actionsHeight + (rows == 3 ? rowGap + finalRowHeight : 0));
        setMeasuredDimension(resolveSize(available, widthSpec), resolveSize(desired, heightSpec));
    }

    private void place(View child, int x, int y, int rowHeight) {
        int height = Math.max(child.getMeasuredHeight(), child.isClickable() ? a.dp(48) : 0);
        int top = y + (rowHeight - height) / 2;
        child.layout(x, top, x + child.getMeasuredWidth(), top + height);
    }
    private void navigation(int top, int height) {
        int x = 0;
        place(back, x, top, height); x += back.getMeasuredWidth() + gap;
        place(logo, x, top, height); x += logo.getMeasuredWidth() + gap;
        place(brand, x, top, height);
    }
    private void actions(int left, int top, int rowHeight, View... children) {
        int x = left;
        for (View child : children) { place(child, x, top, rowHeight); x += child.getMeasuredWidth() + gap; }
    }
    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int width = right - left;
        if (rows == 1) {
            int height = Math.max(navigationHeight, actionsHeight);
            navigation(inset, height);
            actions(navigationWidth + gap, inset, height, clock, save, status, settings, export);
        } else {
            navigation(inset, navigationHeight);
            int actionsTop = inset + navigationHeight + rowGap;
            if (rows == 2) actions(Math.max(0, width - width(clock, save, status, settings, export)), actionsTop, actionsHeight, clock, save, status, settings, export);
            else {
                actions(0, actionsTop, actionsHeight, clock, save, status);
                actions(Math.max(0, width - width(settings, export)), actionsTop + actionsHeight + rowGap, finalRowHeight, settings, export);
            }
        }
    }
    int rowCount() { return rows; }
}
