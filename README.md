# BLACK ICE v1.5.16 (build 60) · Part 1 test build

[Download the Android APK](BLACK-ICE-Part1-v1.5.16-60.apk) · [Source](https://github.com/uran39281-bit/bc-1/tree/593b430eb4d9f3445b66e316faacccdd7be9a245/BC-1) · [Patch notes](https://github.com/uran39281-bit/bc-1/blob/593b430eb4d9f3445b66e316faacccdd7be9a245/docs/CHANGELOG-v1.5.16-PART1.md) · [Build and test results](https://github.com/uran39281-bit/bc-1/actions/runs/51220491453)

**BLACK ICE 60** is a debug-signed preview for Android 8.0 or newer on ARM64 or x86-64. It installs separately as `com.blackice.bc1.preview60`. Keep your current app. To move a project, export an encrypted `.ice` bundle including media, then use **Import project** in BLACK ICE 60. Check the imported edit before removing the original.

## Test results

GitHub Actions run #554 built this APK and passed 698 JVM tests. The Android editor, device and preflight checks passed. In the combined media suite, 356 of 368 cases passed. Twelve playback captures were inconclusive, which prevented their export comparisons. GitHub skipped final release qualification. Physical Samsung and DeX compatibility remains unverified for this build.

## File verification

- APK SHA-256 `2c02ec5dc87564fa8e5abc8b18f0ad8646e76c6e8eabcc827b74ca1ad5ecd541`
- Debug signing certificate SHA-256 `741e3891f654d9b29d78818f8f12634410454c886f4fd71d517456dfa6aba8ce`
- APK size 72,366,120 bytes
- Source commit `593b430eb4d9f3445b66e316faacccdd7be9a245`
