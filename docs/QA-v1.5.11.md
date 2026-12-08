# BLACK ICE v1.5.11 — phone and media-import verification contract

This document defines the required checks. It is **not a completed test report**. The
versioned release record and `v1.5.11/QA.md` must identify the exact source, successful CI
runs, tested APKs, signatures, evidence hashes, review outcome and remaining limitations
before a release is described as qualified.

## Foundation and scope

The development branch starts at v1.5.10 commit
`70d30faa20deb9d11770ee5a8a40dd7a81df2b6f`. The Android version is 1.5.11, code 55.
The signed preview package and retained certificate must match the previous public build.
The existing v1.5.10 catalog and resizable-workspace regression matrix remains mandatory.
The supplied screenshot guide is a private visual reference and is not published as test
evidence. Screenshots in release evidence use synthetic fixtures in the running app.

## Phone checks

`PhoneWorkspacePolishTest` checks the fitted project rectangle against the selected aspect
ratio and available monitor space. Native screenshots are sampled for black unused preview
pixels and the four sides of the light-blue outline. Assertions also cover equal Back/Save
bounds, spacing before the project name, complete header/transport controls, the requested
five-action order, disabled undo/redo state, actual undo/redo, clean empty tracks and input.
Preview-control bounds must remain separate in short landscape windows. Black-space samples
must come from measured letterbox areas outside the rendered controls; control backgrounds
are not unused preview pixels. Native diagnostic captures are retained before pixel assertions.

Touch and mouse dismissal exercise the Activity dispatch path. A dismissal gesture must
close Add Media without changing selection, project data or undo history; inside-panel
interaction must remain available. Both normal mouse events and generic button events are
covered. An interrupted mouse gesture is followed by a real background-and-return cycle;
the same Activity must report PAUSED, STOPPED and RESUMED, and its next Add Media tap must
work without changing project/history state. The test does not depend on Android holding
an intermediate pause-only state behind the test framework's helper windows.
Window bounds and larger fonts are checked using measured native geometry and
UI Guardian, with geometry saved as `v1511-phone-geometry.json`.

## Import selection and commit

`ImportMediaSelectionTest` creates real MediaStore image fixtures and selects them in the
built-in browser on portrait, landscape, enlarged-font, desktop and resized desktop profiles.
It requires both browsing choices, fixed accessible Done/Close controls, visible selection
state, equal media cards, bounded popup geometry and zero scoped Guardian issues.

Before Done, both project media and timeline remain unchanged. Done must create private
copies in the media pool, one undo transaction and no timeline clips, overlays or music.
Successful completion closes the window; saved/reopened media is checked. Controlled
callbacks separately cover cancellation, duplicate URI returns and unreadable sources.
Those cases explicitly identify injected results in their evidence and do not claim that
the system picker was operated.

`MediaPoolImportTest` uses the real importer with a test-only worker-queue barrier to hold a
confirmed batch while `ActivityScenario.recreate()` replaces the Activity. The replacement
must reattach to that batch and commit once. A separate controlled stale-draft restoration
checks the completion receipt used when a batch finishes between state save and destruction.
Partial failure and an entirely failed retry check selection retention and Redo preservation.

`DeviceFilesImportTest` launches the actual Android `ACTION_OPEN_DOCUMENT` UI, verifies its
openable/multi-select/MIME/read-grant contract, operates DocumentsUI, selects two synthetic
files, returns to the editor and confirms with Done. It also cancels the real picker and
checks that the pending selection remains. Decoded image pixels, unchanged source hashes, media-pool count and an unchanged
timeline are verified. `v1511-device-files-evidence.json` identifies the package, version,
device API, actual picker path, selection/confirmation result and test outcome. This report
is required in both source and signed artifacts; missing or injected-picker evidence fails
qualification.

## Complete regression and upgrade

The build runs JVM tests, Android lint, app assembly and instrumentation APK assembly. Both
the source-package and final signed-package runs first execute one separate
`PhoneWorkspacePolishTest`, then the existing complete preflight and full native suite
against matching app/test APKs. The initial phone gate must report exactly one passing test
with matching start/result class records and no skipped, failed or incomplete execution.
Its instrumentation, logcat and captures are retained under `phone-focused/`, including on
failure. After success, the app is stopped and its disposable test data is cleared with a
recorded `Success` result before preflight; preflight retains its own equivalent reset before
the full suite. Focused or preflight captures cannot satisfy missing full-suite evidence.
Both the qualifier and publisher require these separate pass/reset records. The focused
check is reported separately and does not reduce or inflate the preflight/full-suite counts.
Pushing a newer signing plan supersedes an obsolete signed-qualification run. A cancelled
run cannot qualify a release; the replacement still requires all source and signed gates.
Failure, ignored tests, assumption
skips, missing classes, missing completion records or mismatched artifact identities fail
the gate. Preflight repeats are reported separately from the full-suite count.

The retained-key qualifier also installs the verified published v1.5.10 build 54 APK, creates
a real saved project/media/workspace fixture, and upgrades in place with `adb install -r`
without clearing app data. Project schema, media copies, effects and animation, transforms,
shape data, timeline data, work clock and custom workspace preferences must survive. APK
bytes, package, version code, signing certificate and source/test provenance are checked.

## Captures and review

Each successful source/signed run must produce **42 named PNG captures**: the 28 retained
catalog/workspace captures, six phone-polish captures, six import-layout captures, a real
device-picker capture and the current startup patch notes. The manifest is
`.github/scripts/bc1-v1511-visual-manifest.json`. It also requires four geometry reports and
the real-picker evidence report.

Source captures and signed captures are stored and reviewed separately. Review records bind
each screenshot's bytes to its own workflow run and artifact; a source capture must never
be relabeled as a final-signed capture. A capture being present does not establish visual
conformity. Review the guide's requested areas, resized/large-font conditions and the retained
catalog/workspace matrix, and rerun the affected checks after any correction.

The real DocumentsUI multi-selection and live desktop-window resize have additional native
presentation gates. Main-thread idle and updated accessibility/layout bounds alone do not
prove that the compositor has displayed the new state. Each test must observe consecutive
screenshots whose pixels match its target state, save that exact accepted bitmap, and record
the PNG digest and measured bounds. The picker checks both selected indicators against an
actual one-selection reference and requires the two-selection title to have changed. The
resize check requires the current header, inspector and preview landmarks to appear at their
measured positions after a committed frame. Rejected frames are retained as failure evidence.
Both source and signed release gates require these image-bound receipts. Every individual
screenshot review entry, as well as the overall review, must pass.

The versioned publisher verifies source and signed workflow success, script/source/test
provenance, APK hashes, signature recipes, upgrade evidence, native completion, required
geometry/picker reports and both visual-review records before publishing a direct APK.
The main repository table is updated only after the public APK and its digest are verified.

## Explicit limits

All automated Android display/input evidence is emulator evidence unless a separate report
names a physical device and the checks actually performed on it. Desktop-sized emulation
does not qualify Samsung DeX, and injected mouse events do not qualify physical peripherals.
OEM picker differences, actual device battery/thermal behavior and sustained performance
remain untested until measured on hardware. No release documentation may convert these
limits into a physical-device pass.
