# BLACK ICE v1.5.11 · build 55

**Automated qualification passed for the exact retained-key APK. Physical-device validation remains pending.**

Foundation: published v1.5.10 development commit `70d30faa20deb9d11770ee5a8a40dd7a81df2b6f`. Qualified source: `3ead4b5d9c0bb4ecf718e6a9d886266d7587214f`.

- [Source build and regression](https://github.com/uran39281-bit/bc-1/actions/runs/48003456854).
- [Final signed-package regression and upgrade](https://github.com/uran39281-bit/bc-1/actions/runs/48004350721).
- [Publication verification](https://github.com/uran39281-bit/bc-1/actions/runs/48013289391).
- 328 JVM tests; zero failures/errors/skips; lint 0 errors and 132 warnings.
- One separate focused phone check, 44 preflight tests and 149 full-suite Android tests on the final signed application in an API 35 emulator; each phase has its own evidence and a verified app-data reset before the next phase.
- Actual installed APK bytes were pulled back from the emulator and matched to the published SHA-256.
- Independent FFmpeg/FFprobe checks validate exported video/audio from the same signed suite.
- Retained-key v1.5.10 build 54 → v1.5.11 build 55 install-r upgrade passed with a saved project and media; no data clearing during the upgrade test.
- Real Android DocumentsUI selected two PNGs through native accessibility/input events, returned them to the import draft, preserved that draft on system Back, and added two project-pool copies only after Done; the timeline remained empty.
- [Original source captures and geometry](source-screenshots/) from source run 48003456854, artifact 16145686164; [source visual review and exact image hashes](source-visual-review.json).
- [Exact signed-APK captures and geometry](screenshots/) from qualifier run 48004350721, artifact 16145956830; [signed visual review and exact image hashes](signed-visual-review.json).
- Both sets are actual native emulator captures. Their separately reviewed hashes are checked against their respective published files; timestamps and frames can differ between runs. Neither set represents physical-device testing.

The original main Preview package is `com.blackice.bc1.preview` and uses the retained certificate. Installation updates that app.
The separately installed v1.5.9 Candidate package owns separate private storage; transfer its projects using the existing project/media bundle export/import feature. Do not uninstall the only copy of a project.

Physical Samsung phones, tablets, Samsung DeX, external input hardware, battery and thermal testing have not been performed. Emulator dimensions and simulated input are documented as emulator evidence. This release is not claimed fully physically qualified.

APK SHA-256: `66adb3ed613d0748f5fb45c84bf6bcc81f4c79b735bade7e43fe031ab7a47e20`

Certificate SHA-256: `3c578586198b9ebadd9496d38e25851ec0e90d918684dc4994e03d1d7f29a29d`
