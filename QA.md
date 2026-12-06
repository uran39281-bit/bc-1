# BLACK ICE 1.5.9 · build 53

**Automated qualification passed. This is an isolated test installation.**

- Source commit: `51cb04015448034d6bc949772ab1a19d3d7dd603`
- [Exact successful workflow](https://github.com/uran39281-bit/bc-1/actions/runs/47690357187)
- JVM tests: 314; failures: 0; errors: 0; skipped: 0.
- Android API 35 emulator tests: 137 against the same-source Preview package. The isolated candidate is assembled separately; it has not itself been installed in the emulator.
- Android lint: 0 errors, 120 warnings.
- The existing independent FFmpeg/FFprobe export checks passed in the device job.
- APK package/version/label, signature and 16 KiB ZIP alignment were verified before publication.
- Actual application screenshots are included in `screenshots/`.

## Installation and limitations

`com.blackice.bc1.candidate` installs alongside existing BLACK ICE Preview releases and leaves their projects intact. It is signed with this build's development certificate, not the original retained Preview key. To test an existing project, export its project/media bundle from Preview and import a copy here. This test build does not automatically read another package's private storage.

Physical Samsung phones, tablets, Samsung DeX, external keyboards/mice and battery/thermal performance have not been tested. Emulator geometry checks cover phone portrait, larger text, landscape, tablet and desktop window sizes. OS-reserved key combinations may be intercepted before the app receives them; extra mouse buttons depend on Android reporting them.

Shape reordering retains the existing text/shape/image overlay stack. Video/main/audio stacks remain separate; expand mixed video/overlay groups before moving an individual overlay.

APK SHA-256: `a2d0bb471b4d1543b7b0cc55545f54aa97df9c96c5358c030e1c2e047ce544d3`

Certificate SHA-256: `7af23bf1483ed59b3d8770dd40756dcc98bc595602eb6dbd7aa637c65a28c44c`
