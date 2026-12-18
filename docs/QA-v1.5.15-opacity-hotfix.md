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

## Run 358 follow-up

[Run 358](https://github.com/uran39281-bit/bc-1/actions/runs/50244555358) built commit `a1a158e`. All 407 JVM tests and the editor regression job passed. The original still fade passed its individual Android test. The workspace job failed because the cancellation fixture used a single still that now bypasses Media3. The updated fixture uses a pair of sequential stills and cancels on actual ICE Lite encoder progress after the Media3 watchdog fires. The previously failed workspace job cannot supply a passing release report.

- Pixelate case `3-7-3` exposed black pixels along two edges in the direct external-texture export. Route that effect through the fitted, clamped texture used by layer capture. Invalidate previously rendered preview caches.
- The HDR compatibility case selected a ten-bit PQ input and then hit a missing `GL_EXT_YUV_target` shader extension. On Android 12 or newer without that extension, request MediaCodec tone mapping only for HDR inputs. A decoder that cannot do this remains an error.
- The lower-left timecode covered part of the frame in compositor screenshots. Sample the visible player surface with PixelCopy, require active playback before and after, and keep a timecode-inclusive screenshot for each sample. Apply BT.709 to sRGB reference conversion for SDR-tagged playback proxies. Unconverted reference pixels are retained for export comparison.
- For a 30 fps output, calculate the exact frame index and timestamp from the measured Play position. The time of an arbitrary screenshot can fall between frames. Comparing a frozen halftone grid at that arbitrary time with an actual encoded grid made the spacing differ. The host verifies the index and timestamp as well as the original three capture windows.
- No pixel-error thresholds, case counts or timing windows were relaxed. All changes need a fresh Android run. The evidence from a blocked run must not qualify another APK.

## Run 359 follow-up

[Run 359](https://github.com/uran39281-bit/bc-1/actions/runs/50249493566) tested commit `b3d54b6`. It passed 408 JVM tests and the original 0–100% still fade. The eight Android batches produced 346 passing cases and 22 failures. Including the dedicated fade, that is 347 of 369. Release remains blocked.

- Keyframed video could show an earlier frame while the clock continued advancing. For example, Scale easing near 1.54 s still showed the image from around 0.23 s. Prepare visual motion, active slot strength curves and source-time effects before starting Play. Rebuild old previews.
- Digital Glitch sampled beyond the fitted video texture in direct exports. Match the edge clamp used for layer capture and Pixelate.
- One AAC stall prevented a preview from finishing. Retry the entire audio pass once with a fresh encoder, decoder and mixer. Preserve the original span and propagate cancellation and repeat failures.
- The Android software AV1 decoder rejected the tone-mapping request on an emulator lacking external YUV sampling. A limited-range, single-clip BT.2020 PQ fallback explicitly applies ST 2084, gamut conversion and SDR mapping in the first shader. Verify on real encoded media. The host shader tests alone cannot verify codec color handling.
- Raw PixelCopy buffers and the display screenshot have different transfer behavior. Compare raw pixels with unconverted controls. Continue saving compositor screenshots and requiring active Play. Retry only an empty Android buffer twice at most inside the original window.
- The Play clock alone did not identify the submitted frame. For example, Pixelate at 1518 ms showed frame 47 while the clock rounded to 46. Record the decoder callback timestamp before PixelCopy and require it to stay in the original window, on the 30 fps grid and within 100 ms of the running clock. Use the same frame for the independent frozen control and decoded export. Only static direct video without a time-dependent shader can use clock timing alone. No reference or export pixels are used to select the timestamp.
- Local checks passed for media evidence, opacity evidence, five audio recovery cases, 162 shader variants, 126 RGBA readbacks and ten PQ patches. The changes still require a fresh Android build and full device qualification. No passing result carries over to a new APK.

## Filter border follow-up

[Run 360](https://github.com/uran39281-bit/bc-1/actions/runs/50256405478) built commit `212d1bc`, passed all 415 JVM tests and verified the signed preview APK. Android device results were pending at the time of this change. A new lint warning about the AV1 Main10 constant led to an explicit Android 12 minimum check in the decoder probe.

A separate analysis of the saved run 359 exports examined the two-pixel perimeter of the 160 × 90 comparison grid. Of the 319 catalog cases with recorded video, 24 exceeded 10 RGB block RMS on that border. Both static and animated video were affected for IDs 1, 2, 7, 12, 13, 14, 16, 44, 45, 46, 47 and 54. The old interior metric missed this class of errors. These findings overlap the published failures. They do not change the historical count or establish a pass on a new build.

- Keep the layer centre transparent outside its placement. Clamp neighbouring effect samples to the canvas before mapping to the fitted video. Preserve transparent bars and rebuild cached previews.
- Require a separate border measurement for every ordinary visual Play and decoded export sample. Retain the existing centre check and require both to satisfy the original tolerance. The host rejects absent, nonnumeric, nonfinite, negative and excessive border errors.
- A local GLES 3.2 test compared the actual external texture shader with a fitted 2D sampler on a constant colour. All 15 filter comparisons matched, including Box Blur where the old maximum channel error was 201. A separate letterbox check preserved transparent bars. This check does not substitute for fresh Android capture, encode and decode results.
