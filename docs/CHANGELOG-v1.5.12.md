# BLACK ICE v1.5.12 · build 56

Development foundation: the published v1.5.11 branch at
`515c6e6e339e0fc8fc5f3122a9cf931fcf753d64`, continuing the original v1.5.9
foundation `51cb04015448034d6bc949772ab1a19d3d7dd603`. The Preview package and
retained signing identity remain `com.blackice.bc1.preview` and its existing key.

The user's compact **before** layer-controls screenshot is the visual template.
This changelog describes the implementation; completed qualification and publication
must be established by the versioned release record and its linked evidence.

## Consistent controls across the application

- Shared dark navy surfaces, thin muted blue borders, consistent rounded corners,
  white enabled labels and cyan icons carry the compact layer-menu style through
  the editor panels, menu tabs, import window, projects and mapping controls.
- Selected controls retain the existing dark green fill and mint outline. Disabled
  controls remain visibly disabled; Export and destructive actions retain their
  meaningful action colors.
- Subtle static curves use cached paths. The same decoration is drawn once per
  surface; redundant phone and media-tile wave drawing has been removed.
- Ordinary action boxes paint inside their existing touch bounds. Measured text,
  compound icons and font scaling constrain the inset, so compact appearance does
  not require shrinking the hit target or clipping labels.
- Existing phone action wrappers retain their already compact painted child and
  original touch geometry. Numeric fields and panel surfaces use full bounds.
- Dialog options and actions share the control family while retaining their native
  click handlers, checkmarks, focus and accessibility behavior.

## Centered Play and a quieter preview outline

- Play/Pause is centered on the phone preview independently of Undo and Redo.
  Previous and Next sit symmetrically around it.
- All five transport actions retain 48 dp targets, their editor commands, disabled
  states, keyboard mappings and long-press navigation menus.
- At narrow widths, Undo and Redo reflow above the centered playback trio. Preview,
  timeline, Add and drawer height calculations reserve that measured transport
  height, avoiding a fixed-height overlap.
- The phone preview outline is dark steel blue (`#355467`), with the existing
  stroke, rounded corners, inward clearance and four visible edges preserved.
  Unused preview space remains pure black and the project's aspect ratio is retained.

## Existing workflows retained

Position still offers **Ruler** and **Trackpad**. No Slider choice has been added.
Effects, variants, animation/keyframes, layer editing, media import, undo/redo,
project compatibility, ICE Lite, export and the resizable persistent workspace
remain on their existing paths. Android's own document-picker interface is still
owned by the device and is not replaced or restyled by this update.

## Qualification requirements

The source and retained-key application each require the phone focus check,
complete preflight and full native suite, export/decode checks, UI Guardian,
actual screenshot review and exact artifact hashes. The existing 42-shot matrix
is retained and 35 native tab/panel captures are added. Centered Play, dark-border
pixels, shared surface tokens, label geometry and the unchanged Position choices
have explicit checks. The final signed package must also upgrade the published
v1.5.11 build 55 in place with project, media and workspace data retained.

## Known limitations

Automated phone/tablet/desktop display profiles are emulator evidence. Physical
Android phones and tablets, real Samsung DeX, external peripherals, OEM document
providers, thermal behavior, battery use and sustained device performance need
separate hardware testing. No measured resource or battery improvement is claimed.

Existing media limits and provider/codec constraints remain. Import continuation
covers Activity replacement within the running process, not operating-system
process-death resumption. The previously documented enlarged-font desktop work
clock limitation remains subject to the actual screenshot review; this change
does not claim an unrelated header redesign.
