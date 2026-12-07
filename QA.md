# BLACK ICE v1.5.10 · build 54

**Automated qualification passed for the exact retained-key APK. Physical-device validation remains pending.**

Foundation: v1.5.9 commit `51cb04015448034d6bc949772ab1a19d3d7dd603`. Qualified source: `1a0ad81da1f0e695bac172592e9a0cd94648d578`.

- [Source build and regression](https://github.com/uran39281-bit/bc-1/actions/runs/47719263245).
- [Final signed-package regression and upgrade](https://github.com/uran39281-bit/bc-1/actions/runs/47719824331).
- [Publication verification](https://github.com/uran39281-bit/bc-1/actions/runs/47726829974).
- 324 JVM tests; zero failures/errors/skips; lint 0 errors and 129 warnings.
- 142 Android tests plus 37 preflight tests on the final signed application in an API 35 emulator.
- Actual installed APK bytes were pulled back from the emulator and matched to the published SHA-256.
- Independent FFmpeg/FFprobe checks validate exported video/audio from the same signed suite.
- Retained-key v1.5.6 build 50 → v1.5.10 build 54 install-r upgrade passed with a saved project and media; no data clearing during the upgrade test.
- [Original source captures and geometry](source-screenshots/) from source run 47719263245, artifact 16019420158; [source visual review and exact image hashes](source-visual-review.json).
- [Exact signed-APK captures and geometry](screenshots/) from qualifier run 47719824331, artifact 16019343047; [signed visual review and exact image hashes](signed-visual-review.json).
- Both sets are actual native emulator captures. Their separately reviewed hashes are checked against their respective published files; timestamps and frames can differ between runs. Neither set represents physical-device testing.

The original main Preview package is `com.blackice.bc1.preview` and uses the retained certificate. Installation updates that app.
The separately installed v1.5.9 Candidate package owns separate private storage; transfer its projects using the existing project/media bundle export/import feature. Do not uninstall the only copy of a project.

Physical Samsung phones, tablets, Samsung DeX, external input hardware, battery and thermal testing have not been performed. Emulator dimensions and simulated input are documented as emulator evidence. This release is not claimed fully physically qualified.

APK SHA-256: `be52ad3790d3f92e654077780c48174b579ad60f0f846eae4507a6f018c86b11`

Certificate SHA-256: `3c578586198b9ebadd9496d38e25851ec0e90d918684dc4994e03d1d7f29a29d`
