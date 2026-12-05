# BLACK ICE 1.6.0 · build 51

**Automated qualification passed. This is an isolated test installation.**

- Source commit: `9f60cfbcb720ae3c28e648947171ffb8f7a4c3b1`
- [Exact successful workflow](https://github.com/uran39281-bit/bc-1/actions/runs/47495307372)
- JVM tests: 310; failures: 0; errors: 0; skipped: 0.
- Android API 35 emulator tests: 134 against the same-source Preview package. The isolated candidate is assembled separately; it has not itself been installed in the emulator.
- Android lint: 0 errors, 120 warnings.
- The existing independent FFmpeg/FFprobe export checks passed in the device job.
- APK package/version/label, signature and 16 KiB ZIP alignment were verified before publication.
- Actual application screenshots are included in `screenshots/`.

## Installation and limitations

`com.blackice.bc1.candidate` installs alongside existing BLACK ICE Preview releases and leaves their projects intact. It is signed with this build's development certificate, not the original retained Preview key. To test an existing project, export its project/media bundle from Preview and import a copy here. This test build does not automatically read another package's private storage.

Physical Samsung phones, tablets, Samsung DeX, external keyboards/mice and battery/thermal performance have not been tested. Emulator geometry checks cover phone portrait, larger text, landscape, tablet and desktop window sizes. OS-reserved key combinations may be intercepted before the app receives them; extra mouse buttons depend on Android reporting them.

Shape reordering retains the existing text/shape/image overlay stack. Video/main/audio stacks remain separate; expand mixed video/overlay groups before moving an individual overlay.

APK SHA-256: `4b04dbaeead585aa297626f4cb9e1d23ec8690bb917d705a13599e4f18f7e1b2`

Certificate SHA-256: `245e740b79a65740fdd2b5492f3a1c722ac0d526e57abd119916369453c89ad0`
