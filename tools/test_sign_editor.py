"""Offline tests for owner setup. No network, private keys or GitHub credentials required."""
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import sign_editor as setup


class SetupTests(unittest.TestCase):
    def test_protected_environment(self):
        def query(path, *args, **kwargs):
            if path == setup.PROTECTED:
                return {"protection_rules": [{"type": "required_reviewers", "reviewers": [
                    {"type": "User", "reviewer": {"id": 123}}]}],
                    "deployment_branch_policy": {"custom_branch_policies": True}}
            if path.endswith("/deployment-branch-policies"):
                return {"total_count": len(policies), "branch_policies": policies}
            if path.endswith("/environments"):
                return [setup.ENV]
            return []
        policies = [{"type": "branch", "name": setup.BRANCH}]
        with patch.object(setup, "gh", side_effect=query):
            self.assertEqual(setup.protected_secrets(123), set())
            with self.assertRaises(SystemExit):
                setup.protected_secrets(456)
            for policies in ([], policies * 2, [{"type": "tag", "name": setup.BRANCH}],
                             [{"type": "branch", "name": "*"}]):
                with self.assertRaises(SystemExit):
                    setup.protected_secrets(123)

    def test_never_rotate_a_pin_or_replace_a_partial_backup(self):
        with tempfile.TemporaryDirectory() as d, patch("builtins.input") as prompt, \
                patch.object(setup, "call", return_value=b"other certificate"):
            home = Path(d)
            with self.assertRaises(SystemExit):
                setup.credentials(home, "a" * 64)
            (home / "password").write_text("placeholder")
            with self.assertRaises(SystemExit):
                setup.credentials(home, "")
            (home / "part2.p12").write_bytes(b"placeholder")
            with self.assertRaises(SystemExit):
                setup.credentials(home, "a" * 64)
            prompt.assert_not_called()

    def test_refuse_redirected_backup(self):
        with tempfile.TemporaryDirectory() as d:
            home = Path(d) / "redirect"
            home.symlink_to(d, target_is_directory=True)
            with self.assertRaisesRegex(SystemExit, "linked signing directory"):
                setup.credentials(home, "")

    def test_refuse_stale_head_and_busy_or_already_qualified_run(self):
        for head, runs in [("old", []), ("abc", [{"status": "in_progress"}]),
                           ("abc", [{"status": "completed", "event": "workflow_dispatch",
                                     "head_sha": "abc", "conclusion": "success"}])]:
            with patch.object(setup, "gh", side_effect=[{"commit": {"sha": head}}, {"workflow_runs": runs}]):
                with self.assertRaises(SystemExit):
                    setup.check_head("abc")


if __name__ == "__main__":
    unittest.main()
