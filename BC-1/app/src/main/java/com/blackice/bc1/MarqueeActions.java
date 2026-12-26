package com.blackice.bc1;

import android.app.AlertDialog;
import android.net.Uri;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.MarqueeDuplicate;
import com.blackice.bc1.editor.MarqueeMerge;
import com.blackice.bc1.editor.MarqueeMove;
import com.blackice.bc1.editor.ProjectStore;
import com.blackice.bc1.engine.bc.BcExporter;
import com.blackice.bc1.engine.bc.HdrCheck;
import java.io.File;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** Keep the timeline visible while editing the box selection, including on narrow phones. */
final class MarqueeActions {
    private MarqueeActions() {}

    static void select(EditorActivity a) {
        a.effectCatalog.close();
        a.panels.reset();
        a.tab = 1;
        if (a.multiCount() == 0) { a.deselect(); return; }
        a.baseline();
        a.selected = a.multiClips.isEmpty() ? -1 : a.multiClips.first();
        a.selectedOverlay = a.selected < 0 ? a.multiOverlays.first() : -1;
        if (a.selected >= 0) a.selectedMediaUri = a.clip().uri;
        a.marqueeOwner = a.project.id;
        a.renderInspector();
    }

    static boolean active(EditorActivity a) {
        return a.marqueeOwner != null && a.marqueeOwner.equals(a.project.id)
                && (a.clip() != null || a.overlay() != null || a.multiCount() > 1)
                && a.tab == 1 && !a.fullscreenPreview && !a.effectCatalog.showing && !a.panels.showing();
    }

    static boolean toolbar(EditorActivity a) {
        HorizontalScrollView strip = (HorizontalScrollView) a.timelineTools.getParent();
        boolean shown = active(a);
        if (a.portraitPhone()) strip.setVisibility(shown ? View.VISIBLE : View.GONE);
        if (!shown) {
            if (strip.getContentDescription() != null) {
                strip.setContentDescription(null);
                strip.setHorizontalScrollBarEnabled(false);
                strip.scrollTo(0, 0);
            }
            return false;
        }
        if (strip.getContentDescription() == null) strip.scrollTo(0, 0);
        strip.setContentDescription("Timeline selection actions");
        strip.setHorizontalScrollBarEnabled(true);
        int count = Math.max(1, a.multiCount());
        TextView label = a.label(count + " selected", 12, BlackIceTheme.ACCENT, true);
        label.setSingleLine(true);
        a.timelineTools.addView(label);
        for (String action : new String[]{"Deselect All", "Move", "Group", "Ungroup", "Merge", "Duplicate", "Delete"}) {
            TextView button = a.button(action, v -> perform(a, action));
            button.setSingleLine(true);
            if (count < 2 && (action.equals("Group") || action.equals("Merge"))) button.setEnabled(false);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, a.dp(48));
            params.leftMargin = a.dp(8);
            a.timelineTools.addView(button, params);
        }
        if (a.wideLayout) {
            a.timelineTools.addView(a.headerIcon("Undo", "Undo", v -> a.undo(false)));
            a.timelineTools.addView(a.headerIcon("Redo", "Redo", v -> a.undo(true)));
        }
        return true;
    }

    private static void perform(EditorActivity a, String action) {
        if (!active(a)) return;
        if (action.equals("Deselect All")) { a.deselect(); return; }
        if (!a.layerEditable()) return;
        List<Integer> clips = a.selectedClips(), layers = a.selectedOverlays();
        EditProject project = a.project;
        long revision = a.editRevision;
        switch (action) {
            case "Move":
                a.numberDialog("Move in seconds (+ later, − earlier)", "0", value -> {
                    long delta = EditorActivity.parseMs(value);
                    if (project != a.project || revision != a.editRevision)
                        throw new IllegalArgumentException("The timeline changed. Select the layers again.");
                    if (delta != 0) a.edit("Layers moved", () -> MarqueeMove.move(project, clips, layers, delta));
                });
                break;
            case "Merge":
                new TraceDialogBuilder(a).setTitle("Merge selected layers?")
                        .setMessage("Render one clip with sound and a solid background. You can undo the merge or open an editable copy in Nested timelines.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Merge", (d, w) -> {
                            if (project == a.project && revision == a.editRevision
                                    && clips.equals(a.selectedClips()) && layers.equals(a.selectedOverlays())) render(a);
                            else a.tell("The timeline changed. Select the layers again.");
                        }).show();
                break;
            default:
                a.multiAction(action);
        }
    }

    static void duplicate(EditorActivity a, List<Integer> clips, List<Integer> layers) {
        a.edit("Layers duplicated", () -> {
            MarqueeDuplicate copy = MarqueeDuplicate.duplicate(a.project, clips, layers);
            a.multiClips.clear(); a.multiClips.addAll(copy.clips);
            a.multiOverlays.clear(); a.multiOverlays.addAll(copy.overlays);
            a.selected = a.multiClips.isEmpty() ? -1 : a.multiClips.first();
            a.selectedOverlay = a.selected < 0 ? a.multiOverlays.first() : -1;
        });
    }

    /** Render a detached snapshot. The UI only spends one history entry after a successful export. */
    static void render(EditorActivity a) {
        if (!a.layerEditable()) return;
        a.pausePlayback();
        a.releasePreview();
        a.previewProxy.cancel();
        a.main.removeCallbacks(a.warmPreview);
        EditProject snapshot = a.project.copy();
        List<Integer> clips = a.selectedClips(), overlays = a.selectedOverlays();
        AtomicBoolean stop = new AtomicBoolean();
        AlertDialog progress = new TraceDialogBuilder(a).setTitle("Merging layers")
                .setMessage("Preparing media…").setNegativeButton("Cancel", (d, w) -> stop.set(true))
                .setOnCancelListener(d -> stop.set(true)).show();
        a.importing = true;
        a.io.execute(() -> {
            File directory = new File(a.getFilesDir(), "media");
            File file = new File(directory, "merge-" + UUID.randomUUID() + ".mp4");
            try {
                MarqueeMerge merge = MarqueeMerge.prepare(snapshot, clips, overlays);
                if (HdrCheck.anyHdr(a, merge.child)) throw new IllegalArgumentException("Use SDR media for Merge.");
                String json = ProjectStore.encode(merge.child);
                if (json.length() > 2_000_000) throw new IllegalArgumentException("Select fewer layers to merge.");
                if (!directory.isDirectory() && !directory.mkdirs()) throw new java.io.IOException("Media storage unavailable.");
                BcExporter exporter = new BcExporter(a, merge.forRender(), 1080, stop, percent -> {
                    if (a.isDestroyed()) stop.set(true);
                    else a.main.post(() -> { if (progress.isShowing()) progress.setMessage("Rendering " + percent + "%"); });
                });
                exporter.export(file);
                a.main.post(() -> {
                    a.importing = false;
                    if (!a.isDestroyed()) progress.dismiss();
                    if (a.isDestroyed() || stop.get() || !snapshot.id.equals(a.project.id) || !a.editable()) {
                        file.delete();
                        if (!a.isDestroyed()) a.showLive();
                        return;
                    }
                    String uri = Uri.fromFile(file).toString();
                    a.edit("Layers merged", () -> {
                        int index = merge.replace(a.project, uri, json, exporter.spec().width, exporter.spec().height);
                        a.project.validate();
                        a.clearTimelineSelection();
                        a.selected = index;
                    });
                    for (int i = 0; i < a.project.clips.size(); i++) {
                        if (uri.equals(a.project.clips.get(i).uri)) { a.selectClip(i, false); return; }
                    }
                    file.delete();
                    a.showLive();
                });
            } catch (Exception error) {
                file.delete();
                a.main.post(() -> {
                    a.importing = false;
                    if (a.isDestroyed()) return;
                    progress.dismiss();
                    a.tell(stop.get() ? "Merge cancelled" : error instanceof IllegalArgumentException
                            ? error.getMessage() : "Merge failed. Check source media and free storage.");
                    a.showLive();
                });
            }
        });
    }
}
