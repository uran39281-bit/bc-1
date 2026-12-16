# BLACK ICE v1.5.12 — compact-template verification contract

This is the required verification contract, **not a completed test report**.
Release qualification requires successful exact-source and retained-key runs,
their actual captures, completed review and the published versioned QA record.

## Identity and inheritance

Version 1.5.12, Android code 56, starts at v1.5.11 commit
`515c6e6e339e0fc8fc5f3122a9cf931fcf753d64`. The existing Preview package and signing
certificate must match the published predecessor. All inherited catalog,
workspace, import, playback/export, project and input regressions remain gates.
The approved compact before screenshot is a private design reference, not an
application test capture. Test evidence uses synthetic fixtures in the actual app.

## Phone placement and outline

The pure transport geometry is tested independently for narrow and wide widths,
density rounding, touch-target size, separation and reading order. Native
`PhoneWorkspacePolishTest` additionally measures Play against the preview center
with at most one physical pixel of error. Narrow layouts may put history on a
separate row; Play and the main navigation remain centered and bounded.

The desktop workspace audit also measures Play against the preview center,
requires symmetric adjacent frame controls, and retains complete touch targets
and nonoverlap through resizing. At the minimum center width the playback trio
uses its own row, with Start, End and Fullscreen on a secondary row.

The phone test retains its preview aspect, pure-black unused area, full outline,
equal Back/Save, header spacing, undo/redo, empty-track and touch/mouse dismissal
checks. All four outline edges must render the requested dark steel blue, and its
computed luminance must be below the previous outline. These measured outcomes
are saved beside the existing six phone screenshots.

## Shared surfaces and tab captures

`TemplateConsistencyTest` adds two native tests and 35 actual captures. Phone
captures cover the layer menu; Position Ruler/Trackpad, Rotation and Scale;
Blending; Effects; Shape & Style, Color & Fill and Border & Shadow; five Layer
Tools states; Text & Style; Audio; Styles; Transitions; Animation; Layers; Markers;
Settings; three input-mapping tabs; Speech & Captions; Export; Home; Projects;
and Create Project. Four wide-layout captures cover layer menu, Position, media
and Settings. Desktop-sized profiles are not physical DeX certification.

The `v1512-template-geometry.json` record binds each observation to its PNG hash,
dimensions, package, version, profile, displayed scope and measured controls.
Checks cover shared surface identity, actual painted and touch bounds, colors,
radius/stroke, white enabled labels, complete text and intentional scroll clipping.
UI Guardian reports are retained. Scoped overlap and clipping are blocking;
diagnostic warnings outside those contracts remain visible in the evidence.

Fresh-frame synchronization and Toast exclusion keep temporary overlays or stale
compositor frames out of the accepted reference captures. Position must expose
Ruler and Trackpad without a Slider option, and styling/navigation must preserve
the serialized project. The existing selected/disabled-state regressions are
updated to expect the approved white-label style without dropping their behavior
or geometry checks.

The startup patch-notes capture also waits for its focused native dialog to
commit a frame, then verifies visible dialog pixels in the saved screenshot.
Finding the dialog object alone is not proof that its surface was presented.

Native choice lists additionally require equal content-width rows, including all
nine Speech & Captions actions, while the Close footer remains compact. The
labels, order, padding, native click handler and keyboard-selection behavior
remain checked.

The existing import captures additionally verify that sidebar media filters
retain their full single-line labels, icons, actions and selection state as the
pane narrows. Cells remain equal and the existing sidebar scroller must keep
search and media content reachable after the extra row appears.
The search row's shared top spacing belongs to the row rather than its centered
children; full-height reachability assertions remain unchanged.

## Build, native regression and upgrade gates

The build requires all JVM tests, zero failures/errors/skips and zero lint errors,
followed by both app and instrumentation APK assembly. The intended minimum is
334 JVM tests (including six added transport cases); actual counts come from the
build reports. Existing lint warnings are recorded rather than represented as a
warning-free build.

Each source/signed run separately requires two focused UI regressions, one phone-focused test, 48 preflight
tests and at least 151 full native tests, with exact required classes and passing
completion records. The preflight includes the disabled-action appearance and
shape/selection alignment regressions, so either blocks the later export suite.
The two UI regressions run first and stop the job immediately after their small
suite if either fails. All focused and preflight repeats are reported separately and
are not added to the full-suite count. Their verified disposable-data resets and
failure evidence remain intact. Existing independent export/decode and reverse
audio checks remain required.

The entire preflight PNG/geometry matrix is validated immediately after capture,
before the full native suite. This early check uses the same strict matrix
validator as final qualification; only full-suite captures are used for release
review and publication.

The retained-key run installs the verified public v1.5.11 build 55 APK, saves real
fixture media/project/workspace state, and installs build 56 in place without
clearing application data. Package, signature, file hashes, serialized project,
media bytes, effect/keyframe identities, work clock and desktop/mobile workspace
preferences must survive. The later regression suite uses separate disposable
test data.

## Evidence and publication

`.github/scripts/bc1-v1512-visual-manifest.json` defines all **77** required PNGs,
five geometry reports and the real DocumentsUI picker report. The inherited 42
captures and native picker/live-resize presentation receipts remain mandatory.
No focused or preflight capture may stand in for a missing full-suite capture.

Original source captures and final signed captures receive separate reviews.
Every named image must have an individual outcome and its actual SHA-256; a
source image may never be relabeled as a signed image. A correction requires a
new passing build/native run and review of the changed exact APK.

Publication checks source and signed workflow success, immutable source/scripts,
exact app/test APK provenance, signature recipes, upgrade evidence, native
completion, geometry/picker receipts and both image reviews. Only then may a
direct APK be published and the main repository's download table updated after
verifying its public bytes. A ZIP is not the primary download.

## Explicit limits

Emulator captures, simulated font/density changes and injected touch/mouse input
do not establish physical Android/Samsung DeX/peripheral testing. No report may
claim physical devices, battery or thermal performance passed without separate
named hardware evidence. Known limitations and nonblocking warnings remain in
the completed release report.

## December 9 QC corrections

Two inherited test assumptions caused the December 8 qualification failure. The
compact-template action uses native stateful text, icon and border colors while
retaining an opaque shared fill; its test now verifies all of those properties
at the effect limit, after removing an effect, and after undo. The alignment
check now identifies the exact fixture fill within a 12-per-channel RGB tolerance
instead of counting unrelated cyan controls such as the Fullscreen icon. It
still scans the entire viewport and retains the existing six-pixel geometric
tolerance. The stronger appearance check also exposed a rebuilt relative icon
retaining its previous enabled state immediately after Undo. Menu icons now
resolve tint against their owning text control's current state, preserving the
configured enabled/disabled/danger colors from the first draw. The source,
signed-APK, upgrade, export and screenshot qualification gates remain required.

The host template validator previously assumed a centered fill sample. The native
test can deliberately choose the left or right unobstructed fill strip when a
label or icon covers the center. Validation now accepts only those same three
exact rounded positions and retains the original hash, visibility, fill and RGB
requirements. Native appearance fixes discovered by visual review require fresh
APKs, native runs and separately reviewed source/signed captures.

The source run also exposed a post-scroll preview assertion sampled after a fixed
350 ms delay. The test now waits at most six seconds for the actual bottom
viewport, released offscreen animation, visible posters and drained decode queue.
It enforces the existing animation cap at every observation and retains all
settled-state resource checks, with counter values in failure diagnostics.

An earlier signed candidate stopped in Android's native codec teardown while
canceling a background preview. Its exact failed-run evidence and the supported
platform-race diagnosis are retained in [the codec crash note](QA-v1.5.12-codec-crash.md).
The application lifecycle and API 35 coverage are unchanged on that evidence;
fresh source and signed runs still have to pass every required gate.
