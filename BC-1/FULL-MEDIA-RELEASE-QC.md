# Release-blocking actual playback and export QC

User requirement (2026-12-17): every effect and keyframe must work during actual Play and export before the next APK is sent. Part 2 remains on hold.

**Delivery is blocked pending device results and coverage review.** The workflow now generates and runs a baseline of 369 cases. The Android test package and intermediate app APK are CI inputs only. A successful build alone cannot authorize delivery.

## How the baseline runs

The workspace regression tests a 6743 ms still with an opacity ramp from 0 to 100% ending at 3883 ms. The host independently checks screenshot brightness during Play and decodes every frame in the fresh MP4. Only synthetic test media enters the workflow.

The other 368 cases are assigned to eight Android workers with 46 cases each. The build generates the test plan from the shipped catalogs and motion properties. Each instrumentation invocation runs at most six cases and retains individual evidence for diagnosis, even if another case fails.

- 320 cases cover 80 effects, each on an image and a video, both static and with animated strength.
- 36 cases cover 12 motion properties with linear interpolation, easing and a trimmed pause/seek/resume scenario.
- 12 additional cases cover tone transfer, LUTs, RGB curves, picker modes, stack behavior, HDR compatibility and audio gain.

Visual tests open saved projects in EditorActivity, capture the displayed surface while the player is running, then encode and decode a fresh ICE Lite export. They check three time windows against fixed settings and a bypass control. The HDR case uses a PQ source and Media3. The audio tests measure PCM at the player sink before system volume and decode both ICE Lite and Media3 exports. Unsupported paths must fail visibly. Run the optional local shader check from the repository root with `python3 .github/scripts/bc1-shader-smoke.py` on a Mesa EGL/GLES system.

## Additional release review

The baseline does not prove every permutation below. Fixed visual references share rendering code with the product, so they cannot independently detect every shader defect. Review effect-specific expected output and outstanding layer, codec, curve and editing paths before delivery. Expand the device plan and evidence checks for missing coverage.

- Enumerate EffectGroups and EffectCatalog (including legacy saved-project modes) and all supported Motion properties; test settings variants not represented by distinct IDs. The current inventory has 66 current and 14 legacy IDs, and 12 motion properties. Only truly non-selectable inactive effects may be marked not applicable, with a reason.
- Test image and video for every effect, static behaviour and independently animated strength. Include applicable shape, text, adjustment/overlay and audio layer paths where supported, every supported keyframe track, primary/secondary effect slots, all easing presets and custom curves; trim/split/seek/pause/resume/reopen, stacks, mix, bypass, ordering and both supported export pipelines/SDR-HDR as applicable.
- Test actual Play (not scrub or an offscreen renderer alone) and actual export; sample at start, intermediate, and end times. Capture the running surface pixels or actual audio output and decode exported frames/audio. Use effect-specific independent expected values and tolerances, negative/no-op controls and temporal assertions. File existence, screenshot presence, and comparing two pipelines that can share the same bug do not suffice.
- Include the reported 0-to-100% opacity curve (0ms to 3883ms, still-image duration 6743ms), Tone Copy, LUT/RGB curves, universal color picker modes, and audio volume. Use synthetic media, not private project media.
- Include applicable layer/codec paths and any newly discovered modes in the inventory before removing this block. No skipped/missing/failing tests. Require report, patch notes, exact APK provenance, verified signature and package/version.

## Machine gate

The build records the source commit and APK hashes. Each worker checks the installed package and APK bytes, validates instrumentation results and per-case evidence, then writes its own `full-media-qc.json`. The final job reconstructs each report from its corresponding device records, verifies the evidence hashes, and independently measures the original opacity regression and audio levels. Missing, duplicate, failed, skipped, unrecognized or mismatched cases block qualification. The workflow produces a baseline summary and measurements only after all required jobs succeed. Final delivery still requires full coverage review, signature, version, package and patch notes.
