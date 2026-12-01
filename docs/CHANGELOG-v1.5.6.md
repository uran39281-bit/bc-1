# Black Ice Editor 1.5.6 — effect previews and playback polish

Version code: 50. Builds on main 969700ab65045f46323f01fdbdc9e732ce4a9161.

## Effect Catalog

Every stored effect mode (IDs 1–80, including modes retained by older projects) has a unique three-second animated GIF and static WebP poster. The 35 browsing groups are preserved. Multi-mode entries offer a labelled Preview mode selector; changing that selector only changes the demonstration. Apply adds the previewed mode; an already applied entry can be removed or changed to another mode in one undo step. Existing three-effect limits, mode controls, saved projects, and effect IDs remain unchanged.

Previews use all eight supplied paintings and the exact shipping GLSL shader, specialized through `LayerShader.forEffect`. Strength and named controls come from compiled `EffectCatalog` defaults. Labelled BEFORE/AFTER comparisons distinguish the demonstration from the effect's own motion. Keying and opacity show real shader alpha over a checkerboard. HSL samples include a labelled color strip because some source paintings contain almost no purple, magenta, or green; the same input is used before and after and goes through the real shader.

All animations are 192×108, sampled at 12 fps with a three-second seamless loop. The package contains 6,445,692 bytes of preview assets including posters and provenance metadata; original full-resolution artwork is excluded. A single background worker decodes assets; a single clock updates at most six visible animations. Offscreen cards release their movies and posters. Backgrounding, loss of focus, catalog closure, layout changes, and memory pressure stop optional work. Reduced motion uses still images. The poster cache is limited to 1 MiB. Previews allocate no video-player or effect-rendering GL contexts.

## Playback control

A single 48 dp circular `PlaybackButton` serves portrait, phone landscape, wide/DeX, fullscreen, and the effects workbench. The dark fill, mint ring, pale glyph, mouse pointer, keyboard action, focus feedback, and accessible Play/Pause labels follow the existing Black Ice palette. Canvas-drawn icons are centered by their visual mass. Play/Pause state changes do not change size or padding, and entering selected-layer menus no longer moves the circle vertically.

## Quality control

- Asset validation checks every ID, file, source hash, parameter default, duration, loop seam, encoded visual difference, and size budget.
- JVM tests enforce complete catalog coverage and reject previews made from stale shader/catalog sources.
- Android tests decode all 80 loops, exercise phone/wide viewport scheduling and repeated open/close/background cycles, check mode selection/undo/recreation, and measure icon centering across densities, RTL, and large font sizes.
- The existing complete unit, lint, Android, GPU, and independent export suite remains required for the exact candidate commit.
- Physical Samsung and real DeX performance require hardware validation; emulator wide layouts are reported separately.

## Regenerate previews

From the repository root, with Python (Pillow, NumPy), Java 21, and EGL/OpenGL ES 3 available:

```bash
python3 BC-1/tools/generate_effect_previews.py --artwork /absolute/path/Eight_4K_Paintings.zip
python3 BC-1/tools/generate_effect_previews.py --validate-only
```

The manifest records artwork filenames and hashes, crop/preprocessing choices, GL renderer, shader/catalog hashes, parameters, timing, and output hashes. No private signing material belongs in this repository.
