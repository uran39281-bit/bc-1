package com.blackice.bc1;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Bundle;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.MediaImporter;
import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

/** A confirmed media batch survives Activity replacement without importing it twice. */
final class MediaPoolImport {
    private static final Map<String, Batch> ACTIVE = new LinkedHashMap<>();
    private static final LinkedHashMap<String, Receipt> FINISHED = new LinkedHashMap<>();
    private static final ExecutorService COPIER = Executors.newSingleThreadExecutor(r -> new Thread(r, "bc1-media-import"));
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private MediaPoolImport() {}

    static boolean pending(String projectId) { return ACTIVE.containsKey(projectId); }

    static void save(EditorActivity activity, Bundle state) {
        Batch batch = ACTIVE.get(activity.project.id);
        if (batch != null && batch.owner.get() == activity) {
            batch.saved = true;
            state.putString("confirmed-pool-import", batch.id);
        }
    }

    static void begin(EditorActivity activity, List<Uri> requested, Consumer<MediaImportResult> completion) {
        LinkedHashSet<Uri> unique = new LinkedHashSet<>();
        if (requested != null) for (Uri uri : requested) if (uri != null) unique.add(uri);
        if (unique.isEmpty()) {
            completion.accept(new MediaImportResult(Collections.emptyList(), Collections.singletonList("Select at least one supported file.")));
            return;
        }
        if (!activity.editable() || ACTIVE.containsKey(activity.project.id)) {
            completion.accept(new MediaImportResult(Collections.emptyList(), Collections.singletonList("Finish the current operation before importing media.")));
            return;
        }
        CrashLogs.operation("Imported");
        ActionTrace.context(activity);
        Batch batch = new Batch(activity, new ArrayList<>(unique), completion);
        ACTIVE.put(batch.projectId, batch);
        activity.importing = true;
        activity.tell("Importing media copies…");
        activity.syncPosition();
        batch.future = COPIER.submit(batch::copy);
    }

    /** Called after the retained project and the import-window draft have both been restored. */
    static void attach(EditorActivity activity) {
        Batch batch = ACTIVE.get(activity.project.id);
        String restored = activity.restoredPoolImport;
        activity.restoredPoolImport = null;
        if (batch == null || batch.cancelled) {
            Receipt receipt = restored == null ? null : FINISHED.remove(restored);
            if (receipt != null && receipt.projectId.equals(activity.project.id)) {
                activity.importing = false;
                activity.mediaImportWindow.onImportCompleted(receipt.result);
            }
            return;
        }
        batch.owner = new WeakReference<>(activity);
        batch.completion = activity.mediaImportWindow::onImportCompleted;
        activity.importing = true;
        activity.mediaImportWindow.onImportResumed();
        activity.syncPosition();
        batch.deliver();
    }

    static void detach(EditorActivity activity, boolean recreating) {
        if (!recreating) FINISHED.entrySet().removeIf(entry -> entry.getValue().projectId.equals(activity.project.id));
        Batch batch = ACTIVE.get(activity.project.id);
        if (batch == null || batch.owner.get() != activity) return;
        batch.owner.clear();
        batch.completion = null;
        if (recreating) return;
        ACTIVE.remove(batch.projectId);
        batch.cancelled = true;
        if (batch.future != null) batch.future.cancel(true);
        if (batch.finished) batch.discardCopies();
        batch.trace.end("cancelled");
    }

    /** Place each selected source after the previous one without moving existing layers.
     * Keep main-track gaps for audio-only selections and avoid activating a pending cut. */
    static List<EditProject.Clip> sequence(EditProject project,List<EditProject.Clip> sources) {
        if (project.clips.size()+sources.size()>100)
            throw new IllegalArgumentException("The timeline holds 100 clips. Turn off Append or select fewer files.");
        List<EditProject.Clip> result = new ArrayList<>();
        long cursor=project.durationMs();
        int base=project.lastBase();
        long mainEnd=base<0?0:project.placements().get(base).endMs;
        boolean pendingTransition=base>=0&&project.clips.get(base).transition>=0;
        for (EditProject.Clip source:sources) {
            EditProject.Clip clip=EditProject.asset(source);
            int first=clip.audioOnly?EditProject.AUDIO_FIRST:0;
            int last=clip.audioOnly?EditProject.AUDIO_LAST:EditProject.LAST_LAYER;
            if (first==0&&pendingTransition&&cursor==mainEnd) first=1;
            while (first<=last&&project.tracks[first].locked) first++;
            if (first>last) throw new IllegalArgumentException("Unlock a compatible track or turn off Append to timeline.");
            clip.track=first;
            if (first==0) {
                clip.gapMs=cursor-mainEnd;
                mainEnd=cursor+clip.durationMs();pendingTransition=false;
            } else clip.startMs=cursor;
            cursor+=clip.durationMs();
            result.add(clip);
        }
        return result;
    }

    private static final class Receipt {
        final String projectId;
        final MediaImportResult result;
        Receipt(String projectId, MediaImportResult result) { this.projectId = projectId; this.result = result; }
    }

    private static final class Batch {
        final Context context;
        final String projectId;
        final String id = UUID.randomUUID().toString();
        final List<Uri> sources;
        final int capacity;
        final boolean appendToTimeline;
        final LinkedHashMap<Uri, EditProject.Clip> copies = new LinkedHashMap<>();
        final List<String> errors = new ArrayList<>();
        final ActionTrace.Span trace = ActionTrace.begin("media_import_batch");
        WeakReference<EditorActivity> owner;
        Consumer<MediaImportResult> completion;
        Future<?> future;
        volatile boolean cancelled;
        boolean finished, delivered, saved;

        Batch(EditorActivity activity, List<Uri> sources, Consumer<MediaImportResult> completion) {
            context = activity.getApplicationContext();
            projectId = activity.project.id;
            this.sources = sources;
            appendToTimeline = activity.mediaImportWindow.appendToTimeline;
            capacity = Math.max(0, EditProject.LIBRARY_LIMIT - activity.project.library.size());
            owner = new WeakReference<>(activity);
            this.completion = completion;
        }

        void copy() {
            trace.started();
            String parent = ActionTrace.enter(trace);
            int overLimit = 0;
            try {
                MediaImporter importer = new MediaImporter(context);
                for (Uri uri : sources) {
                    if (cancelled || Thread.currentThread().isInterrupted()) break;
                    if (copies.size() >= capacity) { overLimit++; continue; }
                    try { copies.put(uri, importer.importClip(uri, false)); }
                    catch (Exception error) {
                        if (cancelled || Thread.currentThread().isInterrupted()) break;
                        CrashLogs.record("Media import failed", error);
                        errors.add(error.getMessage() == null ? "A selected file could not be imported." : error.getMessage());
                    }
                }
                if (overLimit > 0) errors.add("Project Media holds up to " + EditProject.LIBRARY_LIMIT + " items. " + overLimit + " selected file(s) could not be added.");
            } finally { ActionTrace.leave(parent); }
            MAIN.post(() -> {
                finished = true;
                if (cancelled) { discardCopies(); return; }
                deliver();
            });
        }

        void deliver() {
            if (!finished || delivered || cancelled) return;
            EditorActivity activity = owner.get();
            if (activity == null || activity.isDestroyed() || activity.isFinishing() || activity.loading) return;
            if (!projectId.equals(activity.project.id)) {
                cancelled = true;
                ACTIVE.remove(projectId);
                discardCopies();
                trace.end("cancelled");
                return;
            }
            delivered = true;
            ACTIVE.remove(projectId);
            activity.importing = false;
            List<Uri> imported = new ArrayList<>();
            List<EditProject.Clip> accepted = new ArrayList<>();
            int room = Math.max(0, EditProject.LIBRARY_LIMIT - activity.project.library.size());
            for (EditProject.Clip clip : copies.values()) if (accepted.size() < room) accepted.add(clip);
            // Prepare placements before the transaction so an unavailable lane never
            // produces a silent, partial sequence or modifies the original project.
            List<EditProject.Clip> timeline = new ArrayList<>();
            if (appendToTimeline && !accepted.isEmpty()) {
                try { timeline.addAll(sequence(activity.project, accepted)); }
                catch (IllegalArgumentException e) { errors.add(e.getMessage()); accepted.clear(); }
            }
            if (!accepted.isEmpty()) {
                // The existing edit transaction validates, records one undo entry, and rolls back on failure.
                activity.edit("Added " + accepted.size() + " item(s) to Project Media", () -> {
                    for (EditProject.Clip clip : accepted) activity.project.library.add(EditProject.asset(clip));
                    activity.project.clips.addAll(timeline);
                });
            }
            for (Map.Entry<Uri, EditProject.Clip> entry : copies.entrySet()) {
                if (activity.project.libraryIndex(entry.getValue().uri) >= 0) imported.add(entry.getKey());
                else {
                    discard(entry.getValue());
                    if (errors.isEmpty()) errors.add("A selected file could not be added to Project Media. Review the selection and try again.");
                }
            }
            if (!imported.isEmpty()) {
                activity.mediaKind = com.blackice.bc1.editor.MediaFilter.Kind.ALL;
                activity.favoritesOnly = false;
                activity.mediaQuery = "";
                activity.renderMediaBrowser();
                for (EditProject.Clip clip : timeline) if (clip.audioOnly) activity.loadWaveform(clip,true);
            }
            if (!errors.isEmpty()) activity.tell("Import issue: " + String.join("; ", errors));
            else activity.tell("Added " + imported.size() + " item(s) to Project Media" +
                (appendToTimeline ? " and the timeline" : " • drag onto the timeline"));
            activity.syncPosition();
            trace.end(errors.isEmpty() ? "success" : "partial_or_failure");
            Consumer<MediaImportResult> listener = completion;
            completion = null;
            owner.clear();
            MediaImportResult result = new MediaImportResult(imported, errors);
            // The batch may finish after Android saved the old window draft but before
            // it destroys that Activity. Replay only its UI receipt, never the import.
            if (saved) {
                FINISHED.put(id, new Receipt(projectId, result));
                while (FINISHED.size() > 16) FINISHED.remove(FINISHED.keySet().iterator().next());
            }
            if (listener != null) listener.accept(result);
        }

        void discardCopies() { for (EditProject.Clip clip : copies.values()) discard(clip); }

        void discard(EditProject.Clip clip) {
            try {
                Uri uri = Uri.parse(clip.uri);
                if (!"file".equals(uri.getScheme()) || uri.getPath() == null) return;
                File file = new File(uri.getPath()).getCanonicalFile();
                File directory = new File(context.getFilesDir(), "media").getCanonicalFile();
                if (directory.equals(file.getParentFile())) file.delete();
            } catch (Exception ignored) { /* A failed cleanup never removes a project-owned file. */ }
        }
    }
}
