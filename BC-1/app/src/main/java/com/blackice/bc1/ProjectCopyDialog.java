package com.blackice.bc1;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.MediaImporter;
import com.blackice.bc1.editor.ProjectCopies;
import com.blackice.bc1.editor.ProjectStore;

import java.util.function.Consumer;

/** Shared choices for Home and the editor. The saved project is never used as a working copy. */
final class ProjectCopyDialog {
    private ProjectCopyDialog() {}

    static void name(Activity a, boolean saving, String initial, Consumer<String> accept, Runnable remove) {
        EditText input = new EditText(a);
        input.setSingleLine(true);
        input.setText(initial);
        input.setSelectAllOnFocus(true);
        input.setContentDescription(saving ? "Template name" : "Project name");
        AlertDialog.Builder builder = new TraceDialogBuilder(a)
                .setTitle(saving ? "Save as template" : "New project from template")
                .setMessage(saving
                        ? "Keep this timeline, settings and links to the source media. Start a fresh copy from Templates on the Projects screen."
                        : "Choose a name for the new project. Edits to this copy leave your template unchanged.")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(saving ? "Save" : "Create", null);
        if (remove != null) builder.setNeutralButton("Delete template", (d, which) -> remove.run());
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = input.getText().toString().trim();
            if (text.isBlank() || text.length() > 120) {
                input.setError("Use 1–120 characters");
                return;
            }
            dialog.dismiss();
            accept.accept(text);
        }));
        dialog.show();
    }

    static void framing(Activity a, EditProject project, Consumer<ProjectCopies.Framing> accept) {
        boolean canFrame = false;
        for (EditProject.Clip c : project.clips) {
            if (c.track == 0 && !c.audioOnly && c.parentId == null) { canFrame = true; break; }
        }
        framing(a, canFrame, accept);
    }

    static void framing(Activity a, boolean canFrame, Consumer<ProjectCopies.Framing> accept) {
        int gap = Math.round(16 * a.getResources().getDisplayMetrics().density);
        RadioGroup options = new RadioGroup(a);
        options.setPadding(gap, gap, gap, gap);
        TextView explanation = new TextView(a);
        explanation.setText(canFrame
                ? "Use the opening shot of each independent main clip to set its framing. Motion and other layers carry over. Your original stays unchanged."
                : "Create a vertical copy with the current layer settings. Your original stays unchanged.");
        explanation.setPadding(0, 0, 0, gap);
        options.addView(explanation);
        for (ProjectCopies.Framing mode : ProjectCopies.Framing.values()) {
            if (!canFrame && mode != ProjectCopies.Framing.KEEP) continue;
            RadioButton button = new RadioButton(a);
            button.setId(View.generateViewId());
            button.setTag(mode);
            button.setText(mode == ProjectCopies.Framing.FILL ? "Fill screen · center crop"
                    : mode == ProjectCopies.Framing.FIT ? "Fit whole shot · allow black bars"
                    : "Keep existing transforms");
            button.setMinHeight(gap * 3);
            options.addView(button);
            if (options.getCheckedRadioButtonId() == -1) options.check(button.getId());
        }
        ScrollView scroll = new ScrollView(a);
        scroll.addView(options);
        new TraceDialogBuilder(a).setTitle("Shorts copy · 9:16").setView(scroll)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create copy", (dialog, which) -> {
                    View selected = options.findViewById(options.getCheckedRadioButtonId());
                    if (selected != null) accept.accept((ProjectCopies.Framing)selected.getTag());
                }).show();
    }

    static void fromEditor(EditorActivity a, boolean asShorts) {
        if (!a.editable() || a.liveBefore != null) return;
        a.pausePlayback();
        String id = a.project.id;
        if (asShorts) framing(a, a.project, mode -> save(a, id, null, mode));
        else name(a, true, a.project.name, name -> save(a, id, name, null), null);
    }

    private static void save(EditorActivity a, String id, String name, ProjectCopies.Framing mode) {
        if (!id.equals(a.project.id) || !a.editable() || a.liveBefore != null) return;
        EditProject current = a.project.copy();
        long revision = a.editRevision;
        a.tell(mode == null ? "Saving template…" : "Creating Shorts copy…");
        a.io.execute(() -> {
            try {
                if (mode == null) {
                    ProjectStore.templates(a).save(ProjectCopies.fresh(current, name));
                    a.main.post(() -> {
                        if (!a.isDestroyed()) a.tell("Template saved in Projects → Templates");
                    });
                } else {
                    EditProject copy = ProjectCopies.shorts(current, mode,
                            (uri, image) -> MediaImporter.measure(a, uri, image));
                    a.store.save(copy);
                    a.main.post(() -> {
                        if (a.isDestroyed() || a.isFinishing()) return;
                        if (a.active && id.equals(a.project.id) && revision == a.editRevision
                                && a.liveBefore == null && a.editable()) {
                            if (a.settingsDialog != null) a.settingsDialog.dismiss();
                            a.openProject(copy.id);
                        } else a.tell("Shorts copy saved in Projects");
                    });
                }
            } catch (Exception error) {
                a.main.post(() -> {
                    if (!a.isDestroyed() && !a.isFinishing())
                        new TraceDialogBuilder(a).setTitle("Could not save copy")
                                .setMessage(error.getMessage()).setPositiveButton("OK", null).show();
                });
            }
        });
    }
}
