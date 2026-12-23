# BLACK ICE v1.5.16 — Part 1 (build 60)

This preview carries forward the [Part 1 editor changes](CHANGELOG-v1.5.15-PART1.md) from build 59. It updates the Android version, launcher, patch notes and package checks. No Part 2 features are included.

## Installation

Open **BLACK ICE 60** (package `com.blackice.bc1.preview60`). It installs separately from BLACK ICE 59 and BLACK ICE Sync so that a changed development signing key does not require uninstalling either app. Projects stay in their original app. To move a project, export an encrypted `.ice` bundle from that app, then choose **Import project** in BLACK ICE 60. Keep the originals until the imported project has been checked.

## Export audio

The existing ICE Lite sync check compares the exported audio with the edit timeline. It verifies a timing correction before keeping it and flags uncertain positions for review. The compatibility export path remains review-only. This version change does not alter the editor engine or project format.
