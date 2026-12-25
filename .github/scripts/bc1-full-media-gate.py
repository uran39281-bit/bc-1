"""Fail-closed release evidence gate. Does not itself execute the device tests."""
import hashlib
import json
import math
from pathlib import Path
import re
import sys

ROOT = Path("BC-1/app/src/main/java/com/blackice/bc1")
PRESET_CASES = frozenset(f"effect/66/{layer}/preset-keys" for layer in ("image", "video"))
EXPOSURE_CASES = PRESET_CASES | frozenset(f"effect/66/{layer}/parameter-keys" for layer in ("image", "video"))
RGB_SPLIT_CASES = frozenset(f"effect/46/{layer}/parameter-keys" for layer in ("image", "video"))
BASE_MOTION_LAB_CASES = frozenset(f"motion-lab/{name}/{layer}"
                             for name in ("zoom-pulse", "push-in", "pull-out", "drift-up")
                             for layer in ("image", "video"))
DIRECTIONAL_MOTION_CASES = frozenset(f"motion-lab/{name}/{layer}"
                                      for name in ("drift-down", "pan-left", "pan-right")
                                      for layer in ("image", "video"))
ROLL_MOTION_CASES = frozenset(f"motion-lab/{name}/{layer}"
                               for name in ("roll-in-left", "roll-in-right")
                               for layer in ("image", "video"))
DOLLY_CASES = frozenset(f"motion-lab/dolly-zoom/{layer}" for layer in ("image","video"))
MOTION_LAB_CASES = BASE_MOTION_LAB_CASES | DIRECTIONAL_MOTION_CASES | ROLL_MOTION_CASES | DOLLY_CASES
GRAIN_CASES = frozenset(f"effect/42/{layer}/{variant}/static" for layer in ("image", "video")
                         for variant in ("fine-grain", "coarse-grain"))
BW_LEVELS_BASE_CASES = frozenset(f"effect/86/{layer}/{scenario}" for layer in ("image", "video")
                            for scenario in ("static", "intensity-keys"))
BW_LEVELS_PARAMETER_CASES = frozenset(f"effect/86/{layer}/parameter-keys" for layer in ("image", "video"))
BW_LEVELS_CASES = BW_LEVELS_BASE_CASES | BW_LEVELS_PARAMETER_CASES
DARK_MASK_BASE_CASES = frozenset(f"effect/87/{layer}/{scenario}" for layer in ("image", "video")
                            for scenario in ("static", "intensity-keys"))
DARK_MASK_PARAMETER_CASES = frozenset(f"effect/87/{layer}/parameter-keys" for layer in ("image", "video"))
DARK_MASK_CASES = DARK_MASK_BASE_CASES | DARK_MASK_PARAMETER_CASES
# One distinctly observable named-control curve in each of the five new
# creative modes; independent image/video routes at fixed strength.
PART2_PARAMETER_CASES = frozenset(f"effect/{effect}/{layer}/parameter-keys"
    for effect in (81, 82, 83, 84, 85) for layer in ("image", "video"))

TEXT_PATH_CASES = frozenset(f"text-path/{layer}/static" for layer in ("image","video"))

SPLIT_SCREEN_CASES = frozenset(
    [f"split-screen/{count}/{layer}/static" for count in (2,3,4) for layer in ("image","video")]
    + [f"split-screen/{count}/{layout}/{layer}/static" for count,layout in ((2,"stacked"),(3,"three-top")) for layer in ("image","video")])

VISUALIZER_CASES = frozenset(f"audio-visualizer/{layer}/source-window" for layer in ("image","video"))

def require(condition, message):
    if not condition:
        raise SystemExit("RELEASE BLOCKED: " + message)

def inventory():
    groups = (ROOT / "core/EffectGroups.java").read_text()
    catalog = (ROOT / "core/EffectCatalog.java").read_text()
    motion = (ROOT / "editor/Motion.java").read_text()
    entries = re.findall(r'\b(m|legacy)\("([^"]+)",\s*(\d+)\)', groups)
    names = re.search(r'String\[\] NAMES\s*=\s*\{(.*?)\};', catalog, re.S)
    require(names is not None, "effect catalog cannot be parsed")
    ids = {int(num) for _, _, num in entries}
    count = len(re.findall(r'"[^"]+"', names.group(1)))
    require(ids == set(range(1, count)), "catalog and group ID inventory disagree")
    props = re.search(r'String\[\] PROPERTIES\s*=\s*\{(.*?)\}', motion, re.S)
    require(props is not None, "motion properties cannot be parsed")
    properties = re.findall(r'"([^"]+)"', props.group(1))
    require(len(properties) == int(re.search(r'COUNT=(\d+)', motion).group(1)), "motion count mismatch")
    cases = set()
    for effect in ids:
        for layer in ("image", "video"):
            for scenario in ("static", "intensity-keys"):
                cases.add(f"effect/{effect}/{layer}/{scenario}")
    for prop in properties:
        cases.add(f"keyframe/{prop}/linear")
        cases.add(f"keyframe/{prop}/easing")
        cases.add(f"keyframe/{prop}/trim-seek-resume")
    for variant in ("tone-copy", "imported-lut", "rgb-curves", "picker-remove",
                    "picker-keep", "picker-replace", "picker-brightness-only",
                    "picker-multiple-samples", "stack-order", "stack-mix-bypass",
                    "opacity-0-to-100-3883ms", "opacity-hdr-compat", "audio-volume"):
        cases.add(f"scenario/{variant}")
    require(BW_LEVELS_BASE_CASES <= cases, "B&W Levels routes missing from the catalog")
    require(DARK_MASK_BASE_CASES <= cases, "Dark Mask routes missing from the catalog")
    return cases | EXPOSURE_CASES | RGB_SPLIT_CASES | MOTION_LAB_CASES | GRAIN_CASES | BW_LEVELS_PARAMETER_CASES | DARK_MASK_PARAMETER_CASES | PART2_PARAMETER_CASES | TEXT_PATH_CASES | VISUALIZER_CASES | SPLIT_SCREEN_CASES, entries, properties

def verify_sample(sample):
    require(isinstance(sample, dict), "invalid measurement")
    values = [sample.get(k) for k in ("time_ms", "expected", "actual", "tolerance")]
    require(all(type(v) in (int, float) and math.isfinite(v) for v in values),
            "measurement lacks finite timing/expected/actual/tolerance")
    time, expected, actual, tolerance = values
    require(time >= 0 and tolerance >= 0 and abs(actual - expected) <= tolerance,
            "measurement outside expected tolerance")
    return time

def main(folder):
    cases, entries, properties = inventory()
    print(f"Required baseline: {len(cases)} cases; {len(entries)} effect IDs; {len(properties)} keyframe properties")
    provenance = json.loads((folder / "build/apk-provenance.json").read_text())
    # Only the explicit user-reported opacity case is supplied by this adapter.
    # The original instrumentation evidence is preserved; no other case is inferred.
    from opacity_evidence import verify as verify_opacity
    opacity_path = folder / "device/BC-1-GPU-test-reports-workspace/qa/opacity-3883-measurements.json"
    opacity = verify_opacity(folder, provenance)
    reports = [(opacity_path, opacity)]
    import runpy
    media = runpy.run_path(str(Path(__file__).with_name("bc1-media-cases.py")))
    reports.extend(media["reports"](folder, provenance))
    require(set(folder.rglob("full-media-qc.json")) == {p for p, _ in reports[1:]},
            "unexpected media report outside the assigned shards")
    passed = set()
    for path, report in reports:
        require(report.get("source_commit") == provenance["source_commit"] and
                report.get("apk_sha256") == provenance["files"]["application"]["sha256"],
                "QC report is for a different build")
        for row in report.get("cases", []):
            case = row.get("id")
            require(case in cases and case not in passed, f"unknown or duplicate case: {case}")
            require(row.get("status") == "PASS", f"{case}: skipped, failed, or incomplete")
            for phase, method in (("playback", "running-surface-or-audio-capture"),
                                  ("export", "decoded-export")):
                result = row.get(phase, {})
                require(result.get("method") == method, f"{case}: wrong {phase} method")
                require(result.get("test_id") and result.get("metric"), f"{case}: missing test/metric identity")
                samples = result.get("samples", [])
                times = [verify_sample(s) for s in samples]
                require(len(set(times)) >= 3 and times == sorted(times), f"{case}: missing timed samples")
                evidence = result.get("evidence", [])
                require(evidence, f"{case}: missing {phase} evidence")
                for item in evidence:
                    f = (path.parent / item["path"]).resolve()
                    require(f.is_relative_to(path.parent.resolve()) and f.is_file() and f.stat().st_size > 0,
                            f"{case}: missing or invalid evidence file")
                    require(hashlib.sha256(f.read_bytes()).hexdigest() == item["sha256"],
                            f"{case}: evidence hash mismatch")
            passed.add(case)
    print(f"Verified {len(passed)}/{len(cases)} baseline cases against exact APK")
    missing = sorted(cases - passed)
    require(not missing, f"{len(missing)} missing cases: " + ", ".join(missing))
    frame_identity = media["check_frame_identity"](folder)
    (folder / "full-media-qc-cases.json").write_text(json.dumps([
        {"report": str(path.relative_to(folder)), "results": report} for path, report in reports
    ], indent=2, allow_nan=False) + "\n")
    (folder / "full-media-qc-summary.json").write_text(json.dumps({
        "source_commit": provenance["source_commit"],
        "apk_sha256": provenance["files"]["application"]["sha256"],
        "required_baseline_cases": len(cases), "passed": len(passed),
        "effect_inventory": entries, "motion_properties": properties,
        "frame_identity": frame_identity,
        "status": "BASELINE_EVIDENCE_COMPLETE"
    }, indent=2) + "\n")

if __name__ == "__main__":
    main(Path(sys.argv[1]))
