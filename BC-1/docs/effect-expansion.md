# BLACK ICE effect expansion — development batch 1

Source base: `a31b013b9d37495d38277f3c62a27f556082be34` (v1.6.0 editor update).
Independent development branch. Not a release, with no version, signing, or
project-format changes. Existing stored effect IDs 0–87 are untouched.

## Requested 36-effect list and implementation status

"Existing" means the catalog already has the requested functionality, not that
this branch requalified its Android behavior. Similar but non-equivalent
features remain on the backlog.

| Category | Name | Status / implementation |
|---|---|---|
| Color & Tone | Cinematic Grade | New ID 88; teal shadows, amber highlights, contrast, saturation |
| Color & Tone | Tone Copy | Existing ID 11 with reference-image grade LUT |
| Color & Tone | Bleach Bypass | New ID 89; silver retention, contrast, desaturation, highlight rolloff |
| Color & Tone | Golden Hour | New ID 90; highlight-weighted warmth, soft halation, shadow lift, saturation |
| Color & Tone | Selective Color | Existing ID 58 in Color Mixer |
| Color & Tone | Silver Noir | New ID 91; monochrome, black crush, contrast, blue response, rolloff |
| Transitions | Zoom Warp | Backlog: true two-clip transition |
| Transitions | Directional Swipe | Backlog: direction and motion-blurred swipe |
| Transitions | Luma Dissolve | Backlog: brightness-dependent reveal |
| Transitions | Spin Cut | Backlog: two-clip rotation |
| Transitions | Liquid Morph | Backlog: fluid deformation |
| Transitions | Perspective Flip | Backlog: perspective-aware two-clip rotation |
| Distortion & Glitch | Digital Corruption | Existing related digital glitch ID 44; review requested look |
| Distortion & Glitch | RGB Displacement | Existing RGB Split ID 46; review requested displacement controls |
| Distortion & Glitch | Signal Loss | Backlog: dropout and broken sync beyond VHS |
| Distortion & Glitch | Gravity Warp | Backlog: distinguish from existing lens warps |
| Distortion & Glitch | Pixel Scatter | Backlog: displaced blocks, not ordinary pixelate |
| Distortion & Glitch | Time Echo | Backlog: true previous-frame input; current Echo ID 84 is spatial copies |
| Blur & Focus | Anamorphic Blur | Backlog |
| Blur & Focus | Depth Focus | Backlog: adjustable focus area; disclose if depth is simulated |
| Blur & Focus | Radial Blur | Existing related Zoom/Spin Blur IDs 15/14; review distinction |
| Blur & Focus | Tilt-Shift | Backlog |
| Blur & Focus | Gaussian Blur | Existing ID 1 |
| Blur & Focus | Directional Blur | Existing Motion Blur ID 13 (angle and length) |
| Atmosphere & Overlays | Volumetric Rays | Backlog |
| Atmosphere & Overlays | Floating Embers | Backlog |
| Atmosphere & Overlays | Cinematic Fog | Backlog |
| Atmosphere & Overlays | Prism Flare | Backlog |
| Atmosphere & Overlays | Rain Glass | Backlog |
| Atmosphere & Overlays | Film Damage | Backlog: distinct scratch/dust/exposure animation |
| Motion & Keyframe | Dolly Zoom | Existing Motion Lab preset |
| Motion & Keyframe | Handheld Camera | Backlog: natural motion rather than basic Shake |
| Motion & Keyframe | Elastic Bounce | Backlog |
| Motion & Keyframe | Parallax Motion | Backlog: paired foreground/background motion |
| Motion & Keyframe | Orbit Motion | Backlog |
| Motion & Keyframe | Impact Pulse | Backlog: combined pulse and shake; distinguish from Zoom Pulse |

## Batch 1 local QC

- Actual GLES shader: all four effects preserve alpha, zero-strength bypass is
  pixel-identical, every one of the sixteen controls changes pixels, and
  the specialized layer and separated effect pass match pixel-for-pixel.
- 184 shader variants linked, 693 RGBA readbacks passed, and 10 PQ/SDR readbacks passed.
- All 91 animated preview loops and posters regenerated and validated (3 s,
  192x108, correct catalog defaults, exact shipping shader source hashes).
  Every prior 87 GIF and 87 poster hash is identical to the pinned base manifest;
  the 4 new loops/posters are the only new visual assets.
- Preview assets including manifest total 6,934,784 bytes, below the 10 MiB budget.
- Catalog compiled and checked: IDs 0–91 (including None), 32 browse cards,
  no duplicate IDs; original Tone Copy and Selective Color still find their modes.
- 29 host media-planner tests passed. The required device case plan grows from
  455 to 471 cases, adding 16 image/video static and intensity-key cases
  without moving earlier device evidence slots.
- Android build, actual on-device preview/playback, decoded export, parameter
  keyframe integration, and release signing remain unqualified. Do not
  deliver this branch as a release APK.

Reproduce the targeted GLES checks with `python3 BC-1/tools/test_color_looks.py`.
Full local asset validation: `python3 BC-1/tools/generate_effect_previews.py --validate-only`.
