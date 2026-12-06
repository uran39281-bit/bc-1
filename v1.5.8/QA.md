# Black Ice Editor Preview 1.5.8 — build 51

**Status: versioned development candidate; signed APK not yet published.**

This is the previously tested UI Guardian foundation, renumbered from the proposed 1.6.0 overhaul. The separate BLACK ICE 1.6.0 branch is unchanged.

## Version identity

- Android versionName: 1.5.8
- Android versionCode: 51 (stable Preview 1.5.6 is build 50)
- Preview package: com.blackice.bc1.preview (unchanged)
- Development PR: [#35](https://github.com/uran39281-bit/bc-1/pull/35)
- Qualified precursor source: [c777f7acc8f41016bc0fb8aee88b2fd490163e44](https://github.com/uran39281-bit/bc-1/commit/c777f7acc8f41016bc0fb8aee88b2fd490163e44)
- Precursor CI: [46659420063](https://github.com/uran39281-bit/bc-1/actions/runs/46659420063), build and Android/GPU jobs successful. That APK reported version 1.5.6, not 1.5.8.

## Scope

- Shared Black Ice palette and surface treatment, centered standard actions and single transform selection indicator.
- Direct Settings modal; legacy routes restored, previous workspace retained, modal scroll retained.
- Remove workspace version overlay (version remains in Settings).
- Improve effect catalog search spacing, scroll boundaries and preview sizing.
- Improve device media browser spacing and mobile modal density.
- Bounded debug UI Guardian diagnostics for overlapping siblings, tight action gaps, small touch targets and potential vertical clipping; shareable redacted reports.
- Existing effect previews and circular playback control retained.

## Release gates

- Fresh build, unit/lint and Android/GPU checks for the exact 1.5.8 commit.
- Retained signer, package/version, integrity and upgrade checks before publishing a signed Preview APK.
- Physical Samsung/DeX verification remains outstanding.
- Full unified media browser, advanced auto-repair and AI/screenshot regression analysis remain deferred.
- The separate 1.6.0 development branch also currently uses versionCode 51. Its future release must use a higher versionCode than 1.5.8.

Do not uninstall an existing stable Preview to install a CI debug candidate. The stable signed release remains [1.5.6](../v1.5.6/QA.md).
