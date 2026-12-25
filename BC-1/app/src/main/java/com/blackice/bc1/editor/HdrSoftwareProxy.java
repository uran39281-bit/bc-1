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
        long durationUs = (outMs - inMs) * 1000L;
        try {
            File dir = new File(context.getCacheDir(), "bc1-hdr-sdr-v2");
            if (!dir.isDirectory() && !dir.mkdirs())
                throw new java.io.IOException("Could not create the HDR proxy cache.");
            File proxy = target(dir, source);
            synchronized (LOCK) {
                if (!verifiedSdr(context, proxy, durationUs)) {
                    proxy.delete();
                    File staged = new File(dir, proxy.getName() + ".new");
                    staged.delete();
                    ReverseTranscoder.transcodeSdr(context, source.uri, inMs, outMs, staged,
                            () -> false, ignored -> { });
                    try {
                        if (!verifiedSdr(context, staged, durationUs))
                            throw new java.io.IOException("HDR conversion did not produce a complete SDR video.");
                        if (proxy.exists() && !proxy.delete())
                            throw new java.io.IOException("Could not replace stale HDR proxy.");
                        if (!staged.renameTo(proxy))
                            throw new java.io.IOException("Could not publish the HDR proxy.");
                    } finally { staged.delete(); }
                }
            }
            return renderWithProxy(project, Uri.fromFile(proxy).toString());
        } catch (Exception e) {
            throw new IllegalStateException("This emulator cannot prepare the HDR source safely.", e);
        }
    }

    /** Read only the already-prepared, same-range intermediate; never restart a
     * decoder in response to a Media3 muxer watchdog. Called on the recovery worker. */
    static EditProject cached(Context context, EditProject project) {
        if (project.clips.size() != 1) return project;
        try {
            EditProject.Clip clip = project.clips.get(0);
            File proxy = target(new File(context.getCacheDir(), "bc1-hdr-sdr-v2"), clip);
            synchronized (LOCK) {
                if (!verifiedSdr(context, proxy, (clip.outMs - clip.inMs) * 1000L)) return project;
                return renderWithProxy(project, Uri.fromFile(proxy).toString());
            }
        } catch (Exception unavailable) { return project; }
    }

    private static File target(File directory, EditProject.Clip clip) throws Exception {
        return new File(directory, key(clip) + ".mp4");
    }

    /** The existing trimmed derivative begins at zero; the editor still owns the
     * original source clock. Translate the detached render's motion and all effect
     * parameter curves so that evaluating the same timeline time is equivalent. */
    static EditProject renderWithProxy(EditProject project, String proxyUri) {
        EditProject render = project.copy();
        EditProject.Clip clip = render.clips.get(0);
        long inMs = clip.inMs, duration = clip.outMs - inMs;
        clip.remapSourceKeys(inMs, 0, false);
        clip.uri = proxyUri;
        clip.inMs = 0;
        clip.outMs = duration;
        clip.sourceDurationMs = duration;
        return render;
    }

    /** Positive SDR validation adopted from the accepted build60 recovery rule.
     * Missing or unreadable metadata is not evidence of a tone-mapped source. */
    static boolean verifiedSdr(Context context, EditProject project) {
        if (project.clips.size() != 1) return false;
        EditProject.Clip clip = project.clips.get(0);
        Uri uri = Uri.parse(clip.uri);
        String path = uri.getPath();
        return "file".equals(uri.getScheme()) && path != null
                && verifiedSdr(context, new File(path), (clip.outMs - clip.inMs) * 1000L);
    }

    private static boolean verifiedSdr(Context context, File file, long durationUs) {
        if (!file.isFile() || file.length() <= 1000) return false;
        MediaExtractor probe = new MediaExtractor();
        try {
            probe.setDataSource(context, Uri.fromFile(file), null);
            for (int i = 0; i < probe.getTrackCount(); i++) {
                MediaFormat format = probe.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("video/")) continue;
                if (!MediaFormat.MIMETYPE_VIDEO_AVC.equals(mime)
                        || !format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)
                        || format.getInteger(MediaFormat.KEY_COLOR_TRANSFER) != MediaFormat.COLOR_TRANSFER_SDR_VIDEO
                        || (format.containsKey(MediaFormat.KEY_COLOR_STANDARD)
                            && format.getInteger(MediaFormat.KEY_COLOR_STANDARD) != MediaFormat.COLOR_STANDARD_BT709)
                        || (format.containsKey(MediaFormat.KEY_COLOR_RANGE)
                            && format.getInteger(MediaFormat.KEY_COLOR_RANGE) != MediaFormat.COLOR_RANGE_LIMITED))
                    return false;
                if (!format.containsKey(MediaFormat.KEY_DURATION)
                        || !HdrFrameIntegrity.matchesDuration(durationUs, format.getLong(MediaFormat.KEY_DURATION)))
                    return false;
                probe.selectTrack(i);
                return probe.getSampleTime() >= 0;
            }
        } catch (Exception unreadable) {
            android.util.Log.w("BC1Hdr", "Could not validate SDR recovery intermediate", unreadable);
        } finally { probe.release(); }
        return false;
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
