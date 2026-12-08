"""Fail-closed evidence checks for BLACK ICE 1.5.11's retained-key release."""
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import sys

VERSION = "1.5.11"
CODE = 55
PACKAGE = "com.blackice.bc1.preview"
CERT = "3c578586198b9ebadd9496d38e25851ec0e90d918684dc4994e03d1d7f29a29d"
BASE = "70d30faa20deb9d11770ee5a8a40dd7a81df2b6f"
OUT = Path("publish")
FINAL = Path("BC-1/app/build/reports/androidTests")
APK = OUT / "BLACK-ICE-v1.5.11-Preview-build55.apk"
MANIFEST = Path(".github/scripts/bc1-v1511-visual-manifest.json")
MIN_ANDROID_TESTS = 142
MIN_PREFLIGHT_TESTS = 37
REQUIRED_NEW_CLASSES = {"com.blackice.bc1.PhoneWorkspacePolishTest", "com.blackice.bc1.ImportMediaSelectionTest", "com.blackice.bc1.DeviceFilesImportTest", "com.blackice.bc1.MediaPoolImportTest"}
PREVIOUS_APK_SHA256 = "be52ad3790d3f92e654077780c48174b579ad60f0f846eae4507a6f018c86b11"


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
    # AndroidJUnitRunner reports ignored/assumption-skipped tests with negative
    # status codes even when its final summary says OK. None qualify this release.
    statuses = [int(value) for value in re.findall(r"^INSTRUMENTATION_STATUS_CODE: (-?[0-9]+)\s*$", text, re.M)]
    assert statuses and set(statuses) <= {0, 1}, (path, "Failed or skipped native test", statuses)
    assert statuses.count(0) == statuses.count(1) == int(counts[0]), (path, "Incomplete native test records")
    return int(counts[0])


def signature(path):
    text = Path(path).read_text()
    assert "Verifies" in text and "DOES NOT VERIFY" not in text
    assert re.findall(r"^Signer #[0-9]+ certificate SHA-256 digest: ([0-9a-f]+)$", text, re.M) == [CERT]


def manifest():
    value = read(MANIFEST)
    assert value["version"] == VERSION and value["version_code"] == CODE
    groups = value["screenshots"]
    assert set(groups) == {"v1510-catalog", "v1510-workspace", "v1511-phone", "v1511-import", "v1511"}
    assert len(groups["v1510-catalog"]) == 13 and len(groups["v1510-workspace"]) == 15
    assert len(groups["v1511-phone"]) == len(groups["v1511-import"]) == 6
    assert set(groups["v1511"]) == {"patch-notes", "device-files-picker"}
    assert value["system_picker_evidence"] == "v1511-device-files-evidence.json"
    names = [f"{prefix}-{name}.png" for prefix, items in groups.items() for name in items]
    assert len(names) == len(set(names)) and all(re.fullmatch(r"v151[01]-[a-z0-9-]+\.png", name) for name in names)
    assert "v1510-catalog-compact-expanded-timeline.png" in names
    geometry = value["geometry"]
    assert len(geometry) == 4 and len({item["filename"] for item in geometry}) == 4
    for item in geometry:
        assert re.fullmatch(r"v151[01]-[a-z0-9-]+-geometry\.json", item["filename"])
        assert item["configurations"] and len(item["configurations"]) == len(set(item["configurations"]))
        assert all(item["screenshot_prefix"] + name + ".png" in names for name in item["configurations"])
    return value


def screenshot_names():
    return {f"{prefix}-{name}.png" for prefix, items in manifest()["screenshots"].items() for name in items}


def reviewed_files(review, directory=None):
    assert review["result"] == "PASS" and review["physical_device_tested"] is False
    items = review["screenshots"]
    assert isinstance(items, list) and len(items) == len(screenshot_names())
    names = [item["filename"] for item in items]
    assert len(names) == len(set(names)) and set(names) == screenshot_names(), "Incomplete or duplicated native visual review"
    for item in items:
        assert isinstance(item["sha256"], str) and re.fullmatch(r"[0-9a-f]{64}", item["sha256"])
        if directory is not None:
            assert sha(Path(directory) / item["filename"]) == item["sha256"], ("Reviewed screenshot changed", item["filename"])
    return {item["filename"]: item["sha256"] for item in items}


def native_suite(directory):
    directory = Path(directory)
    phone_focused(directory)
    full = passed(directory / "instrumentation.txt", MIN_ANDROID_TESTS)
    preflight = passed(directory / "inspector-preflight.txt", MIN_PREFLIGHT_TESTS)
    for filename in ["instrumentation.txt", "inspector-preflight.txt"]:
        classes = set(re.findall(r"^INSTRUMENTATION_STATUS: class=(\S+)\s*$", (directory / filename).read_text(), re.M))
        assert REQUIRED_NEW_CLASSES <= classes, (filename, "New phone/import tests did not run", REQUIRED_NEW_CLASSES - classes)
    assert (directory / "preflight/reset.txt").read_text().strip() == "Success", "Full-suite project store must be independent of preflight"
    return full, preflight


def phone_focused(directory, require_reset=True):
    directory = Path(directory) / "phone-focused"
    transcript = directory / "instrumentation.txt"
    count = passed(transcript, 1)
    assert count == 1, "The focused phone gate must execute exactly one native test"
    classes = re.findall(r"^INSTRUMENTATION_STATUS: class=(\S+)\s*$", transcript.read_text(), re.M)
    assert classes == ["com.blackice.bc1.PhoneWorkspacePolishTest"] * 2, "The focused phone start and result must identify the required class"
    if require_reset:
        assert (directory / "reset.txt").read_text().strip() == "Success", "Preflight project store must be independent of the focused phone check"
    return count


def upgrade_result(upgrade, signed_hash):
    assert upgrade["result"] == "PASS" and upgrade["package"] == PACKAGE
    assert upgrade["from_version"] == "1.5.10 (54)" and upgrade["to_version"] == "1.5.11 (55)"
    assert upgrade["physical_device_tested"] is False and upgrade["certificate_sha256"] == CERT
    assert upgrade["signed_apk_sha256"] == signed_hash and upgrade["previous_apk_sha256"] == PREVIOUS_APK_SHA256
    assert upgrade["media_pool_items"] == 2 and upgrade["timeline_clips"] == 1
    expected = {"desktop.left": "344", "desktop.right": "286", "desktop.timeline": "224",
                "desktop.left-collapsed": "false", "desktop.right-collapsed": "false",
                "mobile-landscape.left": "240", "mobile-landscape.timeline": "128"}
    assert upgrade["workspace_preferences"] == expected
    clock = upgrade["work_clock"]
    assert clock["legacy_foreground_total_retained"] is True and clock["background_observation_ms"] >= 2000
    assert clock["after_upgrade_total_ms"] >= clock["legacy_total_ms"]


def matrix(directory=FINAL / "qa"):
    directory = Path(directory)
    for item in manifest()["geometry"]:
        report = read(directory / item["filename"])
        assert report["physical_device_tested"] is False
        observations = report["observations"]
        observed = [entry["name"] for entry in observations]
        assert len(observed) == len(set(observed)) and set(observed) == set(item["configurations"]), item["filename"]
        assert all(entry["guardian_issues"] == 0 for entry in observations)
        assert all(entry["package"] == PACKAGE and entry["version_code"] == CODE for entry in observations)
    for name in screenshot_names():
        assert (directory / name).stat().st_size > 1000, ("Missing native screenshot", name)
    picker = read(directory / manifest()["system_picker_evidence"])
    assert picker["result"] == "PASS" and picker["package"] == PACKAGE and picker["version_code"] == CODE
    assert picker["physical_device_tested"] is False
    assert picker["api_level"] == 35
    assert picker["real_system_picker"] is True and picker["synthetic_result_injected"] is False
    assert picker["system_picker_package"].lower().endswith(".documentsui")
    assert picker["action"] == "android.intent.action.OPEN_DOCUMENT"
    assert set(picker["mime_types"]) == {"video/*", "image/*", "audio/*"}
    assert picker["allow_multiple"] is True and picker["category_openable"] is True
    assert picker["selected_count"] == picker["pool_after_done"] == 2 and picker["pool_before_done"] == 0
    assert picker["timeline_before_done"] == picker["timeline_after_done"] == 0
    assert picker["cancel_keeps_selection"] is True and picker["original_media_bytes_unchanged"] is True
    assert picker["decoded_pixels_match"] is True and picker["imported_dimensions"] == [32, 24]
    assert len(set(picker["imported_copy_hashes"])) == 2
    assert all(re.fullmatch(r"[0-9a-f]{64}", value) for value in picker["imported_copy_hashes"])
    print("Native catalog, workspace, phone and import geometry and all required screenshots verified")


def prepare():
    release, test = read("v1.5.11/release.json"), read("v1.5.11/test-signature.json")
    provenance = read("qualification/build/apk-provenance.json")
    assert (release["version"], release["version_code"], release["package"]) == (VERSION, CODE, PACKAGE)
    assert (provenance["version"], provenance["version_code"], provenance["package"]) == (VERSION, CODE, PACKAGE)
    assert provenance["source_commit"] == release["source_commit"] == test["source_commit"]
    assert provenance["foundation_commit"] == BASE
    assert provenance["visual_manifest_sha256"] == sha(MANIFEST)
    assert provenance["files"]["application"]["sha256"] == release["ci_apk_sha256"]
    assert provenance["files"]["instrumentation"]["sha256"] == test["ci_apk_sha256"]
    assert sha(APK) == release["signed_apk_sha256"]
    assert sha("BC-1/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk") == test["signed_apk_sha256"]
    assert sha("BC-1/app/build/outputs/apk/debug/app-debug.apk") == sha(APK)
    for path in [OUT / "SIGNATURE.txt", OUT / "TEST-SIGNATURE.txt"]:
        signature(path)
    metadata = (OUT / "APK-METADATA.txt").read_text()
    assert re.search(r"^package: name='com\.blackice\.bc1\.preview' versionCode='55' versionName='1\.5\.11'\s", metadata)
    assert "application-label:'BLACK ICE'" in metadata
    test_metadata = (OUT / "TEST-APK-METADATA.txt").read_text()
    assert "package: name='com.blackice.bc1.preview.test'" in test_metadata
    test_manifest = (OUT / "TEST-APK-MANIFEST.txt").read_text()
    assert re.search(r'android:targetPackage\([^)]*\)="com\.blackice\.bc1\.preview"', test_manifest)
    build = read("qualification/build/qualification.json")
    assert build["tests"] >= 324 and build["failures"] == build["errors"] == build["lint_errors"] == build["skipped"] == 0
    native_suite("qualification/device")
    installed = read("qualification/device/installed-apk-check.json")
    assert installed["result"] == "PASS" and installed["package"] == PACKAGE
    assert installed["installed_apk_sha256"] == installed["input_apk_sha256"] == release["ci_apk_sha256"]
    matrix("qualification/device/qa")
    review = read("v1.5.11/visual-review.json")
    assert review["source_commit"] == release["source_commit"] and review["result"] == "PASS"
    assert review["source_workflow_run"] == release["workflow_run"]
    assert review["qa_artifact_id"] == release["qa_artifact_id"]
    assert review["apk_sha256"] == release["ci_apk_sha256"]
    reviewed_files(review, "qualification/device/qa")
    print("Source, signed packages, original QA and reviewed screenshot hashes verified")


def complete():
    prepare()
    matrix()
    release = read("v1.5.11/release.json")
    upgrade = read(OUT / "upgrade-verification.json")
    upgrade_result(upgrade, sha(APK))
    count, preflight = native_suite(FINAL)
    installed = read(FINAL / "installed-apk-check.json")
    assert installed["result"] == "PASS" and installed["installed_apk_sha256"] == installed["input_apk_sha256"] == sha(APK)
    assert installed["package"] == PACKAGE
    shots = OUT / "screenshots"
    shots.mkdir(exist_ok=True)
    for name in sorted(screenshot_names()) + [item["filename"] for item in manifest()["geometry"]] + [manifest()["system_picker_evidence"]]:
        shutil.copy2(FINAL / "qa" / name, shots / name)
    shutil.copy2(MANIFEST, OUT / "visual-manifest.json")
    shutil.copy2("docs/CHANGELOG-v1.5.11.md", OUT / "CHANGELOG.md")
    build = read("qualification/build/qualification.json")
    repo = os.environ["GITHUB_REPOSITORY"]
    result = {
        "version": VERSION, "version_code": CODE, "package": PACKAGE,
        "foundation_commit": BASE, "source_commit": release["source_commit"],
        "foundation_app_commit": "1a0ad81da1f0e695bac172592e9a0cd94648d578",
        "source_workflow_run": release["workflow_run"],
        "signed_workflow_run": int(os.environ["GITHUB_RUN_ID"]),
        "apk_sha256": sha(APK), "certificate_sha256": CERT,
        "jvm": build, "signed_android_tests": count, "signed_preflight_tests": preflight,
        "source_phone_focused_tests": 1, "signed_phone_focused_tests": 1,
        "exact_published_apk_installed_and_tested": True,
        "retained_preview_upgrade": True, "upgrade_from": "1.5.10 (54)",
        "visual_review": read("v1.5.11/visual-review.json"),
        "visual_manifest_sha256": sha(MANIFEST), "required_visual_captures": len(screenshot_names()),
        "qualification": "automated-qualified Preview; physical-device validation pending",
        "physical_device_tested": False,
    }
    (OUT / "release.json").write_text(json.dumps(result, indent=2) + "\n")
    (OUT / "SHA256SUMS.txt").write_text(f"{result['apk_sha256']}  {APK.name}\n")
    (OUT / "QA.md").write_text(f"""# BLACK ICE v{VERSION} · build {CODE}

**Automated qualification passed for the exact retained-key APK. Physical-device validation remains pending.**

Foundation: published v1.5.10 development commit `{BASE}`. Qualified source: `{result['source_commit']}`.

- [Source build and regression](https://github.com/{repo}/actions/runs/{release['workflow_run']}).
- [Final signed-package regression and upgrade](https://github.com/{repo}/actions/runs/{result['signed_workflow_run']}).
- {build['tests']} JVM tests; zero failures/errors/skips; lint {build['lint_errors']} errors and {build['lint_warnings']} warnings.
- One separate focused phone check, {preflight} preflight tests and {count} full-suite Android tests on the final signed application in an API 35 emulator; each phase has its own evidence and a verified app-data reset before the next phase.
- Actual installed APK bytes were pulled back from the emulator and matched to the published SHA-256.
- Independent FFmpeg/FFprobe checks validate exported video/audio from the same signed suite.
- Retained-key v1.5.10 build 54 → v1.5.11 build 55 install-r upgrade passed with a saved project and media; no data clearing during the upgrade test.
- Real Android DocumentsUI selected two PNGs through native accessibility/input events, returned them to the import draft, preserved that draft on system Back, and added two project-pool copies only after Done; the timeline remained empty.
- Actual native screenshots and measured catalog/workspace geometry are included in `screenshots/`.

The original main Preview package is `{PACKAGE}` and uses the retained certificate. Installation updates that app.
The separately installed v1.5.9 Candidate package owns separate private storage; transfer its projects using the existing project/media bundle export/import feature. Do not uninstall the only copy of a project.

Physical Samsung phones, tablets, Samsung DeX, external input hardware, battery and thermal testing have not been performed. Emulator dimensions and simulated input are documented as emulator evidence. This release is not claimed fully physically qualified.

APK SHA-256: `{result['apk_sha256']}`

Certificate SHA-256: `{CERT}`
""")
    print(json.dumps({key: value for key, value in result.items() if key != "visual_review"}, indent=2))


if __name__ == "__main__":
    {"prepare": prepare, "matrix": matrix, "phone-focused": lambda: print(phone_focused(FINAL, False)),
     "native": lambda: print(native_suite(FINAL)), "complete": complete}[sys.argv[1]]()
