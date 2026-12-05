# BLACK ICE 1.6.0 qualification

**Status: implementation complete; automated build and device qualification pending.**

Version: 1.6.0 (51). Source begins at the published 1.5.6 main branch (`6dd0fc29580f5ce381acecd3b61ef01edf6f8100`).

## Required evidence

The existing `BC-1 Android build and GPU checks` workflow compiles the normal Preview identity, runs JVM tests and Android lint, and builds the application and instrumentation APKs. The API 35 emulator run executes new catalog, input, layer ordering, startup and patch-notes tests as well as the existing project, preview, effects and export regression suite. Exported media is independently decoded with FFmpeg/FFprobe.

The new catalog check measures two-column card geometry, text containment, preview/name centering, exact 10% panel expansion, preserved right-panel/timeline dimensions and preview aspect across phone portrait, larger text, phone landscape, tablet, desktop and compact desktop layouts. Screenshots are captured from the actual app.

## Release limitations

- No physical-device or Samsung DeX hardware testing has been performed in this session.
- Android/Samsung shortcuts reserved by the operating system may not reach the app. Extra mouse buttons are available only when the device reports them.
- Shape reordering is within the existing compatible text/shape/image stack; cross-stack video/overlay composition is unchanged.
- The original retained Preview private signing key has not been located. The `.candidate` APK is an isolated test installation and preserves the installed Preview app and its data. Existing projects must be copied through project-bundle export/import to test them there.
- Automated layout checks cover the stated scenarios and measurable geometry. They do not certify every possible device/window combination or automatically rewrite arbitrary UI at runtime.

This record must be updated with the exact workflow run, source commit, test outcomes and APK hash before treating the candidate as qualified.
