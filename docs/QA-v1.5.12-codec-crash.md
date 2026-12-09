# Signed run 48409118680 native crash diagnosis

## Recommendation

Proceed with the corrected-search build and rerun the unchanged strict API 35 qualification gates. Do not alter the inspector test or add an unrelated application workaround on this evidence. Preserve this failed run; it did not complete preflight or the full native suite. If the same native signature recurs, isolate a cancellation reproduction and evaluate a verified compatible platform-image revision before redesigning application lifecycle behavior.

## Observed failure

At **2026-12-09 21:42:59.582 UTC**, process `com.blackice.bc1.preview` (PID 6420) received **SIGSEGV / SEGV_MAPERR, address 0x0**, on `CodecLooper` (TID 13327). The tombstone identifies a null-pointer dereference in the Android system library `/system/lib64/libsfplugin_ccodec.so`, beginning at `HGraphicBufferSourceWrapper::onInputBufferEmptied()+4`, followed by `CCodecBufferChannel::feedInputBufferIfAvailableInternal`, `onWorkDone`, and `CCodec::onMessageReceived`.

The affected component was `c2.android.avc.encoder`, created at 21:42:55.514. Media3 logged release of Transformer `8aeb9c5` at 21:42:59.557; Surface logged buffers freed while dequeued at 21:42:59.568 and an unknown buffer at 21:42:59.572, immediately before the crash. The frame stack contains no Java exception. No OOM or low-memory kill accompanies this event; the nearest app GC reported roughly 49% free heap.

Preflight began 40 of its 48 tests: **38 passed, one failed the separately diagnosed search-field assertion, and test 40 was interrupted**. The interrupted test was `InspectorControlsTest.wideMenusUseCompactRowsAndScrollableGraphs`. Its completion was never reported. Artifact collection stopped during screenshot pulling, so absent inspector screenshots cannot identify the exact UI step reached.

## Application and platform findings

`EditorActivity` warms playback proxies in the background and cancels stale ones after edits. Its application path is `scheduleWarm()` → `PreviewProxy.cancel()` → Media3 `Transformer.cancel()`. These calls run on the application thread. No double release or application-owned encoder input surface was found. Media3 documents cancellation on its application thread: [Transformer API](https://developer.android.com/reference/androidx/media3/transformer/Transformer#cancel()).

The [Android 15 r1 CCodec source](https://android.googlesource.com/platform/frameworks/av/+/refs/tags/android-15.0.0_r1/media/codec2/sfplugin/CCodec.cpp) clears `mNode` during input-surface disconnection while its corresponding emptied-buffer callback dereferences that member without synchronization or a null guard. A [newer AOSP implementation](https://android.googlesource.com/platform/frameworks/av/+/3e28e52ef3d62a8f9c037d810856b8504ffd0554/media/codec2/sfplugin/CCodec.cpp) protects the member with a mutex and checks for null. This matches the observed native lifetime-race signature. The exact emulator binary was not independently mapped to that source revision, so this is a strongly supported diagnosis rather than a claim that a particular SDK package update is proven to fix it.

## Emulator-image decision

The crashed fingerprint is `google/sdk_gphone64_x86_64/emu64xa:15/AE3A.240806.043/12960925:userdebug/dev-keys`.

Both source and signed workflows retain `api-level: 35`, `target: google_apis`, and `arch: x86_64`. They use `reactivecircus/android-emulator-runner@v2`, with no explicit old system-image revision pin or AVD/image cache. The signed setup log confirms stable-channel installation of `system-images;android-35;google_apis;x86_64` and creation of a fresh AVD. Google's [official stable system-image feed](https://dl.google.com/android/repository/sys-img/google_apis/sys-img2-3.xml), checked during this diagnosis, advertises **revision 9** for that package. This check did not establish a newer available image carrying the AOSP repair. Updating only the emulator host binary would not itself replace the guest system library. Changing API level would change coverage; neither is justified as the immediate response.

## Limits and retained evidence

Repeated emulator audio-sink I/O errors and slow software-rendered frames appear nearby. They are recorded as environment limitations, without attributing the crash to them. A native system crash can also occur on an affected physical Android build; this evidence does not establish device-wide safety or certify real Samsung/DeX behavior. A clean later run must retain the original failure provenance.

The companion JSON records artifact/source/APK identities, complete log hashes, selected raw crash lines, and the primary-source URLs. No app, test, or workflow files were edited for this diagnosis.
