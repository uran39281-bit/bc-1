"""Signing must never silently rotate a certificate or qualify CI-only APKs."""
import base64
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("sign", Path(__file__).with_name("bc1-part2-sign.py"))
signing = importlib.util.module_from_spec(spec)
spec.loader.exec_module(signing)

EXPECTED = "a" * 64
COMMIT = "b" * 40
CONFIG = {
    "BC1_PART2_KEYSTORE_B64": base64.b64encode(b"mock key").decode(),
    "BC1_PART2_KEYSTORE_PASSWORD": "test-only",
    "BC1_PART2_SIGNER_SHA256": EXPECTED,
}


class SigningTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.record = self.root / "record.json"
        for name in signing.APKS.values():
            apk = self.root / name
            apk.parent.mkdir(parents=True, exist_ok=True)
            apk.write_bytes(b"ephemeral APK")

    def run_sign(self, config):
        signing.sign(Path("tools"), self.root, self.record, COMMIT, config)

    def mock_command(self, args, **kwargs):
        if "sign" in args:
            self.assertNotIn("BC1_PART2_KEYSTORE_B64", kwargs["env"])
            self.assertEqual(kwargs["env"]["BC1_PART2_KEYSTORE_PASSWORD"], "test-only")
            key = args[args.index("--ks") + 1]
            self.assertEqual(key.stat().st_mode & 0o777, 0o600)
            Path(args[args.index("--out") + 1]).write_bytes(b"stable APK")

    def signed_records(self):
        report = json.loads(self.record.read_text())
        signatures = {"source_commit": COMMIT, "files": {
            kind: {"certificate": "CN=BLACK ICE Part 2", "signer_sha256": EXPECTED, "sha256": signing.digest(self.root / name)}
            for kind, name in signing.APKS.items()}}
        return report, signatures

    def editor_env(self):
        return {
            "GITHUB_REPOSITORY": "uran39281-bit/bc-1",
            "GITHUB_EVENT_NAME": "workflow_dispatch",
            "GITHUB_REF": "refs/heads/black-ice-v1.6.0-editor-update",
            "GITHUB_ACTOR": "uran39281-bit", "GITHUB_TRIGGERING_ACTOR": "uran39281-bit",
            "GITHUB_SHA": COMMIT, "REQUESTED_SHA": COMMIT,
            "EDITOR_KEY_B64": CONFIG["BC1_PART2_KEYSTORE_B64"],
            "EDITOR_PASSWORD": CONFIG["BC1_PART2_KEYSTORE_PASSWORD"],
            "EDITOR_PIN": EXPECTED,
        }

    def test_editor_rejects_unapproved_requests_before_using_key(self):
        for key, bad in [
            ("GITHUB_REPOSITORY", "fork/bc-1"), ("GITHUB_ACTOR", "another-user"),
            ("GITHUB_EVENT_NAME", "push"), ("GITHUB_TRIGGERING_ACTOR", "other"),
            ("GITHUB_REF", "refs/heads/main"),
            ("GITHUB_REF", "refs/tags/black-ice-v1.6.0-editor-update"),
            ("GITHUB_SHA", "c"*40), ("REQUESTED_SHA", ""), ("REQUESTED_SHA", COMMIT[:7]),
            ("EDITOR_KEY_B64", ""), ("EDITOR_PASSWORD", ""), ("EDITOR_PIN", ""),
        ]:
            with self.subTest(key=key, bad=bad), patch.object(signing, "sign") as sign:
                env = self.editor_env()
                env[key] = bad
                with self.assertRaises(ValueError):
                    signing.sign_editor(Path("tools"), self.root, self.record, COMMIT, env)
                sign.assert_not_called()
                self.assertFalse(self.record.exists())

    def test_editor_requires_both_verified_apks_and_rejects_debug_identity(self):
        with patch.object(signing.subprocess, "run", side_effect=self.mock_command) as cmd, \
                patch.object(signing, "inspect_signer", return_value=EXPECTED) as check:
            signing.sign_editor(Path("tools"), self.root, self.record, COMMIT, self.editor_env())
            self.assertEqual(check.call_count, 2)
            for call in cmd.call_args_list:
                env = call.kwargs.get("env", {})
                self.assertNotIn("EDITOR_KEY_B64", env)
                self.assertNotIn("EDITOR_PASSWORD", env)
        record, signatures = self.signed_records()
        signing.release(record, signatures, COMMIT, self.root, EXPECTED)
        for kind in signing.APKS:
            record, signatures = self.signed_records()
            del signatures["files"][kind]["certificate"]
            with self.assertRaisesRegex(ValueError, "Missing signer certificate"):
                signing.release(record, signatures, COMMIT, self.root, EXPECTED)
            signatures["files"][kind]["certificate"] = "CN=Android Debug, O=Android"
            with self.assertRaisesRegex(ValueError, "Android Debug"):
                signing.release(record, signatures, COMMIT, self.root, EXPECTED)

    def test_missing_config_allows_ci_only_and_blocks_delivery(self):
        self.run_sign({})
        report = json.loads(self.record.read_text())
        self.assertEqual(report["mode"], "ephemeral-test-only")
        with self.assertRaisesRegex(ValueError, "delivery blocked"):
            signing.release(report, {}, COMMIT, self.root, EXPECTED)

    def test_partial_config_fails_before_signing(self):
        for field in CONFIG:
            with self.subTest(field=field), self.assertRaisesRegex(ValueError, "Incomplete"):
                self.run_sign({k: v for k, v in CONFIG.items() if k != field})

    def test_wrong_signer_leaves_both_input_apks_untouched(self):
        with patch.object(signing.subprocess, "run", side_effect=self.mock_command), \
                patch.object(signing, "inspect_signer", side_effect=[EXPECTED, "c" * 64]):
            with self.assertRaisesRegex(ValueError, "certificate changed"):
                self.run_sign(CONFIG)
        for name in signing.APKS.values():
            self.assertEqual((self.root / name).read_bytes(), b"ephemeral APK")
        self.assertFalse(self.record.exists())

    def test_stable_pair_and_release_check(self):
        with patch.object(signing.subprocess, "run", side_effect=self.mock_command), \
                patch.object(signing, "inspect_signer", return_value=EXPECTED):
            self.run_sign(CONFIG)
        record, signatures = self.signed_records()
        signing.release(record, signatures, COMMIT, self.root, EXPECTED)
        with self.assertRaisesRegex(ValueError, "pin changed"):
            signing.release(record, signatures, COMMIT, self.root, "d" * 64)
        signatures["files"]["application"]["signer_sha256"] = "c" * 64
        with self.assertRaisesRegex(ValueError, "signer does not match"):
            signing.release(record, signatures, COMMIT, self.root, EXPECTED)
        with self.assertRaisesRegex(ValueError, "pin changed"):
            signing.release(record, signatures, COMMIT, self.root, "d" * 64)
        signatures["files"]["application"]["signer_sha256"] = EXPECTED
        (self.root / signing.APKS["application"]).write_bytes(b"changed after QC")
        with self.assertRaisesRegex(ValueError, "bytes do not match"):
            signing.release(record, signatures, COMMIT, self.root, EXPECTED)
        with self.assertRaisesRegex(ValueError, "qualified commit"):
            signing.release(record, signatures, "c" * 40, self.root, EXPECTED)


if __name__ == "__main__":
    unittest.main()
