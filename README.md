# BC-1 — Black Ice editor


**BLACK ICE v1.5.10 (build 54) — Effect Catalog redesign and resizable workspace.** **Automated-qualified Preview; physical-device validation pending.** [Download Preview APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.10-run47719263245/BLACK-ICE-v1.5.10-Preview-build54.apk) · [QA and limitations](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.10-run47719263245/QA.md) · [Actual screenshots and geometry](https://github.com/uran39281-bit/bc-1/tree/test-apk/preview/v1.5.10-run47719263245/screenshots) · [Checksum](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.10-run47719263245/SHA256SUMS.txt) · [Changelog](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.10-run47719263245/CHANGELOG.md).

The Effect Catalog uses previews above centered effect names, a responsive two-column grid that adapts to narrow panels, green headings, and aligned search and navigation. Existing categories, effect modes, adjustment controls, animated preview assets, ICE Lite integration and UI Guardian are retained. Visible previews animate within the existing bounded scheduler. Resize the media/catalog panel, Inspector and timeline with touch or mouse; collapse and restore side panels; retain separate workspace preferences for desktop and phone orientations; or use **Settings → Reset Workspace**. The default workspace retains the v1.5.9 layout, with the updated catalog and playback controls protected in narrow and large-font layouts.

**Qualification:** 324 JVM tests passed; lint 0 errors and 129 warnings. The exact retained-key APK passed **142 Android tests and 37 overlapping preflight checks** in an API 35 emulator. Independent export/audio verification: **33 export checks passed; reverse-audio validation passed**. Retained-key Preview **v1.5.6 (build 50) → v1.5.10 (build 54) upgrade: passed**, including the saved fixture's project graph, effects, original media and work-clock total. [Source build and regression](https://github.com/uran39281-bit/bc-1/actions/runs/47719263245) · [Final signed APK regression and upgrade](https://github.com/uran39281-bit/bc-1/actions/runs/47719824331) · [Publication](https://github.com/uran39281-bit/bc-1/actions/runs/47726829974) · [Release record](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.10-run47719263245/release.json).

Native application screenshots and measured bounds cover phone portrait/landscape, tablet, desktop, different densities and font scales, resized windows and the minimum supported central workspace. **Physical Samsung phones, tablets, Samsung DeX and external input hardware have not been tested.** Battery, thermal and physical-device performance remain unmeasured; emulator qualification does not establish those results. The inherited header work-clock can truncate its final digit at 1.5× font scale; the changelog records this scoped limitation.

**Install/update:** This APK uses the retained Preview certificate and package `com.blackice.bc1.preview`. Install it through Android's **Update** flow to retain Preview's private projects. Projects in the separate v1.5.9 Candidate app remain in that app's private storage; transfer them with the existing project/media bundle export/import feature. Keep the source installation until its projects have been transferred and reopened.

**Qualified application source:** [v1.5.10 at `1a0ad81da1f0e695bac172592e9a0cd94648d578`](https://github.com/uran39281-bit/bc-1/tree/1a0ad81da1f0e695bac172592e9a0cd94648d578/BC-1), developed from [exact v1.5.9 commit `51cb04015448034d6bc949772ab1a19d3d7dd603`](https://github.com/uran39281-bit/bc-1/commit/51cb04015448034d6bc949772ab1a19d3d7dd603). The main branch retains the historical source snapshot; use the linked qualified commit for this APK. APK SHA-256: `be52ad3790d3f92e654077780c48174b579ad60f0f846eae4507a6f018c86b11`.

**Previous retained-key Preview update: v1.5.6 (build 50) — animated effect previews and consistent playback controls.** [Download Preview APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.6/Black-Ice-Editor-v1.5.6-Preview-build50.apk) · [QA, screenshots and limitations](v1.5.6/QA.md) · [Checksum](v1.5.6/SHA256SUMS.txt) · [Changelog](docs/CHANGELOG-v1.5.6.md). Individual loops use the supplied paintings to demonstrate all 80 effect modes inside the existing 35 catalog entries. At most six visible cards animate at once; caching is bounded and reduced motion shows still posters. A shared 48 dp circular Play/Pause button keeps its shape and centered icon across editing menus, portrait, landscape, wide layouts and fullscreen. Existing projects, effect stacks and undo remain supported.

**Historical v1.5.6 qualification:** 297 JVM tests passed; lint has 0 errors and 119 existing warnings. Full Android suite: **122/122 passed; 17 overlapping preflight checks passed**. Independent exports: **32 passed; reverse-audio validation passed**. Signed Preview 1.5.4 → 1.5.6 upgrade: **passed; saved projects, effects, media and clock retained**. Phone and wide layout qualification uses an emulator; physical Samsung phones and real Samsung DeX performance remain unmeasured. The 1.5.5 debug app and its projects remain separate.

**Previous separate debug build: v1.5.5 (build 49) — 18 new grading and look effects.** [Download debug test APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/e99121a8eed3ff4c74249c049fbee08ae15b89ac/Black-Ice-Editor-v1.5.5-build49-debug.apk). This debug installation remains separate from Preview. [QA and screenshots](docs/QA-v1.5.5-phone-diagnostics.md) · [Changelog](docs/CHANGELOG-v1.5.5.md).

**Previous Preview update: v1.5.4 (build 48) — consistent native menus and three-effect stacks.** [Download retained-key Preview APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.4/Black-Ice-Editor-v1.5.4-Preview-build48.apk) · [QA, screenshots and limitations](v1.5.4/QA.md) · [Checksum](v1.5.4/SHA256SUMS.txt) · [Changelog](docs/CHANGELOG-v1.5.4.md). Shared rulers, scrollable inspectors, collapsible real curves, square keyframe controls, mint selection states and responsive Export/Settings/Create Project dialogs; all five project ratios include 9:16 independently of workspace orientation. Up to three independently identified effects per supported video/image clip, rendered by ICE Lite and Media3. Save snapshots preserve effect identities. 283 unit tests, 112 Android tests, 18 overlapping focused native checks, four overlapping inspector preflight checks and 32 independent export checks passed. Signed 1.5.3 → 1.5.4 upgrade verified without uninstalling or clearing data. Install over Preview using Update. Physical Samsung/DeX and the exhaustive manual interaction matrix remain unverified; the recorded Codec2 retry and other limits are in QA.

**Previous update: v1.5.3 (build 47) — effect controls and phone portrait workspace.** [Download retained-key Preview APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.3/Black-Ice-Editor-v1.5.3-Preview-build47.apk) · [QA, screenshots and limitations](v1.5.3/QA.md) · [Changelog](docs/CHANGELOG-v1.5.3.md). 33 effects have controls beyond strength. Portrait uses compact native drawers, six visible real timeline lanes and an independent Balanced space default; landscape/DeX preferences are preserved. 275 unit tests, 109 Android tests, 16 focused native checks, four supplemental inspector preflight tests and 30 independent export checks passed. Signed 1.5.1 → 1.5.3 upgrade verified, retaining the test project, edits, original media and clock state. Install over Preview using Update. Physical Samsung/DeX verification remains pending.

**Previous update: v1.5.1 (build 45) — compact, scrollable inspector menus and Position controls: Ruler, Slider or Trackpad.** [Download retained-key Preview APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.1/Black-Ice-Editor-v1.5.1-Preview-build45.apk) · [QA, screenshots and limitations](v1.5.1/QA.md) · [Changelog](docs/CHANGELOG-v1.5.1.md). 271 unit tests, 103 Android tests, four supplemental inspector preflight tests and 30 independent export checks passed. Signed 1.5.0 → 1.5.1 upgrade verified, preserving the test project, edits and original media. Install over Preview 1.5.0 without uninstalling. Physical Samsung/DeX verification remains pending.

**Previous update: v1.5.0 (build 44) — Layer Tools (Speed, Reverse, Screenshot, Joint Movement, Copy All) and a compact timeline toolbar.** [Download retained-key Preview APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.0/Black-Ice-Editor-v1.5.0-Preview-build44.apk) · [QA, screenshots and limitations](v1.5.0/QA.md) · [Changelog](docs/CHANGELOG-v1.5.0.md). 271 unit tests, 99 Android tests on re-run, 30 export checks and the reverse-audio direction check passed; signed 1.4.9 → 1.5.0 upgrade verified. Install over Preview 1.4.9 without uninstalling. See QA for the first-attempt failures and reverse/parenting limits. Physical Samsung/DeX verification remains pending.

**Previous update: v1.4.9 (build 43) — blue-accent menus and fixed-width panels.** Dynamic panel resizing is removed, Fit/Compare return over the picture, and the five tool menus use blue accents, larger values and revised controls. [Download retained-key Preview APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.4.9/Black-Ice-Editor-v1.4.9-Preview-build43.apk) · [QA, screenshots and limitations](v1.4.9/QA.md). 253 unit tests, 94 Android tests on re-run and 30 export checks passed; signed 1.4.8 → 1.4.9 upgrade verified. Install over Preview 1.4.8 without uninstalling. New 9:16 creation remains paused; existing 9:16 projects remain supported. Physical Samsung/DeX verification is pending.

**Previous update: v1.4.8 (build 42) — menu polish, dynamic window, 9:16 paused.** The Move & Transform, Blending and Effects menus are restyled to match the reference images and adapt to narrow panels; the panel you are working in grows into the black bars beside the preview (wide layout); portrait 9:16 is paused for new projects. [Download retained-key Preview APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.4.8/Black-Ice-Editor-v1.4.8-Preview-build42.apk) · [QA, screenshots and limitations](v1.4.8/QA.md) · [Changelog](docs/CHANGELOG-v1.4.8.md). 253 unit tests, 95 Android tests and 30 export checks passed; the signed 1.4.7 → 1.4.8 upgrade passed. Install over Preview 1.4.7 without uninstalling. Existing 9:16 projects remain supported; new 9:16 creation is paused. Physical Samsung/DeX verification remains pending.

**Previous update: v1.4.7 (build 41) — redesigned menus and Easing Curve Editor.** Position, Rotation, Scale, Blending & Opacity and Effects use the existing editor model with draggable cubic easing handles. Legacy easing and saved projects are preserved, including Height keyframes on older uniform-scale layers. [Download the retained-key Preview APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.4.7/Black-Ice-Editor-v1.4.7-Preview-build41.apk) · [QA, screenshots, upgrade verification and limitations](v1.4.7/QA.md) · [Changelog](docs/CHANGELOG-v1.4.7.md). Install over **Black Ice Editor Preview** 1.4.6 without uninstalling. 250 unit tests, 93 Android tests and 30 export checks passed; the signed 1.4.6 → 1.4.7 upgrade passed. Physical Samsung/DeX testing and visual polish remain pending; one effect per clip.

**Previous update: v1.4.6 (build 40) — effects enabled.** Saved clip effects render in preview and export; the Effect Catalog applies/removes them and the Effects panel adds animatable strength. Includes caption-limit messages, export-option handling and compact project storage. [Download the retained-key Preview APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.4.6/Black-Ice-Editor-v1.4.6-Preview-build40.apk) · [QA, screenshots, upgrade verification and limitations](v1.4.6/QA.md) · [Changelog](docs/CHANGELOG-v1.4.6.md). Install over **Black Ice Editor Preview** 1.4.5 without uninstalling. One effect per clip; effect stacking is not implemented. Physical Samsung/DeX performance testing remains pending.

**Previous update: v1.4.5 (build 39) — refreshed Home, timeline controls, Fit/Fill Canvas, interval easing and recovery.** Includes the reference trim icons, opacity/zoom rulers, adjacent Trash/Undo/Redo, project naming/limits, save-state feedback and recoverable private checkpoints. [Download the retained-key Preview APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.4.5/Black-Ice-Editor-v1.4.5-Preview-build39.apk) · [Validation, screenshots and limitations](v1.4.5/QA.md) · [PR #15](https://github.com/uran39281-bit/bc-1/pull/15). Install over **Black Ice Editor Preview**; the signed 1.4.4 upgrade preserves the tested project and media. Keep the separate Integration app and its projects. Effect processing was unavailable in 1.4.5 and is enabled in 1.4.6.

[**All versions and APK downloads ↓**](#all-versions--downloads)

Home of the BC-1 editor (Black Ice Custom Engine): [qualified v1.5.10 source](https://github.com/uran39281-bit/bc-1/tree/1a0ad81da1f0e695bac172592e9a0cd94648d578/BC-1), with retained versioned APK downloads below.

## Source

- [Qualified v1.5.10 Android source](https://github.com/uran39281-bit/bc-1/tree/1a0ad81da1f0e695bac172592e9a0cd94648d578/BC-1) — exact commit `1a0ad81da1f0e695bac172592e9a0cd94648d578`; from that checkout’s `BC-1` directory, `gradle -Pbc1SideBySide assembleDebug` builds the `com.blackice.bc1.preview` package. [Development branch](https://github.com/uran39281-bit/bc-1/tree/black-ice-v1.5.10-dynamic-workspace).
- [Qualified build and emulator workflow](https://github.com/uran39281-bit/bc-1/blob/1a0ad81da1f0e695bac172592e9a0cd94648d578/.github/workflows/bc-1-android.yml) — JVM tests, lint, one app/test APK pair, native regression and independent exported-media checks. [Final signed-release evidence](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.10-run47719263245/QA.md).
- [Historical main-branch source](BC-1) and [historical main-branch workflow](.github/workflows/bc-1-android.yml) remain available for older versions.
- [`docs/qa/`](docs/qa) — QA records per version; [`docs/HANDOFF.md`](docs/HANDOFF.md) — development notes.
- Previous development: v1.0.5 (formerly labelled v2.0.0; selection-based workspace, layered timeline, transforms and keyframe animation) — published below with the recovered retained preview signing key. See [docs/qa/BC-1-v1.0.5-QA.md](docs/qa/BC-1-v1.0.5-QA.md).
- Moved from [Black-Ice-Emulator](https://github.com/uran39281-bit/Black-Ice-Emulator/tree/claude/app-update-4vo05i) at commit `14b8308`; earlier history and version branches remain there.

## Previous separate test build: v1.3.3 — Centered playhead

[Download BC-1 v1.3.3 test APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.3.3-test/BC-1-v1.3.3-test.apk)

Swipe the timeline beneath the centered green playhead to preview frames while paused. Hold then drag to move a clip. Build/unit/lint, 44 Android tests and 10 independent export checks passed.

**Separate test app:** package `com.blackice.bc1.icelite`, version `1.3.3-icelite`, versionCode 26. Keep your existing Preview app and projects. This CI-signed build is not an upgrade for `com.blackice.bc1.preview`; retained-key access was blocked when this older test build was published and has now been restored for v1.4.0-dev. Physical Samsung verification remains pending.

[QA and screenshot](docs/qa/BC-1-v1.3.3-CENTERED-PLAYHEAD.md) · [Checksum](v1.3.3-test/SHA256SUMS.txt)

## Previous Preview upgrade: v1.3.1 — Main workspace and Footage tools

[Download BC-1 v1.3.1 APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.3.1/BC-1-v1.3.1.apk)

Mint/navy native mobile redesign with a 56dp icon-only track strip. Selecting footage opens its tools; + opens Add. Includes playhead trim, safe duplication, selected-clip mute, nested Back navigation, large-font layout and retained timeline position across resizing. Existing project, media, preview and export services are preserved.

137 JVM tests, 43 Android tests and ten independent export checks passed. Package `com.blackice.bc1.preview`, versionCode 24, signed with the retained preview certificate. Install over the existing Preview without uninstalling. See [QA, actual screenshots and limitations](v1.3.1/QA.md), [checksum](v1.3.1/SHA256SUMS.txt), and [changelog/build instructions](docs/CHANGELOG-v1.3.1.md). Physical Samsung performance, full accessibility validation and unsupported shape/effect tools remain outside this qualification.

## Previous: v1.3.0 — Mobile V1 workspace

[Download BC-1 v1.3.0 APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.3.0/BC-1-v1.3.0.apk)

Native mobile workspace, floating Add Content sheet, eighteen editable vector shapes, real media/audio/text insertion and retained timeline editing. Uses the latest ICE Lite live preview; phone and DeX share project state. Signed with the retained preview key: package `com.blackice.bc1.preview`, versionCode 23. Install over the existing Preview without uninstalling.

133 JVM tests, 42 Android tests and ten independent export checks passed. Development preview: freehand, editable path nodes, templates, automatic captions and arbitrary project aspect ratios remain outside this stage. Physical-device performance is unverified. [QA, screenshots and limitations](v1.3.0/QA.md) · [Checksum](v1.3.0/SHA256SUMS.txt) · [Changelog](docs/CHANGELOG-v1.3.md) · [Build instructions](docs/qa/BC-1-v1.3.0-MOBILE-V1.md).

## Previous: v1.2.0 — ICE Lite engine

[Download BC-1 v1.2.0 APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.2.0/BC-1-v1.2.0.apk)

ICE Lite render/export engine plus timeline and media updates. Signed with the retained preview key: package `com.blackice.bc1.preview`, versionCode 21. Install over the existing Preview without uninstalling. 132 JVM tests, 39 Android tests and nine independent export checks passed. [QA and limitations](v1.2.0/QA.md) · [Checksum](v1.2.0/SHA256SUMS.txt) · [Changelog](docs/CHANGELOG-v1.1.md).

## Previous: v1.1.2 preview scrubbing recovery

[Download BC-1 v1.1.2 APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.1.2/BC-1-v1.1.2.apk)

Live-preview graph fixes and bounded recovery for silent seek stalls; version-aware export diagnostics test. 88 unit tests, 28 Android tests and five independent export checks passed. Signed with the retained preview key; install over the current Preview without uninstalling. Development preview: the underlying intermittent Media3 stall is not claimed eliminated. [QA, screenshots and limitations](v1.1.2/QA.md) · [Checksum](v1.1.2/SHA256SUMS.txt).

## Previous: v1.1.1 phone media space

[Download BC-1 v1.1.1 APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.1.1/BC-1-v1.1.1.apk)

On phones, Add opens a large scrollable browser with a small preview and timeline drop target. Done returns to editing. Redundant Inspector/Project tabs and inactive clip tools no longer crowd media selection. Existing media-bin and free-placement changes are retained. 88 unit tests,27 Android tests and five export checks passed. [QA and screenshots](v1.1.1/QA.md).

## Previous: v1.1.0 cinematic redesign preview

[Download BC-1 v1.1.0 APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.1.0/BC-1-v1.1.0.apk)

Native dark-navy/icy-blue theme, desktop navigation, contextual inspector, full-width resizable timeline, media favorites/sort/list controls and preview view/frame controls. Existing editor, projects and package identity preserved; signed with the retained preview key. Install over the existing Preview without uninstalling.

78 unit + 25 Android tests and five independent export checks passed. This is a **development preview**, with incomplete specification items and an unresolved intermittent export stall; physical Snapdragon/DeX performance is unmeasured. [QA, screenshots and limitations](v1.1.0/QA.md) · [Changelog](docs/CHANGELOG-v1.1.md) · [Build instructions](docs/qa/BC-1-v1.1-REDESIGN.md) · [Checksum](v1.1.0/SHA256SUMS.txt).

## Previous: v1.0.5

[Download BC-1 v1.0.5 APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.0.5/BC-1-v1.0.5.apk)

Selection-based tools, duration handles, timeline zoom, undo/redo, layered editing and transforms. 78 unit + 25 Android tests and five independent export checks passed. Retained signing certificate verified. [QA and limitations](v1.0.5/QA.md).

## Previous: v1.0.4

[Download BC-1 v1.0.4 APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.0.4/BC-1-v1.0.4.apk)

New in v1.0.4: **Setup → Export diagnostics → Copy report** provides a redacted failure summary for support. Added missing-media failure cleanup/recovery coverage and three required repeated exports. No automatic sending or retries; successful exports retain the last failure report.

From v1.0.3: fixes stale media thumbnails after rapid searches; updates current cards in place without rebuilding the browser. A deterministic regression fails on the old implementation and passes with this fix.

Known limitation: during v1.0.3 testing, one export test failed on the first attempt with a muxer error; the unchanged rerun passed all tests and independent MP4 decoding. The underlying intermittent failure is still under investigation. v1.0.4 passed its full suite and all four independent export checks on its first qualification run; this does not establish the earlier failure's cause. This is a development build, not production-stable certification.

V1 two-column desktop Project Media grid, working media-type filters and filename search, preserved browser state and synchronized clip selection.

Closer to the official V1 phone/desktop references: monoline icons, editing shortcut strip, preview scrubber and pinned track labels.

V1 dark/cyan interface, phone and tablet/DeX workspaces, UI Lock, thumbnail timeline, desktop media browser, GPU effects and transitions, keyframes, chroma controls, audio layers and project bundles. Image/multilayer previews are prepared and cached for reliable paused frames and seeking; edits require preparation again. No 3D Page Curl.

## All versions — downloads

Published APKs and development builds, newest update first. Source-only checkpoints are not listed as downloadable builds. Test counts describe the recorded automated checks, not production-stability certification.

| Version | Download | Verification |
| --- | --- | --- |
| v1.5.10 (build 54) — Effect Catalog and dynamic workspace (automated-qualified Preview; physical-device validation pending) | [Direct APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.10-run47719263245/BLACK-ICE-v1.5.10-Preview-build54.apk) | 324 JVM; 142 Android + 37 overlapping preflight checks on the exact retained-key APK; v1.5.6 → v1.5.10 upgrade: **passed**; [QA](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.10-run47719263245/QA.md) · [Changelog](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.10-run47719263245/CHANGELOG.md) · [Checksum](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.10-run47719263245/SHA256SUMS.txt) · [Screenshots](https://github.com/uran39281-bit/bc-1/tree/test-apk/preview/v1.5.10-run47719263245/screenshots) |
| v1.5.8 (build 51) — UI Guardian and visual consistency (development candidate) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/debug/v1.5.8/Black-Ice-Editor-v1.5.8-build51-debug.apk) | Build, JVM tests and lint passed; Android/GPU checks in progress as of Dec 5, 2026; [live QC](https://github.com/uran39281-bit/bc-1/actions/runs/47609723450); [candidate QA](https://github.com/uran39281-bit/bc-1/blob/f1ef20c0988d9ddd11833f03788e9332bc3466e8/v1.5.8/QA.md). Debug candidate, not a retained-key signed upgrade. Do not uninstall your existing Preview. |
| v1.5.6 (build 50) — Animated effect previews and circular playback controls (previous Preview upgrade) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.6/Black-Ice-Editor-v1.5.6-Preview-build50.apk) | 297 JVM tests; **122/122 passed; 17 overlapping preflight checks passed**; **32 passed; reverse-audio validation passed**; 1.5.4 upgrade: **passed; saved projects, effects, media and clock retained**; retained Preview key; [QA and screenshots](v1.5.6/QA.md) |
| v1.5.5 (build 49) — 18 new effects, phone UI and diagnostics (previous separate debug build) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/e99121a8eed3ff4c74249c049fbee08ae15b89ac/Black-Ice-Editor-v1.5.5-build49-debug.apk) | Installs alongside Preview. [QA and screenshots](docs/QA-v1.5.5-phone-diagnostics.md). |
| v1.5.4 (build 48) — Consistent menus + three effects per supported clip (previous Preview upgrade) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.4/Black-Ice-Editor-v1.5.4-Preview-build48.apk) | 283 unit + 112 Android tests; 18 overlapping focused native + 4 preflight checks; 32 export checks + reverse audio; 1.5.3 upgrade verified; retained Preview key; [QA and screenshots](v1.5.4/QA.md) |
| v1.5.3 (build 47) — Effect controls + portrait workspace (previous Preview upgrade) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.3/Black-Ice-Editor-v1.5.3-Preview-build47.apk) | 275 unit + 109 Android tests; 16 focused native checks; 4 supplemental inspector preflight tests; 30 export checks + reverse audio; 1.5.1 upgrade verified; retained Preview key; [QA and screenshots](v1.5.3/QA.md) |
| v1.5.1 (build 45) — Compact scrollable menus + Position Ruler / Slider / Trackpad (previous Preview upgrade) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.1/Black-Ice-Editor-v1.5.1-Preview-build45.apk) | 271 unit + 103 Android tests; 4 supplemental inspector preflight tests; 30 export checks + reverse audio; 1.5.0 upgrade verified; retained Preview key; [QA and screenshots](v1.5.1/QA.md) |
| v1.5.0 (build 44) — Layer Tools and compact toolbar (previous Preview upgrade) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.0/Black-Ice-Editor-v1.5.0-Preview-build44.apk) | 271 unit + 99 Android tests on re-run; 30 export checks + reverse audio; 1.4.9 upgrade verified; retained Preview key; [QA and screenshots](v1.5.0/QA.md) |
| v1.4.9 (build 43) — Menus and fixed-width panels (previous Preview upgrade) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.4.9/Black-Ice-Editor-v1.4.9-Preview-build43.apk) | 253 unit + 94 Android tests on re-run; 30 export checks; 1.4.8 upgrade verified; retained Preview key; [QA and screenshots](v1.4.9/QA.md) |
| v1.4.8 (build 42) — Menu polish, dynamic window, 9:16 creation paused (previous Preview upgrade) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.4.8/Black-Ice-Editor-v1.4.8-Preview-build42.apk) | 253 unit + 95 Android tests; 30 export checks; 1.4.7 upgrade verified; retained Preview key; [QA and screenshots](v1.4.8/QA.md) |
| v1.4.7 (build 41) — Menus + Easing Curve Editor (previous Preview upgrade) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.4.7/Black-Ice-Editor-v1.4.7-Preview-build41.apk) | 250 unit + 93 Android tests; 30 export checks; 1.4.6 upgrade verified; retained Preview key; [QA and screenshots](v1.4.7/QA.md) |
| v1.4.6 (build 40) — Effects enabled + cleanup (previous Preview upgrade) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.4.6/Black-Ice-Editor-v1.4.6-Preview-build40.apk) | 227 unit + 90 Android tests; 30 export checks; 1.4.5 upgrade verified; retained Preview key; [QA and screenshots](v1.4.6/QA.md) |
| v1.4.5 (build 39) — Home, framing, easing + recovery (previous Preview upgrade) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.4.5/Black-Ice-Editor-v1.4.5-Preview-build39.apk) | 225 unit + 90 Android tests; 30 export checks; 1.4.4 upgrade verified; retained Preview key; [QA and screenshots](v1.4.5/QA.md) |
| v1.4.4 (build 38) — Catalog, workspace + shape geometry (previous Preview upgrade) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.4.4/Black-Ice-Editor-v1.4.4-Preview-build38.apk) | 212 unit + 81 Android tests; 28 export checks; 1.4.3 upgrade verified; retained Preview key; [QA and screenshots](v1.4.4/QA.md) |
| v1.4.3 (build 37) — Instant insertion, timeline + Color & Fill (previous Preview upgrade) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.4.3/Black-Ice-Editor-v1.4.3-Preview-build37.apk) | 208 unit + 74 Android tests; 18 independent export checks; retained Preview key; [QA and screenshots](v1.4.3/QA.md) |
| v1.4.2 (build 36) — Browse Files + editable shapes (previous integration app) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/integration/feature/media-browser-shapes/Black-Ice-Editor-v1.4.2-integration.apk) | 197 unit + 69 Android tests; 16 independent export checks; [QA, screenshots and installation limits](MEDIA-SHAPES-UPDATE.md) |
| v1.4.2 (build 35, older) — Workspace + offline speech/audio (separate integration app) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/integration/feature/workspace-stability/Black-Ice-Editor-v1.4.2-integration.apk) | 193 unit + 65 Android tests on the integrated application; version-only rebuild; [QA and limitations](INTEGRATION-UPDATE.md) |
| v1.4.1-dev — Media Settings and transforms (older signed Preview upgrade) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.4.1-dev/BC-1-v1.4.1-dev.apk) | 150 unit + 48 Android tests; 16 export checks; retained-key signed; [QA](docs/qa/BC-1-v1.4.1-MEDIA-TRANSFORM.md) |
| v1.4.0-dev — Landscape stability | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.4.0-dev/BC-1-v1.4.0-dev.apk) | 139 unit + 46 Android tests; 14 export checks; retained-key signed; [QA](docs/qa/BC-1-v1.4.0-LANDSCAPE-STABILITY.md) |
| v1.3.3 — Centered playhead (separate test app) | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.3.3-test/BC-1-v1.3.3-test.apk) | 44 Android tests; 10 export checks; **not a Preview upgrade**; [QA](docs/qa/BC-1-v1.3.3-CENTERED-PLAYHEAD.md) |
| v1.3.1 — Main workspace & Footage tools | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.3.1/BC-1-v1.3.1.apk) | 137 unit + 43 Android tests; 10 export checks; [QA](v1.3.1/QA.md) |
| v1.3.0 — Mobile V1 workspace | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.3.0/BC-1-v1.3.0.apk) | 133 unit + 42 Android tests; 10 export checks; [QA](v1.3.0/QA.md) |
| v1.2.0 — ICE Lite engine | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.2.0/BC-1-v1.2.0.apk) | 132 unit + 39 Android tests; 9 export checks; [QA](v1.2.0/QA.md) |
| v1.1.2 — Preview scrubbing recovery | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.1.2/BC-1-v1.1.2.apk) | 88 unit + 28 Android tests; 5 export checks; [QA](v1.1.2/QA.md) |
| v1.1.1 — Phone media space | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.1.1/BC-1-v1.1.1.apk) | 88 unit + 27 Android tests; 5 export checks; [QA](v1.1.1/QA.md) |
| v1.1.0 — Cinematic redesign | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.1.0/BC-1-v1.1.0.apk) | 78 unit + 25 Android tests; 5 export checks; export-stall caveat in [QA](v1.1.0/QA.md) |
| v1.0.5 — Editing essentials | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.0.5/BC-1-v1.0.5.apk) | 78 unit + 25 Android tests; 5 export checks; [QA](v1.0.5/QA.md) |
| v1.0.4 Export diagnostics | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.0.4/BC-1-v1.0.4.apk) | 36 unit +20 Android tests; four independent MP4 checks |
| v1.0.3 Thumbnail reliability | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.0.3/BC-1-v1.0.3.apk) | 33 unit +18 Android tests; MP4 decode passed on rerun; see export caveat above |
| v1.0.2 Media browser | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.0.2/BC-1-v1.0.2.apk) | 33 unit + 17 Android tests; independent MP4 decode passed |
| v1.0.1 UI polish | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.0.1/BC-1-v1.0.1.apk) | 30 unit + 17 Android tests; independent MP4 decode passed |
| v1.0 | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v1.0/BC-1-v1.0.apk) | 30 unit + 17 Android tests; independent MP4 decode passed |
| v0.5 Motion & Layers | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v0.5/BC-1-v0.5-Preview.apk) | 29 unit + 16 Android tests passed |
| v0.4 Timeline & Export | [APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/main/v0.4/BC-1-v0.4-Preview.apk) | Previous preview preserved |

**Previous retained-key Preview upgrade:** `com.blackice.bc1.preview`, v1.5.6, versionCode 50. Install over the existing Preview through Android’s Update flow to retain its projects; do not uninstall it first. Signed 1.5.4 → 1.5.6 upgrade result: **passed; saved projects, effects, media and clock retained**. The 1.5.5 debug app, Integration (`com.blackice.bc1.integration`) and the older v1.3.3 test app (`com.blackice.bc1.icelite`) remain separate installations.

[Historical v1.5.6 validation and limitations](v1.5.6/QA.md) · [Historical v1.5.6 checksum](v1.5.6/SHA256SUMS.txt)

**Current retained-key Preview upgrade:** `com.blackice.bc1.preview`, v1.5.10, versionCode 54; automated-qualified Preview, with physical-device validation pending. [Direct APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.10-run47719263245/BLACK-ICE-v1.5.10-Preview-build54.apk) · [Signed qualification and upgrade evidence](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.10-run47719263245/QA.md) · [APK checksum](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.10-run47719263245/SHA256SUMS.txt). The separate Candidate, debug and Integration installations keep their own private storage; use project/media bundle export/import to transfer projects between packages.

Checks use an Android API35 emulator. Physical Snapdragon 8 Gen 3 and Samsung DeX performance remains unmeasured. RTX integration is a future backend. Versioned APKs are retained and never replaced with different builds.

