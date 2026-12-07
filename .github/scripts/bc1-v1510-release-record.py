"""Fail-closed evidence checks for BLACK ICE 1.5.10's retained-key release."""
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import sys

VERSION = "1.5.10"
CODE = 54
PACKAGE = "com.blackice.bc1.preview"
CERT = "3c578586198b9ebadd9496d38e25851ec0e90d918684dc4994e03d1d7f29a29d"
BASE = "51cb04015448034d6bc949772ab1a19d3d7dd603"
OUT = Path("publish")
FINAL = Path("BC-1/app/build/reports/androidTests")
APK = OUT / "BLACK-ICE-v1.5.10-Preview-build54.apk"


def read(path):
    return json.loads(Path(path).read_text())


def sha(path):
    with Path(path).open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def passed(path, minimum):
    text = Path(path).read_text()
    assert not re.search(r"FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed|Test run failed", text)
    counts = re.findall(r"^OK \(([0-9]+) tests?\)", text, re.M)
    assert len(counts) == 1 and int(counts[0]) >= minimum, (path, counts)
    return int(counts[0])


def signature(path):
    text = Path(path).read_text()
    assert "Verifies" in text and "DOES NOT VERIFY" not in text
    assert re.findall(r"^Signer #[0-9]+ certificate SHA-256 digest: ([0-9a-f]+)$", text, re.M) == [CERT]


def matrix(directory=FINAL / "qa"):
    directory = Path(directory)
    required = {
        "desktop": {"desktop-default", "desktop-resized", "desktop-restored", "desktop-reset"},
        "matrix": {"phone-portrait", "phone-landscape", "tablet-large-font", "desktop-large-font",
                   "compact-desktop", "desktop-large-font-custom", "desktop-live-window-resize", "desktop-minimum-center"},
    }
    for name, configurations in required.items():
        report = read(directory / f"v1510-workspace-{name}-geometry.json")
        assert report["physical_device_tested"] is False
        observations = report["observations"]
        assert configurations <= {item["name"] for item in observations}
        assert all(item["guardian_issues"] == 0 for item in observations)
        assert all(item["package"] == PACKAGE and item["version_code"] == CODE for item in observations)
        for item in observations:
            assert (directory / f"v1510-workspace-{item['name']}.png").stat().st_size > 1000
    for name in ["phone", "phone-large-text", "landscape", "tablet", "desktop", "compact-desktop"]:
        assert (directory / f"v1510-catalog-{name}.png").stat().st_size > 1000
    print("Native catalog/workspace geometry and actual screenshots verified")


def prepare():
    release, test = read("v1.5.10/release.json"), read("v1.5.10/test-signature.json")
    provenance = read("qualification/build/apk-provenance.json")
    assert provenance["source_commit"] == release["source_commit"] == test["source_commit"]
    assert provenance["foundation_commit"] == BASE
    assert provenance["files"]["application"]["sha256"] == release["ci_apk_sha256"]
    assert provenance["files"]["instrumentation"]["sha256"] == test["ci_apk_sha256"]
    assert sha(APK) == release["signed_apk_sha256"]
    assert sha("BC-1/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk") == test["signed_apk_sha256"]
    assert sha("BC-1/app/build/outputs/apk/debug/app-debug.apk") == sha(APK)
    for path in [OUT / "SIGNATURE.txt", OUT / "TEST-SIGNATURE.txt"]:
        signature(path)
    metadata = (OUT / "APK-METADATA.txt").read_text()
    assert re.search(r"^package: name='com\.blackice\.bc1\.preview' versionCode='54' versionName='1\.5\.10'\s", metadata)
    assert "application-label:'BLACK ICE'" in metadata
    test_metadata = (OUT / "TEST-APK-METADATA.txt").read_text()
    assert "package: name='com.blackice.bc1.preview.test'" in test_metadata
    test_manifest = (OUT / "TEST-APK-MANIFEST.txt").read_text()
    assert re.search(r'android:targetPackage\([^)]*\)="com\.blackice\.bc1\.preview"', test_manifest)
    build = read("qualification/build/qualification.json")
    assert build["tests"] >= 314 and build["failures"] == build["errors"] == build["lint_errors"] == build["skipped"] == 0
    passed("qualification/device/instrumentation.txt", 137)
    installed = read("qualification/device/installed-apk-check.json")
    assert installed["result"] == "PASS" and installed["package"] == PACKAGE
    assert installed["installed_apk_sha256"] == release["ci_apk_sha256"]
    matrix("qualification/device/qa")
    review = read("v1.5.10/visual-review.json")
    assert review["source_commit"] == release["source_commit"] and review["result"] == "PASS"
    required_review = {f"v1510-catalog-{name}.png" for name in [
        "phone", "phone-large-text", "landscape", "tablet", "tablet-large-text", "desktop", "desktop-large-text",
        "compact-desktop", "search-180", "search-420", "search-250", "search-short-viewport"]}
    required_review |= {f"v1510-workspace-{name}.png" for name in [
        "desktop-default", "desktop-resized", "desktop-collapsed", "desktop-restored", "desktop-reset", "phone-portrait",
        "phone-landscape", "tablet-large-font", "desktop-large-font", "compact-desktop",
        "desktop-large-font-custom", "desktop-live-window-resize", "desktop-minimum-center", "phone-portrait-gesture",
        "phone-landscape-gesture"]}
    assert required_review <= {item["filename"] for item in review["screenshots"]}
    for item in review["screenshots"]:
        assert "/" not in item["filename"] and "\\" not in item["filename"]
        assert sha(Path("qualification/device/qa") / item["filename"]) == item["sha256"]
    print("Source, signed packages, original QA and reviewed screenshot hashes verified")


def complete():
    prepare()
    matrix()
    release = read("v1.5.10/release.json")
    upgrade = read(OUT / "upgrade-verification.json")
    assert upgrade["result"] == "PASS" and upgrade["package"] == PACKAGE
    assert upgrade["from_version"] == "1.5.6 (50)" and upgrade["to_version"] == "1.5.10 (54)"
    assert upgrade["physical_device_tested"] is False
    assert upgrade["certificate_sha256"] == CERT
    assert upgrade["signed_apk_sha256"] == sha(APK)
    count = passed(FINAL / "instrumentation.txt", 137)
    preflight = passed(FINAL / "inspector-preflight.txt", 1)
    installed = read(FINAL / "installed-apk-check.json")
    assert installed["result"] == "PASS" and installed["installed_apk_sha256"] == sha(APK)
    assert installed["package"] == PACKAGE
    shots = OUT / "screenshots"
    shots.mkdir(exist_ok=True)
    for path in (FINAL / "qa").glob("v1510-*"):
        if path.suffix in [".png", ".json"]:
            shutil.copy2(path, shots / path.name)
    shutil.copy2("docs/CHANGELOG-v1.5.10.md", OUT / "CHANGELOG.md")
    build = read("qualification/build/qualification.json")
    repo = os.environ["GITHUB_REPOSITORY"]
    result = {
        "version": VERSION, "version_code": CODE, "package": PACKAGE,
        "foundation_commit": BASE, "source_commit": release["source_commit"],
        "source_workflow_run": release["workflow_run"],
        "signed_workflow_run": int(os.environ["GITHUB_RUN_ID"]),
        "apk_sha256": sha(APK), "certificate_sha256": CERT,
        "jvm": build, "signed_android_tests": count, "signed_preflight_tests": preflight,
        "exact_published_apk_installed_and_tested": True,
        "retained_preview_upgrade": True, "upgrade_from": "1.5.6 (50)",
        "visual_review": read("v1.5.10/visual-review.json"),
        "qualification": "automated-qualified Preview; physical-device validation pending",
        "physical_device_tested": False,
    }
    (OUT / "release.json").write_text(json.dumps(result, indent=2) + "\n")
    (OUT / "SHA256SUMS.txt").write_text(f"{result['apk_sha256']}  {APK.name}\n")
    (OUT / "QA.md").write_text(f"""# BLACK ICE v{VERSION} · build {CODE}

**Automated qualification passed for the exact retained-key APK. Physical-device validation remains pending.**

Foundation: v1.5.9 commit `{BASE}`. Qualified source: `{result['source_commit']}`.

- [Source build and regression](https://github.com/{repo}/actions/runs/{release['workflow_run']}).
- [Final signed-package regression and upgrade](https://github.com/{repo}/actions/runs/{result['signed_workflow_run']}).
- {build['tests']} JVM tests; zero failures/errors/skips; lint {build['lint_errors']} errors and {build['lint_warnings']} warnings.
- {count} Android tests plus {preflight} preflight tests on the final signed application in an API 35 emulator.
- Actual installed APK bytes were pulled back from the emulator and matched to the published SHA-256.
- Independent FFmpeg/FFprobe checks validate exported video/audio from the same signed suite.
- Retained-key v1.5.6 build 50 → v1.5.10 build 54 install-r upgrade passed with a saved project and media; no data clearing during the upgrade test.
- Actual native screenshots and measured catalog/workspace geometry are included in `screenshots/`.

The original main Preview package is `{PACKAGE}` and uses the retained certificate. Installation updates that app.
The separately installed v1.5.9 Candidate package owns separate private storage; transfer its projects using the existing project/media bundle export/import feature. Do not uninstall the only copy of a project.

Physical Samsung phones, tablets, Samsung DeX, external input hardware, battery and thermal testing have not been performed. Emulator dimensions and simulated input are documented as emulator evidence. This release is not claimed fully physically qualified.

APK SHA-256: `{result['apk_sha256']}`

Certificate SHA-256: `{CERT}`
""")
    print(json.dumps({key: value for key, value in result.items() if key != "visual_review"}, indent=2))


if __name__ == "__main__":
    {"prepare": prepare, "matrix": matrix, "complete": complete}[sys.argv[1]]()
