package com.blackice.bc1;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Equal icon tiles inside the inspector's existing vertical scroll area. */
final class EditorToolGrid {
    private final EditorActivity editor;
    private final LinearLayout parent;
    private final EffectCardGrid grid;

    EditorToolGrid(EditorActivity editor, LinearLayout parent, int columns) {
        this.editor = editor;
        this.parent = parent;
        grid = new EffectCardGrid(editor, columns);
        grid.setMinimumCardHeight(editor.dp(68));
    }

    TextView add(String label, String icon, View.OnClickListener listener) {
        return add(label, icon, listener, false);
    }

    TextView add(String label, String icon, View.OnClickListener listener, boolean selected) {
        TextView card = editor.button(label, listener);
        card.setTag("editor-tool-card");
        card.setBackground(editor.buttonBackground(false));
        card.setSelected(selected);
        card.setMaxLines(Integer.MAX_VALUE);
        card.setTextSize(12);
        card.setPadding(editor.dp(4), editor.dp(9), editor.dp(4), editor.dp(7));
        card.setCompoundDrawables(null, editor.icon(icon, EditorActivity.TEXT), null, null);
        card.setCompoundDrawablePadding(editor.dp(5));
        grid.addView(card);
        return card;
    }

    void finish() {
        if (grid.getChildCount() == 0) return;
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = editor.dp(8);
        parent.addView(grid, params);
    }
}
