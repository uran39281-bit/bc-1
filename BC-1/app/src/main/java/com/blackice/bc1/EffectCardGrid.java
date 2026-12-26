package com.blackice.bc1;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Adaptive columns in the catalog, fixed columns in the phone inspector.
 * Measure wrapped names first, then give every card the same height.
 * The grid belongs to its parent's vertical ScrollView; it never adds another scroller.
 */
final class EffectCardGrid extends ViewGroup {
    private final int gap, fixedColumns;
    private int cardWidth, cardHeight, columns=2;
    private int minimumCardHeight;
    int cardHeight(){return cardHeight;}
    int columnCount(){return columns;}

    int columnsForWidth(int width) {
        if(fixedColumns>0)return fixedColumns;
        int available=Math.max(1,width-getPaddingLeft()-getPaddingRight());
        float fontScale=Math.max(1f,getResources().getConfiguration().fontScale);
        int readableWidth=Math.round(96*getResources().getDisplayMetrics().density*fontScale);
        return available>=2*readableWidth+gap?2:1;
    }

    int cardWidthFor(int width) {
        int available=Math.max(1,width-getPaddingLeft()-getPaddingRight());
        int count=columnsForWidth(width);
        return Math.max(1,(available-(count-1)*gap)/count);
    }

    void setMinimumCardHeight(int height) {
        if(minimumCardHeight==height)return;
        minimumCardHeight=height;
        // The parent's equalization pass deliberately uses identical measure specs.
        // Invalidate View's cached measurement when this additional input changes.
        forceLayout();
    }

    void invalidateCardMeasurements() {
        for(int i=0;i<getChildCount();i++)getChildAt(i).forceLayout();
        forceLayout();
    }

    EffectCardGrid(Context context) {
        this(context, 0);
    }

    EffectCardGrid(Context context, int fixedColumns) {
        super(context);
        this.fixedColumns = fixedColumns;
        gap = Math.round(8 * context.getResources().getDisplayMetrics().density);
        if(fixedColumns==0)setContentDescription("Effects in two columns");
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        columns = columnsForWidth(width);
        if(fixedColumns==0)setContentDescription(columns == 2 ? "Effects in two columns" : "Effects in one column");
        cardWidth = cardWidthFor(width);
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
        int rows = (getChildCount() + columns - 1) / columns;
        int height = getPaddingTop() + getPaddingBottom() + rows * cardHeight + Math.max(0, rows - 1) * gap;
        setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(height, heightSpec));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < getChildCount(); i++) {
            int col = rtl ? columns - 1 - i % columns : i % columns;
            int x = getPaddingLeft() + col * (cardWidth + gap);
            int y = getPaddingTop() + (i / columns) * (cardHeight + gap);
            getChildAt(i).layout(x, y, x + cardWidth, y + cardHeight);
        }
    }

    @Override protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
    }
}
