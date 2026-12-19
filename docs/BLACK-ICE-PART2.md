# BLACK ICE Part 2 development scope

Separate feature branch from the in-progress Part 1 opacity hotfix snapshot. Part 1 remains independently qualified and delivered; no Part 2 changes are merged into PR #48.

## Agreed creative update

- Expand the 25-card catalog to 28 cards: Shape & Gradient Mask, Motion Tile, Echo & Trails.
- Recover Audio Visualizer, Zoom Pulse, Mosaic Brush, Text Along Path, Split Screen, Advanced Chroma Key, RGB Split, Dark Mask, B&W Levels and grain variants.
- Upgrade effects, advanced parameter keyframes, Motion Lab, performance and QC.
- Preserve all established effects, saved project compatibility, ICE Lite, and Part 1 fixes.

## First implementation

EffectParameterMotion adds independent named-control source-time tracks with existing Motion curves/easing, safe edits, mode-specific copy/reset and optional document serialization. It is intentionally not exposed in the editor yet: renderer routing (including combined modes, prepared preview/cache identity and export), Attributes copy/time remapping, and controls must be wired and validated before enabling the feature. No release qualification is implied. Add real image/video playback and decoded-export tests for each changed effect and maintain the baseline matrix.

Before Part 2 release: integrate the final qualified Part 1 commit, resolve conflicts and re-run the original and expanded QC on one exact signed candidate. Do not publish unqualified test builds.
