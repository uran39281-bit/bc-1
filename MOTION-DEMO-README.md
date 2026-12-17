# BLACK ICE Title Demo

A small native motion-graphics exercise inside the BLACK ICE Android codebase.

1. Type a title. The preview updates immediately.
2. Choose **Fade** or **Slide**.
3. Press **Play** to watch the three-second animation. Press **Stop** to stop it.

The screen remembers the title and animation choice. It opens directly to these controls. This first step focuses on editing and playing one title; the full editor and export workflow are not part of this screen.

## Installation

The APK is **BLACK-ICE-Title-Demo.apk**, version **1.5.14-motion-demo.3**, code **60**. It updates the earlier Simple Demo using the same package, **com.blackice.bc1.motiondemo.simple**, and signing key. Regular BLACK ICE remains a separate installation. Existing demo project files are retained.

The normal app variant continues to launch `HomeActivity`. Only the `bc1MotionDemo` variant enables `TitleDemoActivity` as its launcher.

## Development

The demo uses the native `EditProject`, `Motion`, and `OverlayPainter` code. There is no WebView. Preview playback uses an elapsed-time media clock so system UI animation settings do not skip the requested motion.

CI restores the dedicated demo key from `black-ice-simple-demo-debug-v2`. Its path is `.motion-demo-signing/simple-demo-debug.keystore` in the repository root. Keep this key for updates; do not commit it. Standard BLACK ICE signing is unchanged.

With the demo key available, run:

```bash
gradle -p BC-1 -Pbc1MotionDemo -Pbc1Lite testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
```

The native smoke suite checks the actual launch screen, live title edits, Fade/Slide switching, phone and wide layouts, state restoration, three-second playback, and native Canvas frames. It captures the phone and wide screens for visual review.
