package com.blackice.bc1;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import com.blackice.bc1.editor.ExportService;

/** Remember a user-chosen folder, never a previously written output document. */
final class ExportDestination {
    private ExportDestination() {}
    static final int PICK_FOLDER = 4978;
    private static final String FOLDER = "export.folder";
    private static final String OWNED = "export.folder.owned";
    private static final int GRANTS = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(ExportService.PREFS, Context.MODE_PRIVATE);
    }
    private static int grants(Context c, Uri tree) {
        for (UriPermission permission : c.getContentResolver().getPersistedUriPermissions()) {
            if (tree.equals(permission.getUri()))
                return (permission.isReadPermission() ? Intent.FLAG_GRANT_READ_URI_PERMISSION : 0)
                     | (permission.isWritePermission() ? Intent.FLAG_GRANT_WRITE_URI_PERMISSION : 0);
        }
        return 0;
    }
    private static void release(Context c, String previous, int owned) {
        if (previous == null || (owned & GRANTS) == 0) return;
        // Leave permissions already held by the media library alone.
        try { c.getContentResolver().releasePersistableUriPermission(Uri.parse(previous), owned & GRANTS); }
        catch (SecurityException | IllegalArgumentException ignored) { }
    }
    static void askEachTime(Context c) {
        SharedPreferences p = prefs(c);
        String previous = p.getString(FOLDER, null);
        int owned = p.getInt(OWNED, 0);
        p.edit().remove(FOLDER).remove(OWNED).apply();
        release(c, previous, owned);
    }
    static Uri saved(Context c) {
        String stored = prefs(c).getString(FOLDER, null);
        if (stored == null) return null;
        Uri tree = Uri.parse(stored);
        if (DocumentsContract.isTreeUri(tree) && grants(c, tree) == GRANTS) return tree;
        askEachTime(c);
        return null;
    }
    private static Uri directory(Uri tree) {
        return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
    }
    // Providers can use opaque document IDs. Ask for the human-readable name on a worker.
    static String label(Context c, Uri tree) {
        try (Cursor cur = c.getContentResolver().query(directory(tree),
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) return cur.getString(0);
        } catch (RuntimeException ignored) { }
        return "Selected folder";
    }
    static void pick(EditorActivity a, Uri current) {
        if (a.exportPickerPending || a.exportCreating) return;
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(GRANTS | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        if (current != null) pick.putExtra(DocumentsContract.EXTRA_INITIAL_URI, directory(current));
        try {
            a.exportPickerPending = true;
            a.startActivityForResult(pick, PICK_FOLDER);
            a.exportFormDialog.dismiss();
        } catch (RuntimeException ex) {
            a.exportPickerPending = false;
            a.tell("Cannot choose a folder. Use the file picker instead.");
        }
    }
    static void picked(EditorActivity a, Intent result) {
        a.exportPickerPending = false;
        if (result != null && result.getData() != null) {
            Uri tree = result.getData();
            try {
                if (!DocumentsContract.isTreeUri(tree) || (result.getFlags() & GRANTS) != GRANTS)
                    throw new SecurityException("A writable folder is required");
                SharedPreferences p = prefs(a);
                String previous = p.getString(FOLDER, null);
                int owned = p.getInt(OWNED, 0);
                int added = GRANTS & ~grants(a, tree);
                boolean same = tree.toString().equals(previous);
                a.getContentResolver().takePersistableUriPermission(tree, GRANTS);
                p.edit().putString(FOLDER, tree.toString()).putInt(OWNED, same ? owned | added : added).apply();
                if (!same) release(a, previous, owned);
            } catch (RuntimeException ex) {
                a.tell("Folder access was not granted. Choose a writable folder.");
            }
        }
        reopen(a);
    }
    static void reopen(EditorActivity a) {
        if (a.loading) a.restoreExportForm = true;
        else ExportWorkspace.show(a);
    }

    static void create(EditorActivity a, String name, Uri tree, boolean ice) {
        if (a.exportPickerPending || a.exportCreating) return;
        String mime = ice ? "application/vnd.blackice.project" : "video/mp4";
        if (tree == null) {
            // Some providers support only individual documents. Retain that export route.
            Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType(mime)
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, name);
            try {
                a.exportPickerPending = true;
                a.startActivityForResult(picker, ice ? IceExchange.REQUEST : EditorActivity.EXPORT);
                a.exportFormDialog.dismiss();
            } catch (RuntimeException ex) {
                a.exportPickerPending = false;
                if (ice) IceExchange.clear(a);
                a.tell("Cannot open the document picker.");
            }
            return;
        }
        // Create a fresh child only after the final button (and sharing choice for .ice).
        // Never open the tree itself for writing, or overwrite the previous file.
        AlertDialog origin = a.exportFormDialog;
        a.exportCreating = true;
        a.io.execute(() -> {
            Uri child = null;
            try {
                child = DocumentsContract.createDocument(a.getContentResolver(), directory(tree), mime, name);
            } catch (Exception ignored) { }
            Uri output = child;
            a.main.post(() -> {
                a.exportCreating = false;
                if (a.isDestroyed() || a.isFinishing() || !origin.isShowing() || a.exportFormDialog != origin) {
                    if (ice) IceExchange.clear(a);
                    // The activity executor may have shut down during rotation.
                    if (output != null) new Thread(() -> discard(a, output), "export-cleanup").start();
                    return;
                }
                if (output == null) {
                    if (ice) IceExchange.clear(a);
                    a.tell("Cannot create a file here. Change the destination.");
                    return;
                }
                origin.dismiss();
                if (ice) IceExchange.picked(a, output);
                else a.startExport(output);
            });
        });
    }

    static void discard(Context c, Uri uri) {
        try { DocumentsContract.deleteDocument(c.getContentResolver(), uri); }
        catch (Exception ignored) { }
    }
}
