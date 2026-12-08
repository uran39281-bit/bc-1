package com.blackice.bc1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Versioned patch notes. Acknowledgement affects only this screen, never projects or engine settings. */
public final class ReleaseNotes {
    static final String PREFS = "black-ice-release-notes", ACK = "acknowledged-version";
    private ReleaseNotes() {}

    private static final class OpenNotes {
        final BlackIceDialog shell;
        final boolean automatic;
        final long version;
        final List<Runnable> afterClose = new ArrayList<>();
        boolean disposing;
        OpenNotes(BlackIceDialog shell, boolean automatic, long version) {
            this.shell = shell; this.automatic = automatic; this.version = version;
        }
    }

    static long versionCode(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
        } catch (android.content.pm.PackageManager.NameNotFoundException impossible) {
            throw new IllegalStateException("Installed app version is unavailable", impossible);
        }
    }

    private static String versionName(Context context) {
        try { return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName; }
        catch (android.content.pm.PackageManager.NameNotFoundException impossible) { return "1.5.11"; }
    }

    public static boolean needsAcknowledgement(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(ACK, -1) < versionCode(context);
    }

    private static OpenNotes open(Activity activity) {
        Object value = activity.getWindow().getDecorView().getTag(R.id.black_ice_release_notes);
        return value instanceof OpenNotes ? (OpenNotes) value : null;
    }

    public static AlertDialog visibleDialog(Activity activity) {
        OpenNotes notes = open(activity);
        return notes != null && notes.shell.dialog.isShowing() ? notes.shell.dialog : null;
    }

    public static AlertDialog maybeShow(Activity activity) { return show(activity, true); }

    /** automatic=true shows once per installed version; false reopens the same notes from Settings. */
    public static AlertDialog show(Activity activity, boolean automatic) {
        if (activity.isFinishing() || activity.isDestroyed()) return null;
        OpenNotes existing = open(activity);
        if (existing != null && existing.shell.dialog.isShowing()) return existing.shell.dialog;
        if (automatic && !needsAcknowledgement(activity)) return null;
        long version = versionCode(activity);
        BlackIceDialog shell = new BlackIceDialog(activity, "Patch notes", "Info",
                "BLACK ICE • Version " + versionName(activity) + " (build " + version + ")");
        OpenNotes notes = new OpenNotes(shell, automatic, version);
        activity.getWindow().getDecorView().setTag(R.id.black_ice_release_notes, notes);

        ViewGroup header = (ViewGroup) shell.root.getChildAt(0);
        ImageView logo = (ImageView) header.getChildAt(0);
        logo.setImageResource(R.drawable.ic_black_ice);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setContentDescription("BLACK ICE BI logo");
        logo.getLayoutParams().width = logo.getLayoutParams().height = shell.dp(48);
        TextView title = (TextView) ((ViewGroup) header.getChildAt(1)).getChildAt(0);
        title.setTextColor(BlackIceTheme.ACCENT);

        section(shell, "Phone preview", "Unused preview space is pure black. The project stays centered at its original aspect ratio, with the rounded preview outline visible on every side as the workspace changes size.");
        section(shell, "Clearer phone controls", "Back and Save use matching dimensions with more space beside the project name. Undo and Redo sit before Backward, Play/Pause and Forward, and show when an action is available. Empty timeline tracks have a clean background.");
        section(shell, "Dismiss Add Media", "Tap or click the exposed timeline outside the Add Media panel to close it. That first gesture closes the panel without editing the timeline underneath.");
        section(shell, "Import Media", "Choose Browse in BLACK ICE for the built-in browser, or Open Device Files for Android’s file picker. Select one or more files, review your selection, then press Done to add them to Project Media.");
        section(shell, "Ready for your project", "Imported files stay in the media pool until you place them on the timeline. The import window adapts to phone and desktop-style windows, keeping its browsing choices and Done control accessible.");
        section(shell, "Your existing workspace", "The v1.5.10 Effect Catalog, resizable panels, saved workspace preferences, ICE Lite integration and UI Guardian remain available. Settings → Reset Workspace restores the default layout.");
        TextView detail = BlackIceDialog.text(activity,
                "Additional mouse buttons and system-reserved shortcuts depend on Android and the connected device. Reopen this screen from Settings → Patch notes.", 12, false);
        detail.setTextColor(BlackIceTheme.MUTED);
        detail.setPadding(0, shell.dp(8), 0, 0);
        shell.content.addView(detail);
        shell.footer(automatic ? "Continue" : "Close", true, shell.dialog::dismiss);
        shell.dialog.setCanceledOnTouchOutside(false);
        shell.show();
        shell.dialog.setOnDismissListener(dialog -> {
            if (open(activity) == notes)
                activity.getWindow().getDecorView().setTag(R.id.black_ice_release_notes, null);
            if (notes.disposing || activity.isDestroyed() || activity.isFinishing() || activity.isChangingConfigurations()) return;
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(ACK, notes.version).apply();
            for (Runnable action : new ArrayList<>(notes.afterClose)) action.run();
        });
        return shell.dialog;
    }

    private static void section(BlackIceDialog shell, String title, String description) {
        TextView heading = BlackIceDialog.text(shell.a, title, 16, true);
        heading.setTextColor(BlackIceTheme.ACCENT);
        heading.setPadding(0, shell.content.getChildCount() == 0 ? 0 : shell.dp(16), 0, shell.dp(4));
        shell.content.addView(heading);
        TextView text = BlackIceDialog.text(shell.a, description, 14, false);
        text.setLineSpacing(shell.dp(2), 1);
        shell.content.addView(text);
    }

    /** Recovery can continue after reading the notes without opening a second window over them. */
    static void whenClosed(Activity activity, Runnable action) {
        OpenNotes notes = open(activity);
        if (notes != null && notes.shell.dialog.isShowing()) notes.afterClose.add(action);
        else action.run();
    }

    /** Rebuild the bounded modal for a resized phone/tablet/DeX window without acknowledging it. */
    public static void reflow(Activity activity) {
        OpenNotes old = open(activity);
        if (old == null || !old.shell.dialog.isShowing()) return;
        int scroll = ((ScrollView) old.shell.content.getParent()).getScrollY();
        List<Runnable> after = new ArrayList<>(old.afterClose);
        dismiss(activity);
        show(activity, old.automatic);
        OpenNotes replacement = open(activity);
        if (replacement != null) {
            replacement.afterClose.addAll(after);
            ScrollView view = (ScrollView) replacement.shell.content.getParent();
            view.post(() -> view.scrollTo(0, scroll));
        } else for (Runnable action : after) action.run();
    }

    /** Lifecycle teardown is not an acknowledgement; the next launch must still show unread notes. */
    public static void dismiss(Activity activity) {
        OpenNotes notes = open(activity);
        if (notes == null) return;
        notes.disposing = true;
        activity.getWindow().getDecorView().setTag(R.id.black_ice_release_notes, null);
        notes.shell.dialog.dismiss();
    }
}
