# BLACK ICE v1.5.10 · build 54

Development foundation: **v1.5.9 build 53**, commit
`51cb04015448034d6bc949772ab1a19d3d7dd603`.

This is a continuation of the existing Android editor. The project schema, ICE Lite
integration, branding, ordinary workspace styling and existing editing tools remain in place.
Release qualification is recorded separately; this changelog alone does not establish a pass.

## Effect Catalog

- Large 16:9 animated previews appear above centered, wrapped effect names.
- Equal card dimensions across categories and grouped search results; two columns by default,
  adapting to one column when panel width or font scale requires it.
- Green titles and categories, aligned search/results, bounded scrolling and accessible Back/Close.
- Existing effect groups, variations, applying/removing effects, parameter controls and undo remain.
- Preview-corner mode menus keep full named variations accessible without an empty extra card row.
- Existing preview assets and the visibility-aware decoder are reused; hidden previews pause.
- The selected layer's Effects panel retains its controls with responsive parameter rows.

## Dynamic workspace

- Resize the desktop left browser/catalog and right inspector with touch, mouse or focused
  arrow keys; resize the editing sheet horizontally on landscape phones.
- Resize the timeline vertically while the preview retains the project aspect ratio.
- Narrow preview areas reflow the timecode and playback controls without replacing them.
- Collapse either desktop panel and restore its existing tool state from the boundary rail.
- Retain custom sizes separately for desktop, phone portrait and phone landscape layouts.
- Settings → **Reset Workspace** restores defaults without editing the project or undo history.
- Panel bounds reserve space for the preview; inspector controls reflow to the measured width.
- An open catalog reserves enough height for its first complete row, including under a retained
  Expand timeline preference. Feasible existing dimensions stay unchanged; closing the catalog
  releases that temporary content constraint without replacing the saved workspace preference.
- Resizing changes view layout parameters in place and retains engine/player/surface objects.
- The default left grip uses the existing 3 dp gutter. Uncustomized panel widths and the existing
  catalog's 10% wider default remain unchanged.

## Regression and release gates

- Scoped UI Guardian checks for catalog geometry, complete labels, equal cards, colors, preview
  aspect and panel boundaries, including deliberate-defect detection and correction/retest checks.
- Native app screenshots at phone, tablet, desktop, compact-window and enlarged-font settings.
- Input, persistence, reset, window resize and active-playback regression coverage.
- Existing project save/load, timeline, shape, input mapping, ICE Lite, audio and export suites.
- App/test artifact hashes are recorded and verified before installation.
- Final retained-key APK and test APK are reconstructed from verified CI bytes and public signature
  metadata. Signing keys are never included in the repository or published artifacts.
- Final signed-package regression and a real saved-project upgrade gate precede APK publication.

## Known limits

Automated Android emulator results do not establish physical Samsung phone/tablet or Samsung DeX
qualification. External input hardware, battery, thermals and sustained performance still require
device testing. No measured CPU/GPU/battery improvement is claimed.

UI Guardian remains a bounded diagnostic with scoped assertions, not arbitrary automatic repair.
Existing effect compatibility and stack limits remain unchanged.
The retained preview throttle animates at most six visible cards concurrently; reduced-motion
or system-disabled animations use static posters. Portrait phones retain their full-width
editing drawer and gain timeline-height resizing.

The unchanged v1.5.9 header work-clock field can truncate its final digit at 1.5× system font
scale. This inherited limitation is outside the catalog, workspace boundaries and playback
timecode controls changed in this update; it remains documented rather than included in the
scoped visual pass. Very short windows temporarily reserve room for one complete catalog row,
leaving a smaller scrollable timeline viewport while the catalog is open.

The main retained-key package is `com.blackice.bc1.preview`. A separately installed v1.5.9
`com.blackice.bc1.candidate` has different private storage; its projects must be transferred with
the existing project/media bundle export/import workflow. Do not uninstall an app containing
the only copy of a project.
