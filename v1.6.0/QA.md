# BLACK ICE 1.6.0 · build 51 — historical qualification record

> This record, its checksums and package-verification.json apply only to the earlier 1.5.6-based build 51. They do not qualify the 1.5.8-based build 52. See [integration QA](INTEGRATION-QA.md) for the new candidate.

**Status: automated build, regression, export, screenshot and signed-package qualification passed. The supplied APK is a separate development/test installation.**

## Source and evidence

- Source under test: [`9f60cfbcb720ae3c28e648947171ffb8f7a4c3b1`](https://github.com/uran39281-bit/bc-1/commit/9f60cfbcb720ae3c28e648947171ffb8f7a4c3b1). This revision includes the application changes, final visual corrections and scoped test-fixture cleanup.
- Baseline: published 1.5.6 main source `6dd0fc29580f5ce381acecd3b61ef01edf6f8100`.
- [Exact qualification workflow](https://github.com/uran39281-bit/bc-1/actions/runs/47495307372).
- [Full-suite screenshot gallery](https://github.com/uran39281-bit/bc-1/tree/14b8bb1483163b5861b9973464d7260032d17325/screenshots), including the [corrected compact desktop controls](https://raw.githubusercontent.com/uran39281-bit/bc-1/14b8bb1483163b5861b9973464d7260032d17325/screenshots/v160-catalog-compact-desktop.png) and [startup patch-notes window](https://raw.githubusercontent.com/uran39281-bit/bc-1/14b8bb1483163b5861b9973464d7260032d17325/screenshots/v160-patch-notes.png).
- [Implementation PR #36](https://github.com/uran39281-bit/bc-1/pull/36).
- [Complete changelog](../docs/CHANGELOG-v1.6.0.md).
- [Final candidate package verification](package-verification.json) and [APK checksum](SHA256SUMS.txt).

## Verified build and package

| Check | Result |
| --- | --- |
| JVM tests | 310 passed; zero failures, errors or skipped tests |
| Android lint | Zero errors; 120 nonblocking warnings remain |
| Preview and isolated APK assembly | Passed |
| Final candidate package | `com.blackice.bc1.candidate` |
| Version and label | 1.6.0 / 51 / BLACK ICE |
| Minimum / target SDK | 26 / 35; compiled with SDK 36 |
| Native architectures | `arm64-v8a`, `x86_64`; no 32-bit native build |
| Graphics requirement | OpenGL ES 3.0 |
| Build type | Debuggable development/test APK |
| APK signature | Verified APK Signature Schemes v2 and v3 |
| Native library ZIP alignment | Both uncompressed native libraries aligned to 16 KiB |
| Native ELF alignment | All loadable segments of both native libraries declare 16 KiB alignment |
| Signed APK payload | All 222 non-signature ZIP entries are byte-identical to the CI candidate |
| Final APK size | 72,513,563 bytes |

Final APK SHA-256: `c621ca44d1cd1ce319163545cf58b49d436001d3fc85b75c2f58588706210936`.

Final candidate certificate SHA-256: `2f1357fb26bdef181174b77ecd094384a27f46a084138f908e450c20e01aa7cc`.

The CI candidate before local signing has SHA-256 `4b04dbaeead585aa297626f4cb9e1d23ec8690bb917d705a13599e4f18f7e1b2`. Its runner debug certificate differs from the final retained candidate development certificate. The final signing operation changes the signature only; all compiled code, native libraries, resources and assets were compared directly against the final qualification run's candidate.

## Android qualification — passed

The API 35 emulator runs the same application source using the existing `com.blackice.bc1.preview` identity. The isolated candidate is assembled separately and receives package, version, signature, payload and alignment verification. The final candidate APK itself has not been installed in an emulator or on physical hardware.

The suite includes project saving/loading/recovery, legacy schema migration, Undo/Redo, effects, live previews and actual exports. Exported files receive independent FFmpeg decoding and FFprobe checks after the native Android tests.

| Check | Final result |
| --- | --- |
| Focused Android preflight | 31 passed; these repeat tests included in the full suite |
| Full Android suite | 134 passed across 56 classes; zero failed, errored or skipped status records |
| Independent export decoding | 34 exported files decoded successfully; format, duration, frame and audio assertions passed where specified by the harness |
| Reverse-audio check | Passed: −91.0 dB in the first 0.3 seconds and −0.2 dB in the final 0.3 seconds, exceeding the required 20 dB separation |
| Actual-app screenshots | All 14 required screenshots reviewed; no material new clipping, overlap or unreadable controls observed |
| Test isolation | Preflight evidence retained separately; disposable app reset returned Success before the full suite |
| Retained logcat | No fatal-exception, application-ANR, out-of-memory, fatal-signal or abort markers found in either phase |
| Automated publication | Passed with explicitly installed build-tools 35.0.0 |

The native tests ran on an API 35 x86_64 emulator. Missing-media/recovery tests intentionally produce error records; the logcat result above is not a claim that every error-level log is absent. The independent export count comprises 33 explicit pass messages and the separately decoded reverse export. Both ICE Lite and explicit Media3 recovery exports passed. All build, device and publication jobs completed successfully.

New checks cover:

- Layer up/down, touch and mouse drag handles, cancellation, locked barriers, preserved layer properties, selection identity and Undo/Redo.
- Keyboard modifiers, repeat handling, native text controls, primary/secondary/middle mouse buttons, fractional wheel-up, wheel-down, reported mouse Back/Forward, conflict handling, reset behavior and persistence. The 104-key inventory is checked; physical devices are not simulated completely.
- ICE Lite startup using the real GLES compositor, default selection and preservation of explicit compatibility preferences.
- Patch notes after a new version, acknowledgement, reopening from Home Settings, lifecycle recreation/resizing and recovery ordering.
- Exact supplied BI asset bytes, application name and adaptive launcher resource.
- Catalog geometry at phone portrait, larger text, landscape, tablet, desktop and compact desktop sizes: equal two-column cards, complete wrapped names, preview/name centering, the 10% wide-panel increase, retained right panel/timeline sizes, preview aspect ratio, complete transport timecodes, fully visible fullscreen controls and the final BLACK ICE wordmark.

The catalog test changes the emulator's actual display size, density and font scale. These configurations exercise native app layouts; they are not physical-device results.

| Layout scenario | Display pixels | Density (dpi) | Font scale |
| --- | --- | --- | --- |
| Phone portrait | 720 × 1280 | 320 | 1.0 |
| Phone with larger text | 824 × 1784 | 320 | 1.3 |
| Phone landscape | 1472 × 824 | 320 | 1.0 |
| Tablet portrait | 1600 × 2560 | 320 | 1.0 |
| Desktop | 1920 × 1080 | 160 | 1.0 |
| Compact desktop | 1366 × 768 | 240 | 1.0 |

### Where the feature checks live

| Feature | Automated evidence |
| --- | --- |
| Branding and startup patch notes | [ReleaseNotesTest](../BC-1/app/src/androidTest/java/com/blackice/bc1/ReleaseNotesTest.java): exact logo bytes, launcher label/icon, acknowledgement, reopening and lifecycle handling |
| Default ICE Lite initialization | [IceLiteStartupTest](../BC-1/app/src/androidTest/java/com/blackice/bc1/engine/IceLiteStartupTest.java): real compositor output, stored defaults and explicit compatibility settings |
| Layer reordering | [LayerOrderTest](../BC-1/app/src/test/java/com/blackice/bc1/editor/LayerOrderTest.java) and [LayerOrderUiTest](../BC-1/app/src/androidTest/java/com/blackice/bc1/LayerOrderUiTest.java): ordering rules, identity, Undo/Redo, saved order and actual touch/mouse events |
| Keyboard and mouse mapping | [InputBindingsTest](../BC-1/app/src/test/java/com/blackice/bc1/InputBindingsTest.java) and [InputMappingTest](../BC-1/app/src/androidTest/java/com/blackice/bc1/InputMappingTest.java): bindings, conflicts, migration, persistence and real editor commands |
| Catalog and tab styling | [CatalogLayoutTest](../BC-1/app/src/androidTest/java/com/blackice/bc1/CatalogLayoutTest.java): six display configurations, card/text bounds, color states, panel geometry, preview ratio and transport visibility |
| Animated previews | [EffectPreviewTest](../BC-1/app/src/androidTest/java/com/blackice/bc1/EffectPreviewTest.java): bounded animation and lifecycle behavior |
| Existing projects and exports | [ProjectMigrationTest](../BC-1/app/src/test/java/com/blackice/bc1/editor/ProjectMigrationTest.java), the full Android suite, and [independent media checks](../.github/scripts/bc1-device-checks.sh) |

## Installation and limitations

The final APK installs alongside existing Preview releases. The original retained Preview signing private key was unavailable, so this is **not an in-place Preview upgrade**. It leaves the installed Preview package and its projects intact. Export a project/media bundle from Preview and import a copy into BLACK ICE to test an existing project; Android package-private storage is not shared automatically. The candidate also has its own settings and keyboard/mouse mappings; its saved mappings persist between its own sessions.

Physical Samsung phones/tablets, Samsung DeX, USB/Bluetooth keyboards and mice, battery use, thermal behavior and real-device GPU/codec performance remain untested. Emulator viewport and generated-input checks do not establish those results. Supported architecture and SDK requirements are listed above.

No sustained CPU, GPU, RAM, thermal, battery or memory-leak profiling was performed. Visible-card animation limits and lifecycle checks verify bounded preview work in the tested scenarios; they do not establish long-session performance on physical devices.

System-reserved keyboard combinations can be intercepted before they reach the app. Additional mouse controls depend on the driver reporting Android button or source-MOUSE key events. Mappings are application-wide rather than profiles for each attached device. Unassigned mouse inputs retain ordinary pointer behavior; mapped commands are scoped to the preview and timeline.

Shape reordering follows the existing rendering stacks: compatible text, shape and image overlays can cross one another; main video and audio remain separate. Expand a mixed video/overlay group before moving an individual overlay.

The full-color official artwork is retained. A monochrome Android themed-launcher icon is not supplied. Automated layout assertions cover the recorded scenarios, not every device, locale or font-scale combination. Nonblocking lint warnings remain and are retained in the build report.

The 120 lint warnings comprise 52 text-internationalization, 30 drawing-allocation, 15 clickable-view accessibility, 13 custom-view constructor, 4 usable-space, 2 hardcoded-RTL, and one each for ExifInterface, data extraction rules, obsolete SDK checks and the absent monochrome launcher icon. This release does not claim to resolve those warnings.

The supplied BI logo was available and used unchanged. The earlier redesigned Effect Catalog reference image was not available in the task materials. Catalog validation follows the written layout requirements; direct comparison with that earlier image remains unverified.

### Existing engine and editing limits

- ICE Lite speed changes also change audio pitch. Pitch-preserving time stretching is not implemented in its existing resampler. Changing the default engine makes this existing behavior relevant to new exports; complete audio parity with Media3 is not claimed.
- HDR clips use Media3 tone mapping when the project fits that route. Blend modes that require ICE Lite or more simultaneous video layers than the Media3 limit can keep an HDR project on ICE Lite without tone mapping; the route supplies an explanation. Not every HDR project is tone-mapped.
- Supported video and picture clips retain the existing maximum of three visual effects. Generated text/shape overlays and audio do not gain visual-effect stacks in this update.
- The existing 99-project storage limit remains. This update does not remove saved projects to make room for new ones.
- Exact endpoint/frame-count parity between ICE Lite and Media3 is not established. The export checks validate the specific files, formats, durations, frames and audio assertions recorded by this run.
- Earlier qualification recorded an intermittent platform Codec2/AAC reverse-decoding stall that passed on an unchanged retry. It is historical evidence, not a newly reproduced 1.6.0 failure or an issue proven eliminated by this update; see [1.5.4 qualification history](../v1.5.4/QA.md).

## Qualification history

1. Initial source compiled and its JVM task completed, but lint rejected an optional catalog text-wrapping constant. That call was removed; lint enforcement remained enabled.
2. The corrected build passed 309 JVM tests and lint. Its emulator job was superseded when a legacy custom-shortcut/default conflict was fixed and mouse assertions were extended.
3. Source `f3b0eeb507721961b84270f4186263df92ca6675` passed 310 JVM tests and lint. Its focused Android preflight passed 22 of 23 checks; the remaining check exposed panel ownership by layer index, which closed Layer Tools after a reorder. Panel ownership now uses stable layer IDs. Screenshot review also corrected a wrapped Middle mouse label and removed the inactive landscape catalog resize handle.
4. Source `1173c26922ee8861dbbeb9a976b2ed30d9a99016` passed 310 JVM tests, lint and all 29 focused Android checks. Its full suite exposed an obsolete diagnostic-report assertion expecting the old `BC-1` heading. The run was cancelled after auditing the remaining suite and finding one additional expectation tied to the former default engine.
5. Source `9bb130c21037b2098dee746300ccd53b7b244319` corrected those expectations and explicitly verified missing-media failure and successful recovery with both ICE Lite and Media3. It passed 310 JVM tests, lint and all 31 focused Android checks. The full suite ran 134 tests: 120 passed and 14 failed because accumulated test fixtures reached the existing 99-project limit. Every failure originated at fixture creation or import; the independent export gate did not run after that failed suite.
6. Cleanup-only source `90f465ded635a4a0184673b280a5667512afd235` passed the build. New tests now delete only their own 13 fixture projects per pass and restore prior preferences. The harness preserves preflight evidence separately, checks a reset of the disposable emulator app, and then starts the full suite with fresh app data. Production limits and test assertions remain intact. Its device run was superseded during screenshot review.
7. Review of all 14 actual new-feature screenshots found a clipped total-duration readout in compact desktop mode and the retired EDITOR wordmark subtitle. Source `a75454ac2baa57c2e5de4d2b32baa5d0825540b0` fixed both and added native assertions. [Run 47490375892](https://github.com/uran39281-bit/bc-1/actions/runs/47490375892) passed 310 JVM tests, lint, all 31 focused Android checks, all 134 full-suite Android tests and independent decoding of 34 exported files, including reverse-audio verification. Its automatic publication failed while extracting signer metadata from the runner-selected build-tools 37 verifier; cryptographic verification had passed, but the redirected report was not retained, so the precise output mismatch is unknown.
8. Final screenshot review found that the compact desktop fullscreen control was partially outside its preview pane. Source `9f60cfbcb720ae3c28e648947171ffb8f7a4c3b1` constrains transport measurement to the available viewport and adds complete-control visibility assertions in all six layouts. Publication now explicitly installs build-tools 35, validates one verified signer, and retains its metadata reports. The packaging script passed locally against the preceding run's actual APK and reports, including 21 focused parser cases. The final source passed 310 JVM tests, lint, all 31 focused native checks, all 134 full-suite native tests and all 34 independent export decodes. All 14 final screenshots passed review, including the complete compact fullscreen icon and both timecodes. Automatic publication also passed with the pinned verifier.
