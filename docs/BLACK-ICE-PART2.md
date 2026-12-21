# BLACK ICE Part 2 development scope

Separate feature branch from the in-progress Part 1 opacity hotfix snapshot. Part 1 remains independently qualified and delivered; no Part 2 changes are merged into PR #48.

## Agreed creative update

- Expand the 25-card catalog to 28 cards: Shape & Gradient Mask, Motion Tile, Echo & Trails.
- Recover Audio Visualizer, Zoom Pulse, Mosaic Brush, Text Along Path, Split Screen, Advanced Chroma Key, RGB Split, Dark Mask, B&W Levels and grain variants.
- Upgrade effects, advanced parameter keyframes, Motion Lab, performance and QC.
- Preserve all established effects, saved project compatibility, ICE Lite, and Part 1 fixes.

## Current implementation

EffectParameterMotion provides independent named-control source-time tracks with existing Motion curves/easing, safe edits, mode-specific copy/reset and project serialization. The editor controls, renderer routing, combined modes, prepared-preview/cache identity, Attributes copy/time remapping, and export route use the same evaluated source-time values. Motion Tile, Shape & Gradient Mask, and Echo & Trails are append-only catalog additions with shipping GLES implementations and generated previews. Every new mode has mandatory real image/video Play and decoded-export cases; no release qualification is implied until those Android cases pass on the exact candidate.

Before Part 2 release: integrate the final qualified Part 1 commit, resolve conflicts and re-run the original and expanded QC on one exact signed candidate. Do not publish unqualified test builds.
