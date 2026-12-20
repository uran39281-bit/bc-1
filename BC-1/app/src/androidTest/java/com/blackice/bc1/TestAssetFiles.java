package com.blackice.bc1;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Immutable, per-use copies of packaged media for decoder and exporter tests. */
final class TestAssetFiles {
    private TestAssetFiles() {}

    static File copy(InputStream source, File directory, String name) throws IOException {
        if (source == null || directory == null || name == null)
            throw new IllegalArgumentException("Missing test asset");
        String leaf = new File(name).getName();
        if (leaf.isEmpty()) throw new IllegalArgumentException("Missing test asset name");
        File file = File.createTempFile("bc1-test-media-", "-" + leaf, directory);
        boolean complete = false;
        try (InputStream in = source; OutputStream out = new FileOutputStream(file)) {
            byte[] bytes = new byte[8192];
            int count;
            while ((count = in.read(bytes)) != -1) out.write(bytes, 0, count);
            out.flush();
            complete = true;
            return file;
        } finally {
            if (!complete && file.exists() && !file.delete())
                file.deleteOnExit();
        }
    }
}
