package com.blackice.bc1;

import android.net.Uri;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Result of a confirmed batch; imported URIs identify the original selected sources. */
final class MediaImportResult {
    final List<Uri> imported;
    final List<String> errors;

    MediaImportResult(List<Uri> imported, List<String> errors) {
        this.imported = Collections.unmodifiableList(new ArrayList<>(imported));
        this.errors = Collections.unmodifiableList(new ArrayList<>(errors));
    }
}
