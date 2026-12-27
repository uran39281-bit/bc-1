"""Tie the shipped APK bytes to the application installed by the regression job."""
import hashlib
import json
import os
from pathlib import Path
import re
import shlex
import subprocess
import sys
import tempfile
import time

ROOT = Path("BC-1/app/build")
APKS = {
    "application": ROOT / "outputs/apk/debug/app-debug.apk",
    "instrumentation": ROOT / "outputs/apk/androidTest/debug/app-debug-androidTest.apk",
}
BASE = "f455c66f374001e07c39206fd7c4ea305e636af8"


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def source_sha():
    return os.environ.get("GITHUB_SHA") or subprocess.check_output(
        ["git", "rev-parse", "HEAD"], text=True).strip()


def record():
    gradle = Path("BC-1/app/build.gradle").read_text()
    assert re.search(r"versionCode\s+61\b", gradle)
    assert re.search(r"versionName\s+'1\.6\.0'", gradle)
    result = {
        "schema_version": 2, "version": "1.6.0", "version_code": 61,
        "package": "com.blackice.bc1.candidate",
        "foundation_commit": BASE, "source_commit": source_sha(),
        "visual_manifest_sha256": sha256(Path(".github/scripts/bc1-v1516-visual-manifest.json")),
        "files": {key: {"sha256": sha256(path), "size_bytes": path.stat().st_size}
                  for key, path in APKS.items()},
    }
    output = ROOT / "reports/apk-provenance.json"
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result, indent=2))


def verify(path):
    result = json.loads(Path(path).read_text())
    assert result["schema_version"] == 2
    assert result["source_commit"] == source_sha(), "APK source differs from tested commit"
    assert result["foundation_commit"] == BASE
    assert result["visual_manifest_sha256"] == sha256(Path(".github/scripts/bc1-v1516-visual-manifest.json"))
    assert (result["version"], result["version_code"], result["package"]) == (
        "1.6.0", 61, "com.blackice.bc1.candidate")
    for key, apk in APKS.items():
        assert sha256(apk) == result["files"][key]["sha256"], f"Wrong {key} APK bytes"
        assert apk.stat().st_size == result["files"][key]["size_bytes"]
    output = ROOT / "reports/androidTests/installed-apk-provenance.json"
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(result, indent=2) + "\n")
    print("Exact application and instrumentation APK bytes verified for", result["source_commit"])


def pull_blocks(path, destination, size):
    # A long binary stream can break even when short shell commands still work.
    # Bound the whole fallback, not each block. Discard partial writes on retry.
    block = 2 * 1024 * 1024
    deadline = time.monotonic() + 60
    retries = 2
    with destination.open("xb", buffering=0) as stream:
        # Request one more block at an exact boundary to prove EOF, not just a prefix.
        for offset in range(0, size + 1, block):
            cmd = ["adb", "shell", "-T", "dd", "if=" + shlex.quote(path),
                   f"bs={block}", f"skip={offset // block}", "count=1"]
            while True:
                remaining = deadline - time.monotonic()
                if remaining <= 0:
                    raise subprocess.TimeoutExpired(cmd, 60)
                try:
                    subprocess.run(cmd, check=True, stdout=stream, stderr=subprocess.PIPE,
                                   timeout=remaining)
                    break
                except subprocess.CalledProcessError as error:
                    if not retries:
                        raise
                    print(f"Interrupted APK read at byte {offset}: {error} {error.stderr!r}",
                          file=sys.stderr)
                    retries -= 1
                    stream.seek(offset)
                    stream.truncate()
            if stream.tell() - offset != min(block, size - offset):
                raise AssertionError(f"Unexpected installed APK length at byte {offset}")


def installed():
    package = os.environ.get("BC1_TEST_PACKAGE", "com.blackice.bc1.candidate")
    output = ROOT / "reports/androidTests/installed-apk-check.json"
    output.unlink(missing_ok=True)
    if package not in ("com.blackice.bc1.part2", "com.blackice.bc1.candidate"):
        raise AssertionError("Unexpected test package")
    provenance = output.with_name("installed-apk-provenance.json")
    if provenance.exists() and package != json.loads(provenance.read_text())["package"]:
        raise AssertionError("Device package differs from the verified build")
    with tempfile.TemporaryDirectory() as folder:
        pulled = Path(folder) / "installed.apk"
        methods = ("pull", "pull", "cat", "blocks")
        for attempt, method in enumerate(methods):
            pulled.unlink(missing_ok=True)
            try:
                # Refresh the path after an ADB transport failure; never reuse a partial pull.
                response = subprocess.run(["adb", "shell", "pm", "path", package],
                                          check=True, capture_output=True, text=True, timeout=30)
                paths = [line.removeprefix("package:").strip() for line in response.stdout.splitlines()
                         if line.startswith("package:")]
                if len(paths) != 1 or not paths[0].startswith("/") or not paths[0].endswith(".apk"):
                    raise AssertionError("Expected one installed base APK")
                if method == "pull":
                    subprocess.run(["adb", "pull", paths[0], str(pulled)],
                                   check=True, capture_output=True, text=True, timeout=60)
                elif method == "cat":
                    # Use a non-PTY shell so binary output and stderr stay separate.
                    with pulled.open("xb") as stream:
                        subprocess.run(["adb", "shell", "-T", "cat", shlex.quote(paths[0])],
                                       check=True, stdout=stream, stderr=subprocess.PIPE, timeout=60)
                else:
                    pull_blocks(paths[0], pulled, APKS["application"].stat().st_size)
                break
            except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as error:
                print(f"ADB installed-APK retrieval failed (attempt {attempt + 1}/{len(methods)}): {error}",
                      file=sys.stderr)
                for label in ("stderr", "stdout"):
                    detail = getattr(error, label, None)
                    if isinstance(detail, bytes):
                        detail = detail.decode("utf-8", errors="replace")
                    if detail:
                        print(f"ADB {label}: {detail.rstrip()}", file=sys.stderr)
                if attempt + 1 == len(methods):
                    raise
                time.sleep(attempt + 1)
        # A completed transfer with different bytes is an integrity failure, never retried.
        actual, expected = sha256(pulled), sha256(APKS["application"])
        if actual != expected or pulled.stat().st_size != APKS["application"].stat().st_size:
            raise AssertionError("Installed APK differs from the qualified/downloadable bytes")
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps({"package": package, "installed_apk_sha256": actual,
                                 "input_apk_sha256": expected, "result": "PASS"}, indent=2) + "\n")
    print("Installed APK bytes match the tested artifact:", actual)


if __name__ == "__main__":
    if sys.argv[1] == "record":
        record()
    elif sys.argv[1] == "verify":
        verify(sys.argv[2])
    elif sys.argv[1] == "installed":
        installed()
    else:
        raise SystemExit("Use record or verify <provenance.json>")
