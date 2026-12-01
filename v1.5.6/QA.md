# Black Ice Editor Preview 1.5.6 — build 50

> **Status: upgrade verified; signed Preview APK published.** Signed Preview 1.5.4 build 48 was upgraded in place to 1.5.6 build 50, preserving the saved project, effects, custom and legacy easing curves, media and clock total. The complete source qualification and signed-upgrade gate passed. Physical Samsung/DeX validation remains outstanding as described below.

## Qualified source and APK

| Field | Verified value |
| --- | --- |
| Package / version | `com.blackice.bc1.preview` / **1.5.6 (50)** |
| Application source | [`3777e63589e9767e079a28f67ec52237d796d998`](https://github.com/uran39281-bit/bc-1/commit/3777e63589e9767e079a28f67ec52237d796d998) |
| Source branch | `feature/effect-previews-playback-polish` |
| Full source CI | [Run 46571007839](https://github.com/uran39281-bit/bc-1/actions/runs/46571007839) — **success; build and GPU jobs passed** |
| Signed upgrade and publication | [Run 46580368762](https://github.com/uran39281-bit/bc-1/actions/runs/46580368762) — **success**; driver commit `610647418018c89d58f359da826f0bdd6b22e76f` |
| CI candidate artifact | `Black-Ice-Editor-v1.5.6-ci-candidate`, ID **15450666515**; **72,452,948 bytes** |
| CI candidate SHA-256 | `7ca41381c62f9492afb1c047b7f54b4dadbc623852cd049a7a068a141fcc7b99` |
| Build report artifact | **15449713212** |
| Android/GPU report artifact | `BC-1-GPU-test-reports`, ID **15451059268** |
| Android/GPU report ZIP SHA-256 | `8ffca15a09d4d935fbc0002e614869fbf61377152e642227993c95ed8c9dc0f7` |
| Signed APK | `Black-Ice-Editor-v1.5.6-Preview-build50.apk`; **72,476,563 bytes** |
| Signed APK SHA-256 | `1c4863961303277b32abc4c0862ef8449b53a9f892421eabe337666d6ef2e36c` |
| Retained certificate SHA-256 | `3c578586198b9ebadd9496d38e25851ec0e90d918684dc4994e03d1d7f29a29d` |

The signed APK comes from the exact CI candidate above. All **213 non-`META-INF` payload entries** are unchanged. APK signature verification, 16 KiB ZIP alignment and exact-byte reconstruction from `release.json` passed. The publisher requires the recorded successful source run and artifact IDs, matching APK hashes, the retained signer and package/version identity, followed by a successful upgrade gate before publication to `test-apk/preview/v1.5.6`.

## Implemented scope

- **Effect previews:** all **80 stored effect modes** have individual three-second GIFs and WebP posters within the existing **35 browsing groups**. The mode selector changes the demonstration; Apply uses the displayed mode. Existing effect IDs, the three-effect limit, saved projects and undo behavior are preserved.
- **Visual fidelity:** all eight supplied paintings are used with the shipping GLSL shader and compiled effect defaults. Before/after labels explain comparison motion. Keying and opacity expose real alpha over a checkerboard; HSL examples include a labelled color strip where the painting lacks the target hue. The [manifest](https://github.com/uran39281-bit/bc-1/blob/3777e63589e9767e079a28f67ec52237d796d998/BC-1/app/src/main/assets/effect-previews/manifest.json) records provenance and hashes.
- **Resource limits:** previews are **192×108**, sampled at **12 fps**, with one decoder worker, one update clock, at most six visible animations and a 1 MiB poster cache. Offscreen cards release decoded resources; backgrounding, focus loss, closure and memory pressure stop optional work. Reduced motion uses posters. All **161 packaged entries**—80 GIFs, 80 WebP posters and the manifest—match source byte for byte and total **6,445,692 bytes**. Original full-resolution paintings are excluded.
- **Playback and navigation:** the shared **48 dp circular Play/Pause button** preserves bounds and visual centering across portrait, landscape, wide layouts, fullscreen and the workbench, with Black Ice styling and accessible controls. Catalog Apply controls refresh when footage selection changes. Wide catalogs use a bounded viewport and restore category/scroll position after actual layout.

Implementation and regeneration details are in the [v1.5.6 changelog](https://github.com/uran39281-bit/bc-1/blob/3777e63589e9767e079a28f67ec52237d796d998/docs/CHANGELOG-v1.5.6.md).

## Executed quality checks

| Check | Observed result |
| --- | --- |
| Local JVM tests | **297 passed across 50 suites; 0 failures, errors or skips** |
| Exact-source CI JVM tests | **297 passed across 50 classes; 0 failures or ignored tests** |
| Local and CI lint | **0 errors; 119 existing warnings**, unchanged |
| Local compilation and packaging | Production/test Java, ARM64 and x86_64 native builds, app APK and instrumentation APK passed |
| Android focused preflight | **17/17 passed; 0 failures, errors or skips** |
| Full Android/GPU suite | **122/122 passed; 0 failures, errors or skips** |
| Independent export checks | **32 passed**, with FFmpeg/ffprobe validation |
| Reverse-audio validation | Passed: **−91.0 dB at the start; −0.2 dB at the end** |
| Native screenshots | Eight exact-run captures reviewed; no release-blocking layout issue found |

The final local command used `-Pbc1SideBySide testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest`; all **447 recorded application/test input hashes** remained stable during the run. There are no lint findings in the newly created preview/playback files. The 13 catalog warnings concern unchanged thumbnail/text code and are included in the existing total of 119.

Android tests ran on an **API 35 x86_64 emulator with SwiftShader**, including phone, landscape and wide workspace layouts. The preflight repeats 17 tests from the full suite: **139 executions represent 122 unique tests**. Native assertions cover all 80 GIF decodes, dimensions and loop seams; preview mode/application/undo; visible-only scheduling, offscreen/background/close cleanup and repeated opening; bounded wide scrolling and recreation restoration; and Play/Pause centering, stable bounds and layout changes. All six captured Play buttons measure 48 dp, with glyph centering within **0.16 px**; Pause alignment is covered by the native assertions.

The first superseded candidate passed **16/17 preflight tests**, with one wide-scroll failure. The qualified source fixes the nested viewport height and restores scrolling only after layout. Its bounded-viewport, full-scroll, offscreen-resource and recreation assertions all passed; the earlier candidate is not used for this release.

## Captured interface evidence

These captures come from the qualified CI artifact. “Wide” and filenames containing `dex` describe the emulator workspace layout, not a physical Samsung DeX session.

| Interface | Exact-run captures |
| --- | --- |
| Effect menu | [Phone](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.6/screenshots/v156-effects-phone.png) · [Wide](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.6/screenshots/v156-effects-wide.png) |
| Phone playback | [Selected layer](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.6/screenshots/v156-playback-phone-selected.png) · [Fullscreen](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.6/screenshots/v156-playback-phone-fullscreen.png) |
| Landscape playback | [Selected layer](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.6/screenshots/v156-playback-landscape-selected.png) · [Fullscreen](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.6/screenshots/v156-playback-landscape-fullscreen.png) |
| Wide workspace playback | [Selected layer](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.6/screenshots/v156-playback-dex-selected.png) · [Fullscreen](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.6/screenshots/v156-playback-dex-fullscreen.png) |

## Retained Preview upgrade gate

**Passed:** [run 46580368762](https://github.com/uran39281-bit/bc-1/actions/runs/46580368762) completed the signed upgrade and immutable publication. The saved project remained equal, all six portrait media filters were available, the retained wide-layout choice survived, and the source media bytes remained unchanged. The clock retained its **123456 ms** starting total, advanced in the foreground, and remained fixed at **142828 ms** during the two-second background observation. [Machine-readable upgrade report](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.6/upgrade-verification.json).

The gate upgrades retained **Preview 1.5.4 / build 48** to **1.5.6 / build 50**. Its pinned baseline APK SHA-256 is `5e21fd0f192cbb3967c6e24e61312e0063a4d8f2aa0806691bb2f0452eb4e910`; [v1.5.4 QA](https://github.com/uran39281-bit/bc-1/blob/3777e63589e9767e079a28f67ec52237d796d998/v1.5.4/QA.md) records that release. The **1.5.5 debug app remains separate** and is not this upgrade baseline.

The [upgrade script](https://github.com/uran39281-bit/bc-1/blob/610647418018c89d58f359da826f0bdd6b22e76f/.github/scripts/bc1-v156-upgrade.py) creates private source media and an edited project in the old app on a disposable emulator, requires the old app itself to save schema 12, and installs the exact signed new APK using `adb install -r`, without uninstalling or clearing data. It checks the complete prior saved document, effect-instance identity, keyframes/easing, media bytes, layout preference and portrait media navigation.

The WorkClock check follows the actual migration contract: the old app preserves the fixture's paused **123456 ms** total; 1.5.6 retains that total, removes the obsolete pause flag, adds foreground work time and stops adding time in the background. This verifies the read-only clock introduced in 1.5.5. The authoritative release state is the status line above; the publisher records the gate outcome in [upgrade-verification.json](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.6/upgrade-verification.json) alongside the signed APK.

The first signed-upgrade attempt, [run 46575515776](https://github.com/uran39281-bit/bc-1/actions/runs/46575515776), successfully installed the update and saved a project whose before/after JSONs were exactly equal. It also passed the preceding effect, easing, original-media and clock-migration assertions. Publication stopped when the UI driver could not obtain a hierarchy for the Add content step; the diagnostic screen visibly contained that control. The revised driver snapshots the live accessibility hierarchy without the CLI global-idle wait and retains the same exact control labels, real taps, six filter assertions and remaining data/clock checks. The signed APK bytes are unchanged.

A second harness attempt, [run 46577242280](https://github.com/uran39281-bit/bc-1/actions/runs/46577242280), stopped before opening the old project because the legacy UI test runner could not load `android.test.RepetitiveTest`. The corrected launch explicitly includes the device's official split `android.test.base.jar` and checks runner failure status as well as the fresh hierarchy file. This changes only verification infrastructure; the qualified application and signed APK remain identical.

The third harness attempt, [run 46577996568](https://github.com/uran39281-bit/bc-1/actions/runs/46577996568), resolved that dependency but failed an immediate fresh-file assertion while the old app was starting. A bounded readiness wait was added. The subsequent [run 46578583264](https://github.com/uran39281-bit/bc-1/actions/runs/46578583264) showed the old Home screen fully loaded and exposed the concrete file-path error: the legacy launcher relocates Android data, so its hierarchy API wrote to `/data/local/tmp/local/tmp/v156-ui.xml`, whose parent did not exist. The helper now derives and creates the actual API output directory and moves a fresh nonempty snapshot to the reader's fixed path. The ten-second readiness bound, exact UI selectors and all data/clock assertions remain required. Neither attempt executed or altered the new APK upgrade. The legacy runner reports a successful test as start `1`, test completion `0`, then summary `-1`; the verifier requires the matching helper/test identity and successful completion, rejects failure records, and never treats an `OK` string or final summary alone as proof.

Install the [verified Preview APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.6/Black-Ice-Editor-v1.5.6-Preview-build50.apk) over the existing Preview through Android's Update flow to retain its projects.

## Performance and hardware limits

The full emulator log contains no app fatal, ANR or out-of-memory markers. Its three `BC1Preview` error events are deliberate 1000 ms Media3 watchdog timeouts from `PreviewRecoveryTest.stalledInput()`; all recover through ICE Lite, and the recovery/cancellation assertions pass. No preview error event occurs outside those intentional tests.

The software emulator also logged **61 app Choreographer skipped-frame warnings and 171 HWUI slow-frame lines**, including new-feature test windows. This is not evidence of zero playback lag; no baseline comparison isolates the update from emulator, resize and export overhead. Resource-ownership assertions passed, but no heap-growth/leak profiler or sustained RAM/GPU, thermal or battery assessment was run. No physical Samsung phone or real Samsung DeX session was available. These emulator results do not establish physical-device performance or the absence of long-duration leaks.
