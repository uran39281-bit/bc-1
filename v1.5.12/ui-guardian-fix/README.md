# BLACK ICE v1.5.12 — UI Guardian repair

This repair addresses the two distinct warnings in the supplied 384 × 832 dp, font-scale 1.0 report. The repeated report describes the same two controls.

## Changes

| Reported warning | Actual control | Repair |
| --- | --- | --- |
| Editor inspector: small touch target | Effects inspector Back button, tagged `effects-back` | Give this native button a minimum 48 dp phone target. Its existing action and focus behavior are retained. |
| Effect catalog: possible vertical text clipping | Decorative ellipsis inside the native effect preview-mode selector | Measure the badge at its natural text height, with an 18 dp minimum, instead of forcing an 18 dp height. The selector remains a 48 × 48 dp native control. |

The production changes are in `InspectorStyle.java` and `EffectCatalogPanel.java`. UI Guardian's detection rules are unchanged.

## Targeted native regression

`UiGuardianPhoneRegressionTest` exercises the real editor at 384 × 832 dp with font scales 1.0 and 1.3. It checks the complete touch target and glyph layout, scans both real controls with UI Guardian, taps the lower edge of Back, changes and restores a preview mode, verifies accessibility semantics, and checks that the project and undo/redo histories remain unchanged.

The focused test supplements the existing UI, phone, preflight, full instrumentation, presentation, and independent export gates. Its four additional phone captures are reviewed separately from the existing 77 required full-suite captures.

## Build and identity

- Source commit: `ac78aefb7399f160105608f7490f14b0424a6659`.
- Source workflow: <https://github.com/uran39281-bit/bc-1/actions/runs/48920036657>.
- Signed qualification commit: `b10ec89cc888d7570fd0f4a96ac5f49fc6fe661e`.
- Signed qualification workflow: <https://github.com/uran39281-bit/bc-1/actions/runs/48920602394>.
- Package: `com.blackice.bc1.preview`.
- Version name/code: `1.5.12` / `56`.
- Delivery filename: `BLACK-ICE-v1.5.12-UI-Guardian-Fix.apk`.
- Delivery SHA-256: `3366e5b07b5b90ba3f770cac2aa4a2c0de75de71e07f7089ab5eab012211dc7d`.
- Signing certificate SHA-256: `3c578586198b9ebadd9496d38e25851ec0e90d918684dc4994e03d1d7f29a29d` (the retained Preview certificate).
- Included native architectures: ARM64 and x86_64.

Compilation, 334 JVM tests, and APK signature/alignment verification passed. Lint reported zero errors and 130 warnings. The signed APK's non-signature payload entries match the exact source-build artifact.

## Qualification status

**PASS:** Both source and retained-key signed qualification workflows completed successfully. Each ran 152 full-suite Android tests, 48 preflight tests, the existing focused UI/phone gates, and the new focused Guardian regression. The exact final signed APK passed the saved-project upgrade fixture and matches the delivery file byte for byte.

All 77 required original full-suite screenshots were individually reviewed for each run, plus four additional Guardian phone captures per run. No new visible blocker was found within this repair scope. Known inherited header/title/work-clock truncation and partial scroll-boundary content remain documented in the image-specific records.

Evidence: [source visual review](source-visual-review.json), [signed visual review](signed-visual-review.json), [Guardian phone review](guardian-phone-review.json), and [validation record](validation.json).

The native environment is an Android API 35 x86_64 emulator. Physical Samsung devices and Samsung DeX are not tested by these runs. The existing automated upgrade scenario starts at v1.5.11 (55); it must not be described as a physical-device or v1.5.12-to-repair installation test.

This isolated repair branch does not replace the original release record or publish a new numbered release.
