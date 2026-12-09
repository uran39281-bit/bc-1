# BLACK ICE v1.5.12 · build 56

**Automated qualification passed for the exact retained-key APK. Physical-device validation remains pending.**

Foundation: published v1.5.11 development commit `515c6e6e339e0fc8fc5f3122a9cf931fcf753d64`. Qualified source: `ddd8b23ba6834dff0064571f4e74b5f8b1e810f0`.

- [Source build and regression](https://github.com/uran39281-bit/bc-1/actions/runs/48414686127).
- [Final signed-package regression and upgrade](https://github.com/uran39281-bit/bc-1/actions/runs/48415884881).
- [Publication verification](https://github.com/uran39281-bit/bc-1/actions/runs/48428528159).
- 334 JVM tests; zero failures/errors/skips; lint 0 errors and 130 warnings.
- Two separate focused UI regressions, one focused phone check, 48 preflight tests and 151 full-suite Android tests on the final signed application in an API 35 emulator; each phase has its own evidence and a verified app-data reset before the next phase.
- Actual installed APK bytes were pulled back from the emulator and matched to the published SHA-256.
- Independent FFmpeg/FFprobe checks validate exported video/audio from the same signed suite.
- Retained-key v1.5.11 build 55 → v1.5.12 build 56 install-r upgrade passed with a saved project and media; no data clearing during the upgrade test.
- Real Android DocumentsUI selected two PNGs through native accessibility/input events, returned them to the import draft, preserved that draft on system Back, and added two project-pool copies only after Done; the timeline remained empty.
- [Original source captures and geometry](source-screenshots/) from source run 48414686127, artifact 16345097901; [source visual review and exact image hashes](source-visual-review.json).
- [Exact signed-APK captures and geometry](screenshots/) from qualifier run 48415884881, artifact 16345356156; [signed visual review and exact image hashes](signed-visual-review.json).
- Both sets are actual native emulator captures. Their separately reviewed hashes are checked against their respective published files; timestamps and frames can differ between runs. Neither set represents physical-device testing.

The original main Preview package is `com.blackice.bc1.preview` and uses the retained certificate. Installation updates that app.
The separately installed v1.5.9 Candidate package owns separate private storage; transfer its projects using the existing project/media bundle export/import feature. Do not uninstall the only copy of a project.

Physical Samsung phones, tablets, Samsung DeX, external input hardware, battery and thermal testing have not been performed. Emulator dimensions and simulated input are documented as emulator evidence. This release is not claimed fully physically qualified.

APK SHA-256: `66cdbbb143fb25e8c20eb70b0cade4cd2c23f4e532b4157e730d8aa803b3cb53`

Certificate SHA-256: `3c578586198b9ebadd9496d38e25851ec0e90d918684dc4994e03d1d7f29a29d`
