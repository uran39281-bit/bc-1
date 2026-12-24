package com.blackice.bc1;

import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * A View/WindowManager detach and NotificationManager's empty queue are not display
 * presentation fences. SurfaceFlinger may still own a Toast/Tooltip buffer (including
 * its animation leash) after either has acknowledged removal. Require all three
 * native observations to agree for a continuous quiet interval before pixel audits.
 * No screenshot/pixel is examined or retried by this precondition.
 */
final class NativeTransientSurfaceFence {
    private NativeTransientSurfaceFence() {}

    interface Shell { String run(String command) throws Exception; }
    interface Sleeper { void sleep(long ms) throws Exception; }
    private static final Pattern TRANSIENT_LAYER = Pattern.compile(
        "(?<![A-Za-z0-9_.])(?:Toast|Tooltip)(?![A-Za-z0-9_.])");
    private static final long QUIET_MS = 750;

    static void await(Shell shell, LongSupplier clock, Sleeper sleeper,
                      String packageName, long timeoutMs) throws Exception {
        if (!packageName.matches("[A-Za-z0-9_.]+")) {
            throw new IllegalArgumentException("Invalid application package");
        }
        String notification = "dumpsys notification --package " + packageName;
        long deadline = clock.getAsLong() + timeoutMs;
        QuietWindow quiet = new QuietWindow();
        String blocked = "No compositor sample";
        while (clock.getAsLong() < deadline) {
            String before = shell.run(notification);
            String layers = shell.run("dumpsys SurfaceFlinger --list");
            String after = shell.run(notification);
            blocked = blocker(before, layers, after, packageName);
            long now = clock.getAsLong();
            if (now < deadline && quiet.observe(now, blocked)) return;
            sleeper.sleep(100);
        }
        throw new AssertionError("Native transient surfaces did not reach a quiet presentation: "
            + (blocked == null ? "Quiet interval incomplete" : blocked));
    }

    // Return null only when both queue observations and the intervening compositor
    // inventory are clear. An absent Toast Queue section means empty on Android;
    // a failed/unrecognized service response must never count as clear.
    static String blocker(String before, String layers, String after, String packageName) {
        String first = queueBlocker(before, packageName);
        String last = queueBlocker(after, packageName);
        if (first != null) return first;
        if (last != null) return last;
        if (layers == null || !layers.contains(packageName + "/")
                || layers.contains("Permission Denial")
                || layers.contains("Dumping without lock")
                || layers.contains("dumping anyways")
                || layers.contains("timed out")) {
            return "SurfaceFlinger inventory unavailable or application layer absent";
        }
        for (String line : layers.split("\n")) {
            if (TRANSIENT_LAYER.matcher(line).find()) {
                return "Toast or Tooltip compositor layer remains";
            }
        }
        return null;
    }

    private static String queueBlocker(String dump, String packageName) {
        if (dump == null || !dump.contains("Current Notification Manager state")
                || dump.contains("Permission Denial") || dump.contains("timed out")) {
            return "NotificationManager inventory unavailable";
        }
        // NMS omits this entire section when its queue is empty.
        boolean inQueue = false;
        for (String line : dump.split("\n")) {
            if (line.trim().equals("Toast Queue:")) { inQueue = true; continue; }
            if (!inQueue) continue;
            if (line.trim().isEmpty()) break;
            if (!line.contains("ToastRecord{")) return "Unrecognized Toast queue record";
            if (line.contains(packageName)) return "App Toast is still queued";
        }
        return null;
    }

    static final class QuietWindow {
        private long quietSince = -1;
        private int samples;

        boolean observe(long now, String blocker) {
            if (blocker != null) {
                quietSince = -1;
                samples = 0;
                return false;
            }
            if (quietSince < 0) quietSince = now;
            return ++samples >= 3 && now - quietSince >= QUIET_MS;
        }
    }
}
