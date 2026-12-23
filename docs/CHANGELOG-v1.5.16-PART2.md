# BLACK ICE v1.5.16 — Part 2 (build 60)

## Candidate status

This is the separately installable Part 2 evaluation candidate. It uses package
`com.blackice.bc1.preview60` and launcher label `BLACK ICE 60`, so it does not
replace the Part 1 preview. The CI artifact is Android debug-signed and is not the
final release APK. Keep existing apps, projects, and original media.

## Part 2 changes

- Added Motion Lab to Distortion, Glitch & Motion. Its eleven modes include Zoom Pulse,
  Pendulum, Orbit, Figure Eight, Whip Pan, Bounce, Handheld, Dolly Sweep, Barrel Roll,
  Elastic Snap and Dolly Zoom. Each has a looping preview and four keyframeable controls.
  Dolly Zoom can protect a movable subject area or scale a separate background layer.
  Existing project IDs remain unchanged. See the [Motion Lab guide](BLACK-ICE-PART2.md#motion-lab).

- Integrated source-time parameter curves through prepared preview, cache identity,
  persistence, trim, split, copy/reset, and export routes.
- Preserved existing effect IDs and project decoding while extending the catalog.
  Motion Tile is now a real append-only shader/card with source-time drift,
  keyframeable controls, generated shader preview, Play and export coverage.
  Shape & Gradient Mask now ships as append-only Shape and Gradient modes with
  source-time controls, alpha-preserving shaders, presets, real preview assets,
  and image/video Play + decoded-export qualification cases. Echo & Trails now
  ships as append-only Echo and Trails modes with bounded source sampling,
  source-time controls, presets, generated shader previews, and mandatory
  image/video Play + decoded-export cases. Recovered
  effect controls include the existing editor routes for
  Audio Visualizer, Zoom Pulse, Mosaic Brush, Text Along Path, Split Screen,
  Advanced Chroma Key, RGB Split, Dark Mask, B&W Levels, and grain variants.
- Kept ICE Lite playback/export parity and UI Guardian coverage for phone, tablet,
  DeX, keyboard, mouse, and resized-window layouts.
- Corrected preview generation cancellation so Media3 retirement completes safely
  before a replacement transformer starts, including unchanged-project requeue.
- Bounded and compacted trace-pressure records without discarding failure evidence.
- Preserved HDR compatibility, prepared-preview identity, and decoded export checks.

## Qualification requirements

The candidate is deliverable only after the same commit and APK pass all JVM,
lint, native Android, real Play, decoded-export, editor-regression, and media-shard
checks. Qualification must retain exact source commit, package, version, APK hash,
signature, ABI, and alignment evidence. A scheduled or compiling job is not a pass.

Run-specific counts, device results, blockers, SHA-256, and signature details are
recorded in the QC work record and GitHub Actions artifacts for the candidate.
