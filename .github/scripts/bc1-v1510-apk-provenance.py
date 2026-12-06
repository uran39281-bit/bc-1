"""Tie the shipped APK bytes to the application installed by the regression job."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys

ROOT = Path("BC-1/app/build")
APKS = {
    "application": ROOT / "outputs/apk/debug/app-debug.apk",
    "instrumentation": ROOT / "outputs/apk/androidTest/debug/app-debug-androidTest.apk",
}
BASE = "51cb04015448034d6bc949772ab1a19d3d7dd603"


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def source_sha():
    return os.environ.get("GITHUB_SHA") or subprocess.check_output(
        ["git", "rev-parse", "HEAD"], text=True).strip()


def record():
    gradle = Path("BC-1/app/build.gradle").read_text()
    assert re.search(r"versionCode\s+54\b", gradle)
    assert re.search(r"versionName\s+'1\.5\.10'", gradle)
    result = {
        "version": "1.5.10", "version_code": 54,
        "package": "com.blackice.bc1.preview",
        "foundation_commit": BASE, "source_commit": source_sha(),
        "files": {key: {"sha256": sha256(path), "size_bytes": path.stat().st_size}
                  for key, path in APKS.items()},
    }
    output = ROOT / "reports/apk-provenance.json"
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result, indent=2))


def verify(path):
    result = json.loads(Path(path).read_text())
    assert result["source_commit"] == source_sha(), "APK source differs from tested commit"
    assert result["foundation_commit"] == BASE
    assert (result["version"], result["version_code"], result["package"]) == (
        "1.5.10", 54, "com.blackice.bc1.preview")
    for key, apk in APKS.items():
        assert sha256(apk) == result["files"][key]["sha256"], f"Wrong {key} APK bytes"
        assert apk.stat().st_size == result["files"][key]["size_bytes"]
    output = ROOT / "reports/androidTests/installed-apk-provenance.json"
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(result, indent=2) + "\n")
    print("Exact application and instrumentation APK bytes verified for", result["source_commit"])


if __name__ == "__main__":
    if sys.argv[1] == "record":
        record()
    elif sys.argv[1] == "verify":
        verify(sys.argv[2])
    else:
        raise SystemExit("Use record or verify <provenance.json>")
