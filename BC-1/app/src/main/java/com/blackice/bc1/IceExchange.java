package com.blackice.bc1;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.IceProjectCode;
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

    // Resizing the editor can replace the underlying Export form on phone or DeX.
    private static void showPrompt(BlackIceDialog shell, AlertDialog origin, Runnable cleanup) {
        if (origin == null) {
            shell.show();
            shell.dialog.setOnDismissListener(d -> cleanup.run());
            return;
        }
        View parent = origin.getWindow().getDecorView();
        View.OnAttachStateChangeListener listener = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) { shell.dialog.dismiss(); }
        };
        parent.addOnAttachStateChangeListener(listener);
        shell.show();
        shell.dialog.setOnDismissListener(d -> {
            parent.removeOnAttachStateChangeListener(listener);
            cleanup.run();
        });
    }

    static void unlock(Activity a, Consumer<char[]> done) {
        sharingChoice(a, null, done);
    }

    private static void sharingChoice(Activity a, AlertDialog origin, Consumer<char[]> done) {
        if (a.isDestroyed() || a.isFinishing()) return;
        boolean creating = origin != null;
        BlackIceDialog shell = new BlackIceDialog(a, creating ? "Export project (.ice)" : "Unlock project",
                creating ? "Export" : "Lock", null);
        if (creating) {
            shell.content.addView(BlackIceDialog.text(a,
                    "Anyone with a shared file can open the project and all Project Media, including unused files.",
                    14, false));
            shell.content.addView(BlackIceDialog.text(a, "Public code for all versions", 14, true));
            TextView code = BlackIceDialog.text(a, IceProjectCode.SHARED, 18, true);
            code.setTextIsSelectable(true);
            code.setTextDirection(View.TEXT_DIRECTION_LTR);
            code.setMinHeight(shell.dp(48));
            code.setGravity(Gravity.CENTER);
            shell.content.addView(code);
            shell.content.addView(BlackIceDialog.text(a,
                    "BLACK ICE supplies this code automatically. In older versions, enter the code shown above.",
                    14, false));
        } else {
            shell.content.addView(BlackIceDialog.text(a,
                    "Shared projects open without typing a code. Private projects need their original passphrase.",
                    14, false));
        }
        shell.content.addView(BlackIceDialog.action(a, creating ? "Private export" : "Enter passphrase", false, () -> {
            if (!shell.dialog.isShowing() || (creating && !origin.isShowing())) return;
            shell.dialog.dismiss();
            privatePrompt(a, origin, done);
        }));
        shell.footer("Cancel", false, shell.dialog::dismiss);
        shell.footer(creating ? "Export shared" : "Open shared project", true, () -> {
            if (!shell.dialog.isShowing()) return;
            shell.dialog.dismiss();
            done.accept(IceProjectCode.shared());
        });
        showPrompt(shell, origin, () -> {});
    }

    private static void privatePrompt(Activity a, AlertDialog origin, Consumer<char[]> done) {
        if (a.isDestroyed() || a.isFinishing()) return;
        boolean creating = origin != null;
        BlackIceDialog shell = new BlackIceDialog(a, creating ? "Private export" : "Private project",
                "Lock", null);
        String explanation = creating
                ? "Includes the complete project and all Project Media, even unused items. Share your passphrase separately. BLACK ICE cannot recover it."
                : "Enter the original passphrase. BLACK ICE imports an editable copy.";
        shell.content.addView(BlackIceDialog.text(a, explanation, 14, false));
        EditText first = field(shell, "Project passphrase");
        EditText second = creating ? field(shell, "Confirm passphrase") : null;
        shell.footer("Cancel", false, shell.dialog::dismiss);
        shell.footer(creating ? "Export project" : "Import project", true, () -> {
            if (!shell.dialog.isShowing()) return;
            if (first.length() == 0 || (creating && (first.length() < 12 || TextUtils.getTrimmedLength(first.getText()) == 0))) {
                first.setError(creating ? "Use at least 12 characters." : "Enter the project passphrase.");
                first.requestFocus();
                return;
            }
            if (creating && IceProjectCode.SHARED.contentEquals(first.getText())) {
                first.setError("The shared code is public. Use a private passphrase.");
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
        showPrompt(shell, origin, () -> {
            first.getText().clear();
            if (second != null) second.getText().clear();
        });
    }

    static void clear(EditorActivity a) {
        if (a.icePassphrase != null) Arrays.fill(a.icePassphrase, '\0');
        a.icePassphrase = null;
    }

    static void choose(EditorActivity a, String name, Uri folder) {
        if (!a.editable() || a.exportPickerPending || a.exportCreating) return;
        AlertDialog origin = a.exportFormDialog;
        if (origin == null || !origin.isShowing()) return;
        sharingChoice(a, origin, secret -> {
            if (!origin.isShowing() || origin != a.exportFormDialog || a.isDestroyed() || a.isFinishing()
                    || a.exportCreating || a.exportPickerPending || !a.editable()) {
                Arrays.fill(secret, '\0');
                return;
            }
            clear(a);
            a.icePassphrase = secret;
            ExportDestination.create(a, name, folder, true);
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
                    unlock(a, entered -> transfer(a, request, uri, entered));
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
