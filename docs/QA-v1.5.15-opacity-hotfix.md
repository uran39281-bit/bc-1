# BLACK ICE Part 1 opacity regression

A still on visual track 1 starts at zero opacity, reaches 100% at 3883 ms and ends at 6743 ms. The regression uses synthetic media. Private project files and credentials stay out of the repository.

Scrubbing used ICE Lite. Play could use a Media3 proxy whose single video stream carried opacity in alpha. An opaque encoder could discard it. The SDR opacity preview now routes through ICE Lite. The Media3 single-stream shader composites over black. Multiple video streams retain alpha for subsequent compositing. The cache identity has changed to invalidate previously rendered previews.

## Evidence and follow-up

[Run 352](https://github.com/uran39281-bit/bc-1/actions/runs/50212846032) tested commit `e137d8e`. On the visible playing surface, sampled red values on the white test card were 25, 120 and 255 at 249, 1628 and 4208 ms. Independent decoding of all 203 frames of the fresh ICE Lite MP4 matched the expected fade and hold. This verified one scenario on that commit. The release job correctly refused to deliver an APK because the rest of the device matrix was missing.

[Run 354](https://github.com/uran39281-bit/bc-1/actions/runs/50222253606) targets `c32a513`. The build stopped at two JVM checks for the catalog shader hash and specialization guards, before Android instrumentation. The follow-up restores the exact shared shader and applies the black blend exclusively in the Media3 output wrapper. The host GLES smoke test passed 162 shader compile/link combinations and 126 pixel checks. See [the device coverage plan](../BC-1/FULL-MEDIA-RELEASE-QC.md) for the checks still required. Historical results do not transfer to a new APK. Keep Part 2 and distribution on hold until review is complete.

## Run 355 follow-up

[Run 355](https://github.com/uran39281-bit/bc-1/actions/runs/50222784923) built commit `3657cd2`. All 405 JVM tests and the editor and GPU regression jobs passed. The original still regression measured 29, 122 and 255 during Play at 350, 1640 and 4257 ms. All 203 exported frames and the four audio cases passed independent verification. Eight media jobs failed and qualification did not run.

- The default 320×640 emulator exposed a 149×84 player. It was too small for 346 cases. Set a 720×1280 display for the media workers and retain the minimum 160×90 preview and time windows.
- Sixteen Color Mixer cases and one Mirror video missed the first playback window. Prepare these active video effects before Play, preserving the HDR route.
- The target reported no HEVC Main10 decoder. Probe HEVC Main10 first and use a real 10-bit PQ AV1 source only if HEVC is unsupported. Comparing the chosen HDR source with the test APK prevents format substitution. AV1 success cannot establish HEVC Main10 support. Keep that limitation explicit during release review.

Re-run the entire suite on the new commit. No outcome above is a pass for a later build.

## Run 356 follow-up (2026-12-18 UTC)

[Run 356](https://github.com/uran39281-bit/bc-1/actions/runs/50228297241), commit `d71b5e3`, built and signed the Preview APK; 406 JVM tests passed, no lint errors (165 warnings). Editor regressions (44 tests) and workspace (76 tests) passed, as did effects and preflight. Video, catalog and all eight media shards failed. Aggregate and qualification were skipped.

The resized display now produces 334×188 actual Play samples. In shard 0, effect/1/image/intensity-keys (case 0-1-0), Play at 472 ms disagreed with a frozen reference, device RMS 17.4347 > 14. The preserved screenshot has RGB [36,255,22] on a green patch versus reference [0,255,0]; independent FFmpeg decode of the ICE export at 470 ms has [0,253,0]. Local Pillow/NumPy 2×2 block RMS (bilinear downsampling) was 16.888 for Play versus 2.440 for decoded export. Many unrelated still effects share nearly identical errors before the first key, indicating a common pipeline discrepancy, not proof of dozens of broken shaders. Route a single SDR still to ICE Lite for Play and invalidate previous preview identities; six standalone Java checks with a stub model passed. Add real model JVM policy coverage. Preserve the exact synthetic cached proxy on failed Android visual cases to locate any remaining encoder/display discrepancy. Do not change pixel tolerances or time windows. The new code is not device-qualified yet. Opacity trim/resume already uses ICE Lite and had a separate discrepancy, so the route change alone cannot establish all still cases pass.

Catalog crash was a native CodecLooper SIGSEGV in Android libsfplugin_ccodec.so HGraphicBufferSourceWrapper::onInputBufferEmptied, during test 54 (wideMenusUseCompactRowsAndScrollableGraphs). Video job failed transition -1 with Media3 muxer watchdog (25 s). Remaining issues include AAC encoder stalls for two Color Mixer cases, video easing/effect parity, HDR device path, all baseline and additional applicable cases, and full independent visual evidence integration. No test was skipped or passed by assumption. No release or Part 2.

## Run 357 follow-up (2026-12-18 UTC)

[Run 357](https://github.com/uran39281-bit/bc-1/actions/runs/50237083254), commit `0512970`, stopped before build and all Android tests: official HTTPS APT index downloads were still in progress when the 180-second hard timeout expired (exit 124). No new APK or device results. The fix suppresses optional translation indexes (Ubuntu apt.conf Acquire::Languages=none), allows up to two bounded 480-second attempts with the same signed source configuration and increases the install deadline to 900 seconds. Strict update error mode, TLS, signatures and final tool verification remain unchanged. Five locally executed shell cases with mocked network commands passed: first-attempt success, timeout recovery, APT error recovery, repeated timeout, and persistent APT error. The test is also wired into CI. Actual network recovery and Android validation remain pending. No app defect is claimed fixed by this infrastructure change; all 369 cases and existing release gates remain required. No merge, release or Part 2.
