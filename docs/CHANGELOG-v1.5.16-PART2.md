# BLACK ICE v1.5.16 — Part 2 (build 60)

## Candidate status

The Part 2 delivery candidate uses package `com.blackice.bc1.part2` and launcher
label `BLACK ICE Part 2`. This is distinct from the accepted Part 1 build 60
package `com.blackice.bc1.preview60`. CI signs delivery candidates with one
pinned Part 2 certificate before any APK hash or Android QC is recorded. Without the
permanent key, CI still produces debug-signed test APKs but cannot publish a qualified delivery.
Only the exact stably signed APK that passes all qualification gates is
eligible for distribution. The initial transition from an earlier ephemeral
debug certificate requires an encrypted project backup and fresh install.
Keep both apps, projects, and original media; use encrypted .ice export/import to transfer
projects and verify the imported media before deleting anything. See the
[permanent signing setup](PART2-SIGNING.md) for initial configuration.

## Part 2 changes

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
- Motion Lab adds Zoom Pulse, Push In, Pull Out and Drift Up beside the six existing
  Animation presets. Width and height stay proportional; affected visible source-time
  keys are replaced, unrelated and out-of-trim keys retained. Each new preset has
  mandatory image/video Play and decoded export cases.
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
