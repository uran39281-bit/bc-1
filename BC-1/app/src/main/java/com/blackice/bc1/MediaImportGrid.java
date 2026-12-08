package com.blackice.bc1;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** A measured grid keeps filenames and selection marks usable when the import window resizes. */
final class MediaImportGrid extends ViewGroup {
    private final boolean audioRows;
    private final int gap;
    private int columns = 1, cellWidth, cellHeight;

    MediaImportGrid(Context context, boolean audioRows) {
        super(context);
        this.audioRows = audioRows;
        gap = Math.round(8 * getResources().getDisplayMetrics().density);
    }

    int columns() { return columns; }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int available = Math.max(1, width - getPaddingLeft() - getPaddingRight());
        float scale = Math.max(1f, getResources().getConfiguration().fontScale);
        int minimum = Math.round(128 * scale * getResources().getDisplayMetrics().density);
        columns = audioRows ? 1 : Math.max(1, Math.min(Math.min(3, getChildCount()),
            (available + gap) / (minimum + gap)));
        cellWidth = Math.max(1, (available - gap * (columns - 1)) / columns);
        cellHeight = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            child.measure(MeasureSpec.makeMeasureSpec(cellWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            cellHeight = Math.max(cellHeight, child.getMeasuredHeight());
        }
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(
            MeasureSpec.makeMeasureSpec(cellWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(cellHeight, MeasureSpec.EXACTLY));
        int rows = (getChildCount() + columns - 1) / columns;
        int height = getPaddingTop() + getPaddingBottom() + rows * cellHeight + Math.max(0, rows - 1) * gap;
        setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(height, heightSpec));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        for (int i = 0; i < getChildCount(); i++) {
            int x = getPaddingLeft() + (i % columns) * (cellWidth + gap);
            int y = getPaddingTop() + (i / columns) * (cellHeight + gap);
            getChildAt(i).layout(x, y, x + cellWidth, y + cellHeight);
        }
    }

    @Override protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
    }
}
