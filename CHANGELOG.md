# BLACK ICE v1.5.13 — control and layout refinement

Version name **1.5.13**, Android version code **57**, Preview package
`com.blackice.bc1.preview`.

This update continues the v1.5.12 UI Guardian repair at
`f455c66f374001e07c39206fd7c4ea305e636af8`. It preserves the existing editor,
project format and retained Preview signing identity.

## Changes

- **Readable interaction states.** Shared navy controls keep their white text
  and cyan icons opaque while hovered or pressed. Resting outlines are clearer;
  keyboard focus and pointer hover use cyan, press uses a light outline, and
  selected controls retain their green fill throughout interaction. Disabled
  labels use a distinct, more readable muted color.
- **Quieter button decoration.** Two faint static lines sit near the lower edge
  of a control. Compact frames, dimensions and the navy/mint/cyan palette remain
  consistent with the established layer-menu template.
- **Adaptive desktop header.** The native header measures its title, work clock,
  save status and actions using the current font size. It wraps actions into
  additional rows when necessary instead of forcing them into one fixed-height
  row. Long project names retain intentional horizontal ellipsis and their full
  accessible name. Save keeps keyboard focus through status-driven rebuilds.
- **Larger phone touch areas.** Layer actions and filter controls keep at least
  48 dp of native touch height, including at reduced font sizes. Their compact
  painted frames remain separate from the full touch area.
- **Current import accessibility labels.** Selection counts and import status
  expose their actual values to accessibility services; progress uses a polite
  live region. Confirmation, cancellation, copying and timeline behavior are
  unchanged.
- **Updated patch notes.** The versioned notes explain these changes and remain
  available from Settings after acknowledgement.

## Preserved behavior

The previous phone Effects Back target and effect preview-mode label repairs
remain included. UI Guardian diagnostics are not weakened. The existing Effect
Catalog, selection tools, shapes, Ruler and Trackpad, timeline, centered playback
controls, undo/redo, imports, exports, ICE Lite integration, workspace resizing
and saved projects remain part of the application.

## Qualification and practical limits

The release requirements are in [QA-v1.5.13.md](QA-v1.5.13.md). That document is a
gate specification; it is not a claim that an unfinished candidate has passed.
The published build's source and retained-key qualification records identify
the actual test runs, artifacts, APK hashes, installation/upgrade evidence and
separately reviewed native captures.

Native qualification uses an Android API 35 x86_64 emulator. Phone and desktop
window configurations, touch input, mouse events and keyboard navigation are
emulated. Physical Samsung/DeX devices, vendor window-management behavior,
external peripheral firmware, battery life and thermal behavior are not
validated by those runs. No physical-device performance improvement is claimed.

The desktop header is tested at 200% system font size. Some existing workspace
body controls still have fixed dimensions: preview metadata and multiline
Import/Add Media labels can crop vertically, and the narrow desktop navigation
rail can truncate labels at that scale. The header's additional rows also leave
less body space, so more panel content may require scrolling. This update does
not establish complete 200% text support throughout the editor. These inherited
body limits remain separate from the corrected header and are recorded in the
stress-capture review notes.

The earlier intermittent emulator codec teardown crash remains documented in
[QA-v1.5.12-codec-crash.md](QA-v1.5.12-codec-crash.md). This UI refinement does not
claim to repair that platform behavior. Required export and reverse-audio checks
must pass for the exact APK being published.
