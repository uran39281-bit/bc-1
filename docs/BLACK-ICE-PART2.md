# BLACK ICE Part 2 development scope

Separate feature branch from the in-progress Part 1 opacity hotfix snapshot. Part 1 remains independently qualified and delivered; no Part 2 changes are merged into PR #48.

## Agreed creative update

- Expand the 25-card catalog to 29 cards with Shape & Gradient Mask, Motion Tile, Echo & Trails and Motion Lab.
- Recover Audio Visualizer, Zoom Pulse, Mosaic Brush, Text Along Path, Split Screen, Advanced Chroma Key, RGB Split, Dark Mask, B&W Levels and grain variants.
- Upgrade effects, advanced parameter keyframes, Motion Lab, performance and QC.
- Preserve all established effects, saved project compatibility, ICE Lite, and Part 1 fixes.

## Current implementation

EffectParameterMotion provides independent named-control source-time tracks with existing Motion curves/easing, safe edits, mode-specific copy/reset and project serialization. The editor controls, renderer routing, combined modes, prepared-preview/cache identity, Attributes copy/time remapping, and export route use the same evaluated source-time values. Motion Tile, Shape & Gradient Mask, and Echo & Trails are append-only catalog additions with shipping GLES implementations and generated previews. Every new mode has mandatory real image/video Play and decoded-export cases; no release qualification is implied until those Android cases pass on the exact candidate.

Before Part 2 release: integrate the final qualified Part 1 commit, resolve conflicts and re-run the original and expanded QC on one exact signed candidate. Do not publish unqualified test builds.

## Motion Lab

Select an image or video layer. Open **Effects → Distortion, Glitch & Motion → Motion Lab** and use the three-dot menu on the preview to choose a mode. You can also search for a mode by its full name. Tap the preview to apply the effect, then use the diamonds beside the controls to add keyframes. Each mode keeps its own settings in the same effect slot.

| ID | Mode | Motion | Controls |
| --- | --- | --- | --- |
| 86 | Zoom Pulse | Repeated push toward a chosen focal point | Depth, Speed, Center X, Center Y |
| 87 | Pendulum | Rock around a pivot above or below the center | Swing, Speed, Pivot height, Phase |
| 88 | Orbit | Follow a circular or elliptical path | Radius, Speed, Roundness, Phase |
| 89 | Figure Eight | Trace two crossing loops | Width, Speed, Height, Phase |
| 90 | Whip Pan | Pan quickly between two resting positions | Distance, Speed, Direction, Snap |
| 91 | Bounce | Fall and rebound with compression at impact | Height, Speed, Squash, Phase |
| 92 | Handheld | Combine slow camera drift and fine movement | Travel, Speed, Roll, Tremor |
| 93 | Dolly Sweep | Move across the shot while pushing in and pulling back | Distance, Speed, Direction, Push in |
| 94 | Barrel Roll | Turn through an arc up to 360° and ease back | Rotation, Speed, Zoom, Phase |
| 95 | Elastic Snap | Slide past a target and settle back | Distance, Speed, Direction, Spring |
| 96 | Dolly Zoom | Hold a subject in place as the background changes scale | Subject radius, Speed, Center X, Center Y |

Strength at zero returns the input frame. Speed at zero holds a pose when the other controls are fixed. Speed scales the source timestamp, so changing Speed can also move the current pose. Phase offsets the cycle. Pan and rotation reserve space at the edges, and Barrel Roll reflects exposed corners.

### Dolly Zoom

Search **Dolly Zoom** or **Vertigo**. With one clip, choose **Dolly Portrait** or **Small Subject**. Place the center over your subject and adjust **Subject radius** to cover it. This circle stays at its original scale. Keyframe the center if the subject moves. At 100% the radius reaches half the shorter frame dimension.

For one continuous move choose **Manual Dolly**, which sets Speed to zero. Keyframe **Strength** from 0% to 100% to bring the background closer or reverse those values to send it away. At full strength the far background reaches 1.82× scale. With positive Speed the effect cycles automatically.

The single-clip effect approximates depth, so straight lines near the protected area can bend. For clean lines, place a cutout of the subject on a separate upper layer and apply **Background Only** to the clean plate underneath. This preset sets the radius to zero and scales the entire background uniformly.

### Verification

The menu previews use the same shader and catalog defaults as the editor. Run `python3 BC-1/tools/generate_effect_previews.py --validate-only` to check the assets, `python3 .github/scripts/bc1-shader-smoke.py` for headless GLES checks and `python3 .github/scripts/bc1-test-media-cases.py` for the device plan. The 44 new device cases cover each mode on stills and video with fixed and keyframed strength. The gate requires actual Play and decoded export evidence for each.
