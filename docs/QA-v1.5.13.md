# BLACK ICE v1.5.13 — qualification and publication contract

This document describes the required release gates. It is not a declaration that
a candidate has passed them. Actual run IDs, artifacts, test counts, APK hashes
and reviewed images belong in the source and signed qualification records.

## Release identity

| Field | Required value |
| --- | --- |
| Version name / Android code | `1.5.13` / `57` |
| Main Preview package | `com.blackice.bc1.preview` |
| Instrumentation package | `com.blackice.bc1.preview.test` |
| Foundation commit | `f455c66f374001e07c39206fd7c4ea305e636af8` |
| Retained signing certificate SHA-256 | `3c578586198b9ebadd9496d38e25851ec0e90d918684dc4994e03d1d7f29a29d` |
| Download filename | `BLACK-ICE-v1.5.13-Preview-build57.apk` |

The foundation is the verified v1.5.12 UI Guardian repair. The application,
instrumentation APK and release scripts must derive from a descendant of that
commit. Source, qualification and publication stages compare the Git trees of
`BC-1`, `.github/scripts` and `.github/workflows`. Changing any of those trees
requires a fresh source build and qualification; adding signing and review
records does not change those trees.

## 1. Build and test the exact source artifacts

The `BC-1 Android build and GPU checks` workflow builds both APKs from the same
checkout. Its JVM/lint gate requires at least 334 tests with zero test failures,
errors or skips and zero lint errors. Lint warnings are reported. The provenance
record identifies version/code/package, foundation and source commits, visual
manifest hash, and the SHA-256 and length of each APK.

The native job downloads the exact application, instrumentation and build-report
artifacts. It verifies their provenance before installation, then pulls the
installed base APK back from the emulator and requires the same SHA-256 as the
input application artifact. It never rebuilds a different application during
this qualification.

The native phases retain separate evidence and independent disposable app data:

1. One focused `UiGuardianPhoneRegressionTest` method, including all four
   Guardian phone captures and a verified data reset afterwards.
2. The two existing focused UI release-blocker methods, followed by a verified
   data reset.
3. The focused `PhoneWorkspacePolishTest` method, followed by a verified reset.
4. The complete retained preflight suite plus Guardian, desktop-header,
   control-appearance and accessibility methods: at least 54 tests. Its complete
   visual matrix is validated before the independent full-suite reset.
5. The full instrumentation suite: at least 157 tests, with the retained classes
   and the newly required classes present. Every required method must have a real
   start and successful completion. Ignored tests, assumptions and other negative
   runner statuses fail the gate even if the runner prints an `OK` summary.
6. Independent FFmpeg and FFprobe checks of the exported media from that full
   suite, including existing export/recovery, speed, orientation, rotation,
   shape/fill, reverse-audio and effect-stack cases.

The final host validator also rechecks the saved preflight evidence, so a
publication cannot substitute a summary for the independent preflight matrix.

## 2. Retain every required native capture

`.github/scripts/bc1-v1513-visual-manifest.json` is the authoritative capture
contract. It requires **99 PNGs per source or signed run**:

| Group | PNGs |
| --- | ---: |
| Retained catalog | 13 |
| Retained workspace | 15 |
| Retained phone workspace | 6 |
| Retained import | 6 |
| Retained patch notes and real DocumentsUI | 2 |
| Retained compact-template surfaces | 35 |
| Retained Guardian phone regression | 4 |
| Desktop header | 6 |
| Native control interaction and selection states | 9 |
| Phone actions and import accessibility | 3 |

The original 77 captures and all four Guardian captures remain mandatory. The
header captures include regular, large-font, narrow, narrow/large-font, live-resize
and keyboard-focus layouts. Control captures cover disabled, idle, focus, hover,
press, restored state and real keyboard-driven selection changes. Accessibility
captures cover normal and enlarged phone actions and the import selection state.
Long project names may retain intentional horizontal ellipsis, recorded per
capture; other header labels must fit and every header text line must retain its
complete vertical metrics.

The 200% font header profiles establish header behavior, not complete text scaling
throughout the editor. Existing fixed-size body metadata, multiline Import/Add
Media actions and the narrow navigation rail can still crop or truncate at that
extreme scale. Visual review must record those observed limitations explicitly.
The corrected header uses more body height when it wraps, so content below a
scroll viewport is distinguished from a glyph cropped inside a fixed-height
control. The latter remains a documented body limitation, not a claim of fully
readable app-wide 200% text.

Six geometry reports, the real DocumentsUI report, the control-appearance report
and two accessibility reports accompany each matrix. Their host checks bind
native assertions to exact screenshot hashes and dimensions and check the
reported version/package. The existing picker, workspace presentation, phone
transport and template assertions remain required. Intentional scroll-boundary
clipping remains explicit in the existing template receipts.

The accessibility status test feeds controlled local sources through the existing
picker-result callback. The separately retained DocumentsUI test still exercises
real system-picker selection; the accessibility fixture does not replace it.

Every required PNG must be visually reviewed. A review records its exact filename,
SHA-256, result and observations. Missing captures, duplicate names, non-PASS
entries or hashes that differ from the corresponding artifact fail publication.

## 3. Qualify the retained-key signed APK independently

The retained Preview certificate signs both the application and its matching
instrumentation APK. Only the public reconstruction recipes go into
`v1.5.13/signing-plan.json` and `v1.5.13/test-signature.json`; private signing
material is never committed or uploaded to an artifact.

The signing plan identifies the exact source commit, successful build run,
application/test bundle artifact, build-report artifact, CI APK hashes and final
signed APK hashes. The signed qualifier can begin once that exact build job has
passed, while source native tests are still running. Source regression success
and source screenshot review remain mandatory later publication gates.

The qualifier reconstructs each signed APK from the exact source artifact. It
checks Android package/version/target identities, the retained certificate,
signature verification, ZIP alignment, source provenance and all APK hashes.
The final signed application and matching signed instrumentation then run the
same independent focused, preflight, full-suite, presentation and media gates.

### Exact Guardian-to-v1.5.13 upgrade

The upgrade starts from the retained-key Guardian repair, not from the earlier
unrepaired build-56 publication:

| Baseline field | Required value |
| --- | --- |
| Previous version / code | `1.5.12` / `56` |
| Source commit | `ac78aefb7399f160105608f7490f14b0424a6659` |
| Signed qualification run | `48920602394` |
| Signed qualification head | `b10ec89cc888d7570fd0f4a96ac5f49fc6fe661e` |
| Signed artifact | `16595807024`, `BLACK-ICE-v1.5.12-signed-checks` |
| Artifact ZIP SHA-256 | `1e8b2442aedc37b90f50deba206368ce45934ede39597f081b9b9de938dae8bc` |
| Previous APK SHA-256 | `3366e5b07b5b90ba3f770cac2aa4a2c0de75de71e07f7089ab5eab012211dc7d` |

GitHub run/job/artifact identities, successful signed qualification, artifact
digest, prior qualification report and exact APK bytes must all match. An expired,
missing or different artifact stops the gate. There is no fallback APK or raw URL
that can substitute a different build.

The disposable upgrade emulator installs the prior version, creates deterministic
private media and project fixtures and makes the actual prior application save
the project. It installs v1.5.13 using `adb install -r`, without uninstalling or
clearing application data. Both installed APKs are pulled back and hash checked.
The new application must reopen and save the old project while retaining the
source bytes, media pool, timeline, effects, motion curves, workspace preferences
and foreground-only work-clock total. Existing phone layout, Add Media, Back and
background-clock checks remain part of the upgrade.

The later regression phases may clear their disposable app data only after the
upgrade proof has completed and been recorded.

## 4. Review source and signed evidence separately

`v1.5.13/visual-review.json` identifies the source commit, source workflow run,
source QA artifact and CI application hash. `v1.5.13/signed-visual-review.json`
identifies that source commit plus the signed qualification run/head, signed QA
artifact and final signed application hash. Each reviews all 99 images from its
own artifact. A source review cannot be relabeled or reused as signed evidence.

Both sets remain actual native API 35 x86_64 emulator captures. Different capture
times and live frames can produce different image hashes. Neither review nor
dimension/input simulation is evidence of a physical Samsung phone, tablet,
Samsung DeX display or external input device.

## 5. Publish only after all gates pass

The final `v1.5.13/release.json` preserves every signing-plan field unchanged and
adds the source QA artifact and signed run/artifact references. Publication
requires successful exact-source build and GPU jobs, successful exact-head signed
qualification, unchanged app/script/workflow trees, both complete image reviews,
identical reconstructed signed bytes, exact installed bytes, the Guardian upgrade
proof and all native/receipt/media evidence.

The publication branch is `test-apk/preview/v1.5.13-run<SOURCE_RUN>`. It contains
the signed APK, checksum and signature/package reports, release/QA/changelog
records, upgrade baseline and outcome, signed qualification record, manifest,
source and signed review files, and their separate `source-screenshots/` and
`screenshots/` directories. Native receipt files are retained beside the images
whose bytes they describe. The release record identifies the actual source,
signed qualification and publication runs independently.

The resulting status may state automated qualification for the exact retained-key
Preview APK. Physical-device qualification remains a separate claim requiring
real physical-device evidence.
