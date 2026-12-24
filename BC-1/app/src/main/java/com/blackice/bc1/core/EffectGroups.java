package com.blackice.bc1.core;

import java.util.*;

/**
 * The Effect Catalog as people browse it: append-only Part 2 cards in five categories. Each entry's modes point at existing
 * {@link EffectCatalog} ids, so projects keep storing the same ids and nothing is migrated. Legacy modes are
 * ids that older projects still use but new clips no longer get (for example Exposure, now part of Light);
 * they show only on a clip that already has them, next to the mode that replaces them.
 */
public final class EffectGroups {
    public static final String[] CATEGORIES = {"Color & Light", "Blur & Stylize", "Distortion, Glitch & Motion", "Patterns & Texture", "Mask & Reveal"};

    /** One way an entry can work, backed by a catalog effect id. */
    public static final class Mode {
        public final String label; public final int id; public final boolean legacy;
        Mode(String label, int id, boolean legacy) { this.label = label; this.id = id; this.legacy = legacy; }
    }

    /** A named starting point for one mode's controls (Warm, Cool, Green, Blue). */
    public static final class Preset {
        public final String label; public final int id; private final float[] params;
        Preset(String label, int id, float... params) { this.label = label; this.id = id; this.params = params; }
        public float[] params() { return params.clone(); }
    }

    public static final class Entry {
        public final String name; public final int category;
        private final Mode[] modes; private final Preset[] presets; private final String[] aliases;
        Entry(String name, int category, Mode[] modes, Preset[] presets, String[] aliases) {
            this.name = name; this.category = category; this.modes = modes; this.presets = presets; this.aliases = aliases;
        }
        /** The id a new clip gets: the first non-legacy mode. */
        public int defaultId() { for (Mode m : modes) if (!m.legacy) return m.id; return modes[0].id; }
        public boolean has(int id) { return mode(id) != null; }
        public Mode mode(int id) { for (Mode m : modes) if (m.id == id) return m; return null; }
        public List<Mode> allModes() { return Collections.unmodifiableList(Arrays.asList(modes)); }
        /** Modes offered for a clip whose effect is {@code currentId}: every current mode, plus its own if legacy. */
        public List<Mode> choices(int currentId) {
            List<Mode> out = new ArrayList<>();
            for (Mode m : modes) if (!m.legacy || m.id == currentId) out.add(m);
            return out;
        }
        public List<Preset> presets(int currentId) {
            List<Preset> out = new ArrayList<>();
            for (Preset p : presets) if (p.id == currentId) out.add(p);
            return out;
        }
        /** Exact names also choose the preview mode so a search for VHS applies VHS on the first tap. */
        public int modeForSearch(String query){
            String q=query==null?"":query.trim();
            if(q.isEmpty())return 0;
            if(name.equalsIgnoreCase(q))return defaultId();
            Preset preset=presetForSearch(q);
            if(preset!=null)return preset.id;
            switch(q.toLowerCase(Locale.ROOT)){
                case "tone copy":case "lut":case ".cube":case "cube":case "lut import":if(has(11))return 11;break;
                case "curves":case "rgb curves":case "black point":case "white point":if(has(20))return 20;break;
                case "saturation":case "vibrance":if(has(68))return 68;break;
                case "tint":case "temperature":if(has(67))return 67;break;
                case "hsl":if(has(70))return 70;break;
                case "brightness key":if(has(41))return 41;break;
                case "eyedropper":case "replace color":case "keep only":case "remove color":if(has(69))return 69;break;
                case "hue":case "hue & selective color":if(has(21))return 21;break;
                case "mosaic":if(has(8))return 8;break;
                case "twist":case "twirl":if(has(29))return 29;break;
                case "crt":case "scan lines":if(has(43))return 43;break;
            }
            for(Mode m:modes)if(!m.legacy&&(m.label.equalsIgnoreCase(q)||EffectCatalog.name(m.id).equalsIgnoreCase(q)))return m.id;
            return 0;
        }
        /** Search selects the preset together with the mode. A partial query only narrows the list. */
        public Preset presetForSearch(String query) {
            String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
            if ("green screen".equals(q) || "chroma key (green)".equals(q)) q = "green";
            if ("blue screen".equals(q) || "chroma key (blue)".equals(q)) q = "blue";
            for (Preset p : presets) if (p.label.equalsIgnoreCase(q)) return p;
            return null;
        }
        /** Matches the entry name, any mode or old effect name, and extra search words. */
        public boolean matches(String query) {
            String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
            if (q.isEmpty() || name.toLowerCase(Locale.ROOT).contains(q)) return true;
            for(Preset p:presets)if(p.label.toLowerCase(Locale.ROOT).contains(q))return true;
            for (Mode m : modes) if (m.label.toLowerCase(Locale.ROOT).contains(q) || EffectCatalog.name(m.id).toLowerCase(Locale.ROOT).contains(q)) return true;
            for (String a : aliases) if (a.contains(q)) return true;
            return false;
        }
    }

    private static Mode m(String label, int id) { return new Mode(label, id, false); }
    private static Mode legacy(String label, int id) { return new Mode(label, id, true); }
    private static Mode[] modes(Mode... m) { return m; }
    private static Preset[] presets(Preset... p) { return p; }
    private static String[] words(String... w) { return w; }
    private static final Preset[] NONE = {};
    private static final String[] NO_WORDS = {};

    private static final Entry[] ENTRIES = {
        // Color & Light · 11
        new Entry("Light", 0, modes(m("Adjust", 66), legacy("Exposure", 9), legacy("Brightness", 18), legacy("Highlights", 48), legacy("Shadows", 49)), NONE, NO_WORDS),
        new Entry("Tone Curve", 0, modes(m("Levels", 20), m("Contrast", 17), m("Gamma", 19), m("S-Curve", 56)), NONE, words("rgb curves","black point","white point")),
        new Entry("Color Essentials", 0, modes(m("White Balance", 67), m("Color Intensity", 68),
                legacy("Temperature", 51), legacy("Tint", 52), legacy("Warm", 22), legacy("Cool", 23),
                legacy("Saturation", 10), legacy("Vibrance", 53)),
                presets(new Preset("Warm", 67, .7f, .5f), new Preset("Cool", 67, .3f, .5f), new Preset("Neutral", 67, .5f, .5f)), NO_WORDS),
        new Entry("Color Mixer", 0, modes(m("Reds", 70), m("Oranges", 71), m("Yellows", 72), m("Greens", 73), m("Aquas", 74), m("Blues", 75), m("Purples", 76), m("Magentas", 77), m("All Colors", 21), m("Selected Color", 58)),
                NONE, words("hsl", "hue saturation lightness", "hue & selective color")),
        new Entry("Color Balance", 0, modes(m("Shadows", 78), m("Midtones", 79), m("Highlights", 80), m("Split Tone", 57)), NONE, words("split tone", "color wheels", "lift gamma gain")),
        new Entry("Black & White", 0, modes(m("Standard", 4), m("Channel Mixer", 61)), NONE, words("black and white", "monochrome", "b&w")),
        new Entry("Color Looks", 0, modes(m("Ice Grade", 11), m("Ice Duotone", 27), m("Sepia", 26), m("Fade", 50), m("Filmic Tone", 64)), NONE, words("look", "grade", "lut import", ".cube", "tone copy")),
        new Entry("Enhance", 0, modes(m("Quick Enhance", 60), m("Night Boost", 59), m("Dehaze", 55)), NONE, words("auto")),
        new Entry("Glow / Bloom", 0, modes(m("Glow / Bloom", 2)), NONE, NO_WORDS),
        new Entry("Vignette", 0, modes(m("Plain", 6), m("Tinted", 63)), NONE, NO_WORDS),
        new Entry("Light Leak", 0, modes(m("Light Leak", 28)), NONE, words("flare")),
        // Blur & Stylize · 5
        new Entry("Blur", 1, modes(m("Gaussian", 1), m("Box", 12), m("Motion", 13), m("Spin", 14), m("Zoom", 15)), NONE, NO_WORDS),
        new Entry("Detail", 1, modes(m("Sharpen", 7), m("Clarity", 54), legacy("Unsharp Mask", 16)), NONE, words("sharp")),
        new Entry("Edge Stylize", 1, modes(m("Edge Detect", 39), m("Emboss", 40)), NONE, words("outline")),
        new Entry("Posterize", 1, modes(m("Posterize", 24), m("Threshold", 38)), NONE, words("tones", "cutoff")),
        new Entry("Invert", 1, modes(m("Invert", 25)), NONE, words("negative")),
        // Distortion, Glitch & Motion · 7
        new Entry("Lens Warp", 2, modes(m("Bulge", 30), m("Pinch", 31), m("Fisheye", 34), m("Swirl", 29)), NONE, words("twirl", "twist")),
        new Entry("Wave Distortion", 2, modes(m("Ripple", 32), m("Wave", 33)), NONE, NO_WORDS),
        new Entry("Mirror & Kaleidoscope", 2, modes(m("Mirror", 35), m("Kaleidoscope", 36)), NONE, NO_WORDS),
        new Entry("Glitch & CRT", 2, modes(m("Digital", 44), m("VHS", 45), m("RGB Split", 46), m("Scanlines", 43)), NONE, words("tape", "retro", "chromatic aberration", "scan lines")),
        new Entry("Shake", 2, modes(m("Shake", 37)), NONE, words("camera shake", "jitter")),
        new Entry("Motion Tile", 2, modes(m("Motion Tile", 81)), NONE, words("repeat", "tile", "seamless", "drift")),
        new Entry("Echo & Trails", 2, modes(m("Echo", 84), m("Trails", 85)),
                presets(new Preset("Soft Echo", 84, .35f, .08f, .35f, .4f),
                        new Preset("Long Trails", 85, .8f, 0f, .62f, .78f)),
                words("afterimage", "ghost", "motion trail", "repeat", "streak")),
        // Patterns & Texture · 3
        new Entry("Pixel & Print", 3, modes(m("Pixelate", 8), m("Halftone", 47)), NONE, words("mosaic")),
        new Entry("Film Grain", 3, modes(m("Film Grain", 42)),
                presets(new Preset("Fine Grain", 42, .45f, .5f),
                        new Preset("Coarse Grain", 42, .95f, .5f)), words("noise")),
        new Entry("Particles", 3, modes(m("Particles", 62)), NONE, words("dust", "specks")),
        // Mask & Reveal · 2
        new Entry("Universal Color Picker", 4, modes(m("Any Color", 69), m("Luma Key", 41), legacy("Green", 3), legacy("Blue", 65)),
                presets(new Preset("Green", 69, 1f / 3f, .5f, .5f, .5f), new Preset("Blue", 69, 2f / 3f, .5f, .5f, .5f)), words("green screen", "blue screen", "keying", "brightness key", "replace color", "eyedropper", "keep only", "remove color")),
        new Entry("Shape & Gradient Mask", 4, modes(m("Shape", 82), m("Gradient", 83)),
                presets(new Preset("Circle", 82, 0f, .55f, .5f, .5f),
                        new Preset("Rectangle", 82, 1f, .55f, .5f, .5f),
                        new Preset("Soft Gradient", 83, 0f, .5f, .35f, 0f)),
                words("mask", "reveal", "circle", "rectangle", "linear", "feather")),
    };

    // This isolated test app lists only the requested, implemented effects.
    // Keep the original engine IDs and lookup table for project compatibility.
    private static final Entry RGB = new Entry("RGB Split", 2, modes(m("RGB Split",46)), NONE,
            words("chromatic aberration"));
    private static final Entry GRAIN_FINE = new Entry("Fine Grain", 3, modes(m("Film Grain",42)),
            presets(new Preset("Fine Grain",42,.45f,.5f)), words("grain","noise"));
    private static final Entry GRAIN_COARSE = new Entry("Coarse Grain", 3, modes(m("Film Grain",42)),
            presets(new Preset("Coarse Grain",42,.95f,.5f)), words("grain","noise"));
    private static final Entry CHROMA = new Entry("Chroma Key", 4, modes(m("Any Color",69)),
            presets(new Preset("Green",69,1f/3f,.5f,.5f,.5f),new Preset("Blue",69,2f/3f,.5f,.5f,.5f)),
            words("advanced chroma key","eyedropper","replace color","green screen","blue screen"));
    private static Entry original(int id) {
        for(Entry e:ENTRIES)if(e.has(id))return e;
        throw new IllegalArgumentException("Missing effect "+id);
    }
    private static final Entry[] TEST_ENTRIES = {
            RGB, original(81), original(84), GRAIN_FINE, GRAIN_COARSE, CHROMA, original(82)
    };
    public static boolean testAllows(int id) {
        for(Entry e:TEST_ENTRIES)if(e.has(id))return true;
        return false;
    }

    /** Old opacity effects remain editable in-place. New layers use Blending & Opacity. */
    private static final Entry OPACITY = new Entry("Opacity", 4, modes(legacy("Opacity", 5)), NONE, words("transparency"));
    public static boolean opensLayerOpacity(String query) {
        String q=query==null?"":query.trim().toLowerCase(Locale.ROOT);
        return false; // No unrelated effect shortcut in TEST APP01.
    }

    private EffectGroups() {}

    public static List<Entry> all() { return Collections.unmodifiableList(Arrays.asList(TEST_ENTRIES)); }

    /** Entries in a category (all categories when negative) whose names, modes or old names match the query. */
    public static List<Entry> entries(int category, String query) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : TEST_ENTRIES) if ((category < 0 || e.category == category) && e.matches(query)) out.add(e);
        return out;
    }

    /** The entry an effect id belongs to, or null for None and unknown ids. */
    public static Entry entry(int id) { if(id==5)return OPACITY; if(id==46)return RGB; if(id==69)return CHROMA; for (Entry e : ENTRIES) if (e.has(id)) return e; return null; }

    /** "Blur · Motion" for a mode of a multi-mode entry; the entry name when the effect is its only current mode. */
    public static String title(int id) {
        Entry e = entry(id); if (e == null) return EffectCatalog.name(id);
        if (id==67 || id==68) return e.name;
        Mode mode = e.mode(id);
        return e.choices(id).size() > 1 && !mode.label.equals(e.name) ? e.name + " · " + mode.label : e.name;
    }
}
