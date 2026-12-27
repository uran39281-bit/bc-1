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
        catch (android.content.pm.PackageManager.NameNotFoundException impossible) { return "1.6.0"; }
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

        section(shell, "Part 2 · Effects and motion", "BLACK ICE Candidate installs separately from build 60 and BLACK ICE Part 2. To transfer an edit, export a private .ice project in the old app and choose Import project in Candidate. Keep the old app and original media until you have checked the imported project.");
        section(shell, "1.6.0 · Editor controls", "Tap an effect to add it. Expand a card to adjust it or swipe its header right to remove it. In portrait, swipe from the left edge to go back. Find motion presets under Motion & Keyframe. Preview text as you type and choose a folder before exporting video or a project.");
        section(shell, "Tone Copy", "Open Color Looks and choose a reference image from Project Media or your device. Match the whole image or a region. Adjust color and contrast independently, protect skin and highlights, then animate Strength to fade the grade.");
        section(shell, "Chroma Key · Color Selector", "Sample the paused frame or a photo. Remove, keep or recolor a range with up to four samples. Refine edges and spill in the mask preview. Luma Key is available in the same card. Use the eyedropper in fill controls to reuse a color.");
        section(shell, "Color Mixer and wheels", "Edit eight color ranges independently, with separate shadow, midtone and highlight wheels in Color Balance. Color Essentials brings temperature, tint, saturation and vibrance together.");
        section(shell, "RGB curves and LUTs", "Use Tone Curve to edit master and RGB points, check clipping and set black and white levels. Color Looks accepts .cube files and stores a portable SDR lookup table with the project.");
        section(shell, "Effect order and comparison", "Select a stack entry to edit it. Reorder, duplicate or bypass effects and compare their contribution. Mix at zero leaves the input unchanged. Each visual layer can hold three effects.");
        section(shell, "Opacity during Play", "Opacity fades on SDR clips now use ICE Lite for playback. The editor rebuilds old previews automatically. The Media3 compatibility path blends a single video layer over black so transparency stays visible in the encoded picture.");
        section(shell, "Saved settings", "Switch modes without losing adjustments or strength keys. Existing edits keep their original effect IDs. Use Blending & Opacity for new opacity changes. Existing animated Opacity effects are preserved.");
        section(shell, "Timeline and workspace", "Long-press empty timeline space and drag, or drag with the left mouse button. Group selected items to keep editing them individually. Merge combines their content. You can also move, duplicate or delete the selection and undo the edit.");
        section(shell, "From the previous update", "The following controls remain available in this version.");
        section(shell, "Effects on every visual layer", "Select a video, photo, title, shape or visual overlay and open Effects. An empty stack opens the catalog. A layer with effects opens its current stack. Audio has its own controls. If nothing is selected, the catalog explains how to choose a layer.");
        section(shell, "Adjustment layers", "Add an adjustment layer above the footage you want to change. Trim its duration, stack effects and change the mix to fade the treatment across the layers below.");
        section(shell, "A more compact catalog", "Browse 28 cards with animated previews, including source-time Motion Tile, Shape & Gradient Mask and Echo & Trails. Lens Warp includes Swirl, Pixel & Print includes Halftone, and Glitch & CRT includes Scanlines. Search by an older name or preset to find its controls.");
        section(shell, "Drag to reorder", "Drag up or down with a finger or mouse. The timeline scrolls near the edge. Visual tracks, audio tracks and overlays keep their own ordering rules. Selection outlines are even on all sides, and empty tracks stay clear.");
        section(shell, "Text and Cinema", "Text replaces Favorites in Project Media and opens text settings. Edit a selected title or create a new one at the playhead. Shapes now includes Cinema, a pair of black letterbox bars that you can move, trim and style together.");
        section(shell, "Keyframes and style", "Add your first keyframe to reveal Previous, Next and the curve controls for that property. Removing the last key hides them. Copy style and Paste style let you transfer effects, gradients, transforms and optional animation.");
        section(shell, "Frame accuracy", "Frame buttons, keys and mapped actions follow the same frame grid. Turn on Frame counter in Settings to see the frame index. Split respects locks and selected overlays. Fit zooms out for long edits and a second tap restores the previous zoom.");
        section(shell, "Speed ramps", "Choose the start and end speeds and easing. The editor divides the ramp into 2–16 editable constant-speed pieces. Undo removes the whole ramp in one step. Pitch preservation is optional for supported speed changes.");
        section(shell, "A simpler workspace", "Projects brings Resume, New and Import together. Set the frame rate when creating a project. Compact screens hide redundant view switches and history buttons. The BLACK ICE wordmark no longer opens a menu. Save, Settings and Export keep their dedicated controls.");
        section(shell, "Phone and DeX", "The Add button has its own space. Preview quality stays clear of trim actions. Narrow layouts can reclaim space from an idle inspector. Tooltips help identify compact controls. Landscape uses one header row when space permits. You can hide the work clock and view total editing time in Project Settings.");
        section(shell, "Import Media", "Grant access to open the built-in browser directly. Use Files for the system picker. Drag the upper-right handle to resize the window. Search and selection clear separately. Import to Project Media or opt into timeline insertion in selection order.");
        section(shell, "Voice-over and ducking", "Record from the playhead after a three-second countdown. Playback stays paused during recording. Choose the narration clip to lower the Music track under speech, adjust attenuation and release, or bypass and restore ducking to compare.");
        section(shell, "Beats, silence and dialogue", "Analyze short audio windows to find beats. Listen to proposed cues and review additions before accepting them. Existing cues keep their places when the list fills up. Find silence marks quiet passages for review. Stereo conversion includes center dialogue from supported multichannel layouts.");
        section(shell, "Captions", "Start with Generate or Review. Resume and Discard appear when a matching job exists. Export subtitles groups SRT and VTT. The standard build keeps offline English transcription.");
        section(shell, "Shorts and templates", "Choose Duplicate as Shorts (9:16) from a project menu to create a vertical copy. Choose crop, fit or existing framing. Safe zone guides stay out of the render. Save a template to reuse an edit with shared local media.");
        section(shell, "Nested timelines", "Open Settings → Nested timelines to insert a saved SDR project as a rendered clip. You can open an editable copy and refresh the clip from a saved project. Nesting supports one level.");
        section(shell, "Selected range export", "Use the timeline loop range or press I and O to mark a highlight. Choose Selected range in Export for a video that starts at zero. Whole project remains the default. The original timeline stays intact.");
        section(shell, "Output checks", "Review resolution, negotiated frame rate, estimated storage and HDR warnings before rendering. Choose a preferred engine under Advanced. Export rechecks storage when the job starts. Updated still-image timing addresses missing frames in short compositions.");
        section(shell, "Share an editable .ice project", "Open Export → Export project (.ice). The encrypted file includes the timeline and all Project Media, including unused files and linked originals. Choose Export shared to use the public code " + com.blackice.bc1.editor.IceProjectCode.SHARED + " across versions. Anyone with the file can open it. Choose Private export to protect a project with a personal passphrase. Older private files still need their original passphrase.");
        section(shell, "Restore and protect originals", "Choose Import project to open .ice files or older project bundles. Import makes an editable copy. Reverse backups now carry the forward source. For older projects with a missing original, use Locate original in Layer Tools → Reverse. The editor checks project size before saving the bundle.");
        section(shell, "Preview and storage", "Renames, locks, markers and unused media can reuse the playback preview. Eligible longer projects cache eight-second sections, starting near the playhead. Storage manager separates cache, media and speech files and checks for references before offering cleanup.");
        section(shell, "Moving from build 57", "This preview installs separately. Keep your previous app. In each old project, use Settings → Export project + media bundle. In this app, choose Import project and verify the transferred media before removing any originals.");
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
