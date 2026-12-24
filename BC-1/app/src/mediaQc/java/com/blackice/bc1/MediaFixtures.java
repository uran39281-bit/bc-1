package com.blackice.bc1;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import com.blackice.bc1.core.EffectCatalog;
import com.blackice.bc1.core.EffectGroups;
import com.blackice.bc1.editor.Attributes;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.Keyframes;
import com.blackice.bc1.editor.EffectInstance;
import com.blackice.bc1.editor.GradeLut;
import com.blackice.bc1.editor.MediaImporter;
import com.blackice.bc1.editor.Motion;
import com.blackice.bc1.editor.PickerShader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;

/** Deterministic single-source projects for the catalog playback/export suite. */
final class MediaFixtures {
    static final long DURATION_MS = 4000, START_MS = 900, END_MS = 2800;
    static final List<String> VARIANTS = Collections.unmodifiableList(Arrays.asList(
            "scenario/tone-copy", "scenario/imported-lut", "scenario/rgb-curves",
            "scenario/picker-remove", "scenario/picker-keep", "scenario/picker-replace",
            "scenario/picker-brightness-only", "scenario/picker-multiple-samples",
            "scenario/stack-order", "scenario/stack-mix-bypass",
            "text-path/image/static", "text-path/video/static",
            "audio-visualizer/image/source-window", "audio-visualizer/video/source-window"));
    static boolean splitScreenCase(String id){return id.startsWith("split-screen/");}
    static int splitCount(String id){return Integer.parseInt(id.split("/")[1]);}
    static boolean visualizerCase(String id){return id.startsWith("audio-visualizer/");}
    static boolean textPathCase(String id){return id.startsWith("text-path/");}
    private static final Pattern EFFECT =
            Pattern.compile("effect/([1-9][0-9]*)/(image|video)/(static|intensity-keys|parameter-keys|preset-keys)");

    private static final Pattern GRAIN =
            Pattern.compile("effect/42/(image|video)/(fine-grain|coarse-grain)/static");

    static boolean darkMaskCase(String id) {
        return id.matches("effect/87/(image|video)/(static|intensity-keys|parameter-keys)");
    }

    static boolean darkParameterCase(String id) {
        return darkMaskCase(id) && id.endsWith("/parameter-keys");
    }

    static double darkStrength(String id, long ms) {
        if (!darkMaskCase(id)) throw new IllegalArgumentException(id);
        return id.endsWith("/intensity-keys") ? .92 * levelsProgress(ms) : .92;
    }

    static double darkDim(String id, long ms) {
        if (!darkMaskCase(id)) throw new IllegalArgumentException(id);
        return darkParameterCase(id) ? .1 + .8 * levelsProgress(ms) : .5;
    }

    static boolean bwLevelsCase(String id) {
        return id.matches("effect/86/(image|video)/(static|intensity-keys|parameter-keys)");
    }

    static double bwStrength(String id, long ms) {
        if (!bwLevelsCase(id)) throw new IllegalArgumentException(id);
        return bwParameterCase(id) || id.endsWith("/static") ? .92 : .92 * levelsProgress(ms);
    }

    static boolean bwParameterCase(String id) {
        return bwLevelsCase(id) && id.endsWith("/parameter-keys");
    }

    private static double levelsProgress(long ms) {
        return Math.max(0d, Math.min(1d, (ms - START_MS) / (double)(END_MS - START_MS)));
    }

    static double bwMidtone(String id, long ms) {
        if (!bwLevelsCase(id)) throw new IllegalArgumentException(id);
        return bwParameterCase(id) ? .15 + .75 * levelsProgress(ms) : .7;
    }

    static boolean grainCase(String id) { return GRAIN.matcher(id).matches(); }

    static float grainSize(String id) {
        if (!grainCase(id)) throw new IllegalArgumentException(id);
        return id.contains("/fine-grain/") ? .45f : .95f;
    }

    static boolean presetCase(String id) {
        return "effect/66/image/preset-keys".equals(id) || "effect/66/video/preset-keys".equals(id);
    }

    static boolean exposureCase(String id) {
        return presetCase(id) || "effect/66/image/parameter-keys".equals(id)
                || "effect/66/video/parameter-keys".equals(id);
    }

    static boolean rgbSplitCase(String id) {
        return "effect/46/image/parameter-keys".equals(id) || "effect/46/video/parameter-keys".equals(id);
    }

    static boolean part2ParameterCase(String id) {
        return id.matches("effect/8[1-5]/(image|video)/parameter-keys");
    }

    static int part2Type(String id) {
        if (!part2ParameterCase(id)) throw new IllegalArgumentException(id);
        return Integer.parseInt(id.split("/")[1]);
    }

    static long part2Trim(String id) {
        if (!part2ParameterCase(id)) throw new IllegalArgumentException(id);
        // The fixture video is 4.2s long, and a still has a longer source
        // clock. Keep 4s visible without testing an untrimmed time origin.
        return id.contains("/image/") ? 1000L : 150L;
    }

    static int part2Control(int type) {
        switch (type) {
            case 81: case 84: case 85: return 0;
            case 82: case 83: return 1;
            default: throw new IllegalArgumentException("Not a new creative mode: " + type);
        }
    }

    static float part2Start(int type) {
        part2Control(type);
        return type == 81 ? .3f : .1f;
    }

    static float part2End(int type) {
        part2Control(type);
        return type == 81 ? .7f : .9f;
    }

    static float part2Value(int type, long ms) {
        double progress = Math.max(0d, Math.min(1d, (ms - START_MS) / (double)(END_MS - START_MS)));
        return (float)(part2Start(type) * (1d - progress) + part2End(type) * progress);
    }

    // One control varies while the others remain fixed, including zero tile
    // drift. A frame cannot pass simply by changing time or effect strength.
    static float[] part2Params(int type, float value) {
        switch (type) {
            case 81: return new float[]{value, .5f, .5f, 0f}; // Tile scale
            case 82: return new float[]{0f, value, .5f, .5f}; // Shape size
            case 83: return new float[]{0f, value, .35f, 0f}; // Gradient position
            case 84: return new float[]{value, .08f, .9f, .85f}; // Echo distance
            case 85: return new float[]{value, 0f, .5f, .9f}; // Trails length
            default: throw new IllegalArgumentException("Not a new creative mode: " + type);
        }
    }

    private MediaFixtures() {}

    static List<String> ids() {
        List<String> ids = new ArrayList<>();
        for (int type = 1; type < EffectCatalog.count(); type++) {
            if (EffectGroups.entry(type) == null)
                throw new AssertionError("Missing effect group for " + type);
            for (String media : new String[]{"image", "video"}) {
                String prefix = "effect/" + type + "/" + media + "/";
                ids.add(prefix + "static");
                ids.add(prefix + "intensity-keys");
                if (type == 46 || type == 66 || (type >= 81 && type <= 87)) ids.add(prefix + "parameter-keys");
                if (type == 66) ids.add(prefix + "preset-keys");
                if (type == 42) {
                    ids.add(prefix + "fine-grain/static");
                    ids.add(prefix + "coarse-grain/static");
                }
            }
        }
        ids.addAll(VARIANTS);
        for(int count=2;count<=4;count++)for(String layer:new String[]{"image","video"})
            ids.add("split-screen/"+count+"/"+layer+"/static");
        for(String layer:new String[]{"image","video"}){
            ids.add("split-screen/2/stacked/"+layer+"/static");
            ids.add("split-screen/3/three-top/"+layer+"/static");
        }
        return Collections.unmodifiableList(ids);
    }

    static EditProject create(Context context, String id, File image, File video) throws Exception {
        Matcher match = EFFECT.matcher(id);
        Matcher grain = GRAIN.matcher(id);
        boolean namedGrain = grain.matches();
        boolean catalog = match.matches();
        if (!catalog && !namedGrain && !VARIANTS.contains(id)) throw new IllegalArgumentException(id);
        boolean still = (textPathCase(id) || visualizerCase(id)) ? id.contains("/image/") : namedGrain ? "image".equals(grain.group(1)) : !catalog || "image".equals(match.group(2));
        File source = still ? image : video;
        EditProject.Clip clip = new MediaImporter(context).importClip(Uri.fromFile(source), false);
        if (clip.image != still || clip.audioOnly || clip.width != 320 || clip.height != 180
                || clip.sourceDurationMs < DURATION_MS)
            throw new AssertionError("Wrong source media for " + id);
        if (part2ParameterCase(id)) {
            clip.inMs = part2Trim(id);
            if (clip.sourceDurationMs < clip.inMs + DURATION_MS)
                throw new AssertionError("Creative parameter source cannot be trimmed");
            clip.outMs = clip.inMs + DURATION_MS;
        } else clip.outMs = DURATION_MS;
        clip.volume = 0;
        EditProject project = new EditProject();
        project.name = id;
        project.previewHeight = 360;
        project.frameRate = 30;
        project.setCanvasRatio("16:9");
        project.clips.add(clip);
        if(visualizerCase(id)){
            // The separately imported real audio is attached by VisualMediaCase.
        } else if(textPathCase(id)){
            EditProject.Overlay title=new EditProject.Overlay();
            title.text="CURVED TITLE";title.x=title.y=0;title.scale=2.1f;title.color=0xFFFFD020;
            title.textPath=new com.blackice.bc1.editor.TextPath(.95f,.2f,false);
            title.endMs=DURATION_MS;project.overlays.add(title);
        } else if (namedGrain) {
            String label = id.contains("/fine-grain/") ? "Fine Grain" : "Coarse Grain";
            EffectGroups.Preset preset = EffectGroups.entry(42).presetForSearch(label);
            if (preset == null || preset.id != 42) throw new AssertionError("Missing " + label);
            String slot = clip.addEffect(42);
            MenuHost.setPreset(clip, slot, preset, 0, 0);
            EffectInstance effect = clip.effect(slot);
            effect.intensity = .92f;
            clip.updateEffect(effect);
        } else if (rgbSplitCase(id)) {
            applyRgbSplit(clip);
        } else if (presetCase(id)) {
            pasteLight(clip);
        } else if (catalog) {
            int type = Integer.parseInt(match.group(1));
            if (EffectGroups.entry(type) == null) throw new IllegalArgumentException(id);
            EffectInstance effect = clip.effect(clip.addEffect(type));
            if (part2ParameterCase(id)) {
                effect.intensity = .92f;
                effect.params = part2Params(type, .5f);
                effect.parameterMotion().put(part2Control(type), new Motion.Key(clip.inMs + START_MS, part2Start(type)));
                effect.parameterMotion().put(part2Control(type), new Motion.Key(clip.inMs + END_MS, part2End(type)));
            } else if (darkParameterCase(id)) {
                controls(effect);
                effect.intensity = .92f;
                effect.parameterMotion().put(0, new Motion.Key(START_MS, .1f));
                effect.parameterMotion().put(0, new Motion.Key(END_MS, .9f));
            } else if (bwParameterCase(id)) {
                controls(effect);
                effect.intensity = .92f;
                effect.parameterMotion().put(2, new Motion.Key(START_MS, .15f));
                effect.parameterMotion().put(2, new Motion.Key(END_MS, .9f));
            } else if ("parameter-keys".equals(match.group(3))) {
                if (!exposureCase(id)) throw new IllegalArgumentException(id);
                // Light at constant strength. Its unanimated fallback is a neutral pass.
                effect.intensity = 1f;
                effect.params = new float[]{.5f, .5f, .5f, .5f};
                effect.parameterMotion().put(0, new Motion.Key(START_MS, .125f));
                effect.parameterMotion().put(0, new Motion.Key(END_MS, .875f));
            } else {
                controls(effect);
                setStrength(effect, low(type), high(type), "intensity-keys".equals(match.group(3)));
            }
            clip.updateEffect(effect);
        } else {
            variant(clip, id, image);
        }
        project.validate();
        return project;
    }

    // Keep the RGB Split curve while Digital and VHS are selected in turn.
    // A late edit from the old Digital view must not reach the live slot.
    private static void applyRgbSplit(EditProject.Clip clip) {
        String slot = clip.addEffect(46);
        EffectInstance split = clip.effect(slot);
        split.intensity = 1f;
        split.params = new float[]{.75f};
        split.parameterMotion().put(0, new Motion.Key(START_MS, 0f));
        split.parameterMotion().put(0, new Motion.Key(END_MS, .5f));
        clip.updateEffect(split);
        clip.switchMode(slot, 44);
        EffectInstance digital = clip.effect(slot);
        clip.switchMode(slot, 45);
        digital.editParameter(46, 0, (START_MS + END_MS) / 2, 0, .9f);
        clip.switchMode(slot, 46);
    }

    // A 2x trimmed donor has a strength key before its visible start. Exercise
    // preset serialization, paste and project reload on the real test media.
    private static void pasteLight(EditProject.Clip clip) {
        EditProject.Clip donor = new EditProject.Clip();
        donor.inMs = 1000;
        donor.sourceDurationMs = donor.outMs = 9000;
        donor.speed = 2f;
        EffectInstance light = donor.effect(donor.addEffect(66));
        light.params = new float[]{.5f, .5f, .5f, .5f};
        Motion.Key start = new Motion.Key(0, .25f);
        Keyframes.ease(start, 1);
        light.motion.put(Motion.INTENSITY, start);
        light.motion.put(Motion.INTENSITY, new Motion.Key(6600, 1f));
        light.parameterMotion().put(0, new Motion.Key(2800, .125f));
        light.parameterMotion().put(0, new Motion.Key(6600, .875f));
        donor.updateEffect(light);
        int mask = Attributes.EFFECTS | Attributes.ANIMATION;
        Attributes preset = Attributes.decode(Attributes.of(donor, mask).encode());
        if (preset.applyTo(clip, mask) != mask) throw new AssertionError("Incomplete Light paste");
    }

    // Several modes are neutral at 50%, hue wraps at 100%, and legacy opacity is
    // transparent at 0%. Avoid using the unchanged endpoint as the static test.
    private static float low(int type) {
        if (type == 5) return .92f;
        return EffectCatalog.centered(type) ? .5f : 0f;
    }

    private static float high(int type) {
        switch (type) {
            case 5: return .18f;
            case 10: case 48: return .04f; // desaturate, lower highlights
            case 21: return .46f;
            case 24: return .97f;
            case 3: case 65: return 1f;
            default: return .92f;
        }
    }

    private static void controls(EffectInstance e) {
        // Exercise low-contrast detail, tonal ranges and individual color bands
        // even on fully saturated swatches where default saturation would clip.
        switch (e.type) {
            case 7: case 16: case 54: e.params = new float[]{.95f}; break;
            case 11: e.params = new float[]{.95f}; break;
            case 28: e.params = new float[]{.4f, .55f, .72f}; break;
            case 29: case 30: case 31: e.params = new float[]{.94f, .5f, .5f}; break;
            case 32: case 33: e.params = new float[]{.6f, .18f}; break;
            case 37: e.params = new float[]{.12f}; break;
            case 42: e.params = new float[]{.95f, .3f}; break;
            case 44: e.params = new float[]{.15f, .55f}; break;
            case 48: e.params = new float[]{.1f}; break;
            case 49: e.params = new float[]{.95f}; break;
            case 58: e.params = new float[]{0f, .98f, .22f, .72f}; break;
            case 62: e.params = new float[]{1f, .18f, .35f}; break;
            case 66: e.params = new float[]{.8f, .64f, .35f, .8f}; break;
            case 67: e.params = new float[]{.98f, .23f}; break;
            case 68: e.params = new float[]{.12f, .28f}; break;
            case 86: e.params = new float[]{.25f, .75f, .7f}; break;
            case 87: e.params = new float[]{.5f}; break;
            default:
                if (e.type >= 70 && e.type <= 77)
                    e.params = new float[]{.95f, .10f, .15f};
                if (e.type >= 78 && e.type <= 80)
                    e.params = new float[]{.65f, .95f, e.type == 80 ? .1f : .9f};
        }
    }

    private static void setStrength(EffectInstance e, float start, float end, boolean animate) {
        e.intensity = end;
        if (!animate) return;
        // Motion clamps outside the first and last keys. Two keys give two
        // plateaus and a genuinely interpolated segment in between.
        e.motion.put(Motion.INTENSITY, new Motion.Key(START_MS, start));
        e.motion.put(Motion.INTENSITY, new Motion.Key(END_MS, end));
    }

    private static void variant(EditProject.Clip clip, String id, File image) throws Exception {
        if ("scenario/stack-order".equals(id)) {
            // Reorder an animated primary and a half-exposure secondary. Applying
            // the inversion before darkening would yield a different image.
            EffectInstance invert = clip.effect(clip.addEffect(25));
            setStrength(invert, 0f, .92f, true);
            clip.updateEffect(invert);
            EffectInstance exposure = clip.effect(clip.addEffect(9));
            exposure.intensity = .25f;
            clip.updateEffect(exposure);
            clip.moveEffect(exposure.id, 0);
            if (clip.effects().get(0).type != 9 || clip.effects().get(1).type != 25)
                throw new AssertionError("Effect reorder failed");
            return;
        }
        if ("scenario/stack-mix-bypass".equals(id)) {
            EffectInstance disabled = clip.effect(clip.addEffect(4));
            disabled.enabled = false;
            disabled.intensity = 1f;
            clip.updateEffect(disabled);
            EffectInstance invert = clip.effect(clip.addEffect(25));
            invert.mix = .65f;
            setStrength(invert, 0f, .92f, true);
            clip.updateEffect(invert);
            return;
        }
        int type = id.startsWith("scenario/picker-") ? 69 :
                ("scenario/rgb-curves".equals(id) ? 20 : 11);
        EffectInstance e = clip.effect(clip.addEffect(type));
        switch (id) {
            case "scenario/tone-copy":
                e.settings = GradeLut.settings(e, "tone", tone(image).json());
                break;
            case "scenario/imported-lut":
                // Red-fastest vertices of (r,g,b) -> (b,r,g).
                String cube = "LUT_3D_SIZE 2\n0 0 0\n0 1 0\n0 0 1\n0 1 1\n"
                        + "1 0 0\n1 1 0\n1 0 1\n1 1 1\n";
                e.settings = GradeLut.settings(e, "cube", GradeLut.importCube(
                        new ByteArrayInputStream(cube.getBytes(StandardCharsets.UTF_8))));
                break;
            case "scenario/rgb-curves":
                GradeLut.Curves curves = new GradeLut.Curves();
                curves.insert(0, 100, 155);
                curves.insert(1, 128, 220);
                curves.insert(2, 128, 48);
                curves.insert(3, 128, 180);
                e.settings = GradeLut.settings(e, "curves", curves.json());
                break;
            default:
                if (type != 69) throw new IllegalArgumentException(id);
                JSONArray samples = new JSONArray().put(PickerShader.sample(Color.GREEN));
                if (id.endsWith("-multiple-samples")) samples.put(PickerShader.sample(Color.BLUE));
                int action = id.endsWith("-keep") ? PickerShader.KEEP :
                        id.endsWith("-replace") ? PickerShader.REPLACE : PickerShader.REMOVE;
                e.settings.put("picker", true).put("samples", samples).put("action", action)
                        .put("brightnessOnly", id.endsWith("-brightness-only"))
                        .put("destination", Color.MAGENTA).put("shading", false);
        }
        setStrength(e, 0f, .92f, true);
        clip.updateEffect(e);
    }

    private static GradeLut.Tone tone(File source) {
        Bitmap bitmap = BitmapFactory.decodeFile(source.getAbsolutePath());
        if (bitmap == null) throw new AssertionError("Missing Tone Copy source");
        try {
            int w = bitmap.getWidth(), h = bitmap.getHeight();
            int[] pixels = new int[w * h];
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h);
            GradeLut.Stats input = GradeLut.Stats.measure(pixels, w, 0, 0, w, h);
            int[] palette = {0xff361100, 0xff7a3008, 0xff983200, 0xffff944a,
                             0xffd24f0c, 0xffc93500, 0xffee701b, 0xffffd189};
            GradeLut.Tone grade = new GradeLut.Tone(input,
                    GradeLut.Stats.measure(palette, 4, 0, 0, 4, 2));
            grade.skin = false;
            grade.highlights = false;
            return grade;
        } finally {
            bitmap.recycle();
        }
    }

    /** Independent piecewise-linear reference. Leave effect source time intact
     * for grain, shake, wave and other effects with their own clock. */
    static EditProject freeze(EditProject animated, long timelineMs) {
        EditProject reference = animated.copy();
        EditProject.Clip clip = reference.clips.get(0);
        double u = Math.max(0d, Math.min(1d, (timelineMs - START_MS) / (double)(END_MS - START_MS)));
        if(textPathCase(animated.name)){
            // Rebuild the authored curve independently of the saved control values.
            reference.overlays.get(0).textPath=new com.blackice.bc1.editor.TextPath(.95f,.2f,false);
        } else if (grainCase(animated.name)) {
            // Independently reconstruct the expected controls without copying the applied preset.
            setReferenceGrain(clip, grainSize(animated.name));
        } else if (part2ParameterCase(animated.name)) {
            // Rebuild a static instance from the mathematical reference;
            // don't evaluate or copy the animation under test.
            int type = part2Type(animated.name);
            clear(clip);
            EffectInstance fixed = clip.effect(clip.addEffect(type));
            fixed.intensity = .92f;
            fixed.params = part2Params(type, part2Value(type, timelineMs));
            clip.updateEffect(fixed);
        } else if (bwLevelsCase(animated.name)) {
            // Reconstruct the desired parameter values and strength rather than
            // copying the potentially corrupted persisted effect or its keyframes.
            setReferenceLevels(clip, bwStrength(animated.name, timelineMs), bwMidtone(animated.name, timelineMs), false);
        } else if (rgbSplitCase(animated.name)) {
            // Rebuild the expected half-turn without the saved modes or their keys.
            clear(clip);
            EffectInstance split = clip.effect(clip.addEffect(46));
            split.intensity = 1f;
            split.params = new float[]{(float)(.5 * u)};
            clip.updateEffect(split);
        } else if (exposureCase(animated.name)) {
            // Rebuild a static Light effect without copying or evaluating the curve under test.
            clear(clip);
            EffectInstance light = clip.effect(clip.addEffect(66));
            double progress = Math.min(1d, (timelineMs + 500) / 3300d);
            light.intensity = presetCase(animated.name) ? (float)(.25 + .75 * progress * progress) : 1f;
            light.params = new float[]{(float)(.125 + .75 * u), .5f, .5f, .5f};
            clip.updateEffect(light);
        } else if ("scenario/stack-mix-bypass".equals(animated.name)) {
            // An opaque partially mixed invert after a bypassed grayscale
            // must equal a lone invert of proportionally reduced strength.
            clear(clip);
            clip.addEffect(25);
            clip.intensity = (float)(.65 * .92 * u);
        } else if ("scenario/stack-order".equals(animated.name)) {
            // Reconstruct in target order without calling the reorder code.
            clear(clip);
            clip.addEffect(9);
            clip.intensity = .25f;
            EffectInstance invert = clip.effect(clip.addEffect(25));
            invert.intensity = (float)(.92 * u);
            clip.updateEffect(invert);
        } else {
            for (EffectInstance e : clip.effects()) {
                List<Motion.Key> keys = e.motion.curves.get(Motion.INTENSITY);
                if (keys.isEmpty()) continue;
                if (keys.size() != 2 || keys.get(0).timeMs != START_MS || keys.get(1).timeMs != END_MS)
                    throw new AssertionError("Unexpected effect strength track");
                e.intensity = (float)(keys.get(0).value * (1d - u) + keys.get(1).value * u);
                keys.clear();
                clip.updateEffect(e);
            }
        }
        reference.validate();
        return reference;
    }

    static EditProject neutralLevels(EditProject animated, long ms) {
        EditProject reference = animated.copy();
        setReferenceLevels(reference.clips.get(0), bwStrength(animated.name, ms), .5, true);
        reference.validate();
        return reference;
    }

    private static void setReferenceLevels(EditProject.Clip clip, double strength, double midtone, boolean neutral) {
        clear(clip);
        EffectInstance effect = clip.effect(clip.addEffect(86));
        effect.intensity = (float)strength;
        effect.params = neutral ? new float[]{0f, 1f, .5f} : new float[]{.25f, .75f, (float)midtone};
        clip.updateEffect(effect);
    }

    static EditProject otherGrain(EditProject animated) {
        EditProject reference = animated.copy();
        setReferenceGrain(reference.clips.get(0), grainSize(animated.name) == .45f ? .95f : .45f);
        reference.validate();
        return reference;
    }

    private static void setReferenceGrain(EditProject.Clip clip, float size) {
        clear(clip);
        EffectInstance effect = clip.effect(clip.addEffect(42));
        effect.intensity = .92f;
        effect.params = new float[]{size, .5f};
        clip.updateEffect(effect);
    }

    /** Remove the effects entirely to avoid depending on the bypass shader. */
    static EditProject bypass(EditProject project) {
        EditProject negative = project.copy();
        if(splitScreenCase(project.name))negative.name=project.name+"/bypass";
        clear(negative.clips.get(0));
        if(textPathCase(project.name))negative.overlays.get(0).textPath=null;
        if(visualizerCase(project.name))negative.overlays.clear();
        negative.validate();
        return negative;
    }

    private static void clear(EditProject.Clip clip) {
        List<EffectInstance> slots = clip.effects();
        for (int i = slots.size() - 1; i >= 0; i--) clip.removeEffect(slots.get(i).id);
    }
}
