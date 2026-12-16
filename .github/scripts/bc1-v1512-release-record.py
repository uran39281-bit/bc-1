"""Fail-closed evidence checks for BLACK ICE 1.5.12's retained-key release."""
import hashlib
import json
import math
import os
from pathlib import Path
import re
import shutil
import struct
import sys

VERSION = "1.5.12"
CODE = 56
PACKAGE = "com.blackice.bc1.preview"
CERT = "3c578586198b9ebadd9496d38e25851ec0e90d918684dc4994e03d1d7f29a29d"
BASE = "515c6e6e339e0fc8fc5f3122a9cf931fcf753d64"
OUT = Path("publish")
FINAL = Path("BC-1/app/build/reports/androidTests")
APK = OUT / "BLACK-ICE-v1.5.12-Preview-build56.apk"
MANIFEST = Path(".github/scripts/bc1-v1512-visual-manifest.json")
MIN_ANDROID_TESTS = 151
MIN_PREFLIGHT_TESTS = 48
REQUIRED_NEW_CLASSES = {"com.blackice.bc1.PhoneWorkspacePolishTest", "com.blackice.bc1.ImportMediaSelectionTest", "com.blackice.bc1.DeviceFilesImportTest", "com.blackice.bc1.MediaPoolImportTest", "com.blackice.bc1.TemplateConsistencyTest", "com.blackice.bc1.MenuConsistencyTest", "com.blackice.bc1.Workspace144Test"}
PREVIOUS_APK_SHA256 = "66adb3ed613d0748f5fb45c84bf6bcc81f4c79b735bade7e43fe031ab7a47e20"
TEMPLATE_STYLE = "black-ice-compact-v1512"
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
    assert value["version"] == VERSION and value["version_code"] == CODE
    groups = value["screenshots"]
    assert set(groups) == {"v1510-catalog", "v1510-workspace", "v1511-phone", "v1511-import", "v1511", "v1512-template"}
    assert len(groups["v1510-catalog"]) == 13 and len(groups["v1510-workspace"]) == 15
    assert len(groups["v1511-phone"]) == len(groups["v1511-import"]) == 6
    assert set(groups["v1511"]) == {"patch-notes", "device-files-picker"}
    assert len(groups["v1512-template"]) == 35 and set(groups["v1512-template"]) == TEMPLATE_NAMES
    assert value["system_picker_evidence"] == "v1511-device-files-evidence.json"
    names = [f"{prefix}-{name}.png" for prefix, items in groups.items() for name in items]
    assert len(names) == len(set(names)) == 77 and all(re.fullmatch(r"v151[012]-[a-z0-9-]+\.png", name) for name in names)
    assert "v1510-catalog-compact-expanded-timeline.png" in names
    geometry = value["geometry"]
    assert len(geometry) == 5 and len({item["filename"] for item in geometry}) == 5
    for item in geometry:
        assert re.fullmatch(r"v151[012]-[a-z0-9-]+-geometry\.json", item["filename"])
        assert item["configurations"] and len(item["configurations"]) == len(set(item["configurations"]))
        assert all(item["screenshot_prefix"] + name + ".png" in names for name in item["configurations"])
    template_geometry = next(item for item in geometry if item["filename"] == "v1512-template-geometry.json")
    assert template_geometry["screenshot_prefix"] == "v1512-template-" and set(template_geometry["configurations"]) == TEMPLATE_NAMES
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
        assert item["result"] == "PASS", ("Screenshot did not pass visual review", item["filename"])
        assert isinstance(item["sha256"], str) and re.fullmatch(r"[0-9a-f]{64}", item["sha256"])
        if directory is not None:
            assert sha(Path(directory) / item["filename"]) == item["sha256"], ("Reviewed screenshot changed", item["filename"])
    return {item["filename"]: item["sha256"] for item in items}


def native_suite(directory):
    directory = Path(directory)
    ui_focused(directory)
    phone_focused(directory)
    full = passed(directory / "instrumentation.txt", MIN_ANDROID_TESTS)
    preflight = passed(directory / "inspector-preflight.txt", MIN_PREFLIGHT_TESTS)
    for filename in ["instrumentation.txt", "inspector-preflight.txt"]:
        classes = set(re.findall(r"^INSTRUMENTATION_STATUS: class=(\S+)\s*$", (directory / filename).read_text(), re.M))
        assert REQUIRED_NEW_CLASSES <= classes, (filename, "Required phone/import/template tests did not run", REQUIRED_NEW_CLASSES - classes)
    assert (directory / "preflight/reset.txt").read_text().strip() == "Success", "Full-suite project store must be independent of preflight"
    return full, preflight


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


def upgrade_result(upgrade, signed_hash):
    assert upgrade["result"] == "PASS" and upgrade["package"] == PACKAGE
    assert upgrade["from_version"] == "1.5.11 (55)" and upgrade["to_version"] == "1.5.12 (56)"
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
    assert len(controls) == 5 and [item["action"] for item in controls] == ["phone-transport-" + action for action in ["undo", "redo", "backward", "play", "forward"]]
    target = math.floor(48 * entry["density"] / 160 + .5)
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
            assert border in {0xff213548, 0xff48e59f, 0xff192b3a, 0xff7cd5f3}
            if control["clickable"] and "text_argb" in control:
                assert control["text_argb"] & 0xffffffff == (0xfff2f6fa if control["enabled"] else 0xff526174), control["label"]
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


def matrix(directory=FINAL / "qa"):
    directory = Path(directory)
    for item in manifest()["geometry"]:
        report = read(directory / item["filename"])
        assert report["physical_device_tested"] is False
        observations = report["observations"]
        observed = [entry["name"] for entry in observations]
        assert len(observed) == len(set(observed)) and set(observed) == set(item["configurations"]), item["filename"]
        template = item["filename"] == "v1512-template-geometry.json"
        if template:
            assert report["style_id"] == TEMPLATE_STYLE and report["environment"] == "Android emulator"
            assert len(report["navigation_checks"]) == 3
            for check in report["navigation_checks"]:
                assert check["document_unchanged"] is check["undo_unchanged"] is check["redo_unchanged"] is True
                assert check["ignored_navigation_field"] == "playheadMs"
        else:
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
    picker_presentation(directory, picker)
    print("Native catalog, workspace, centered phone transport, darker outline, import and compact template geometry; all 77 captures verified")


def prepare():
    release, test = read("v1.5.12/release.json"), read("v1.5.12/test-signature.json")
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
    assert re.search(r"^package: name='com\.blackice\.bc1\.preview' versionCode='56' versionName='1\.5\.12'\s", metadata)
    assert "application-label:'BLACK ICE'" in metadata
    test_metadata = (OUT / "TEST-APK-METADATA.txt").read_text()
    assert "package: name='com.blackice.bc1.preview.test'" in test_metadata
    test_manifest = (OUT / "TEST-APK-MANIFEST.txt").read_text()
    assert re.search(r'android:targetPackage\([^)]*\)="com\.blackice\.bc1\.preview"', test_manifest)
    build = read("qualification/build/qualification.json")
    assert build["tests"] >= 334 and build["failures"] == build["errors"] == build["lint_errors"] == build["skipped"] == 0
    native_suite("qualification/device")
    installed = read("qualification/device/installed-apk-check.json")
    assert installed["result"] == "PASS" and installed["package"] == PACKAGE
    assert installed["installed_apk_sha256"] == installed["input_apk_sha256"] == release["ci_apk_sha256"]
    matrix("qualification/device/qa")
    review = read("v1.5.12/visual-review.json")
    assert review["source_commit"] == release["source_commit"] and review["result"] == "PASS"
    assert review["source_workflow_run"] == release["workflow_run"]
    assert review["qa_artifact_id"] == release["qa_artifact_id"]
    assert review["apk_sha256"] == release["ci_apk_sha256"]
    reviewed_files(review, "qualification/device/qa")
    print("Source, signed packages, original QA and reviewed screenshot hashes verified")


def complete():
    prepare()
    matrix()
    release = read("v1.5.12/release.json")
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
    shutil.copy2("docs/CHANGELOG-v1.5.12.md", OUT / "CHANGELOG.md")
    build = read("qualification/build/qualification.json")
    repo = os.environ["GITHUB_REPOSITORY"]
    result = {
        "version": VERSION, "version_code": CODE, "package": PACKAGE,
        "foundation_commit": BASE, "source_commit": release["source_commit"],
        "foundation_app_commit": "3ead4b5d9c0bb4ecf718e6a9d886266d7587214f",
        "source_workflow_run": release["workflow_run"],
        "signed_workflow_run": int(os.environ["GITHUB_RUN_ID"]),
        "apk_sha256": sha(APK), "certificate_sha256": CERT,
        "jvm": build, "signed_android_tests": count, "signed_preflight_tests": preflight,
        "source_phone_focused_tests": 1, "signed_phone_focused_tests": 1,
        "exact_published_apk_installed_and_tested": True,
        "retained_preview_upgrade": True, "upgrade_from": "1.5.11 (55)",
        "visual_review": read("v1.5.12/visual-review.json"),
        "visual_manifest_sha256": sha(MANIFEST), "required_visual_captures": len(screenshot_names()),
        "qualification": "automated-qualified Preview; physical-device validation pending",
        "physical_device_tested": False,
    }
    (OUT / "release.json").write_text(json.dumps(result, indent=2) + "\n")
    (OUT / "SHA256SUMS.txt").write_text(f"{result['apk_sha256']}  {APK.name}\n")
    (OUT / "QA.md").write_text(f"""# BLACK ICE v{VERSION} · build {CODE}

**Automated qualification passed for the exact retained-key APK. Physical-device validation remains pending.**

Foundation: published v1.5.11 development commit `{BASE}`. Qualified source: `{result['source_commit']}`.

- [Source build and regression](https://github.com/{repo}/actions/runs/{release['workflow_run']}).
- [Final signed-package regression and upgrade](https://github.com/{repo}/actions/runs/{result['signed_workflow_run']}).
- {build['tests']} JVM tests; zero failures/errors/skips; lint {build['lint_errors']} errors and {build['lint_warnings']} warnings.
- Two separate focused UI regressions, one focused phone check, {preflight} preflight tests and {count} full-suite Android tests on the final signed application in an API 35 emulator; each phase has its own evidence and a verified app-data reset before the next phase.
- Actual installed APK bytes were pulled back from the emulator and matched to the published SHA-256.
- Independent FFmpeg/FFprobe checks validate exported video/audio from the same signed suite.
- Retained-key v1.5.11 build 55 → v1.5.12 build 56 install-r upgrade passed with a saved project and media; no data clearing during the upgrade test.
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
     "ui-focused": lambda: print(ui_focused(FINAL, False)),
     "phone-focused": lambda: print(phone_focused(FINAL, False)),
     "native": lambda: print(native_suite(FINAL)), "complete": complete}[sys.argv[1]]()
