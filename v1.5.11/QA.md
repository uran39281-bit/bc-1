# BLACK ICE v1.5.11 · build 55

**Automated-qualified Preview; physical-device validation pending.**

[Direct APK](https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.11-run48003456854/BLACK-ICE-v1.5.11-Preview-build55.apk) · [Complete signed qualification and upgrade evidence](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.11-run48003456854/QA.md) · [Release record](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.11-run48003456854/release.json) · [Changelog](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.11-run48003456854/CHANGELOG.md).

The exact published retained-key APK passed the following checks:

| Check | Result |
| --- | --- |
| JVM tests | 328 passed; zero failures, errors or skipped tests |
| Android lint | 0 errors; 132 warnings |
| Full Android suite | 149 passed on API 35 emulation |
| Overlapping native preflight | 44 passed, before a separate fresh full-suite project store |
| Separate focused phone check | One passed, with independent evidence and a verified data reset before preflight |
| Independent exported-media checks | 33 passed; reverse-audio direction passed |
| Retained-key upgrade | v1.5.10 build 54 → v1.5.11 build 55 passed without clearing app data |
| Real system picker | Android DocumentsUI multi-selection, cancellation, private copies and pool-only Done passed |
| Visual evidence | 42 source captures and 42 signed captures independently reviewed and hash-bound |
| Installed APK | Pulled from the emulator and matched to the exact published APK hash |

[Source build and regression](https://github.com/uran39281-bit/bc-1/actions/runs/48003456854) · [Signed regression and upgrade](https://github.com/uran39281-bit/bc-1/actions/runs/48004350721) · [Publication verification](https://github.com/uran39281-bit/bc-1/actions/runs/48013289391).

The upgrade retained the test project's media copies, effects and animation, transforms, shapes, timeline, work-clock total and customized workspace preferences. Native import checks include selection without project mutation, real device-file selection, confirmation into the media pool with no timeline insertion, duplicate URI returns, unreadable files, failed retry without clearing Redo, and in-process Activity recreation during confirmed copying.

[Source screenshots and geometry](https://github.com/uran39281-bit/bc-1/tree/test-apk/preview/v1.5.11-run48003456854/source-screenshots) and [signed-APK screenshots and geometry](https://github.com/uran39281-bit/bc-1/tree/test-apk/preview/v1.5.11-run48003456854/screenshots) come from different runs. [Source visual review](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.11-run48003456854/source-visual-review.json) and [signed visual review](https://github.com/uran39281-bit/bc-1/blob/test-apk/preview/v1.5.11-run48003456854/signed-visual-review.json) bind every required screenshot to its actual artifact and APK. Both sets include the retained catalog/workspace matrix, new phone and import layouts, startup patch notes and actual DocumentsUI. UI Guardian recorded zero scoped geometry issues in the required matrix. The picker and live-window-resize records also bind the exact accepted PNG to consecutive presented-frame checks: two visible selected indicators and the resized header, Inspector, preview spans and letterbox boundaries.

Development foundation: published v1.5.10 commit `70d30faa20deb9d11770ee5a8a40dd7a81df2b6f`, continuing the original v1.5.9 foundation. Qualified source: [`3ead4b5d9c0bb4ecf718e6a9d886266d7587214f`](https://github.com/uran39281-bit/bc-1/tree/3ead4b5d9c0bb4ecf718e6a9d886266d7587214f/BC-1). Earlier failed attempts are not qualification evidence. Corrections addressed native event timing, MediaStore cleanup, screenshot pixels lagging behind accessibility/layout state, overlapping controls in short landscape previews, and baseline-clipped Add Media categories. The interrupted-input test observes a real PAUSED → STOPPED → RESUMED background/return cycle, including the same Activity identity and preserved next-tap, project and history assertions. The linked final runs repeat the complete checks after those corrections.

## Installation and limits

The package is `com.blackice.bc1.preview`, version 1.5.11, code 55, signed with the retained Preview certificate. Install through Android's Update flow to retain that app's private projects. Candidate, debug and Integration installations use separate packages and storage; transfer their projects using the existing project/media bundle export/import feature.

All display/input evidence is emulator evidence. Physical Android phones/tablets, Samsung DeX, external keyboards/mice, OEM-specific file providers, battery, thermal behavior and sustained physical-device performance remain untested. Activity-recreation import continuation is limited to the running process and does not resume copying after process death. Existing media-pool/browser limits, supported codecs and the unrelated enlarged-font desktop work-clock limitation remain documented in the changelog.

APK SHA-256: `66adb3ed613d0748f5fb45c84bf6bcc81f4c79b735bade7e43fe031ab7a47e20`

Certificate SHA-256: `3c578586198b9ebadd9496d38e25851ec0e90d918684dc4994e03d1d7f29a29d`
