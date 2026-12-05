package com.blackice.bc1;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Two equal columns. Measure wrapped names first, then give every card the same height.
 * The grid belongs to the catalog's bounded vertical ScrollView; it never adds another scroller.
 */
final class EffectCardGrid extends ViewGroup {
    private final int gap;
    private int cardWidth, cardHeight;
    int minimumCardHeight;
    int cardHeight(){return cardHeight;}

    EffectCardGrid(Context context) {
        super(context);
        gap = Math.round(8 * context.getResources().getDisplayMetrics().density);
        setContentDescription("Effects in two columns");
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        cardWidth = Math.max(1, (width - getPaddingLeft() - getPaddingRight() - gap) / 2);
        cardHeight = 0;
        int childWidth = MeasureSpec.makeMeasureSpec(cardWidth, MeasureSpec.EXACTLY);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            child.measure(childWidth, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            cardHeight = Math.max(cardHeight, child.getMeasuredHeight());
        }
        cardHeight = Math.max(cardHeight,minimumCardHeight);
        int childHeight = MeasureSpec.makeMeasureSpec(cardHeight, MeasureSpec.EXACTLY);
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(childWidth, childHeight);
        int rows = (getChildCount() + 1) / 2;
        int height = getPaddingTop() + getPaddingBottom() + rows * cardHeight + Math.max(0, rows - 1) * gap;
        setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(height, heightSpec));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < getChildCount(); i++) {
            int col = rtl ? 1 - i % 2 : i % 2;
            int x = getPaddingLeft() + col * (cardWidth + gap);
            int y = getPaddingTop() + (i / 2) * (cardHeight + gap);
            getChildAt(i).layout(x, y, x + cardWidth, y + cardHeight);
        }
    }

    @Override protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
    }
}
