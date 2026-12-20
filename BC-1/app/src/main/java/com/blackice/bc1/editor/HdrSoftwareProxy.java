package com.blackice.bc1.editor;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import com.blackice.bc1.engine.bc.ReverseTranscoder;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Builds a real frame-decoded SDR proxy when emulator P010 and decoder tone mapping are both unusable. */
final class HdrSoftwareProxy {
    private static final Object LOCK = new Object();
    private HdrSoftwareProxy() {}

    static EditProject prepare(Context context, EditProject project) {
        if (!HdrRoutePolicy.softwareSdrProxyUsable(android.os.Build.VERSION.SDK_INT,
                android.os.Build.HARDWARE) || !PqDisplayEffect.supportedInput(context, project))
            return project;
        EditProject.Clip source = project.clips.get(0);
        if (hasAudio(context, source.uri)) return project;
        long inMs = source.inMs, outMs = source.outMs;
        if (outMs <= inMs) return project;
        try {
            File dir = new File(context.getCacheDir(), "bc1-hdr-sdr-v1");
            if (!dir.isDirectory() && !dir.mkdirs())
                throw new java.io.IOException("Could not create the HDR proxy cache.");
            File proxy = new File(dir, key(source) + ".mp4");
            synchronized (LOCK) {
                if (proxy.length() <= 1000) {
                    proxy.delete();
                    File staged = new File(dir, proxy.getName() + ".new");
                    staged.delete();
                    ReverseTranscoder.transcodeSdr(context, source.uri, inMs, outMs, staged,
                            () -> false, ignored -> { });
                    if (proxy.exists() && !proxy.delete())
                        throw new java.io.IOException("Could not replace stale HDR proxy.");
                    if (!staged.renameTo(proxy))
                        throw new java.io.IOException("Could not publish the HDR proxy.");
                }
            }
            EditProject render = project.copy();
            EditProject.Clip clip = render.clips.get(0);
            long duration = outMs - inMs;
            clip.uri = Uri.fromFile(proxy).toString();
            clip.inMs = 0;
            clip.outMs = duration;
            clip.sourceDurationMs = duration;
            return render;
        } catch (Exception e) {
            throw new IllegalStateException("This emulator cannot prepare the HDR source safely.", e);
        }
    }

    private static boolean hasAudio(Context context, String uri) {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(context, Uri.parse(uri), null);
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) return true;
            }
            return false;
        } catch (Exception e) {
            return true;
        } finally { extractor.release(); }
    }

    private static String key(EditProject.Clip clip) throws Exception {
        String identity = clip.uri + "\n" + clip.inMs + "\n" + clip.outMs;
        Uri uri = Uri.parse(clip.uri);
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
            File file = new File(uri.getPath());
            identity += "\n" + file.length() + "\n" + file.lastModified();
        }
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(identity.getBytes(StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder();
        for (byte b : digest) out.append(String.format(Locale.ROOT, "%02x", b & 255));
        return out.toString();
    }
}
