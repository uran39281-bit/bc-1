#!/usr/bin/env python3
"""Fail closed when a Part 2 candidate carries Part 1 release identity."""

import json
from pathlib import Path
import sys


ROOT = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else Path.cwd()


def read(relative):
    path = ROOT / relative
    assert path.is_file(), f"Required Part 2 identity file is missing: {relative}"
    return path.read_text()


def contains(text, *required):
    for value in required:
        assert value in text, f"Missing Part 2 identity marker: {value}"


gradle = read("BC-1/app/build.gradle")
contains(gradle, "versionCode 60", "versionName '1.5.16'", "bc1Parallel60",
         "applicationIdSuffix '.preview60'", "'BLACK ICE 60'")

notes = read("BC-1/app/src/main/java/com/blackice/bc1/ReleaseNotes.java")
contains(notes, 'return "1.5.16"', '"Part 2 · Effects and motion"')

notes_test = read("BC-1/app/src/androidTest/java/com/blackice/bc1/ReleaseNotesTest.java")
contains(notes_test, '"com.blackice.bc1.preview60"', '"BLACK ICE 60"')

workflow = read(".github/workflows/bc-1-android.yml")
contains(workflow, "-Pbc1Parallel60", "com.blackice.bc1.preview60",
         "bc1-v1516-apk-provenance.py", "bc1-v1516-verify-candidate.py",
         "BLACK-ICE-1.5.16-build60-evaluation.apk",
         "BLACK-ICE-v1.5.16-part2-evaluation-qualified")
for forbidden in ("-Pbc1Parallel59", "com.blackice.bc1.preview59", "v1.5.15", "build59", "PART1"):
    assert forbidden not in workflow, f"Part 1 identity leaked into Part 2 workflow: {forbidden}"

provenance = read(".github/scripts/bc1-v1516-apk-provenance.py")
contains(provenance, '"version": "1.5.16"', '"version_code": 60',
         '"package": "com.blackice.bc1.preview60"',
         "versionName\\s+'1\\.5\\.16'")
assert "versionName\\s+'1\\.5\\.15'" not in provenance, \
       "Part 1 source assertion leaked into Part 2 provenance"

manifest = json.loads(read(".github/scripts/bc1-v1516-visual-manifest.json"))
assert manifest["version"] == "1.5.16" and manifest["version_code"] == 60, manifest

changelog = read("docs/CHANGELOG-v1.5.16-PART2.md")
contains(changelog, "# BLACK ICE v1.5.16 — Part 2 (build 60)")

print("Part 2 release identity is internally consistent: 1.5.16 (60), preview60")
