# BLACK ICE v1.5.13 · build 57

**Automated qualification passed for the exact retained-key APK. Physical-device validation remains pending.**

Foundation: verified v1.5.12 Guardian repair commit `f455c66f374001e07c39206fd7c4ea305e636af8`. Qualified source: `d7a44eb6b827492f287e33530f45be06551ac41e`.

- [Source build and regression](https://github.com/uran39281-bit/bc-1/actions/runs/49065033320).
- [Final signed-package regression and upgrade](https://github.com/uran39281-bit/bc-1/actions/runs/49065516212).
- [Publication verification](https://github.com/uran39281-bit/bc-1/actions/runs/49070705441).
- 334 JVM tests; zero failures/errors/skips; lint 0 errors and 132 warnings.
- One focused Guardian check, two focused UI regressions, one focused phone check, 54 preflight tests and 157 full-suite Android tests on the final signed application in an API 35 emulator; each phase has its own evidence and a verified app-data reset before the next phase.
- Actual installed APK bytes were pulled back from the emulator and matched to the published SHA-256.
- Independent FFmpeg/FFprobe checks validate exported video/audio from the same signed suite.
- Retained-key v1.5.12 Guardian build 56 → v1.5.13 build 57 install-r upgrade passed with a saved project and media; no data clearing during the upgrade test. The prior APK is pinned to signed run 48920602394, artifact 16595807024, SHA-256 `3366e5b07b5b90ba3f770cac2aa4a2c0de75de71e07f7089ab5eab012211dc7d`; both installed versions were pulled back and matched to their exact input APKs.
- Real Android DocumentsUI selected two PNGs through native accessibility/input events, returned them to the import draft, preserved that draft on system Back, and added two project-pool copies only after Done; the timeline remained empty.
- [Original source captures and geometry](source-screenshots/) from source run 49065033320, artifact 16657830004; [source visual review and exact image hashes](source-visual-review.json).
- [Exact signed-APK captures and geometry](screenshots/) from qualifier run 49065516212, artifact 16657284050; [signed visual review and exact image hashes](signed-visual-review.json).
- Both sets are actual native emulator captures. Their separately reviewed hashes are checked against their respective published files; timestamps and frames can differ between runs. Neither set represents physical-device testing.

The original main Preview package is `com.blackice.bc1.preview` and uses the retained certificate. Installation updates that app.
The separately installed v1.5.9 Candidate package owns separate private storage; transfer its projects using the existing project/media bundle export/import feature. Do not uninstall the only copy of a project.

Physical Samsung phones, tablets, Samsung DeX, external input hardware, battery and thermal testing have not been performed. Emulator dimensions and simulated input are documented as emulator evidence. This release is not claimed fully physically qualified.

APK SHA-256: `e3a34a1ead3a7929eacd4507f8ffffd45c1fb26284f0f74309845a4b1fbd943b`

Certificate SHA-256: `3c578586198b9ebadd9496d38e25851ec0e90d918684dc4994e03d1d7f29a29d`
