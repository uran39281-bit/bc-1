package com.blackice.bc1;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectBundle;
import com.blackice.bc1.editor.ProjectStore;
import java.util.Arrays;
import java.util.function.Consumer;

/** Portable offline sharing. Passphrases never enter intents, preferences or saved state. */
final class IceExchange {
    private IceExchange() {}
    static final int REQUEST = 3816;

    private static EditText field(BlackIceDialog shell, String label) {
        EditText field = BlackIceDialog.field(shell.a, label, "");
        field.setHint(label);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_ACTION_DONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = shell.dp(12);
        shell.content.addView(field, lp);
        return field;
    }

    static void prompt(Activity a, boolean creating, Consumer<char[]> done) {
        if (a.isDestroyed() || a.isFinishing()) return;
        BlackIceDialog shell = new BlackIceDialog(a, creating ? "Export project (.ice)" : "Unlock project",
                "Lock", null);
        String explanation = creating
                ? "Includes the complete project and all Project Media, even unused items. Share your passphrase separately. BLACK ICE cannot recover it."
                : "Enter the passphrase from the sender. BLACK ICE will import an editable copy.";
        shell.content.addView(BlackIceDialog.text(a, explanation, 14, false));
        EditText first = field(shell, "Project passphrase");
        EditText second = creating ? field(shell, "Confirm passphrase") : null;
        shell.footer("Cancel", false, shell.dialog::dismiss);
        shell.footer(creating ? "Choose destination" : "Import project", true, () -> {
            if (first.length() == 0 || (creating && (first.length() < 12 || TextUtils.getTrimmedLength(first.getText()) == 0))) {
                first.setError(creating ? "Use at least 12 characters." : "Enter the project passphrase.");
                first.requestFocus();
                return;
            }
            if (second != null && !TextUtils.equals(first.getText(), second.getText())) {
                second.setError("Passphrases must match.");
                second.requestFocus();
                return;
            }
            char[] secret = new char[first.length()];
            first.getText().getChars(0, first.length(), secret, 0);
            shell.dialog.dismiss();
            done.accept(secret);
        });
        shell.show();
        shell.dialog.setOnDismissListener(d -> {
            first.getText().clear();
            if (second != null) second.getText().clear();
        });
    }

    static void clear(EditorActivity a) {
        if (a.icePassphrase != null) Arrays.fill(a.icePassphrase, '\0');
        a.icePassphrase = null;
    }

    static void choose(EditorActivity a) {
        if (!a.editable() || a.exportPickerPending) return;
        prompt(a, true, secret -> {
            clear(a);
            a.icePassphrase = secret;
            String name = a.project.name.replaceAll("[^a-zA-Z0-9 ._-]", "_").trim();
            if (name.isEmpty()) name = "Black-Ice-project";
            try {
                a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/vnd.blackice.project")
                        .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, name + ".ice"), REQUEST);
                if (a.exportFormDialog != null) a.exportFormDialog.dismiss();
            } catch (RuntimeException error) {
                clear(a);
                a.tell("Could not open the document picker.");
            }
        });
    }

    static void picked(EditorActivity a, Uri target) {
        if (target == null) { clear(a); return; }
        if (a.icePassphrase == null || !a.editable()) {
            clear(a);
            a.io.execute(() -> discard(a, target));
            a.tell("Please export the .ice project again.");
            return;
        }
        char[] secret = a.icePassphrase;
        a.icePassphrase = null;
        transfer(a, REQUEST, target, secret);
    }

    private static void discard(EditorActivity a, Uri target) {
        try { android.provider.DocumentsContract.deleteDocument(a.getContentResolver(), target); }
        catch (Exception ignored) { /* A provider can deny deletion. */ }
    }

    static void transfer(EditorActivity a, int request, Uri uri, char[] secret) {
        if (!a.editable()) {
            if (secret != null) Arrays.fill(secret, '\0');
            return;
        }
        a.saveNow();
        boolean restore = request == EditorActivity.RESTORE;
        EditProject snapshot = restore ? null : ProjectStore.snapshot(a.project);
        a.importing = true;
        a.tell(restore ? "Opening project…" : "Saving project and media…");
        a.io.execute(() -> {
            try {
                if (restore) {
                    EditProject restored = ProjectBundle.read(a, a.getContentResolver().openInputStream(uri), secret);
                    a.main.post(() -> {
                        a.importing = false;
                        if (!a.isDestroyed()) a.openProject(restored.id);
                    });
                } else {
                    if (request == REQUEST)
                        ProjectBundle.writeIce(a, snapshot, a.getContentResolver().openOutputStream(uri, "wt"), secret);
                    else ProjectBundle.write(a, snapshot, a.getContentResolver().openOutputStream(uri, "wt"));
                    a.main.post(() -> {
                        a.importing = false;
                        if (!a.isDestroyed()) a.tell(request == REQUEST ? "Encrypted .ice project saved" : "Project bundle saved");
                    });
                }
            } catch (ProjectBundle.NeedsPassphrase challenge) {
                a.main.post(() -> {
                    a.importing = false;
                    prompt(a, false, entered -> transfer(a, request, uri, entered));
                });
            } catch (Exception failure) {
                if (!restore) discard(a, uri);
                a.main.post(() -> {
                    a.importing = false;
                    if (!a.isDestroyed()) a.tell("Project transfer failed: " + failure.getMessage());
                });
            } finally { if (secret != null) Arrays.fill(secret, '\0'); }
        });
    }
}
