"""Offline tests for owner setup. No network, private keys or GitHub credentials required."""
import hashlib
import tempfile
import unittest
from pathlib import Path
from unittest.mock import call, patch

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

    def test_automatic_environment_refuses_unprotected_release_settings(self):
        protection = {"required_pull_request_reviews": {"require_code_owner_reviews": True},
                      "required_status_checks": {"strict": True, "contexts": ["quality-qualification"]},
                      "enforce_admins": {"enabled": True},
                      "allow_force_pushes": {"enabled": False},
                      "allow_deletions": {"enabled": False}}
        def query(path, *args, **kwargs):
            if path == setup.PROTECTED:
                return {"protection_rules": [], "deployment_branch_policy": {"custom_branch_policies": True}}
            if path.endswith("/protection"):
                return protection
            if path.endswith("/deployment-branch-policies"):
                return {"total_count": 1, "branch_policies": [{"type": "branch", "name": setup.BRANCH}]}
            if path.endswith("/environments"):
                return [setup.ENV]
            return []
        with patch.object(setup, "gh", side_effect=query):
            self.assertEqual(setup.protected_secrets(123), set())
            for k, wrong in (
                ("required_pull_request_reviews", {}),
                ("required_status_checks", {"strict": True, "contexts": ["other"]}),
                ("enforce_admins", {"enabled": False}),
                ("allow_force_pushes", {"enabled": True}),
                ("allow_deletions", {"enabled": True}),
            ):
                old = protection[k]
                protection[k] = wrong
                with self.subTest(k=k), self.assertRaises(SystemExit):
                    setup.protected_secrets(123)
                protection[k] = old

    def test_never_rotate_a_pin_or_replace_a_partial_backup(self):
        with tempfile.TemporaryDirectory() as d, patch("builtins.input") as prompt, \
                patch.object(setup, "call", return_value=b"other certificate"):
            home = Path(d)
            with self.assertRaises(SystemExit):
                setup.credentials(home, "a" * 64)
            (home / "password").write_text("placeholder")
            with self.assertRaises(SystemExit):
                setup.credentials(home, "")
            (home / "black-ice-candidate.p12").write_bytes(b"placeholder")
            with self.assertRaises(SystemExit):
                setup.credentials(home, "a" * 64)
            prompt.assert_not_called()

    def test_empty_setup_never_offers_to_create_a_key(self):
        with tempfile.TemporaryDirectory() as d, patch("builtins.input") as prompt, \
                patch.object(setup, "call") as command:
            with self.assertRaises(SystemExit):
                setup.credentials(Path(d), "")
            prompt.assert_not_called()
            command.assert_not_called()
            self.assertFalse(list(Path(d).iterdir()))

    def test_candidate_backup_must_match_even_on_first_setup(self):
        with tempfile.TemporaryDirectory() as d, patch("builtins.input") as prompt, \
                patch.object(setup, "call", return_value=b"untrusted certificate") as command:
            home = Path(d)
            (home / "password").write_text("placeholder")
            (home / "black-ice-candidate.p12").write_bytes(b"placeholder")
            with self.assertRaisesRegex(SystemExit, "Certificate mismatch"):
                setup.credentials(home, "")
            prompt.assert_not_called()
            self.assertEqual(command.call_args.args[:4],
                             ("keytool", "-exportcert", "-alias", "black-ice-candidate"))

    def test_matching_backup_uses_only_the_original_candidate(self):
        der = b"test certificate"
        digest = hashlib.sha256(der).hexdigest()
        with tempfile.TemporaryDirectory() as d, patch("builtins.input", return_value="BACKED UP"), \
                patch.object(setup, "call", return_value=der), \
                patch.object(setup, "candidate_pin", return_value=digest), patch("builtins.print"):
            home = Path(d)
            (home / "password").write_text("placeholder\n")
            (home / "black-ice-candidate.p12").write_bytes(b"test")
            for pin in ("", digest):
                self.assertEqual(setup.credentials(home, pin),
                                 (digest, {setup.KEY: b"dGVzdA==", setup.PASSWORD: b"placeholder"}))
            with self.assertRaises(SystemExit):
                setup.credentials(home, "a" * 64)

    def test_preconfigured_environment_cannot_dispatch_a_different_identity(self):
        root = str(Path(__file__).resolve().parents[1]).encode()
        with patch.dict(setup.os.environ, {"CI": ""}), patch.object(setup.os, "umask"), \
                patch.object(setup, "call", side_effect=[root, b"", b"b" * 40]), \
                patch.object(setup, "gh", side_effect=[{"login": setup.OWNER, "id": 123},
                                                        [], ["a" * 64], {}]) as query, \
                patch.object(setup, "protected_secrets", return_value={setup.KEY, setup.PASSWORD}) as env, \
                patch.object(setup, "check_head"), patch("builtins.input", return_value="SIGN"), \
                patch("builtins.print"):
            with self.assertRaisesRegex(SystemExit, "repository pin"):
                setup.main()
            env.assert_not_called()
            self.assertEqual(query.call_count, 3)

    def test_initial_setup_checks_pin_before_sending_credentials(self):
        root = str(Path(__file__).resolve().parents[1]).encode()
        sha = "b" * 40
        pin = setup.candidate_pin()
        values = {setup.KEY: b"test", setup.PASSWORD: b"placeholder"}
        for confirmed in (True, False):
            with self.subTest(confirmed=confirmed), patch.dict(setup.os.environ, {"CI": ""}), \
                    patch.object(setup.os, "umask"), patch.object(Path, "home", return_value=Path("/owner")), \
                    patch.object(setup, "call", side_effect=[root, b"", sha.encode(), b"", b""]) as command, \
                    patch.object(setup, "gh", side_effect=[{"login": setup.OWNER, "id": 123}, [], [], {},
                                                            [pin] if confirmed else [], {}]) as query, \
                    patch.object(setup, "protected_secrets", return_value=set()), \
                    patch.object(setup, "credentials", return_value=(pin, values)) as restored, \
                    patch.object(setup, "check_head"), patch("builtins.input", return_value="SIGN"), \
                    patch("builtins.print"):
                if confirmed:
                    setup.main()
                    query.assert_called_with(setup.API + "/actions/workflows/bc-1-android.yml/dispatches",
                                             "POST", {"ref": setup.BRANCH, "inputs": {"release_sha": "", "qc_run_id": ""}})
                else:
                    with self.assertRaisesRegex(SystemExit, "repository pin"):
                        setup.main()
                    self.assertEqual(query.call_count, 5)
                restored.assert_called_once_with(Path("/owner/.config/black-ice/candidate-signing"), "")
                self.assertEqual(query.call_args_list[3], call(setup.API + "/actions/variables", "POST",
                                                               {"name": setup.PIN, "value": pin}))
                uploads = [call("gh", "secret", "set", name, "-R", "github.com/" + setup.REPO,
                                "--env", setup.ENV, data=value) for name, value in values.items()]
                self.assertEqual(command.call_args_list[3:], uploads if confirmed else [])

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
            with patch.object(setup, "gh", side_effect=[{"commit": {"sha": head}, "protected": True}, {"workflow_runs": runs}]):
                with self.assertRaises(SystemExit):
                    setup.check_head("abc")


if __name__ == "__main__":
    unittest.main()
