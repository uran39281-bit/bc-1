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
        catch (android.content.pm.PackageManager.NameNotFoundException impossible) { return "1.5.13"; }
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

        section(shell, "Clearer controls", "Navy controls keep white labels and cyan icons visible during hover and press. Brighter outlines show pointer and keyboard focus, while selection keeps its green fill. The static wave detail is quieter and stays along the lower edge.");
        section(shell, "A header that fits", "The desktop header measures the project title, clock and actions at your text size. Narrow windows wrap controls into additional rows. Save retains keyboard focus as its status updates, so you can continue navigating with Tab.");
        section(shell, "More usable phone actions", "Phone layer actions and filters keep at least 48 dp of touch height while retaining their compact appearance. The previous UI Guardian fixes for the Effects Back button and preview-mode label remain included.");
        section(shell, "Accessible import updates", "Import Media exposes the current selection count and status to accessibility services. Progress updates use polite announcements. Done still confirms the batch before files are added to Project Media.");
        section(shell, "Your existing workspace", "The centered playback controls, pure-black unused preview space, Ruler and Trackpad, resizable panels, editing tools, ICE Lite integration and UI Guardian are retained. Saved projects and workspace preferences continue to work.");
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
