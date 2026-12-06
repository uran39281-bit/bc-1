"""Publish a traceable, isolated test APK only after build and device jobs have succeeded."""
import hashlib
import json
import os
import pathlib
import re


def verified_certificate_sha256(signature):
    """Read pinned apksigner --verbose --print-certs output after verification succeeds."""
    lines = signature.splitlines()
    if lines.count("Verifies") != 1 or "DOES NOT VERIFY" in lines:
        raise ValueError("Expected successful verbose apksigner verification")
    counts = [line for line in lines if line.startswith("Number of signers:")]
    if counts != ["Number of signers: 1"]:
        raise ValueError(f"Expected exactly one APK signer; received {counts!r}")
    # Keep the ordinary AOSP signer format strict. Public-key and source-stamp
    # digests are not APK certificate identities; rotated/multiple signers fail closed.
    certificates = [line for line in lines if line.startswith("Signer ")
                    and " certificate SHA-256 digest:" in line]
    match = re.fullmatch(r"Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})",
                         certificates[0]) if len(certificates) == 1 else None
    if match is None:
        raise ValueError(f"Expected one signer #1 SHA-256 certificate; received {certificates!r}")
    return match.group(1)


output = pathlib.Path("publish")
apk = output / "BLACK-ICE-v1.5.9-Test-build53.apk"
metadata = (output / "APK-METADATA.txt").read_text()
assert re.search(r"^package: name='com\.blackice\.bc1\.candidate' versionCode='53' versionName='1\.5\.9'\s", metadata)
assert "application-label:'BLACK ICE'" in metadata
signature = (output / "SIGNATURE.txt").read_text()
certificate_sha256 = verified_certificate_sha256(signature)
build = json.loads(pathlib.Path("qualification/build/qualification.json").read_text())
assert build["tests"] > 0 and build["failures"] == build["errors"] == build["lint_errors"] == 0
device = pathlib.Path("qualification/device/instrumentation.txt").read_text()
passed = re.findall(r"^OK \(([0-9]+) tests?\)", device, re.M)
assert len(passed) == 1 and int(passed[0]) > 0
assert not re.search(r"FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed", device)
screenshots = pathlib.Path("qualification/device/qa")
required_screenshots = ["v160-catalog-" + size + ".png" for size in ["phone", "phone-large-text", "landscape", "tablet", "desktop", "compact-desktop"]]
required_screenshots += ["v160-input-" + size + "-" + control + ".png" for size in ["phone", "wide"] for control in ["keyboard", "mouse"]]
required_screenshots += ["v160-patch-notes.png", "v160-layer-order-controls.png", "v160-phone-layer-order.png", "v160-wide-layer-order.png"]
required_screenshots += ["v10-phone-9x16.png", "v10-wide-16x9.png", "v155-phone-standard.png"]
assert all((screenshots / name).is_file() for name in required_screenshots), "Required actual-app screenshots are missing"
digest = hashlib.file_digest(apk.open("rb"), "sha256").hexdigest()
record = {
    "version": "1.5.9", "version_code": 53, "package": "com.blackice.bc1.candidate",
    "source_commit": os.environ["SOURCE_SHA"], "workflow_run": int(os.environ["RUN_ID"]),
    "workflow_url": f"https://github.com/{os.environ['SOURCE_REPO']}/actions/runs/{os.environ['RUN_ID']}",
    "apk_sha256": digest, "certificate_sha256": certificate_sha256, "jvm": build,
    "android_tests": int(passed[0]), "android_package_under_test": "com.blackice.bc1.preview",
    "candidate_installed_in_emulator": False, "physical_device_tested": False,
    "screenshots": required_screenshots, "retained_preview_upgrade": False,
}
(output / "release.json").write_text(json.dumps(record, indent=2) + "\n")
(output / "SHA256SUMS.txt").write_text(f"{digest}  {apk.name}\n")
(output / "QA.md").write_text(f"""# BLACK ICE 1.5.9 · build 53

**Automated qualification passed. This is an isolated test installation.**

- Source commit: `{record['source_commit']}`
- [Exact successful workflow]({record['workflow_url']})
- JVM tests: {build['tests']}; failures: {build['failures']}; errors: {build['errors']}; skipped: {build['skipped']}.
- Android API 35 emulator tests: {record['android_tests']} against the same-source Preview package. The isolated candidate is assembled separately; it has not itself been installed in the emulator.
- Android lint: {build['lint_errors']} errors, {build['lint_warnings']} warnings.
- The existing independent FFmpeg/FFprobe export checks passed in the device job.
- APK package/version/label, signature and 16 KiB ZIP alignment were verified before publication.
- Actual application screenshots are included in `screenshots/`.

## Installation and limitations

`com.blackice.bc1.candidate` installs alongside existing BLACK ICE Preview releases and leaves their projects intact. It is signed with this build's development certificate, not the original retained Preview key. To test an existing project, export its project/media bundle from Preview and import a copy here. This test build does not automatically read another package's private storage.

Physical Samsung phones, tablets, Samsung DeX, external keyboards/mice and battery/thermal performance have not been tested. Emulator geometry checks cover phone portrait, larger text, landscape, tablet and desktop window sizes. OS-reserved key combinations may be intercepted before the app receives them; extra mouse buttons depend on Android reporting them.

Shape reordering retains the existing text/shape/image overlay stack. Video/main/audio stacks remain separate; expand mixed video/overlay groups before moving an individual overlay.

APK SHA-256: `{digest}`

Certificate SHA-256: `{certificate_sha256}`
""")
print(json.dumps(record, indent=2))
