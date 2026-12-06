# BLACK ICE v1.5.10 — native workspace verification contract

This document describes the regression gates added for the v1.5.10 update. It is **not a
completed test report**. The versioned release record must identify the successful CI run,
exact source commit, tested APK hash/signature/package, and any remaining device limitations.

## Catalog contract

`UiGuardian.scanCatalog` uses explicit catalog view markers to inspect native measured
geometry. It checks green titles/categories, complete text layout, centered names, aligned
search/results, accessible Back/Close controls, equal card dimensions, panel/card boundaries,
non-overlapping cards, and 16:9 previews above their names. Generic compact-control warnings
remain diagnostic; they are not silently treated as qualification failures or auto-repaired.

`UiGuardianUiTest` deliberately introduces clipped/misaligned text and a wrong title color,
checks that the diagnostics detect each error without recording private labels, corrects
the native views, and rescans to verify the corrections. Pure geometry edge cases run in
`UiGuardianRulesTest`.

The compact catalog matrix explicitly tests both Balanced and the retained Expand timeline
preference at the same window size. It requires the complete first row and its names to fit,
checks the actual timeline viewport separately from scrollable track content, and verifies that
catalog opening/closing preserves the saved preset and restores feasible original dimensions.

## Resizing and persistence

`DynamicWorkspaceVisualTest` exercises the actual desktop splitter handlers with simulated
mouse/touch events and keyboard input. It verifies resizing without altering project data
or undo, retained ICE Lite and surface objects, active player retention,
collapse/restore, recreation persistence, and the Settings **Reset Workspace** action.
An Activity-dispatched primary mouse drag, with that button mapped to an editing command,
checks that the expanded splitter target takes precedence without editing the project.
Phone portrait and landscape timeline drags, a landscape panel mouse drag, recreation and
reset verify saved dimensions and separate orientation preferences against native views.
The playback case establishes a displayed frame and two actual clock advances before resizing.
It then requires further progress and completed geometry while monitoring for interruptions,
player/engine/surface replacement, undo entries or project changes beyond the moving playhead.
`WorkspaceGeometryTest` separately covers extreme widths, font scales, and minimum/maximum
dimension arithmetic.

The native visual matrix includes phone portrait and landscape, a tablet at 1.5× font scale,
a desktop at 1.5× font scale, a compact desktop at 240 dpi, and a window resize performed
while the same ActivityScenario remains open. `CatalogLayoutTest` retains additional
standard phone/tablet/desktop configurations and tests applying/undoing an effect.
It also checks grouped search sizing after a height-only viewport resize and the real named
mode dropdown. Wide workspace captures check the Effects Back label and complete transport
timecode/control visibility after resizing and at enlarged font scales.

`EffectPreviewTest` retains actual animated-asset decoding, visible-only animation,
offscreen/background/close cleanup, mode selection, and project/undo checks. Existing
project, timeline, input, shape, playback, export, migration and recovery suites remain gates.

## Evidence

Screenshots are captured from the running Android app through UiAutomation, named
`v1510-catalog-*.png` and `v1510-workspace-*.png`. The workspace matrix also records measured
bounds, density, font scale, package/version and Guardian results in
`v1510-workspace-{desktop,matrix}-geometry.json`. These are actual application captures; no image-generated
or composited app mockup is substituted for application evidence.

Compare the default desktop catalog screenshot against the approved mockup for the
preview-above-name card structure, two-column layout, search/header alignment, spacing,
dark navy/green palette and retained surrounding workspace. Capture alone does not establish
visual conformity. Default and resized/collapsed/restored states must be reviewed separately.

The focused script `.github/scripts/bc1-v1510-visual-checks.sh` runs on already installed
matching app/test APKs and accepts `BC1_TEST_PACKAGE`. It does not rebuild the application.
The full suite and final install/signature/upgrade gates remain required before publishing.

## Limits that must remain explicit

Emulator window sizes simulate layout conditions. They do not establish physical Samsung
DeX behavior, external mouse/keyboard hardware behavior, sustained performance, battery use,
thermal behavior, or real tablet/phone qualification. UI Guardian is a bounded layout
diagnostic and scoped contract checker, not a general AI visual inspector or automatic
arbitrary layout-repair system. Physical-device verification must be reported separately.
