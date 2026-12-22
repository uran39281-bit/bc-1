"""Exercise installed() with interrupted ADB transfers and real shell byte ranges."""
from contextlib import redirect_stderr
import hashlib
import importlib.util
from io import StringIO
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location(
    "provenance", Path(__file__).with_name("bc1-v1515-apk-provenance.py"))
provenance = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(provenance)
RUN = subprocess.run
BLOCK = 2 * 1024 * 1024
DATA = b"A" * BLOCK + b"B" * BLOCK + b"\x00\xff\r\n"


class InstalledApkTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        root = Path(directory.name)
        self.expected = root / "application.apk"
        self.installed = root / "~~abc=/pkg-xy==/base.apk"
        self.installed.parent.mkdir(parents=True)
        self.expected.write_bytes(DATA)
        self.installed.write_bytes(DATA)
        self.report = root / "reports/androidTests/installed-apk-check.json"
        self.report.parent.mkdir(parents=True)
        self.report.write_text("stale PASS")
        self.transfers = []
        self.breaks = 0
        self.pull_ok = False
        self.log = self.enterContext(redirect_stderr(StringIO()))
        self.enterContext(patch.dict(os.environ, BC1_TEST_PACKAGE="com.blackice.bc1.preview59"))
        self.enterContext(patch.object(provenance, "ROOT", root))
        self.enterContext(patch.dict(provenance.APKS, application=self.expected))
        self.enterContext(patch.object(provenance.time, "sleep"))
        self.enterContext(patch.object(provenance.subprocess, "run", self.adb))

    def adb(self, cmd, **kwargs):
        self.assertTrue(kwargs["check"])
        self.assertGreater(kwargs["timeout"], 0)
        self.assertLessEqual(kwargs["timeout"], 60)
        if cmd[1:4] == ["shell", "pm", "path"]:
            return subprocess.CompletedProcess(cmd, 0, f"package:{self.installed}\n")
        if cmd[1] == "pull":
            self.transfers.append("pull")
            if self.pull_ok:
                Path(cmd[3]).write_bytes(self.installed.read_bytes())
                return subprocess.CompletedProcess(cmd, 0)
            Path(cmd[3]).write_bytes(DATA[:len(DATA) // 3])
            raise subprocess.CalledProcessError(1, cmd, stderr="interrupted pull")
        self.assertEqual(cmd[1:3], ["shell", "-T"])
        self.transfers.append(cmd[3])
        if cmd[3] == "cat":
            kwargs["stdout"].write(b"truncated")
            raise subprocess.CalledProcessError(255, cmd)
        self.assertEqual(cmd[3], "dd")
        if self.breaks and "skip=1" in cmd:
            self.breaks -= 1
            kwargs["stdout"].write(b"interrupted")
            raise subprocess.CalledProcessError(255, cmd)
        # adb shell joins its remaining arguments and invokes the remote shell.
        return RUN(["sh", "-c", " ".join(cmd[3:])], **kwargs)

    def test_two_interrupted_pulls_and_cat_then_short_final_block(self):
        self.breaks = 1
        provenance.installed()
        self.assertEqual(self.transfers, ["pull", "pull", "cat"] + ["dd"] * 4)
        report = json.loads(self.report.read_text())
        self.assertEqual(report["installed_apk_sha256"], hashlib.sha256(DATA).hexdigest())
        self.assertEqual(report["result"], "PASS")
        self.assertIn("interrupted pull", self.log.getvalue())
        self.assertIn("Interrupted APK read", self.log.getvalue())

    def test_normal_pull_succeeds_without_extra_transfer(self):
        self.pull_ok = True
        provenance.installed()
        self.assertEqual(self.transfers, ["pull"])

    def test_exact_block_and_eof(self):
        self.expected.write_bytes(DATA[:BLOCK])
        self.installed.write_bytes(DATA[:BLOCK])
        provenance.installed()
        self.assertEqual(self.transfers.count("dd"), 2)

    def test_block_deadline_does_not_reset(self):
        with patch.object(provenance, "time") as clock:
            clock.monotonic.side_effect = [0, 59, 61]
            with self.assertRaises(subprocess.TimeoutExpired):
                provenance.installed()
        self.assertEqual(self.transfers.count("dd"), 1)
        self.assertFalse(self.report.exists())

    def test_completed_wrong_pull_never_retried(self):
        self.pull_ok = True
        self.installed.write_bytes(DATA[:-1] + b"?")
        with self.assertRaises(AssertionError):
            provenance.installed()
        self.assertEqual(self.transfers, ["pull"])
        self.assertFalse(self.report.exists())

    def test_wrong_chunk_digest_rejected(self):
        self.installed.write_bytes(DATA[:-1] + b"?")
        with self.assertRaises(AssertionError):
            provenance.installed()
        self.assertFalse(self.report.exists())

    def test_extra_bytes_after_exact_block_rejected(self):
        self.expected.write_bytes(DATA[:BLOCK])
        self.installed.write_bytes(DATA[:BLOCK] + b"?")
        with self.assertRaises(AssertionError):
            provenance.installed()
        self.assertFalse(self.report.exists())

    def test_short_read_rejected(self):
        self.installed.write_bytes(DATA[:BLOCK - 1])
        with self.assertRaises(AssertionError):
            provenance.installed()
        self.assertFalse(self.report.exists())

    def test_continuously_broken_transport_stops_without_pass(self):
        self.breaks = 100
        with self.assertRaises(subprocess.CalledProcessError):
            provenance.installed()
        self.assertEqual(self.transfers.count("dd"), 4)
        self.assertFalse(self.report.exists())


if __name__ == "__main__":
    unittest.main()
