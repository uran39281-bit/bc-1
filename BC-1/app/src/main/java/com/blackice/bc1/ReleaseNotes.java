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
        catch (android.content.pm.PackageManager.NameNotFoundException impossible) { return "1.5.14"; }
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
        BlackIceDialog shell = new BlackIceDialog(activity, "Motion Demo", "Info",
                "BLACK ICE • Motion Lab • " + versionName(activity));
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

        section(shell, "Motion graphics in BLACK ICE", "This is a separate demo of the Android editor. Motion Lab uses the real timeline, editable layers, preview and export. Your regular BLACK ICE installation keeps its own projects and settings.");
        section(shell, "Open the motion demo", "The home screen creates a fresh twelve-second scene with a title, an illustrative map, a route, a moving marker and a callout. Every object is a separate named layer. Scrub or press Play to see the story build.");
        section(shell, "Change something immediately", "Select Headline and edit its text. Select a district or the route to change its points or color. Drag a layer in the preview, resize it, change its timing or replace the example with your own scene.");
        section(shell, "Editable animation", "Position, opacity and route reveal use keyframes. Changing an animated property adds or updates a key at the playhead. A filled diamond means a key is already there; pressing it removes that key.");
        section(shell, "Start from blank", "Start blank motion project opens a six-second 16:9 canvas with an editable background. Add text, shapes, a route or your own images using the editor controls.");
        section(shell, "Save your own version", "Save keeps the project editable in this demo. Export creates a finished video. Opening the sample again creates a new project, so earlier edits stay in Your projects.");
        section(shell, "Phone, DeX and mouse", "Use the phone layout or a wider DeX window. Select small or overlapping objects by their timeline names. The Quick tutorial on the home screen explains the first edits.");
        section(shell, "Sample story", "The map and 2.4 km distance are illustrative. Replace them with your own map, footage, titles and verified data when telling a real story.");
        TextView detail = BlackIceDialog.text(activity,
                "Demo build based on BLACK ICE 1.5.14. Reopen this screen from Settings → Patch notes.", 12, false);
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
