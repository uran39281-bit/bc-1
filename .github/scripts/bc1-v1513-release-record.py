"""Fail-closed evidence checks for BLACK ICE 1.5.13's retained-key release."""
import hashlib
import json
import math
import os
from pathlib import Path
import re
import shutil
import struct
import sys

VERSION = "1.5.13"
CODE = 57
PACKAGE = "com.blackice.bc1.preview"
CERT = "3c578586198b9ebadd9496d38e25851ec0e90d918684dc4994e03d1d7f29a29d"
BASE = "f455c66f374001e07c39206fd7c4ea305e636af8"
OUT = Path("publish")
FINAL = Path("BC-1/app/build/reports/androidTests")
APK = OUT / "BLACK-ICE-v1.5.13-Preview-build57.apk"
MANIFEST = Path(".github/scripts/bc1-v1513-visual-manifest.json")
MIN_ANDROID_TESTS = 157
MIN_PREFLIGHT_TESTS = 54
MIN_JVM_TESTS = 334
REQUIRED_NEW_CLASSES = {"com.blackice.bc1.PhoneWorkspacePolishTest", "com.blackice.bc1.ImportMediaSelectionTest", "com.blackice.bc1.DeviceFilesImportTest", "com.blackice.bc1.MediaPoolImportTest", "com.blackice.bc1.TemplateConsistencyTest", "com.blackice.bc1.MenuConsistencyTest", "com.blackice.bc1.Workspace144Test", "com.blackice.bc1.UiGuardianPhoneRegressionTest", "com.blackice.bc1.DesktopHeaderTest", "com.blackice.bc1.ControlAppearanceTest", "com.blackice.bc1.AccessibilityPolishTest"}
PREVIOUS_APK_SHA256 = "3366e5b07b5b90ba3f770cac2aa4a2c0de75de71e07f7089ab5eab012211dc7d"
PREVIOUS_SOURCE = "ac78aefb7399f160105608f7490f14b0424a6659"
PREVIOUS_SIGNED_RUN = 48920602394
PREVIOUS_SIGNED_ARTIFACT = 16595807024
PREVIOUS_SIGNED_HEAD = "b10ec89cc888d7570fd0f4a96ac5f49fc6fe661e"
PREVIOUS_ARTIFACT_SHA256 = "1e8b2442aedc37b90f50deba206368ce45934ede39597f081b9b9de938dae8bc"
TEMPLATE_STYLE = "black-ice-compact-v1513"
GUARDIAN_FOCUSED_METHODS = ("phoneBackTargetAndModeBadgeRemainUsableAtNormalAndLargeFont",)
GUARDIAN_NAMES = {"phone-inspector", "phone-inspector-large-font", "phone-catalog", "phone-catalog-large-font"}
HEADER_NAMES = {"desktop", "large-font", "narrow", "narrow-large-font", "live-resize", "keyboard-focus"}
CONTROL_NAMES = {"disabled", "idle", "focused", "hovered", "pressed", "restored", "selection-first", "selection-second", "selection-restored"}
ACCESSIBILITY_NAMES = {"phone-actions", "phone-actions-large-font", "import-selection"}
TEMPLATE_NAMES = set("phone-layer-menu phone-position-ruler phone-position-trackpad phone-rotation phone-scale phone-blending phone-effects phone-shape-style phone-color-fill phone-border-shadow phone-layer-speed phone-layer-reverse phone-layer-screenshot phone-layer-joint phone-layer-copy phone-text-style phone-audio phone-styles phone-transitions phone-animation phone-layers phone-markers phone-settings phone-mapping-keyboard phone-mapping-mouse phone-mapping-commands phone-speech-captions phone-export phone-home phone-projects phone-create-project dex-layer-menu dex-position dex-media dex-settings".split())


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


def capture_receipt(directory, receipt, filename):
    """Bind a native presentation assertion to the exact PNG that was inspected."""
    assert receipt["filename"] == filename, "Presentation receipt identifies a different capture"
    path = Path(directory) / filename
    assert receipt["sha256"] == sha(path), ("Presented screenshot bytes changed", filename)
    with path.open("rb") as stream:
        header = stream.read(24)
    assert header[:16] == b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR", ("Invalid PNG header", filename)
    width, height = struct.unpack(">II", header[16:24])
    assert (receipt["width"], receipt["height"]) == (width, height)
    assert width > 0 and height > 0
    return width, height


def capture_bounds(bounds, width, height):
    assert isinstance(bounds, list) and len(bounds) == 4
    assert all(type(value) is int for value in bounds)
    left, top, right, bottom = bounds
    assert 0 <= left < right <= width and 0 <= top < bottom <= height, ("Capture bounds outside PNG", bounds)
    return (right - left) * (bottom - top)


def picker_presentation(directory, picker):
    capture = picker["picker_capture"]
    width, height = capture_receipt(directory, capture, "v1511-device-files-picker.png")
    assert capture["same_bitmap_verified"] is True and capture["selected_count"] == 2
    assert capture["stable_frames"] >= 2 and capture["stable_span_ms"] >= 50
    assert capture["rgb_tolerance"] == 8 and capture["max_reference_mismatch_fraction"] == .02
    assert capture["min_blue_fraction"] == .15 and capture["min_white_fraction"] == .02
    reference = capture["reference_icon_bounds"]
    total = capture_bounds(reference, width, height)
    assert capture["reference_icon_sampled_pixels"] == total
    assert (capture["reference_icon_width"], capture["reference_icon_height"]) == (reference[2] - reference[0], reference[3] - reference[1])
    assert re.fullmatch(r"[0-9a-f]{64}", capture["reference_icon_sha256"])
    icons = capture["selected_icons"]
    assert len(icons) == 2 and len({icon["name"] for icon in icons}) == 2
    for icon in icons:
        bounds = icon["bounds"]
        assert capture_bounds(bounds, width, height) == icon["sampled_pixels"] == total
        assert (bounds[2] - bounds[0], bounds[3] - bounds[1]) == (reference[2] - reference[0], reference[3] - reference[1])
        assert total * .15 <= icon["blue_pixels"] <= total
        assert total * .02 <= icon["white_pixels"] <= total
        assert icon["blue_pixels"] + icon["white_pixels"] <= total
        assert 0 <= icon["reference_mismatch_pixels"] <= total * .02
        assert re.fullmatch(r"[0-9a-f]{64}", icon["pixel_sha256"])
    first, second = (icon["bounds"] for icon in icons)
    assert first[2] <= second[0] or second[2] <= first[0] or first[3] <= second[1] or second[3] <= first[1], "Selected indicators must occupy separate visible regions"
    title = capture["title"]
    title_area = capture_bounds(title["bounds"], width, height)
    assert title["bounds"] == title["one_selected_bounds"]
    assert re.fullmatch(r"2\s+(?:(?:files?|items?)\s+)?selected|2", title["text"].strip(), re.I)
    assert title["changed_from_one_selected"] is True and 20 <= title["ink_pixels"] <= title_area
    assert all(re.fullmatch(r"[0-9a-f]{64}", title[key]) for key in ["pixel_sha256", "one_selected_pixel_sha256"])
    assert title["pixel_sha256"] != title["one_selected_pixel_sha256"], "Picker title still shows its one-selection frame"


def workspace_presentation(directory, observation):
    capture = observation["presentation"]
    width, height = capture_receipt(directory, capture, "v1510-workspace-desktop-live-window-resize.png")
    assert (width, height) == (1180, 900)
    assert capture["verified"] is capture["frame_commit_received"] is capture["geometry_unchanged"] is True
    assert capture["landmarks_passed"] is True and 2 <= capture["matching_frames"] <= capture["attempts"]
    assert capture["density"] == observation["density"] == 160
    assert capture["font_scale"] == observation["font_scale"] == 1.5
    bounds = capture["measured_bounds"]
    assert set(bounds) == {"decor", "left_panel", "right_panel", "monitor", "preview", "header", "export", "save", "settings", "effects", "add_effects", "metadata", "fit", "compare"}
    for value in bounds.values():
        capture_bounds(value, width, height)
    assert bounds["decor"] == [0, 0, width, height]
    assert bounds["monitor"] == observation["monitor"] and bounds["preview"] == observation["preview"]
    assert bounds["left_panel"] == observation["workspace_body"]
    monitor, preview = bounds["monitor"], bounds["preview"]
    assert bounds["left_panel"][2] <= monitor[0] and monitor[2] <= bounds["right_panel"][0]
    assert monitor[0] <= preview[0] < preview[2] <= monitor[2] and monitor[1] <= preview[1] < preview[3] <= monitor[3]
    checks = capture["landmarks"]
    required = {"header-export", "header-save", "header-settings", "inspector-effects", "inspector-add-effects", "preview-horizontal", "preview-vertical", "preview-top-letterbox", "preview-bottom-letterbox"}
    assert len(checks) == len(required) and {item["name"] for item in checks} == required
    text_bounds = {"header-save": "save", "header-settings": "settings", "inspector-effects": "effects", "inspector-add-effects": "add_effects"}
    for item in checks:
        name = item["name"]
        assert item["passed"] is True, ("Rendered workspace landmark failed", name)
        if name in {"preview-horizontal", "preview-vertical"}:
            horizontal = name == "preview-horizontal"
            assert item["kind"] == "fixture_span" and item["axis"] == ("x" if horizontal else "y")
            start, end = (monitor[0], monitor[2]) if horizontal else (monitor[1], monitor[3])
            position = preview[1] + (preview[3] - preview[1]) // 4 if horizontal else preview[0] + (preview[2] - preview[0]) // 4
            expected = [preview[0], preview[2]] if horizontal else [preview[1], preview[3]]
            assert item["scan"] == [start, end, position] and item["expected_span"] == expected
            assert item["expected_argb"] & 0xffffffff == 0xff347990 and item["channel_tolerance"] == 6
            assert item["tolerance_px"] == 3
            observed = item["observed_span"]
            assert isinstance(observed, list) and len(observed) == 2 and all(type(value) is int for value in observed)
            assert start <= observed[0] < observed[1] <= end
            assert all(abs(actual - target) <= 3 for actual, target in zip(observed, expected)), ("Preview pixels do not match resized bounds", name)
            continue
        area = capture_bounds(item["bounds"], width, height)
        assert item["sample_pixels"] == area and item["minimum_pixels"] <= item["matching_pixels"] <= area
        if name in text_bounds:
            assert item["kind"] == "text_ink" and item["bounds"] == bounds[text_bounds[name]]
            assert item["channel_tolerance"] == item["minimum_pixels"] == 12
            expected_text = 0xfff2f6fa if name in {"header-save", "header-settings", "inspector-add-effects"} else 0xff48e59f
            assert item["expected_argb"] & 0xffffffff == expected_text
        else:
            assert item["kind"] == "solid_patch" and item["minimum_pixels"] == area == 16
            if name == "header-export":
                export = bounds["export"]
                x, y = (export[0] + export[2]) // 2, export[1] + 8
                assert item["expected_argb"] & 0xffffffff == 0xff42df99 and item["channel_tolerance"] == 16
            else:
                x = preview[0] + (preview[2] - preview[0]) // 4
                y = preview[1] - 8 if name == "preview-top-letterbox" else preview[3] + 8
                assert item["expected_argb"] & 0xffffffff == 0xff02060c and item["channel_tolerance"] == 4
                sample = item["bounds"]
                assert monitor[0] <= sample[0] < sample[2] <= monitor[2] and monitor[1] <= sample[1] < sample[3] <= monitor[3]
                for control in [bounds["metadata"], bounds["fit"], bounds["compare"]]:
                    assert sample[2] <= control[0] or control[2] <= sample[0] or sample[3] <= control[1] or control[3] <= sample[1]
            assert item["bounds"] == [x - 2, y - 2, x + 2, y + 2]


def manifest():
    value = read(MANIFEST)
    assert value["schema_version"] == 2
    assert value["version"] == VERSION and value["version_code"] == CODE
    groups = value["screenshots"]
    assert set(groups) == {"v1510-catalog", "v1510-workspace", "v1511-phone", "v1511-import", "v1511", "v1512-template", "v1512-guardian", "v1513-header", "v1513-control", "v1513-accessibility"}
    assert len(groups["v1510-catalog"]) == 13 and len(groups["v1510-workspace"]) == 15
    assert len(groups["v1511-phone"]) == len(groups["v1511-import"]) == 6
    assert set(groups["v1511"]) == {"patch-notes", "device-files-picker"}
    assert len(groups["v1512-template"]) == 35 and set(groups["v1512-template"]) == TEMPLATE_NAMES
    assert len(groups["v1512-guardian"]) == 4 and set(groups["v1512-guardian"]) == GUARDIAN_NAMES
    assert len(groups["v1513-header"]) == 6 and set(groups["v1513-header"]) == HEADER_NAMES
    assert len(groups["v1513-control"]) == 9 and set(groups["v1513-control"]) == CONTROL_NAMES
    assert len(groups["v1513-accessibility"]) == 3 and set(groups["v1513-accessibility"]) == ACCESSIBILITY_NAMES
    assert value["system_picker_evidence"] == "v1511-device-files-evidence.json"
    assert value["control_appearance_evidence"] == "v1513-control-appearance.json"
    assert value["accessibility_evidence"] == {"phone_actions": "v1513-accessibility-phone-actions.json", "import_status": "v1513-accessibility-import-status.json"}
    names = [f"{prefix}-{name}.png" for prefix, items in groups.items() for name in items]
    assert len(names) == len(set(names)) == 99 and all(re.fullmatch(r"v151[0-3]-[a-z0-9-]+\.png", name) for name in names)
    assert "v1510-catalog-compact-expanded-timeline.png" in names
    geometry = value["geometry"]
    assert len(geometry) == 6 and len({item["filename"] for item in geometry}) == 6
    for item in geometry:
        assert re.fullmatch(r"v151[0-3]-[a-z0-9-]+-geometry\.json", item["filename"])
        assert item["configurations"] and len(item["configurations"]) == len(set(item["configurations"]))
        assert all(item["screenshot_prefix"] + name + ".png" in names for name in item["configurations"])
    template_geometry = next(item for item in geometry if item["filename"] == "v1512-template-geometry.json")
    assert template_geometry["screenshot_prefix"] == "v1512-template-" and set(template_geometry["configurations"]) == TEMPLATE_NAMES
    header_geometry = next(item for item in geometry if item["filename"] == "v1513-header-geometry.json")
    assert header_geometry["screenshot_prefix"] == "v1513-header-" and set(header_geometry["configurations"]) == HEADER_NAMES
    return value


def screenshot_names():
    return {f"{prefix}-{name}.png" for prefix, items in manifest()["screenshots"].items() for name in items}


def additional_evidence_names():
    value = manifest()
    return [value["control_appearance_evidence"], *value["accessibility_evidence"].values()]


def evidence_names():
    value = manifest()
    return [item["filename"] for item in value["geometry"]] + [value["system_picker_evidence"]] + additional_evidence_names()


def reviewed_files(review, directory=None):
    assert review["result"] == "PASS" and review["physical_device_tested"] is False
    items = review["screenshots"]
    assert isinstance(items, list) and len(items) == len(screenshot_names())
    names = [item["filename"] for item in items]
    assert len(names) == len(set(names)) and set(names) == screenshot_names(), "Incomplete or duplicated native visual review"
    for item in items:
        assert item["result"] == "PASS", ("Screenshot did not pass visual review", item["filename"])
        assert isinstance(item["sha256"], str) and re.fullmatch(r"[0-9a-f]{64}", item["sha256"])
        if directory is not None:
            assert sha(Path(directory) / item["filename"]) == item["sha256"], ("Reviewed screenshot changed", item["filename"])
    return {item["filename"]: item["sha256"] for item in items}


def native_suite(directory, parts=None):
    directory = Path(directory)
    guardian_focused(directory)
    ui_focused(directory)
    phone_focused(directory)
    if parts:
        full = sum(passed(directory / part, 1) for part in parts)
        assert full >= MIN_ANDROID_TESTS
    else:
        full = passed(directory / "instrumentation.txt", MIN_ANDROID_TESTS)
    preflight = passed(directory / "inspector-preflight.txt", MIN_PREFLIGHT_TESTS)
    for filename in ["instrumentation.txt", "inspector-preflight.txt"]:
        classes = set(re.findall(r"^INSTRUMENTATION_STATUS: class=(\S+)\s*$", (directory / filename).read_text(), re.M))
        assert REQUIRED_NEW_CLASSES <= classes, (filename, "Required retained and refinement tests did not run", REQUIRED_NEW_CLASSES - classes)
        for method in GUARDIAN_FOCUSED_METHODS:
            required_native_test(directory / filename, "UiGuardianPhoneRegressionTest", method)
        required_native_test(directory / filename, "DesktopHeaderTest", "desktopHeaderFitsTextAndKeepsActionsAcrossWindowSizes")
        required_native_test(directory / filename, "ControlAppearanceTest", "nativeFocusHoverPressAndDisabledControlsRetainReadableGeometry")
        required_native_test(directory / filename, "ControlAppearanceTest", "nativeSelectionMovesAndRestoresItsRenderedHighlight")
        required_native_test(directory / filename, "AccessibilityPolishTest", "phoneActionsKeepFullTargetsAndNativeActivation")
        required_native_test(directory / filename, "AccessibilityPolishTest", "importStatusExposesCurrentSelectionAndConfirmation")
    assert (directory / "preflight/reset.txt").read_text().strip() == "Success", "Full-suite project store must be independent of preflight"
    matrix(directory / "preflight/qa")
    return full, preflight


def required_native_test(path, class_name, test_name):
    """Require a real start and successful completion for a named native method."""
    current = {}
    records = []
    for line in Path(path).read_text().splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: "):
            key, separator, value = line[len("INSTRUMENTATION_STATUS: "):].partition("=")
            if separator:
                current[key] = value
        elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            records.append((int(line.split(":", 1)[1]), current))
            current = {}
    identity = "com.blackice.bc1." + class_name
    matching = [(code, record) for code, record in records
                if record.get("class") == identity and record.get("test") == test_name]
    assert [code for code, _ in matching] == [1, 0], (path, "Required native method did not finish", identity, test_name)


def guardian_captures(directory):
    for name in GUARDIAN_NAMES:
        path = Path(directory) / ("v1512-guardian-" + name + ".png")
        assert path.stat().st_size > 1000, ("Missing Guardian capture", path)
        with path.open("rb") as stream:
            header = stream.read(24)
        assert header[:16] == b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR", ("Invalid Guardian PNG", path)
        assert struct.unpack(">II", header[16:24]) == (768, 1664), ("Wrong Guardian phone configuration", path)


def guardian_focused(directory, require_reset=True):
    directory = Path(directory) / "guardian-focused"
    transcript = directory / "instrumentation.txt"
    count = passed(transcript, len(GUARDIAN_FOCUSED_METHODS))
    assert count == len(GUARDIAN_FOCUSED_METHODS), "The focused Guardian gate must execute exactly its required regressions"
    for method in GUARDIAN_FOCUSED_METHODS:
        required_native_test(transcript, "UiGuardianPhoneRegressionTest", method)
    if require_reset:
        guardian_captures(directory / "qa")
        assert (directory / "reset.txt").read_text().strip() == "Success", "Focused UI data must be independent of the Guardian check"
    return count


def ui_focused(directory, require_reset=True):
    directory = Path(directory) / "ui-focused"
    transcript = directory / "instrumentation.txt"
    count = passed(transcript, 2)
    assert count == 2, "The focused UI gate must execute both release-blocker regressions"
    tests = re.findall(r"^INSTRUMENTATION_STATUS: test=(\S+)\s*$", transcript.read_text(), re.M)
    required = ["rulersCollapsedCurvesAndSquareKeysWorkInBothWorkspaces", "catalogIsInPlaceRestoresMediaAndSurvivesResize"]
    assert sorted(tests) == sorted(required * 2), "Focused UI start/results must identify both regressions"
    if require_reset:
        assert (directory / "reset.txt").read_text().strip() == "Success", "Phone test data must be independent of the focused UI checks"
    return count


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


def baseline_metadata(value, completed=True):
    expected = {
        "workflow_run": PREVIOUS_SIGNED_RUN, "artifact_id": PREVIOUS_SIGNED_ARTIFACT,
        "qualification_head_sha": PREVIOUS_SIGNED_HEAD, "source_commit": PREVIOUS_SOURCE,
        "artifact_sha256": PREVIOUS_ARTIFACT_SHA256,
        "signed_apk_sha256": PREVIOUS_APK_SHA256, "certificate_sha256": CERT,
    }
    for key, actual in expected.items():
        assert value[key] == actual, ("Wrong retained Guardian upgrade baseline", key)
    if completed:
        assert value["result"] == "PASS"
        assert re.fullmatch(r"[0-9a-f]{64}", value["qualification_report_sha256"])
        assert value["apk_filename"] == "BLACK-ICE-v1.5.12-Preview-build56.apk"


def previous_release_evidence():
    """Validate the bytes from the exact prior signed artifact before any install."""
    directory = Path("qualification/previous/publish")
    baseline = read(OUT / "upgrade-baseline.json")
    baseline_metadata(baseline, completed=False)
    report = read(directory / "signed-qualification.json")
    assert report["result"] == "PASS" and report["physical_device_tested"] is False
    assert (report["version"], report["version_code"], report["package"]) == ("1.5.12", 56, PACKAGE)
    assert report["source_commit"] == PREVIOUS_SOURCE
    assert report["qualification_workflow_run"] == PREVIOUS_SIGNED_RUN
    assert report["qualification_head_sha"] == PREVIOUS_SIGNED_HEAD
    assert report["certificate_sha256"] == CERT and report["signed_apk_sha256"] == PREVIOUS_APK_SHA256
    assert report["android_tests"] >= 152 and report["preflight_tests"] >= 48
    assert report["jvm"]["tests"] >= 334 and all(report["jvm"][key] == 0 for key in ["failures", "errors", "skipped", "lint_errors"])
    installed = report["installed_apk_check"]
    assert installed["result"] == "PASS" and installed["package"] == PACKAGE
    assert installed["input_apk_sha256"] == installed["installed_apk_sha256"] == PREVIOUS_APK_SHA256
    previous_apk = directory / "BLACK-ICE-v1.5.12-Preview-build56.apk"
    assert sha(previous_apk) == PREVIOUS_APK_SHA256, "Do not substitute a different build-56 APK"
    signature(directory / "SIGNATURE.txt")
    assert re.search(r"^package: name='com\.blackice\.bc1\.preview' versionCode='56' versionName='1\.5\.12'\s", (directory / "APK-METADATA.txt").read_text())
    baseline.update(result="PASS", apk_filename=previous_apk.name,
                    qualification_report_sha256=sha(directory / "signed-qualification.json"))
    baseline_metadata(baseline)
    (OUT / "upgrade-baseline.json").write_text(json.dumps(baseline, indent=2) + "\n")
    return baseline


def upgrade_result(upgrade, signed_hash):
    assert upgrade["result"] == "PASS" and upgrade["package"] == PACKAGE
    assert upgrade["from_version"] == "1.5.12 (56)" and upgrade["to_version"] == "1.5.13 (57)"
    assert upgrade["physical_device_tested"] is False and upgrade["certificate_sha256"] == CERT
    assert upgrade["signed_apk_sha256"] == signed_hash and upgrade["previous_apk_sha256"] == PREVIOUS_APK_SHA256
    assert upgrade["previous_source_commit"] == PREVIOUS_SOURCE
    assert upgrade["previous_workflow_run"] == PREVIOUS_SIGNED_RUN and upgrade["previous_artifact_id"] == PREVIOUS_SIGNED_ARTIFACT
    assert upgrade["previous_qualification_head_sha"] == PREVIOUS_SIGNED_HEAD
    assert upgrade["previous_artifact_sha256"] == PREVIOUS_ARTIFACT_SHA256
    assert upgrade["previous_installed_apk_sha256"] == PREVIOUS_APK_SHA256
    assert upgrade["upgraded_installed_apk_sha256"] == signed_hash
    assert upgrade["install_mode"] == "adb install -r" and upgrade["application_data_cleared"] is False
    assert upgrade["media_pool_items"] == 2 and upgrade["timeline_clips"] == 1
    expected = {"desktop.left": "344", "desktop.right": "286", "desktop.timeline": "224",
                "desktop.left-collapsed": "false", "desktop.right-collapsed": "false",
                "mobile-landscape.left": "240", "mobile-landscape.timeline": "128"}
    assert upgrade["workspace_preferences"] == expected
    clock = upgrade["work_clock"]
    assert clock["legacy_foreground_total_retained"] is True and clock["background_observation_ms"] >= 2000
    assert clock["after_upgrade_total_ms"] >= clock["legacy_total_ms"]


def luminance(argb):
    def linear(value):
        value /= 255
        return value / 12.92 if value <= .04045 else ((value + .055) / 1.055) ** 2.4
    return sum(weight * linear((argb >> shift) & 255) for weight, shift in [(.2126, 16), (.7152, 8), (.0722, 0)])


def phone_template(directory, entry):
    filename = "v1511-phone-" + entry["name"] + ".png"
    width, height = capture_receipt(directory, entry["capture"], filename)
    assert entry["capture"]["same_bitmap_verified"] is entry["pixel_assertions_passed"] is True
    assert entry["physical_device_tested"] is False
    monitor = entry["monitor"]
    capture_bounds(monitor, width, height)
    controls = entry["transport"]
    target = math.floor(48 * entry["density"] / 160 + .5)
    actions = ["undo", "redo", "backward", "play", "forward"]
    if CODE >= 61:
        actions.append("marker")
        header, row = entry["header_bounds"], entry["transport_bounds"]
        for bounds in (header, row, entry["save"], entry["save_artwork"], entry["project_title"]):
            capture_bounds(bounds, width, height)
        assert controls[-1]["bounds"][2] == row[2]
        assert controls[-1]["enabled"] is (entry["name"] != "portrait-empty")
        save = entry["save"]
        assert save[2] - save[0] >= target and save[3] - save[1] >= target
        inset = math.floor(8 * entry["density"] / 160 + .5)
        if entry["name"].startswith("portrait-"):
            assert entry["back"] is entry["back_artwork"] is None
            assert entry["project_title"][0] == header[0] + inset
        else:
            for key in ("back", "back_artwork"):
                box = entry[key]
                reference = entry[key.replace("back", "save")]
                capture_bounds(box, width, height)
                assert box[2] - box[0] == reference[2] - reference[0]
                assert box[3] - box[1] == reference[3] - reference[1]
            assert entry["project_title"][0] >= entry["back"][2] + inset
    assert [item["action"] for item in controls] == ["phone-transport-" + action for action in actions]
    for index, item in enumerate(controls):
        bounds = item["bounds"]
        capture_bounds(bounds, width, height)
        assert bounds[2] - bounds[0] >= target and bounds[3] - bounds[1] >= target
        for previous in controls[:index]:
            other = previous["bounds"]
            assert bounds[2] <= other[0] or other[2] <= bounds[0] or bounds[3] <= other[1] or other[3] <= bounds[1]
    play = controls[3]["bounds"]
    play_center, preview_center = (play[0] + play[2]) / 2, (monitor[0] + monitor[2]) / 2
    assert entry["play_center_x_px"] == play_center and entry["preview_center_x_px"] == preview_center
    assert entry["play_center_error_px"] == abs(play_center - preview_center) <= 1
    assert entry["outline_color_argb"] & 0xffffffff == 0xff355467
    assert math.isclose(entry["outline_luminance"], luminance(0xff355467), abs_tol=1e-9)
    assert math.isclose(entry["previous_outline_luminance"], luminance(0xff7cd5f3), abs_tol=1e-9)
    assert entry["outline_luminance"] < entry["previous_outline_luminance"] * .35
    stroke = entry["outline_pixels_top_right_bottom_left"]
    assert len(stroke) == 4 and all(type(value) is int and value > 0 and abs(value - stroke[0]) <= 1 for value in stroke)
    assert entry["letterbox_nonblack_pixels"] == [0, 0] and entry["empty_track_caption_pixels"] == 0
    assert len(entry["letterbox_argb"]) == 2 and all(value & 0xffffffff == 0xff000000 for value in entry["letterbox_argb"])


def template_fill_points(control, density):
    """Mirror TemplateConsistencyTest.fillSample's three unobstructed-fill candidates."""
    left, top, right, _ = control["painted_bounds"]
    edge = control["radius_px"] + 3 * density
    # Java Math.round(float) rounds a positive half upward, unlike Python round().
    y = math.floor(top + 3 * density + .5)
    points = []
    for candidate in [(left + right) / 2, left + edge, right - edge]:
        x = math.floor(candidate + .5)
        if left + edge <= x <= right - edge:
            points.append((x, y))
    return points


def template_presentation(directory, entry):
    filename = "v1512-template-" + entry["name"] + ".png"
    receipt = {"filename": entry["filename"], "sha256": entry["sha256"], "width": entry["image_width"], "height": entry["image_height"]}
    width, height = capture_receipt(directory, receipt, filename)
    assert entry["style_id"] == TEMPLATE_STYLE and entry["physical_device_tested"] is False
    for field in ["presentation_synchronized", "frame_commit_received", "same_bitmap_verified", "toast_queue_drained", "pixel_assertions_passed", "no_new_position_slider"]:
        assert entry[field] is True, (entry["name"], field)
    assert entry["guardian_geometry_issues"] == 0
    assert all(warning.startswith(("Small touch target", "Tight action spacing")) for warning in entry["guardian_warnings"]), entry["guardian_warnings"]
    assert entry["guardian_issues"] >= len(entry["guardian_warnings"])
    assert type(entry["guardian_scan_partial"]) is bool and entry["guardian_scan_partial"] == (entry["guardian_examined"] >= 300)
    desktop = entry["name"].startswith("dex-")
    assert (entry["width_dp"], entry["density"], entry["font_scale"]) == ((1920, 160, 1) if desktop else (412, 320, 1))
    capture_bounds(entry["scope_visible_bounds"], width, height)
    density = entry["density"] / 160
    controls = entry["controls"]
    assert len(controls) >= 2 and entry["fill_samples"]
    clipped = []
    for control in controls:
        assert math.isclose(control["radius_px"], 8 * density, abs_tol=.5)
        assert math.isclose(control["stroke_px"], max(1, math.floor(density + .5)), abs_tol=.5)
        fill, border = control["fill_argb"] & 0xffffffff, control["border_argb"] & 0xffffffff
        assert fill in {0xff0c1825, 0xff103a35}
        if not control["semantic_exception"]:
            assert border in {0xff4d6a82, 0xff48e59f, 0xff192b3a, 0xff7cd5f3}
            if control["clickable"] and "text_argb" in control:
                assert control["text_argb"] & 0xffffffff == (0xfff2f6fa if control["enabled"] else 0xff748499), control["label"]
        capture_bounds(control["visible_bounds"], width, height)
        left, top, right, bottom = control["bounds"]
        pl, pt, pr, pb = control["painted_bounds"]
        assert left <= pl < pr <= right and top <= pt < pb <= bottom
        assert control["vertical_inset_px"] >= 0 and (control["inset_control"] or control["vertical_inset_px"] == 0)
        if control["fully_visible"]:
            assert control["visible_bounds"] == control["bounds"]
            if "text_complete" in control:
                assert control["text_complete"] is True
        else:
            clipped.append(control)
    assert clipped == entry["scroll_clipped_controls"], "Intentional viewport clipping must be explicitly recorded"
    for sample in entry["fill_samples"]:
        x, y = sample["point"]
        assert type(x) is int and type(y) is int and 0 <= x < width and 0 <= y < height
        actual, expected = sample["actual_argb"], sample["expected_argb"]
        assert expected & 0xffffffff in {0xff0c1825, 0xff103a35}
        assert all(abs(((actual >> shift) & 255) - ((expected >> shift) & 255)) <= 8 for shift in [0, 8, 16])
        candidates = [control for control in controls if control["label"] == sample["label"] and control["enabled"] and control["fully_visible"] and control["clickable"]]
        # Native sampling moves off center when text or a compound icon occupies that
        # point. Accept only the same three rounded positions inside the straight fill
        # strip; the receipt's exact capture hash and RGB checks remain mandatory.
        assert any(control["fill_argb"] == expected and (x, y) in template_fill_points(control, density) for control in candidates), sample


def contrast_ratio(first, second):
    a, b = luminance(first), luminance(second)
    return (max(a, b) + .05) / (min(a, b) + .05)


def contained(inner, outer):
    return outer[0] <= inner[0] < inner[2] <= outer[2] and outer[1] <= inner[1] < inner[3] <= outer[3]


def rgb_close(actual, expected, tolerance=8):
    assert type(actual) is int and type(expected) is int
    return all(abs(((actual >> shift) & 255) - ((expected >> shift) & 255)) <= tolerance for shift in [0, 8, 16])


def control_appearance(directory):
    report = read(Path(directory) / manifest()["control_appearance_evidence"])
    assert report["style_id"] == TEMPLATE_STYLE and report["physical_device_tested"] is False
    assert report["environment"] == "Android emulator"
    assert report["source"] == "Actual UiAutomation screenshots of production controls after native input and hardware frame commit"
    fills = [0xff0c1825, 0xff103a35, 0xff122536, 0xff16394a]
    expected_audit = set()
    for fill in fills:
        wave = 0xff000000 | sum(math.floor((((0x0c42baff >> shift) & 255) * 12 + ((fill >> shift) & 255) * 243) / 255 + .5) << shift for shift in [0, 8, 16])
        for background in [fill, wave]:
            for role, foreground, threshold in [("label", 0xfff2f6fa, 4.5), ("muted", 0xff97a8ba, 4.5), ("icon", 0xff7cd5f3, 3)]:
                expected_audit.add((role, foreground, background, threshold))
    expected_audit.add(("idle-border", 0xff4d6a82, 0xff0c1825, 3))
    expected_audit.add(("disabled-label", 0xff748499, 0xff0c1825, 4))
    actual_audit = set()
    for item in report["contrast_audit"]:
        foreground, background = item["foreground_argb"] & 0xffffffff, item["background_argb"] & 0xffffffff
        actual_audit.add((item["role"], foreground, background, item["minimum"]))
        assert math.isclose(item["contrast"], contrast_ratio(foreground, background), abs_tol=1e-9)
        assert item["contrast"] >= item["minimum"]
    assert len(report["contrast_audit"]) == len(actual_audit) == 26 and actual_audit == expected_audit
    observations = report["observations"]
    assert len(observations) == 9 and {item["name"] for item in observations} == CONTROL_NAMES
    state_sets = {
        "disabled": ["disabled"], "idle": ["idle", "idle"], "focused": ["idle", "focused"],
        "hovered": ["hovered"], "pressed": ["pressed"], "restored": ["idle", "idle"],
        "selection-first": ["selected", "idle"], "selection-second": ["idle", "selected"],
        "selection-restored": ["selected", "idle"],
    }
    events = {
        "disabled": ("Native mouse hover over the locked layer’s Effects action" if CODE >= 58
                     else "Native mouse hover over the unavailable Effects action"),
        "idle": "Native touch mode before pointer or keyboard interaction",
        "focused": "Native Tab key moves focus from Project Settings to Preview resolution",
        "hovered": "Injected native mouse hover enters Project Settings",
        "pressed": "Injected native primary mouse button held before cancellation",
        "restored": "Native pointer cancel/exit, Shift tooltip dismissal and touch mode restore the resting controls",
        "selection-first": "Native Home key selects the first row",
        "selection-second": "Native Down key moves selection to the second row",
        "selection-restored": "Native Up key restores selection to the first row",
    }
    colors = {
        "disabled": (0xff0c1825, 0xff192b3a), "idle": (0xff0c1825, 0xff4d6a82),
        "focused": (0xff0c1825, 0xff7cd5f3), "hovered": (0xff122536, 0xff7cd5f3),
        "pressed": (0xff16394a, 0xfff2f6fa), "selected": (0xff103a35, 0xff48e59f),
    }
    stable_geometry = {}
    for observation in observations:
        name = observation["name"]
        assert observation["package"] == PACKAGE and observation["version_code"] == CODE
        assert observation["native_event"] == events[name]
        assert observation["pixel_assertions_passed"] is observation["same_bitmap_verified"] is True
        width, height = capture_receipt(directory, observation["capture"], "v1513-control-" + name + ".png")
        assert (width, height) == (824, 1784)
        controls = observation["controls"]
        assert [control["expected_state"] for control in controls] == state_sets[name]
        for control in controls:
            state = control["expected_state"]
            enabled = state != "disabled"
            assert type(control["enabled"]) is bool and control["enabled"] is enabled
            assert all(type(control[key]) is bool for key in ["focused", "hovered", "pressed", "selected"])
            if state == "idle":
                assert not any(control[key] for key in ["focused", "hovered", "pressed", "selected"])
            elif enabled:
                assert control[state] is True
                if state in ["focused", "hovered", "selected"]:
                    assert control["pressed"] is False
            assert control["text_complete"] is control["unchanged_geometry"] is control["same_background"] is True
            assert control["alpha"] == 1
            bounds, label, painted = control["bounds"], control["label_bounds"], control["painted_bounds"]
            capture_bounds(bounds, width, height)
            capture_bounds(label, width, height)
            assert contained(label, bounds)
            assert bounds[2] - bounds[0] >= 96 and bounds[3] - bounds[1] >= 96
            assert isinstance(painted, list) and len(painted) == 4 and all(type(value) in [int, float] and math.isfinite(value) for value in painted)
            assert contained(painted, label)
            key = ("selection" if name.startswith("selection-") else "settings", control["label"])
            geometry = (bounds, label, painted)
            assert stable_geometry.setdefault(key, geometry) == geometry, ("Native state changed control geometry", key)
            fill, border = colors[state]
            fill_sample = control["fill_sample"]
            center_x = math.floor((painted[0] + painted[2]) / 2 + .5)
            center_y = math.floor((painted[1] + painted[3]) / 2 + .5)
            expected_points = [[center_x, math.floor(painted[1] + .5) + 1],
                               [math.floor(painted[0] + .5) + 1, center_y],
                               [center_x, math.floor(painted[3] + .5) - 2]]
            assert fill_sample["point"] == [center_x, math.floor(painted[1] + 6 + .5)]
            assert fill_sample["expected_argb"] & 0xffffffff == fill and rgb_close(fill_sample["actual_argb"], fill)
            samples = control["border_samples"]
            assert [sample["point"] for sample in samples] == expected_points
            for sample in [fill_sample, *samples]:
                x, y = sample["point"]
                assert type(x) is int and type(y) is int and painted[0] <= x < painted[2] and painted[1] <= y < painted[3]
            for sample in samples:
                assert sample["expected_argb"] & 0xffffffff == border and rgb_close(sample["actual_argb"], border)
            actual_fill = fill_sample["actual_argb"]
            actual_border = samples[0]["actual_argb"]
            assert math.isclose(control["border_contrast"], contrast_ratio(actual_fill, actual_border), abs_tol=1e-9)
            assert not enabled or control["border_contrast"] >= 3
            if not name.startswith("selection-"):
                assert "icon_pixels" in control, "Native icon readability must accompany the action labels"
            for kind in ["text_pixels"] + (["icon_pixels"] if "icon_pixels" in control else []):
                ink = control[kind]
                area = capture_bounds(ink["bounds"], width, height)
                assert contained(ink["bounds"], label)
                foreground = 0xff748499 if not enabled else 0xfff2f6fa if kind == "text_pixels" else 0xff7cd5f3
                assert ink["expected_argb"] & 0xffffffff == foreground and rgb_close(ink["actual_argb"], foreground)
                minimum = max(12, len(control["label"].encode("utf-16-le"))) if kind == "text_pixels" else 16
                assert ink["minimum_pixels"] == minimum and minimum <= ink["matching_pixels"] <= area
                assert math.isclose(ink["contrast"], contrast_ratio(ink["actual_argb"], actual_fill), abs_tol=1e-9)
                assert ink["contrast"] >= (3 if kind == "icon_pixels" else 4.5 if enabled else 4)


def accessibility_presentation(directory):
    reports = manifest()["accessibility_evidence"]
    expected_captures = {
        "phone_actions": {"v1513-accessibility-phone-actions.png", "v1513-accessibility-phone-actions-large-font.png"},
        "import_status": {"v1513-accessibility-import-selection.png"},
    }
    for role, filename in reports.items():
        report = read(Path(directory) / filename)
        assert report["schema_version"] == 1 and report["result"] == "PASS"
        assert report["environment"] == "Android emulator" and report["physical_device_tested"] is False
        assert report["package"] == PACKAGE and report["version_code"] == CODE
        captures = report["captures"]
        assert len(captures) == len(expected_captures[role]) and {item["filename"] for item in captures} == expected_captures[role]
        for item in captures:
            receipt = {"filename": item["filename"], "sha256": item["sha256"], "width": item["width_px"], "height": item["height_px"]}
            assert capture_receipt(directory, receipt, item["filename"]) == (768, 1664)
        if role == "phone_actions":
            profiles = report["profiles"]
            assert len(profiles) == 3
            for profile, font in zip(profiles, [.85, 1, 1.3]):
                assert math.isclose(profile["font_scale"], font, abs_tol=1e-6)
                assert (profile["width_dp"], profile["height_dp"]) == (384, 832)
                assert profile["minimum_target_dp"] >= 48
                if CODE >= 61:
                    expected_actions = [
                        "Remove", "Trim Start at playhead", "Split at playhead", "Trim End at playhead", "Duplicate",
                        "Media Settings: Move & Transform", "Media Settings: Blending & Opacity",
                        "Media Settings: Effects", "Media Settings: Layer Tools",
                    ]
                    assert profile["layer_actions"] == expected_actions
                    assert profile["layer_action_count"] == len(expected_actions)
                else:
                    assert profile["layer_action_count"] == 11
                assert profile["filter_action_count"] == 6
                assert all(profile[key] is True for key in ["touch_edge_activated", "keyboard_activated", "mouse_activated", "document_unchanged", "undo_unchanged", "redo_unchanged"])
        else:
            confirm = "Import" if CODE >= 58 else "Done"
            expected_states = [
                ("empty", 0, "No files selected.", False),
                ("selected", 2, "2 files ready to add to Project Media.", True),
                ("cancelled", 2, f"Selection kept. Choose more files or tap {confirm}.", True),
                ("reopened", 2, f"Selection kept. Choose more files or tap {confirm}.", True),
                ("importing", 2, "Importing selected media…", False),
                ("completed", 0, "No files selected.", False),
            ]
            assert len(report["states"]) == len(expected_states)
            for state, (phase, count, description, enabled) in zip(report["states"], expected_states):
                assert state["phase"] == phase and state["selected_count"] == count
                assert state["count_description"] == f"Selected media count: {count} selected"
                assert state["status_description"] == "Media import status: " + description
                assert state["status_live_region"] == 1 and state["done_enabled"] is enabled
            checks = report["checks"]
            assert set(checks) == {"selection_uncommitted", "cancel_retains_selection", "done_imports_once", "no_timeline_insertion", "private_copies", "polite_status"}
            assert all(value is True for value in checks.values())


def header_presentation(directory, report, observation):
    assert report["schema_version"] == 1 and report["environment"] == "Android emulator"
    assert report["physical_device_tested"] is False and report["package"] == PACKAGE
    assert report["version_name"] == VERSION and report["version_code"] == CODE
    assert report["all_assertions_passed"] is report["keyboard_settings_activated"] is report["keyboard_save_focus_retained"] is True
    name = observation["name"]
    profiles = {
        "desktop": (1920, 1080, 1), "large-font": (1920, 1080, 2),
        "narrow": (1000, 800, 1), "narrow-large-font": (700, 800, 2),
        "live-resize": (1000, 800, 1), "keyboard-focus": (1000, 800, 1),
    }
    expected_width, expected_height, expected_font = profiles[name]
    receipt = {"filename": observation["filename"], "sha256": observation["sha256"],
               "width": observation["image_width"], "height": observation["image_height"]}
    width, height = capture_receipt(directory, receipt, "v1513-header-" + name + ".png")
    assert (width, height) == (expected_width, expected_height)
    assert (observation["width_dp"], observation["height_dp"], observation["density_dpi"], observation["font_scale"]) == (expected_width, expected_height, 160, expected_font)
    assert all(observation[key] is True for key in ["geometry_passed", "same_bitmap_verified", "document_unchanged", "history_unchanged"])
    rows = observation["row_count"]
    assert type(rows) is int and 1 <= rows <= 3
    assert name != "desktop" or rows == 1
    assert name != "narrow-large-font" or rows >= 2
    outer = observation["header_bounds"]
    capture_bounds(outer, width, height)
    direct = ["back", "logo", "project", "clock", "save", "status", "settings", "export"]
    names = direct + ["wordmark", "project-title"]
    controls = observation["controls"]
    assert [control["name"] for control in controls] == names
    controls_by_name = {control["name"]: control for control in controls}
    text_controls = {"clock", "save", "status", "settings", "export", "wordmark", "project-title"}
    for control in controls:
        key, bounds = control["name"], control["bounds"]
        area = capture_bounds(bounds, width, height)
        assert control["visible_bounds"] == bounds and contained(bounds, outer)
        assert all(type(control[field]) is bool for field in ["clickable", "enabled", "focusable", "focused"])
        if control["clickable"]:
            assert bounds[2] - bounds[0] >= 48 and bounds[3] - bounds[1] >= 48
            assert control["focusable"] is True
        if key in text_controls:
            assert isinstance(control["text"], str) and control["text"]
            assert control["text_complete"] is True
            assert type(control["intentional_title_ellipsis"]) is bool
            assert key == "project-title" or control["intentional_title_ellipsis"] is False
            assert control["minimum_ink_pixels"] == 8 and 8 <= control["matching_ink_pixels"] <= area
            assert type(control["text_color"]) is int and control["font_px"] > 0
        if key in ["wordmark", "project-title"]:
            assert contained(bounds, controls_by_name["project"]["bounds"])
    for index, key in enumerate(direct):
        bounds = controls_by_name[key]["bounds"]
        for previous in direct[:index]:
            other = controls_by_name[previous]["bounds"]
            assert bounds[2] <= other[0] or other[2] <= bounds[0] or bounds[3] <= other[1] or other[3] <= bounds[1], ("Header controls overlap", name, key, previous)
    if CODE >= 58:
        assert controls_by_name["project"]["clickable"] is controls_by_name["project"]["focusable"] is False
    active_buttons = ["back", "save", "settings", "export"]
    if CODE < 58:
        active_buttons.append("project")
    for key in active_buttons:
        assert controls_by_name[key]["clickable"] is controls_by_name[key]["enabled"] is controls_by_name[key]["focusable"] is True
    clock, save = controls_by_name["clock"], controls_by_name["save"]
    assert clock["clickable"] is clock["focusable"] is False
    assert clock["bounds"][2] <= save["bounds"][0]
    assert clock["bounds"][1] < save["bounds"][3] and save["bounds"][1] < clock["bounds"][3]
    for key, label in [("save", "Save"), ("settings", "Settings"), ("export", "Export"), ("wordmark", "BLACK ICE")]:
        assert controls_by_name[key]["text"] == label
    if name == "keyboard-focus":
        assert controls_by_name["settings"]["focused"] is True


def matrix(directory=FINAL / "qa"):
    directory = Path(directory)
    for item in manifest()["geometry"]:
        report = read(directory / item["filename"])
        assert report["physical_device_tested"] is False
        observations = report["observations"]
        observed = [entry["name"] for entry in observations]
        assert len(observed) == len(set(observed)) and set(observed) == set(item["configurations"]), item["filename"]
        template = item["filename"] == "v1512-template-geometry.json"
        header = item["filename"] == "v1513-header-geometry.json"
        if template:
            assert report["style_id"] == TEMPLATE_STYLE and report["environment"] == "Android emulator"
            assert len(report["navigation_checks"]) == 3
            for check in report["navigation_checks"]:
                assert check["document_unchanged"] is check["undo_unchanged"] is check["redo_unchanged"] is True
                assert check["ignored_navigation_field"] == "playheadMs"
        elif not header:
            # The existing catalog/workspace/phone/import zero-warning gates are retained.
            assert all(entry["guardian_issues"] == 0 for entry in observations)
        assert all(entry["package"] == PACKAGE and entry["version_code"] == CODE for entry in observations)
        for entry in observations:
            if entry["name"] == "desktop-live-window-resize":
                workspace_presentation(directory, entry)
            if item["filename"] == "v1511-phone-geometry.json":
                phone_template(directory, entry)
            if template:
                template_presentation(directory, entry)
            if header:
                header_presentation(directory, report, entry)
    for name in screenshot_names():
        assert (directory / name).stat().st_size > 1000, ("Missing native screenshot", name)
    guardian_captures(directory)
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
    picker_presentation(directory, picker)
    control_appearance(directory)
    accessibility_presentation(directory)
    print("Retained catalog/workspace/import/template/Guardian evidence and v1.5.13 header/control/accessibility evidence; all 99 captures verified")


def prepare():
    release, test = read("v1.5.13/release.json"), read("v1.5.13/test-signature.json")
    provenance = read("qualification/build/apk-provenance.json")
    assert provenance["schema_version"] == 2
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
    assert re.search(r"^package: name='com\.blackice\.bc1\.preview' versionCode='57' versionName='1\.5\.13'\s", metadata)
    assert "application-label:'BLACK ICE'" in metadata
    test_metadata = (OUT / "TEST-APK-METADATA.txt").read_text()
    assert "package: name='com.blackice.bc1.preview.test'" in test_metadata
    test_manifest = (OUT / "TEST-APK-MANIFEST.txt").read_text()
    assert re.search(r'android:targetPackage\([^)]*\)="com\.blackice\.bc1\.preview"', test_manifest)
    build = read("qualification/build/qualification.json")
    assert build["tests"] >= MIN_JVM_TESTS and build["failures"] == build["errors"] == build["lint_errors"] == build["skipped"] == 0
    native_suite("qualification/device")
    installed = read("qualification/device/installed-apk-check.json")
    assert installed["result"] == "PASS" and installed["package"] == PACKAGE
    assert installed["installed_apk_sha256"] == installed["input_apk_sha256"] == release["ci_apk_sha256"]
    matrix("qualification/device/qa")
    review = read("v1.5.13/visual-review.json")
    assert review["source_commit"] == release["source_commit"] and review["result"] == "PASS"
    assert review["source_workflow_run"] == release["workflow_run"]
    assert review["qa_artifact_id"] == release["qa_artifact_id"]
    assert review["apk_sha256"] == release["ci_apk_sha256"]
    reviewed_files(review, "qualification/device/qa")
    print("Source, signed packages, original QA and reviewed screenshot hashes verified")


def complete():
    prepare()
    matrix()
    release = read("v1.5.13/release.json")
    upgrade = read(OUT / "upgrade-verification.json")
    upgrade_result(upgrade, sha(APK))
    count, preflight = native_suite(FINAL)
    installed = read(FINAL / "installed-apk-check.json")
    assert installed["result"] == "PASS" and installed["installed_apk_sha256"] == installed["input_apk_sha256"] == sha(APK)
    assert installed["package"] == PACKAGE
    shots = OUT / "screenshots"
    shots.mkdir(exist_ok=True)
    for name in sorted(screenshot_names()) + evidence_names():
        shutil.copy2(FINAL / "qa" / name, shots / name)
    shutil.copy2(MANIFEST, OUT / "visual-manifest.json")
    shutil.copy2("docs/CHANGELOG-v1.5.13.md", OUT / "CHANGELOG.md")
    build = read("qualification/build/qualification.json")
    repo = os.environ["GITHUB_REPOSITORY"]
    result = {
        "schema_version": 2, "version": VERSION, "version_code": CODE, "package": PACKAGE,
        "foundation_commit": BASE, "source_commit": release["source_commit"],
        "foundation_app_commit": PREVIOUS_SOURCE,
        "source_workflow_run": release["workflow_run"],
        "signed_workflow_run": int(os.environ["GITHUB_RUN_ID"]),
        "apk_sha256": sha(APK), "certificate_sha256": CERT,
        "jvm": build, "signed_android_tests": count, "signed_preflight_tests": preflight,
        "source_guardian_focused_tests": 1, "signed_guardian_focused_tests": 1,
        "source_ui_focused_tests": 2, "signed_ui_focused_tests": 2,
        "source_phone_focused_tests": 1, "signed_phone_focused_tests": 1,
        "exact_published_apk_installed_and_tested": True,
        "retained_preview_upgrade": True, "upgrade_from": "1.5.12 (56)",
        "previous_apk_sha256": PREVIOUS_APK_SHA256,
        "previous_signed_workflow_run": PREVIOUS_SIGNED_RUN,
        "previous_signed_artifact_id": PREVIOUS_SIGNED_ARTIFACT,
        "visual_review": read("v1.5.13/visual-review.json"),
        "visual_manifest_sha256": sha(MANIFEST), "required_visual_captures": len(screenshot_names()),
        "native_report_files": evidence_names(),
        "qualification": "automated-qualified Preview; physical-device validation pending",
        "physical_device_tested": False,
    }
    (OUT / "release.json").write_text(json.dumps(result, indent=2) + "\n")
    (OUT / "SHA256SUMS.txt").write_text(f"{result['apk_sha256']}  {APK.name}\n")
    (OUT / "QA.md").write_text(f"""# BLACK ICE v{VERSION} · build {CODE}

**Automated qualification passed for the exact retained-key APK. Physical-device validation remains pending.**

Foundation: verified v1.5.12 Guardian repair commit `{BASE}`. Qualified source: `{result['source_commit']}`.

- [Source build and regression](https://github.com/{repo}/actions/runs/{release['workflow_run']}).
- [Final signed-package regression and upgrade](https://github.com/{repo}/actions/runs/{result['signed_workflow_run']}).
- {build['tests']} JVM tests; zero failures/errors/skips; lint {build['lint_errors']} errors and {build['lint_warnings']} warnings.
- One focused Guardian check, two focused UI regressions, one focused phone check, {preflight} preflight tests and {count} full-suite Android tests on the final signed application in an API 35 emulator; each phase has its own evidence and a verified app-data reset before the next phase.
- Actual installed APK bytes were pulled back from the emulator and matched to the published SHA-256.
- Independent FFmpeg/FFprobe checks validate exported video/audio from the same signed suite.
- Retained-key v1.5.12 Guardian build 56 → v1.5.13 build 57 install-r upgrade passed with a saved project and media; no data clearing during the upgrade test. The prior APK is pinned to signed run {PREVIOUS_SIGNED_RUN}, artifact {PREVIOUS_SIGNED_ARTIFACT}, SHA-256 `{PREVIOUS_APK_SHA256}`; both installed versions were pulled back and matched to their exact input APKs.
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
    {"prepare": prepare, "matrix": lambda: matrix(Path(sys.argv[2]) if len(sys.argv) > 2 else FINAL / "qa"),
     "capture-names": lambda: print(json.dumps(sorted(screenshot_names()))),
     "guardian-focused": lambda: print(guardian_focused(FINAL, False)),
     "ui-focused": lambda: print(ui_focused(FINAL, False)),
     "phone-focused": lambda: print(phone_focused(FINAL, False)),
     "native": lambda: print(native_suite(FINAL)), "complete": complete}[sys.argv[1]]()
