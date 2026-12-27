# BLACK ICE v1.6.0 — Part 2 (build 61)

**BLACK ICE Candidate · Pending signed Android qualification**

[Android checks for this branch](https://github.com/uran39281-bit/bc-1/actions/workflows/bc-1-android.yml?query=branch%3Ablack-ice-v1.6.0-editor-update) · [Signing and installation](PART2-SIGNING.md)

The editor now targets `com.blackice.bc1.candidate`. Keep build 60 and any separate Part 2 installation. Transfer edits with a private encrypted .ice export, then check the imported media before removing anything.

## Timeline

- On a phone, long-press empty timeline space and drag. On DeX, drag with the left mouse button. The green box highlights intersecting clips and layers as it moves. Drag near an edge to scroll.
- Release to keep the selection. Group keeps individual layers editable. Ungroup separates them. Merge combines the content. You can also duplicate, move, delete or deselect all. Batch edits support Undo and Redo.
- Place consecutive titles on the same row and edit each one separately.

## Editor and export

- Tap a thumbnail or its title to add one effect. Use the separate mode selector to choose a variant. Search the six catalog categories with the magnifying glass. Released animation presets remain under Motion & Keyframe while Motion Lab is hidden.
- Expand an applied effect to edit its controls. Use the eye to bypass the effect, the options menu to manage it, or swipe right on the header to remove it. Start at the left edge in portrait to go back.
- Duplicate a layer above its source at the same timeline position. Drag the layer panel up and add markers from playback controls.
- Preview text drafts on the canvas before applying them. Sample the visible composition with Color Selector in Chroma Key.
- Choose a shape, edit its solid or gradient fill, and adjust the border and shadow. The brightness and fill opacity controls support keyframes.
- Choose Video or Project (.ice), edit the name and select a destination before exporting. Open Advanced for codec and bitrate controls.
- Choose **Export shared** for a portable .ice file. BLACK ICE supplies the same public code, `BLACK-ICE-SHARE`, for everyone. Choose **Open shared project** to open it. Earlier versions supporting encrypted .ice files can enter the code manually, including both hyphens.
- Shared projects include all Project Media, including unused files. Anyone with a copy can open them. Choose **Private export** for confidential projects. Existing private files still require their original passphrases.

## Playback

The editor now attempts to resume at the stalled position if playback starts and then silently stops advancing. Pausing, seeking or leaving the player ends the recovery timer.

## Qualification

[Run #632](https://github.com/uran39281-bit/bc-1/actions/runs/52030542483) tested [3ff70fd](https://github.com/uran39281-bit/bc-1/commit/3ff70fd2dd132d1e80cc20a0be89d47a54fba96d) as `com.blackice.bc1.part2` with a temporary certificate.

| Check on the earlier Part 2 package | Result |
| --- | --- |
| JVM | 769 passed, 0 failures, 0 skipped |
| Lint | 0 errors, 174 warnings |
| Android emulators | 244 unique tests passed, 0 failures, 0 skipped. The 84 editor checks overlap. |
| UI captures | 99 verified |
| Playback and decoded exports | 455 of 455 passed, including all 369 baseline cases and 86 additions |
| [Release gate](https://github.com/uran39281-bit/bc-1/actions/runs/52030542483/job/160892300277) | Blocked on permanent signing |

The separately signed test APK for Candidate build 61 has SHA-256 `ba2ceaeed653cb12f476511f4e0031ff988693b2f68da1fb8672660074e8a1ad`. It shares the [Candidate certificate](../tools/candidate-cert.sha256) with build 51. It was repackaged from the earlier Part 2 build. The table above does not qualify it or a new build from this branch.

Before publishing, verify the exact signed Candidate and its test companion against the reviewed commit. Run the full Android and media suites on those bytes, verify project transfers and upgrades, and record single-tap preview timing, physical phone and DeX results. Keep the APK private until all gates pass.
