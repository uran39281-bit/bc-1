"""Sign both APKs before provenance and verify the stable certificate before delivery."""
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

APKS = {
    "application": "debug/app-debug.apk",
    "instrumentation": "androidTest/debug/app-debug-androidTest.apk",
}
ALIAS = "black-ice-part2"
EDITOR_ALIAS = "black-ice-candidate"
EDITOR_PACKAGE = "com.blackice.bc1.candidate"
EDITOR_VERSION = ("1.6.0", 61)


def require(condition, message):
    if not condition:
        raise ValueError(message)


def fingerprint(text):
    value = text.strip().lower()
    require(re.fullmatch(r"[0-9a-f]{64}", value), "Invalid Part 2 signer SHA-256 fingerprint")
    return value


def check_editor_pin(value):
    path = Path(__file__).resolve().parents[2] / "tools/candidate-cert.sha256"
    require(fingerprint(value) == fingerprint(path.read_text(encoding="ascii")),
            "Signing pin differs from the approved BLACK ICE Candidate certificate")


def check_editor_inputs(tools, root):
    """Reject other applications before the owner key is used."""
    for kind, name in APKS.items():
        badge = subprocess.check_output(
            [tools / "aapt2", "dump", "badging", root / name], text=True, timeout=60)
        fields = dict(re.findall(r"(\w+)='([^']*)'", badge.splitlines()[0]))
        package = EDITOR_PACKAGE if kind == "application" else EDITOR_PACKAGE + ".test"
        require(fields.get("name") == package, "Unexpected Candidate identity for " + kind)
        if kind == "application":
            version, code = EDITOR_VERSION
            require(fields.get("versionName") == version and fields.get("versionCode") == str(code)
                    and "application-debuggable" not in badge.splitlines(),
                    "Unexpected Candidate version or debuggable editor")
        else:
            manifest = subprocess.check_output(
                [tools / "aapt2", "dump", "xmltree", root / name, "--file", "AndroidManifest.xml"],
                text=True, timeout=60)
            targets = re.findall(r'android:targetPackage(?:\(0x[0-9a-fA-F]+\))?="([^"]+)"', manifest)
            require(targets == [EDITOR_PACKAGE], "Unexpected Candidate instrumentation target")


def write_record(path, record):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(record, indent=2) + "\n")


def inspect_signer(tools, apk):
    report = subprocess.check_output(
        [tools / "apksigner", "verify", "--verbose", "--print-certs", apk],
        text=True, timeout=90,
    )
    signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$", report, re.M)
    require(len(signers) == 1 and re.search(r"^Verified using v[23] scheme .*: true$", report, re.M),
            "Expected one verified v2/v3 APK signer")
    return signers[0]


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def sign(tools, root, output, commit, env, *, alias=ALIAS):
    key_b64 = env.get("BC1_PART2_KEYSTORE_B64", "")
    password = env.get("BC1_PART2_KEYSTORE_PASSWORD", "")
    expected = env.get("BC1_PART2_SIGNER_SHA256", "")
    if not (key_b64 or password or expected):
        # Keep native QC runnable before the owner configures signing. This
        # APK is CI-only and the final delivery gate will reject it.
        write_record(output, {"source_commit": commit, "mode": "ephemeral-test-only"})
        print("CI-only APKs. Permanent signing requires the protected automatic QC gate.")
        return
    require(all((key_b64, password, expected)), "Incomplete Part 2 signing configuration")
    expected = fingerprint(expected)
    # The secret is scoped to this step. Do not persist the keystore in the
    # repository, Gradle cache, APK reports, or workflow artifacts.
    child_env = dict(env)
    child_env.pop("BC1_PART2_KEYSTORE_B64", None)
    child_env["BC1_PART2_KEYSTORE_PASSWORD"] = password
    with tempfile.TemporaryDirectory(prefix="bc1-part2-sign-") as work:
        work = Path(work)
        key = work / "part2.p12"
        key.write_bytes(base64.b64decode(key_b64, validate=True))
        key.chmod(0o600)
        signed = {}
        for kind, name in APKS.items():
            out = work / (kind + ".apk")
            subprocess.run([
                tools / "apksigner", "sign",
                "--ks", key, "--ks-type", "PKCS12", "--ks-key-alias", alias,
                "--ks-pass", "env:BC1_PART2_KEYSTORE_PASSWORD",
                "--key-pass", "env:BC1_PART2_KEYSTORE_PASSWORD",
                "--v2-signing-enabled", "true", "--v3-signing-enabled", "true",
                "--v4-signing-enabled", "false",
                "--out", out, root / name,
            ], env=child_env, check=True, timeout=180)
            require(inspect_signer(tools, out) == expected,
                    "Part 2 signing certificate changed; refusing both APKs")
            subprocess.run([tools / "zipalign", "-c", "-P", "16", "4", out],
                           check=True, timeout=90)
            signed[kind] = out
        # Neither original APK is replaced until both signatures and alignment
        # have been independently verified against the pinned certificate.
        for kind, out in signed.items():
            dest = root / APKS[kind]
            # Temp and build paths may be on different filesystems.
            import shutil
            staged = dest.with_name(dest.name + ".stable")
            shutil.copyfile(out, staged)
            staged.replace(dest)
    write_record(output, {
        "source_commit": commit, "mode": "stable", "signer_sha256": expected,
        "files": {kind: digest(root / name) for kind, name in APKS.items()},
    })
    print("Part 2 APKs signed with pinned certificate " + expected)


def sign_editor(tools, root, output, commit, env):
    """A QC-qualified release must never fall back to a runner debug key."""
    owner = "uran39281-bit"
    require(env.get("GITHUB_EVENT_NAME") == "workflow_dispatch"
            and env.get("GITHUB_REPOSITORY") == owner + "/bc-1"
            and env.get("GITHUB_REF") == "refs/heads/black-ice-v1.6.0-editor-update"
            and env.get("GITHUB_REF_PROTECTED") == "true"
            and env.get("GITHUB_ACTOR") == env.get("GITHUB_TRIGGERING_ACTOR")
            and env.get("GITHUB_ACTOR") in (owner, "github-actions[bot]")
            and re.fullmatch("[0-9a-f]{40}", commit)
            and env.get("GITHUB_SHA") == env.get("REQUESTED_SHA") == env.get("QC_VERIFIED_SHA") == commit
            and re.fullmatch(r"[1-9][0-9]*", env.get("QC_RUN_ID", "")),
            "Signing requires verified prior QC for the exact protected v1.6.0 commit")
    require(all(env.get(k) for k in ("EDITOR_KEY_B64", "EDITOR_PASSWORD", "EDITOR_PIN")),
            "Missing protected signing environment credentials or repository certificate pin")
    check_editor_pin(env["EDITOR_PIN"])
    check_editor_inputs(tools, root)
    # Keep both key aliases out of inherited SDK subprocess environments.
    clean = {k: v for k, v in env.items() if not k.startswith("EDITOR_")}
    clean.update(BC1_PART2_KEYSTORE_B64=env["EDITOR_KEY_B64"],
                 BC1_PART2_KEYSTORE_PASSWORD=env["EDITOR_PASSWORD"],
                 BC1_PART2_SIGNER_SHA256=env["EDITOR_PIN"])
    sign(tools, root, output, commit, clean, alias=EDITOR_ALIAS)


def release(record, signatures, expected_commit, apk_root, configured_pin):
    require(record.get("mode") == "stable",
            "Part 2 delivery blocked: use the QC-qualified signing workflow in docs/PART2-SIGNING.md. CI-only debug APKs cannot be delivered.")
    expected = fingerprint(record.get("signer_sha256", ""))
    require(expected == fingerprint(configured_pin), "Repository signing pin changed during qualification")
    check_editor_pin(expected)
    require(signatures.get("package") == EDITOR_PACKAGE and
            (signatures.get("version"), signatures.get("version_code")) == EDITOR_VERSION,
            "Unexpected Candidate identity in qualification report")
    require(record.get("source_commit") == signatures.get("source_commit") == expected_commit,
            "Signing records must identify the qualified commit")
    for kind, name in APKS.items():
        info = signatures["files"][kind]
        certificate = info.get("certificate")
        require(isinstance(certificate, str) and certificate.strip(), "Missing signer certificate")
        require("android debug" not in certificate.lower(),
                "Refusing an Android Debug certificate for delivery")
        require(info["signer_sha256"] == expected, "Qualified APK signer does not match pinned certificate")
        require(info["sha256"] == record["files"][kind] == digest(apk_root / name),
                "Qualified APK bytes do not match stable signing record")
    print("Stable signing gate passed for both qualified APKs: " + expected)


if __name__ == "__main__":
    if sys.argv[1] in ("sign", "sign-editor"):
        _, _, tools, root, record, commit = sys.argv
        action = sign_editor if sys.argv[1] == "sign-editor" else sign
        env = os.environ.copy()
        for name in ("EDITOR_KEY_B64", "EDITOR_PASSWORD", "BC1_PART2_KEYSTORE_B64", "BC1_PART2_KEYSTORE_PASSWORD"):
            os.environ.pop(name, None)
        action(Path(tools), Path(root), Path(record), commit, env)
    elif sys.argv[1] == "release":
        _, _, record, signatures, commit, root = sys.argv
        release(json.loads(Path(record).read_text()), json.loads(Path(signatures).read_text()),
                commit, Path(root), os.environ.get("BC1_PART2_SIGNER_SHA256", ""))
    else:
        raise SystemExit("Expected sign, sign-editor or release")
