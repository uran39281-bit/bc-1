# BLACK ICE Part 1 opacity regression

A still on visual track 1 starts at zero opacity, reaches 100% at 3883 ms and ends at 6743 ms. The regression uses synthetic media. Private project files and credentials stay out of the repository.

Scrubbing used ICE Lite. Play could use a Media3 proxy whose single video stream carried opacity in alpha. An opaque encoder could discard it. The SDR opacity preview now routes through ICE Lite. The Media3 single-stream shader composites over black. Multiple video streams retain alpha for subsequent compositing. The cache identity has changed to invalidate previously rendered previews.

## Evidence and follow-up

[Run 352](https://github.com/uran39281-bit/bc-1/actions/runs/50212846032) tested commit `e137d8e`. On the visible playing surface, sampled red values on the white test card were 25, 120 and 255 at 249, 1628 and 4208 ms. Independent decoding of all 203 frames of the fresh ICE Lite MP4 matched the expected fade and hold. This verified one scenario on that commit. The release job correctly refused to deliver an APK because the rest of the device matrix was missing.

[Run 354](https://github.com/uran39281-bit/bc-1/actions/runs/50222253606) targets `c32a513`. The build stopped at two JVM checks for the catalog shader hash and specialization guards, before Android instrumentation. The follow-up restores the exact shared shader and applies the black blend exclusively in the Media3 output wrapper. The host GLES smoke test passed 162 shader compile/link combinations and 126 pixel checks. See [the device coverage plan](../BC-1/FULL-MEDIA-RELEASE-QC.md) for the checks still required. Historical results do not transfer to a new APK. Keep Part 2 and distribution on hold until review is complete.
