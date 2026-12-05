# BLACK ICE 1.6.0 · build 51

## Branding and startup

- Application and launcher name: **BLACK ICE**. The supplied BI artwork is used unchanged, with proportional resource scaling for adaptive icons, splash screens and app chrome.
- A scrollable patch-notes window appears on the first launch of each new version, remains unread until acknowledged, and can be reopened from Settings → Patch notes.
- ICE Lite is now the default export engine across all package variants. Startup initializes and checks the real GLES compositor on a background thread, releases its temporary resources and records the result in diagnostics. Paused previews retain their existing ICE Lite rendering, while playback and ordinary proxy rendering retain their Media3 paths. Explicit compatibility-engine preferences remain valid; HDR tone mapping retains its Media3 compatibility route.

## Layers and controls

- Move Layer Up / Move Layer Down commands, keyboard shortcuts and functioning timeline drag handles reorder compatible text, shape and image layers.
- Reorders retain timing, effects, transforms, keyframes, parent links, groups and selection identity. Each gesture is a single Undo/Redo transaction.
- Locked barriers and stack boundaries disable invalid moves. Collapsed overlay groups keep their internal order.
- Keyboard and Mouse Mapping now has an interactive complete keyboard, navigation keys, number pad and mouse illustration. It supports Ctrl/Shift/Alt combinations, recording, command search, conflict resolution, per-input resets and persistent custom mappings.
- Custom mouse commands operate in the preview and timeline; menu navigation and text fields retain normal pointer behavior. Wheel actions support fractional scrolling. Android/Samsung system-reserved shortcuts can still be intercepted before reaching an app.
- Tab labels share the existing BLACK ICE green, with selection indicators and disabled states.
- The preview transport keeps position, total duration and the fullscreen control within the available desktop pane, using two timecode lines when needed without changing panel or timeline dimensions.

## Effect Catalog

- The desktop catalog is exactly 10% wider than the original media panel. Closing it restores the media panel width; the right inspector and timeline retain their dimensions.
- Effects use two equal columns, retain existing categories and animated previews, and have complete wrapped names centered vertically beside their previews.
- The entire card applies/removes the chosen effect. Mode controls remain independently usable. The obsolete application instruction is removed from cards.
- A bounded vertical viewport, a maximum of six active animations, background suspension and offscreen decoder release keep preview work limited.

## Compatibility and release qualification

The project schema, application IDs for existing Preview/normal builds, effect IDs, saved projects, media, speech model and existing editing/export tools are retained.

Reordering follows the existing rendering stacks: text/shape/image overlays can cross one another, while video tracks, the main sequence and audio remain separate. Expand a mixed video/overlay group before reordering an individual overlay. Physical Samsung phones, tablets, DeX, external input devices and battery/thermal performance need hands-on qualification; emulator results do not establish hardware performance.

Existing engine limits remain: ICE Lite speed changes also change audio pitch, and HDR tone mapping depends on the project being compatible with the Media3 route. Supported video/picture clips retain the three-effect limit; generated shape/text overlays do not gain effect stacks. See the qualification record for exact test coverage and remaining limitations.

The optional `bc1Candidate` build installs as `com.blackice.bc1.candidate`, alongside existing releases. It cannot automatically access another Android package's private project store; use the existing project-bundle export/import flow when testing copied projects. A retained-key Preview upgrade requires the original private signing keystore.

Automated qualification passed: 310 JVM tests, 134 full-suite Android tests, 31 overlapping preflight checks, 34 independent export decodes and review of all 14 required new-feature screenshots. Android lint has zero errors and 120 warnings. Exact source, APK identity, evidence and remaining limitations are recorded in the [qualification record](https://github.com/uran39281-bit/bc-1/blob/cc2e94350f51ec0bf2daca05b213507ade24f629/v1.6.0/QA.md).

## This download's signing identity

The APK on this branch is the CI-signed candidate. Its exact APK and certificate hashes are recorded in [release.json](release.json) and [QA.md](QA.md). The separately signed APK in the complete source qualification uses a retained candidate development key and therefore has a different signature and checksum; its compiled payload was compared against this CI candidate.
