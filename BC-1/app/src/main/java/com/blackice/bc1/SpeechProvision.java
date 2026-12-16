package com.blackice.bc1;

import android.content.Intent;
import android.net.Uri;
import com.blackice.bc1.captions.CaptionService;
import com.blackice.bc1.captions.SpeechModels;

/** Small-package speech provisioning uses Android's document picker. No network permission needed. */
final class SpeechProvision {
    static final int REQUEST = 3817;
    private static final SpeechModels.Model ENGLISH = SpeechModels.Model.BASE_EN;
    private SpeechProvision() {}

    static boolean ready(EditorActivity a) {
        if (SpeechModels.included(a) || SpeechModels.installed(a, ENGLISH)) return true;
        show(a);
        return false;
    }

    static void show(EditorActivity a) {
        boolean included = SpeechModels.included(a);
        boolean installed = SpeechModels.installed(a, ENGLISH);
        android.app.AlertDialog.Builder dialog = new TraceDialogBuilder(a)
                .setTitle("Ice Voice 01 · English").setNegativeButton("Close", null);
        if (included) {
            dialog.setMessage("Whisper Base English is included and prepares locally on first use.");
        } else if (installed) {
            dialog.setMessage("Ready offline. The verified speech model uses about 60 MB.")
                    .setPositiveButton("Remove model", (d, w) -> {
                        if (CaptionService.isRunning()) { a.tell("Wait for captions to finish."); return; }
                        new TraceDialogBuilder(a).setTitle("Remove Ice Voice 01?")
                                .setMessage("Existing captions are kept. To transcribe again, import the model file.")
                                .setNegativeButton("Cancel", null)
                                .setPositiveButton("Remove", (dialog2, which) -> {
                                    if (!CaptionService.isRunning()) a.tell(SpeechModels.delete(a, ENGLISH)
                                            ? "Speech model removed" : "Could not remove the model");
                                }).show();
                    });
        } else {
            dialog.setMessage("BLACK ICE Lite needs the English model for automatic captions. Save "
                    + ENGLISH.file + " (60 MB) in your browser, then choose Import model. "
                    + "BLACK ICE verifies the file and transcribes offline.")
                    .setNeutralButton("Get model", (d, w) -> {
                        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(ENGLISH.url()))); }
                        catch (RuntimeException e) { a.tell("No browser available. Import a local copy of " + ENGLISH.file); }
                    })
                    .setPositiveButton("Import model", (d, w) -> a.pick(REQUEST, "*/*"));
        }
        dialog.show();
    }

    static void install(EditorActivity a, Uri source) {
        if (!a.editable()) return;
        a.importing = true;
        a.tell("Verifying Ice Voice 01…");
        a.io.execute(() -> {
            String message;
            try {
                SpeechModels.install(a, a.getContentResolver().openInputStream(source), a::isDestroyed, p -> {});
                message = "Ice Voice 01 is ready offline";
            } catch (Exception error) { message = "Model import failed. Choose the original " + ENGLISH.file; }
            String result = message;
            a.main.post(() -> { a.importing = false; if (!a.isDestroyed()) a.tell(result); });
        });
    }
}
