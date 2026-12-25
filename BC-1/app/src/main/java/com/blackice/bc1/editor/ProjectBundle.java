package com.blackice.bc1.editor;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;

/** Portable project plus media. Always restores as a new project. */
public final class ProjectBundle {
    private static final long MAX_BYTES = 8L * 1024 * 1024 * 1024;
    private static final int MAX_JSON = 16 * 1024 * 1024;
    // 100 timeline clips + 100 forward sources + 100 bin assets + 20 overlays + music.
    private static final int MAX_ASSETS = 2048;

    public static void write(Context context, EditProject original, OutputStream destination) throws Exception {
        write(context, original, destination, null);
    }

    public static void writeIce(Context context, EditProject original, OutputStream destination, char[] passphrase) throws Exception {
        Objects.requireNonNull(passphrase);
        write(context, original, destination, passphrase);
    }

    /** Pre-compression size using the same deduplicated media set as the writer.
     * Only query metadata. Never read whole videos to refresh the export sheet. */
    public static long estimateBytes(Context context, EditProject snapshot) throws Exception {
        EditProject p = snapshot.copy();
        p.ensureLibrary();
        p.validate();
        Map<String,String> names = new LinkedHashMap<>();
        packSources(p, names, false);
        long bytes = ProjectStore.encode(p).getBytes(StandardCharsets.UTF_8).length;
        for (String source : names.keySet()) {
            Uri uri = Uri.parse(source);
            long size;
            if ("file".equals(uri.getScheme())) {
                File file = new File(uri.getPath());
                if (!file.isFile()) return -1;
                size = file.length();
            } else {
                try (android.database.Cursor rows = context.getContentResolver().query(uri,
                        new String[]{android.provider.OpenableColumns.SIZE}, null, null, null)) {
                    if (rows == null || !rows.moveToFirst() || rows.isNull(0)) return -1;
                    size = rows.getLong(0);
                }
            }
            if (size < 0 || size > Long.MAX_VALUE - bytes) return -1;
            bytes += size;
        }
        return bytes;
    }

    private static void write(Context context, EditProject original, OutputStream destination, char[] passphrase) throws Exception {
        if (destination == null) throw new IOException("Cannot open the selected destination.");
        try (OutputStream stream = destination) {
            EditProject p = ProjectStore.snapshot(original);
            Map<String,String> names = new LinkedHashMap<>();
            packSources(p,names,false);
            byte[] manifest = ProjectStore.encode(p).getBytes(StandardCharsets.UTF_8);
            if (manifest.length > MAX_JSON || names.size() > MAX_ASSETS)
                throw new IOException("This project exceeds the portable project limits.");
            IceFile.Writer encrypted = passphrase == null ? null : new IceFile.Writer(stream, passphrase);
            try (ZipOutputStream out = new ZipOutputStream(encrypted == null ? stream : encrypted)) {
                out.putNextEntry(new ZipEntry("project.json"));
                out.write(manifest);
                out.closeEntry();
                byte[] buffer = new byte[128 * 1024];
                long total = manifest.length;
                out.setLevel(Deflater.BEST_SPEED);
                for (Map.Entry<String,String> e : names.entrySet()) {
                    out.putNextEntry(new ZipEntry(e.getValue()));
                    try (InputStream in = context.getContentResolver().openInputStream(Uri.parse(e.getKey()))) {
                        if (in == null) throw new IOException("Source unavailable.");
                        int n;
                        while ((n = in.read(buffer)) != -1) {
                            total += n;
                            if (total > MAX_BYTES) throw new IOException("Bundle exceeds 8 GiB.");
                            out.write(buffer, 0, n);
                        }
                    }
                    out.closeEntry();
                }
            }
            if (encrypted != null) encrypted.finish();
        }
    }

    private static String asset(Map<String,String> names, String uri) throws IOException {
        if (uri == null || uri.isEmpty()) throw new IOException("A source file is missing.");
        if (!names.containsKey(uri)) names.put(uri, String.format(Locale.ROOT, "assets/%04d.media", names.size()));
        return names.get(uri);
    }

    public static final class NeedsPassphrase extends IOException {
        public NeedsPassphrase() { super("Enter the project passphrase."); }
    }

    public static EditProject read(Context context, InputStream source) throws Exception {
        return read(context, source, null);
    }

    /** Detect by content because Android providers use several MIME types for custom files. */
    public static EditProject read(Context context, InputStream source, char[] passphrase) throws Exception {
        if (source == null) throw new IOException("The selected file cannot be read.");
        try (BufferedInputStream input = new BufferedInputStream(source, 64 * 1024)) {
            boolean encrypted = IceFile.matches(input);
            if (encrypted && passphrase == null) throw new NeedsPassphrase();
            if (!encrypted && passphrase != null) throw new IOException("The selected project changed.");
            IceFile.Reader reader = encrypted ? new IceFile.Reader(input, passphrase) : null;
            return restore(context, input, reader);
        }
    }

    private static EditProject restore(Context context, InputStream input, IceFile.Reader reader) throws Exception {
        File dir = new File(context.getFilesDir(), "bundle-" + UUID.randomUUID());
        if (!dir.mkdir()) throw new IOException("Cannot create restore folder.");
        boolean success = false;
        try {
            Set<String> names = new HashSet<>();
            long total = 0;
            byte[] buffer = new byte[128 * 1024];
            try (ZipInputStream zip = new ZipInputStream(reader == null ? input : reader)) {
                ZipEntry e;
                while ((e = zip.getNextEntry()) != null) {
                    String name = e.getName();
                    boolean json = name.equals("project.json");
                    if (e.isDirectory() || !(json || assetName(name)) || !names.add(name) || names.size() > MAX_ASSETS + 1)
                        throw new IOException("Invalid or duplicate project entry.");
                    File f = new File(dir, name);
                    f.getParentFile().mkdirs();
                    long entry = 0;
                    try (OutputStream out = new FileOutputStream(f)) {
                        int n;
                        while ((n = zip.read(buffer)) != -1) {
                            total += n;
                            entry += n;
                            if (total > MAX_BYTES || (json && entry > MAX_JSON) || dir.getUsableSpace() < 64L * 1024 * 1024)
                                throw new IOException("Project too large or insufficient storage.");
                            out.write(buffer, 0, n);
                        }
                    }
                }
                if (reader != null) reader.verifyEnd();
            }
            File json = new File(dir, "project.json");
            if (!json.isFile()) throw new IOException("Choose a BLACK ICE .ice or .bc1zip project.");
            EditProject p = ProjectStore.decode(new String(Files.readAllBytes(json.toPath()), StandardCharsets.UTF_8));
            unpackSources(p,dir,names,reader==null,false);
            p.id = UUID.randomUUID().toString();
            p.name = (p.name.length() > 109 ? p.name.substring(0, 109) : p.name) + " (restored)";
            new ProjectStore(context).save(p);
            success = true;
            return p;
        } finally { if (!success) discard(dir); }
    }

    private static void packSources(EditProject p, Map<String,String> names, boolean nested) throws Exception {
            for (EditProject.Clip c : p.clips) {
                if(c.nestedSource!=null) {
                    if(nested)throw new IOException("Too many nested timelines.");
                    EditProject child=ProjectStore.decode(c.nestedSource);
                    packSources(child,names,true);
                    c.nestedSource=ProjectStore.encode(child);
                }
                c.uri = asset(names, c.uri);
                if (c.reversed) {
                    if (c.forwardUri == null || c.forwardUri.isEmpty() || (c.forwardUri.startsWith("file:") && !new File(Uri.parse(c.forwardUri).getPath()).isFile()))
                        throw new IOException("Use Locate original in Layer Tools → Reverse before sharing " + c.name + ".");
                    c.forwardUri = asset(names, c.forwardUri);
                }
            }
            for (EditProject.Clip a : p.library) a.uri = asset(names, a.uri);
            for (EditProject.Overlay o : p.overlays) if (o.imageUri != null) o.imageUri = asset(names, o.imageUri);
            if (p.music != null) p.music.uri = asset(names, p.music.uri);
    }
    private static void unpackSources(EditProject p, File dir, Set<String> names, boolean legacy, boolean nested) throws Exception {
            for (EditProject.Clip c : p.clips) {
                if(c.nestedSource!=null) {
                    if(nested)throw new IOException("Too many nested timelines.");
                    EditProject child=ProjectStore.decode(c.nestedSource);
                    unpackSources(child,dir,names,legacy,true);
                    child.id=UUID.randomUUID().toString();
                    c.nestedSource=ProjectStore.encode(child);
                }
                c.uri = resolve(dir, c.uri, names);
                if (c.reversed) {
                    if (legacy && (!assetName(c.forwardUri) || !names.contains(c.forwardUri))) {
                        // Legacy ZIPs may carry an absolute path from another installation. Never follow it.
                        // Retain the direction and source trim so the owner can relink a private copy.
                        c.forwardUri = "";
                    } else c.forwardUri = resolve(dir, c.forwardUri, names);
                }
            }
            for (EditProject.Clip a : p.library) a.uri = resolve(dir, a.uri, names);
            for (EditProject.Overlay o : p.overlays) if (o.imageUri != null) o.imageUri = resolve(dir, o.imageUri, names);
            if (p.music != null) p.music.uri = resolve(dir, p.music.uri, names);
    }

    private static boolean assetName(String name) { return name != null && name.matches("assets/[0-9]{4}\\.media"); }
    private static String resolve(File dir, String name, Set<String> names) throws IOException {
        if (!assetName(name) || !names.contains(name)) throw new IOException("Missing bundled media.");
        return Uri.fromFile(new File(dir, name)).toString();
    }
    private static void discard(File f) {
        File[] files = f.listFiles();
        if (files != null) for (File child : files) discard(child);
        f.delete();
    }
}
