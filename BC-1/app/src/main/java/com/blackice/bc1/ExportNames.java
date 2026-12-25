package com.blackice.bc1;

import java.util.Locale;

/** Display names only. Output locations always come from Android's document picker. */
final class ExportNames {
    private ExportNames() {}

    static String initial(String project, boolean ice) {
        String stem = project == null ? "" : project.replaceAll("[\\p{Cntrl}/\\\\]", "_").trim();
        try { return complete(stem, ice); }
        catch (IllegalArgumentException empty) { return complete("BLACK ICE", ice); }
    }

    static String complete(String input, boolean ice) {
        if (input == null || input.chars().anyMatch(c -> Character.isISOControl(c) || c=='/' || c=='\\'))
            throw new IllegalArgumentException("Enter a file name without a path.");
        String name = input.trim();
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".ice") || lower.endsWith(".mp4")) name = name.substring(0,name.length()-4).trim();
        if (name.isEmpty() || name.equals(".") || name.equals(".."))
            throw new IllegalArgumentException("Enter a file name.");
        return name + (ice ? ".ice" : ".mp4");
    }
}
