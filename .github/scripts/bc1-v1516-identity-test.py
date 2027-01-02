#!/usr/bin/env python3
"""Verify that the editor workflow exercises the retained Candidate install identity."""

import json
from pathlib import Path
import re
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
workflow = read(".github/workflows/bc-1-android.yml")
# PRIME accepted the published build 60 at 593b430e. It occupies preview60.
# Derive the actual package selected by the build command rather than
# accepting a filename/label that merely claims to install separately.
selected = re.findall(r"(?m)^\s*run: gradle --no-daemon -P(\w+) testDebugUnitTest\b", workflow)
assert len(selected) == 1, "Expected one tested application variant"
base = re.search(r"(?m)^\s*applicationId '([^']+)'", gradle)
suffix = re.search(r"if \(project\.hasProperty\('" + re.escape(selected[0])
                   + r"'\)\) applicationIdSuffix '([^']+)'", gradle)
assert base and suffix, "Cannot establish selected variant's package"
selected_package = base[1] + suffix[1]
assert selected_package != "com.blackice.bc1.preview60", (
    "Part 2 would replace or collide with PRIME's installed Part 1 build 60")
assert selected_package == "com.blackice.bc1.candidate", selected_package
contains(gradle, "versionCode 61", "versionName '1.6.0'", "bc1Part2",
         "applicationIdSuffix '.part2'", "'BLACK ICE Part 2'",
         "if (project.hasProperty('bc1Candidate')) launcher = 'BLACK ICE Candidate'",
         "project.hasProperty('bc1Part2') || project.hasProperty('bc1Candidate')",
         "hasProperty('bc1Parallel60')) throw new GradleException")

notes = read("BC-1/app/src/main/java/com/blackice/bc1/ReleaseNotes.java")
contains(notes, 'return "1.6.0"', '"1.6.0 · Editor controls"', '"Part 2 · Effects and motion"')

notes_test = read("BC-1/app/src/androidTest/java/com/blackice/bc1/ReleaseNotesTest.java")
contains(notes_test, '"com.blackice.bc1.part2"', '"BLACK ICE Part 2"',
         '"com.blackice.bc1.candidate"', '"BLACK ICE Candidate"')

contains(workflow, "-Pbc1Candidate", "com.blackice.bc1.candidate",
         "bc1-v1516-apk-provenance.py", "bc1-v1516-verify-candidate.py",
         "BLACK-ICE-Candidate-v1.6.0-61.apk",
         "BLACK-ICE-v1.6.0-candidate-qualified", "BLACK-ICE-v1.6.0-test-bundle",
         "docs/CHANGELOG-v1.6.0-PART2.md",
         "cancel-in-progress: ${{ github.ref_name != 'black-ice-v1.5.16-part2' && github.ref_name != 'black-ice-v1.6.0-editor-update' }}")
# Legacy signing credentials stay restricted to the original branch. Only the
# public pin is shared with the separately approved editor signing environment.
for key, source in [("KEYSTORE_B64", "secrets"), ("KEYSTORE_PASSWORD", "secrets"), ("SIGNER_SHA256", "vars")]:
    name = "BC1_PART2_" + key
    expected = name + ": ${{ github.ref_name == 'black-ice-v1.5.16-part2' && " + source + "." + name + " || '' }}"
    allowed = [expected]
    if key == "SIGNER_SHA256":
        allowed.append("EDITOR_PIN: ${{ vars.BC1_PART2_SIGNER_SHA256 }}")
        # The final gate also compares the public fingerprint with the repository variable.
        allowed.append("BC1_PART2_SIGNER_SHA256: ${{ vars.BC1_PART2_SIGNER_SHA256 }}")
    assert [line.strip() for line in workflow.splitlines() if name in line] == allowed, name

# Ordinary QC never signs permanently; a subsequent protected dispatch must
# identify a single QC-qualified commit, run on a fresh runner, and re-test signed bytes.
compile_job, package_job = workflow.split("\n  build:\n")
package_job, device_jobs = package_job.split("\n  gpu-tests:\n")
contains(compile_job, 'test "$GITHUB_EVENT_NAME" = workflow_dispatch',
         'test "$GITHUB_REPOSITORY" = uran39281-bit/bc-1',
         'test "$GITHUB_REF" = refs/heads/black-ice-v1.6.0-editor-update',
         'test "$GITHUB_REF_PROTECTED" = true',
         'test "$GITHUB_ACTOR" = "$GITHUB_TRIGGERING_ACTOR"',
         'test "$GITHUB_ACTOR" = "$GITHUB_REPOSITORY_OWNER" || test "$GITHUB_ACTOR" = \'github-actions[bot]\'',
         "qc_verified_sha: ${{ steps.prior-qc.outputs.verified_sha }}",
         "bc1-verify-prior-qc.py",
         'test "$REQUESTED_SHA" = "$GITHUB_SHA"', "BC1_EDITOR_DISTRIBUTION: 'true'")
contains(gradle, "System.getenv('BC1_EDITOR_DISTRIBUTION') == 'true'", "debuggable false", "jniDebuggable false")
contains(package_job, "/tools/candidate-cert.sha256", "needs: compile", "runs-on: ubuntu-latest",
         "name: ${{ inputs.release_sha != '' && 'black-ice-v160-signing' || 'black-ice-ci' }}",
         "if: inputs.release_sha == ''", "if: inputs.release_sha != ''",
         "QC_VERIFIED_SHA: ${{ needs.compile.outputs.qc_verified_sha }}",
         "BC1_EDITOR_DISTRIBUTION: 'true'")
assert package_job.index("bc1-part2-sign.py sign-editor") < package_job.index("bc1-v1516-apk-provenance.py record") < package_job.index("bc1-v1516-verify-candidate.py")
for name in ("BLACK_ICE_V160_P12", "BLACK_ICE_V160_PASSWORD"):
    assert workflow.count(name) == 1 and "secrets." + name in package_job
    assert name not in compile_job and name not in device_jobs
assert "gradle --" not in package_job
assert device_jobs.count("needs: build") == 3
quality, dispatch_release = device_jobs.split("\n  request-permanent-signing:\n")
dispatch, release = dispatch_release.split("\n  release-qualification:\n")
contains(quality, "quality-qualification:", "Verify APK and full playback/export coverage",
         "name: BC-1-qualified-qc-evidence",
         "needs: [build, verify-device-results, editor-regressions, media-playback-export]")
quality_job = quality.split("\n  quality-qualification:\n")[1]
contains(quality_job, "if: ${{ always() }}", "Require every prerequisite QC job to succeed")
contains(quality_job, "BUILD_RESULT: ${{ needs.build.result }}", "test \"$BUILD_RESULT\" = success")
contains(quality_job, "DEVICE_RESULT: ${{ needs.verify-device-results.result }}", "test \"$DEVICE_RESULT\" = success")
contains(quality_job, "EDITOR_RESULT: ${{ needs.editor-regressions.result }}", "test \"$EDITOR_RESULT\" = success")
contains(quality_job, "MEDIA_RESULT: ${{ needs.media-playback-export.result }}", "test \"$MEDIA_RESULT\" = success")
assert quality_job.index("Require every prerequisite QC job to succeed") < quality_job.index("actions/checkout@v4")
contains(dispatch, "jq -r --argjson current \"$GITHUB_RUN_ID\"", "select(.id != $current and")
contains(dispatch, "needs: quality-qualification", "github.ref_protected",
         "inputs.release_sha == ''", "github.ref == 'refs/heads/black-ice-v1.6.0-editor-update'",
         "actions: write", "qc_run_id:$run")
assert workflow.count("actions: write") == 1
contains(release, "needs: [build, quality-qualification]",
         "if: inputs.release_sha != '' || github.ref_name == 'black-ice-v1.5.16-part2'",
         "Require permanent signing before delivery", "BC-1-qualified-qc-evidence")
assert release.index("Require permanent signing before delivery") < release.index("Stage qualified APK")
assert "BLACK-ICE-v1.6.0-candidate-qualified" not in quality + dispatch
assert "secrets." not in dispatch + release

for forbidden in ("-Pbc1Parallel59", "com.blackice.bc1.preview59", "v1.5.15", "build59", "PART1",
                  "-Pbc1Part2", "com.blackice.bc1.part2", "BLACK-ICE-Part2-v1.6.0-61.apk",
                  "BLACK-ICE-v1.6.0-part2-qualified",
                  "-Pbc1Parallel60", "com.blackice.bc1.preview60", "evaluation-qualified",
                  "BLACK-ICE-v1.5.16-", "BLACK-ICE-Part2-v1.5.16-", "docs/CHANGELOG-v1.5.16-"):
    assert forbidden not in workflow, f"Obsolete identity leaked into Candidate workflow: {forbidden}"

for path in ("bc1-media-device.sh", "bc1-v1516-regressions.sh", "bc1-v1516-checks.py",
             "bc1-v1516-verify-candidate.py", "bc1-device-checks.sh"):
    runner = read(".github/scripts/" + path)
    contains(runner, selected_package)
    if path in ("bc1-media-device.sh", "bc1-v1516-regressions.sh"):
        contains(runner, "export BC1_TEST_PACKAGE=" + selected_package)
    assert "com.blackice.bc1.preview60" not in runner, f"Part 1 package in {path}"

provenance = read(".github/scripts/bc1-v1516-apk-provenance.py")
contains(provenance, '"version": "1.6.0"', '"version_code": 61',
         '"package": "com.blackice.bc1.candidate"',
         "versionName\\s+'1\\.6\\.0'")
assert "versionName\\s+'1\\.5\\.15'" not in provenance, \
       "Part 1 source assertion leaked into Part 2 provenance"

contains(read(".github/scripts/bc1-v1516-verify-candidate.py"),
         "('com.blackice.bc1.candidate', '1.6.0', 61)", "'BLACK ICE Candidate'")
contains(read(".github/scripts/bc1-v1516-checks.py"), '"1.6.0", 61, "com.blackice.bc1.candidate"')

manifest = json.loads(read(".github/scripts/bc1-v1516-visual-manifest.json"))
assert manifest["version"] == "1.6.0" and manifest["version_code"] == 61, manifest

changelog = read("docs/CHANGELOG-v1.6.0-PART2.md")
contains(changelog, "# BLACK ICE v1.6.0 — Part 2 (build 61)", selected_package)

print("Part 2 release identity is internally consistent: 1.6.0 (61), candidate")
