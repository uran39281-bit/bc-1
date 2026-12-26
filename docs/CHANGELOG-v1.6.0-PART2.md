# BLACK ICE v1.6.0 — Part 2 (build 61)

Development candidate for `com.blackice.bc1.part2`. Keep the existing installation and source media while testing. Export an encrypted .ice project to transfer a project between separate app installations.

- Tap a thumbnail or its title to add one effect. Use the separate mode selector to choose a variant. Search the six catalog categories with the magnifying glass. Released animation presets remain under Motion & Keyframe while Motion Lab is hidden.
- Expand an applied effect to edit its controls. Use the eye to bypass the effect, the options menu to manage it, or swipe right on the header to remove it. Start at the left edge in portrait to go back.
- Duplicate a layer above its source at the same timeline position. Drag the layer panel up and add markers from playback controls.
- Preview text drafts on the canvas before applying them. Sample the visible composition with Color Selector in Chroma Key.
- Choose a shape, edit its solid or gradient fill, and adjust the border and shadow. The brightness and fill opacity controls support keyframes.
- Choose Video or Project (.ice), edit the name and select a destination before exporting. Open Advanced for codec and bitrate controls.
- Choose **Export shared** for a portable .ice file. BLACK ICE supplies the same public code, `BLACK-ICE-SHARE`, for everyone. Choose **Open shared project** to open it. Earlier versions supporting encrypted .ice files can enter the code manually, including both hyphens.
- Shared projects include all Project Media, including unused files. Anyone with a copy can open them. Choose **Private export** for confidential projects. Existing private files still require their original passphrases.

## Qualification

The user accepted build 60 at `593b430eb4d9f3445b66e316faacccdd7be9a245`. This is separate from Android test evidence. Build 61 requires fresh device results, including tap-to-preview timing, project switching, playback, decoded video and project round trips, all baseline and additional regressions, and signing and provenance checks before distribution.
