# BLACK ICE v1.5.11 · build 55

Development foundation: **v1.5.10 build 54**, commit
`70d30faa20deb9d11770ee5a8a40dd7a81df2b6f`. Its application tree is the qualified
v1.5.10 source tree, continuing the v1.5.9 foundation
`51cb04015448034d6bc949772ab1a19d3d7dd603`.

This update implements the supplied phone-interface and simplified-import guide. It retains
the v1.5.10 Effect Catalog, resizable workspace, project format, ICE Lite integration and
UI Guardian. A versioned release record establishes qualification; this changelog alone
does not claim that an APK has passed testing or been published.

## Phone preview and header

- Unused space inside the phone preview is pure black. Project content remains centered at
  its fitted aspect ratio, with existing deliberate zoom/pan behavior retained.
- The existing light-blue rounded outer outline is drawn above preview content, inside
  the container, with clearance around the fitted image so all four sides remain visible.
- Back and Save share dimensions and 48 dp touch targets. The project title has an explicit
  gap after Back; the portrait header uses a second row when the available width or font
  scale requires it. The full project name remains available through its existing menu.
- The preview timecode has bounded space beside the fullscreen action. In short landscape
  previews, the resolution button moves to the existing timeline-tools strip so its 48 dp
  target cannot overlap fullscreen; it returns to the preview when enough height is available.
- Empty timeline tracks retain their interactions without repeated “Drop media here” text.

## Phone playback and Add Media

- The transport order is **Undo · Redo · Backward · Play/Pause · Forward**, with 48 dp touch
  targets and disabled states that reflect the current editor operation and history.
- Frame stepping and beginning/end navigation remain available through the transport's
  long-press menus and existing input mappings. Existing layer editing tools remain.
- Tapping or clicking the exposed timeline/layers outside Add Media closes that panel.
  The complete dismissal gesture is consumed before timeline editing or custom mouse
  mappings can act. Normal interaction inside the panel is unchanged.
- Landscape Add Media category tiles share a common top edge, keeping the two-line
  Project Media label and its entire touch target inside the category row.

## Import Media on phone and desktop layouts

- The media-import action opens **Import Media**, with two explicit choices:
  **Browse in BLACK ICE** and **Open Device Files**.
- The built-in browser retains gallery categories, search and album navigation. Its media
  cards now show a staged selection; tapping an already selected card deselects it.
- Open Device Files launches Android's document picker with image, video and audio filters
  and multiple selection enabled. Provider capabilities determine which files are offered.
- Selected files, their count, removal controls and a visible **Done** action make confirmation
  explicit. Selecting files does not change the project or add anything to the timeline.
- Done copies readable supported files into the project's media pool in one undo transaction.
  Successful files leave the draft. Failed files remain selected for removal or retry, and
  an entirely failed retry does not add an undo entry or clear Redo.
- Duplicate returns of the same source URI are deduplicated within a selection. This is not
  content-based deduplication of distinct files or repeat imports in separate batches.
- Canceling the system picker retains the draft. Confirmed copying survives an Activity
  recreation in the running process without submitting the batch twice.
- Only persistable read grants acquired by this import draft are released when no longer
  needed; pre-existing grants are retained. Successful imports use private media copies.
- The window follows the visible display and available desktop workspace. Its header and
  Done footer remain outside the scrollable file browser, including after window resizing.

## Verification and release gates

- Existing unit, lint, native editor, playback/export, save/load, effects, input and workspace
  regressions remain required.
- New native tests check preview pixels and all four border sides, header/transport geometry,
  input dismissal, staged import, failure/retry behavior and Activity replacement.
- A separate integration test operates the real Android DocumentsUI picker. Controlled
  result-injection tests are identified separately and do not stand in for that test.
- UI Guardian scans and actual application captures cover phone portrait/landscape,
  enlarged fonts, desktop layouts and a resized desktop window.
- Both the original build APK and final retained-key APK require their own native evidence,
  screenshot review and artifact hashes. Publication also requires an in-place upgrade
  from the published v1.5.10 build 54 APK with project/media/workspace state preserved.
- System-picker and live-window-resize captures must show the tested state in their actual
  pixels. Consecutive matching frames and image-bound evidence prevent an earlier compositor
  frame from being accepted merely because accessibility or layout bounds have updated.
- The primary download is a directly downloadable APK for `com.blackice.bc1.preview`.

## Known limitations

Emulator display profiles do not establish physical Android phone/tablet or Samsung DeX
qualification. Physical input peripherals, OEM-specific document providers, battery use,
thermal behavior and sustained performance require device testing. No measured resource
or battery improvement is claimed.

The in-process confirmed-import continuation covers Activity recreation; it does not claim
resumable copying after the operating system kills the process. The existing 100-item media
pool limit and supported media/codec constraints remain. Files that a provider cannot read
or that the importer cannot decode remain selected with an import error. The built-in browser
retains its existing query/display caps (300 items per source query and the first 90 matching
items per view); search, albums and Open Device Files remain available for finding sources.

UI Guardian remains a bounded diagnostic and contract checker. Unrelated desktop header
layout, including the previously documented enlarged-font work-clock limitation, is outside
this phone/import change. Existing v1.5.10 catalog/workspace limitations remain documented
in its changelog.
