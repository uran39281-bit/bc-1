#!/usr/bin/env python3
"""Offline validation for automatic signing; does not access real secrets or GitHub."""
from copy import deepcopy
import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location("prior", Path(__file__).with_name("bc1-verify-prior-qc.py"))
prior = importlib.util.module_from_spec(spec)
spec.loader.exec_module(prior)
SHA = "a" * 40


class PriorQcTest(unittest.TestCase):
    def setUp(self):
        self.env = {
            "GITHUB_SHA": SHA, "REQUESTED_SHA": SHA, "QC_RUN_ID": "10",
            "GITHUB_RUN_ID": "20", "GITHUB_REPOSITORY": prior.REPO,
            "GITHUB_REF": "refs/heads/" + prior.BRANCH, "GITHUB_REF_PROTECTED": "true",
            "GITHUB_EVENT_NAME": "workflow_dispatch",
            "GITHUB_ACTOR": "github-actions[bot]", "GITHUB_TRIGGERING_ACTOR": "github-actions[bot]",
        }
        self.jobs = [{"name": n, "status": "completed", "conclusion": "success"}
                     for n in sorted(prior.REQUIRED)]
        self.jobs.append({"name": "release-qualification", "status": "completed", "conclusion": "skipped"})
        self.data = {
            "branches/" + prior.BRANCH: {"protected": True, "commit": {"sha": SHA}},
            "actions/workflows/bc-1-android.yml": {"id": 99},
            "actions/runs/10": {
                "id": 10, "workflow_id": 99, "path": prior.WORKFLOW, "head_branch": prior.BRANCH,
                "head_sha": SHA, "event": "push", "status": "completed", "conclusion": "success",
                "repository": {"full_name": prior.REPO}, "head_repository": {"full_name": prior.REPO},
            },
            "actions/runs/10/jobs?filter=latest&per_page=100": {
                "total_count": len(self.jobs), "jobs": self.jobs,
            },
        }

    def verify(self):
        return prior.verify(self.env, self.data.__getitem__)

    def test_ordinary_protected_qc(self):
        self.assertEqual(self.verify(), SHA)
        self.data["actions/runs/10"]["event"] = "workflow_dispatch"
        self.env.update(GITHUB_ACTOR="uran39281-bit", GITHUB_TRIGGERING_ACTOR="uran39281-bit")
        self.assertEqual(self.verify(), SHA)

    def test_invalid_request_rejected(self):
        for k, val in (("REQUESTED_SHA", "b" * 40), ("QC_RUN_ID", "20"), ("QC_RUN_ID", "../"),
                       ("GITHUB_REF_PROTECTED", "false"), ("GITHUB_REF", "refs/pull/1/merge"),
                       ("GITHUB_ACTOR", "other"), ("GITHUB_TRIGGERING_ACTOR", "other"),
                       ("GITHUB_REPOSITORY", "fork/bc-1"), ("GITHUB_EVENT_NAME", "push")):
            with self.subTest(k=k, val=val):
                original = self.env[k]
                self.env[k] = val
                with self.assertRaises(ValueError):
                    self.verify()
                self.env[k] = original

    def test_invalid_source_run_rejected(self):
        orig = deepcopy(self.data["actions/runs/10"])
        for k, val in (("workflow_id", 100), ("path", ".github/workflows/other.yml"),
                       ("head_branch", "main"), ("head_sha", "b" * 40),
                       ("event", "pull_request"), ("status", "in_progress"),
                       ("conclusion", "failure"), ("head_repository", {"full_name": "fork/bc-1"})):
            with self.subTest(k=k):
                self.data["actions/runs/10"] = {**orig, k: val}
                with self.assertRaises(ValueError):
                    self.verify()
        self.data["actions/runs/10"] = orig

    def test_unprotected_or_moved_head_rejected(self):
        for head in ({"protected": False, "commit": {"sha": SHA}},
                     {"protected": True, "commit": {"sha": "b" * 40}}):
            self.data["branches/" + prior.BRANCH] = head
            with self.assertRaises(ValueError):
                self.verify()

    def test_every_qc_job_must_pass(self):
        for job in self.jobs[:-1]:
            for bad in ("failure", "skipped", "cancelled"):
                with self.subTest(name=job["name"], conclusion=bad):
                    job["conclusion"] = bad
                    with self.assertRaises(ValueError):
                        self.verify()
            job["conclusion"] = "success"
        self.jobs[-1]["conclusion"] = "success"
        with self.assertRaises(ValueError):
            self.verify()

    def test_incomplete_duplicate_unexpected_jobs_rejected(self):
        response = self.data["actions/runs/10/jobs?filter=latest&per_page=100"]
        for jobs in (self.jobs[:-2], self.jobs + [self.jobs[0]],
                     self.jobs + [{"name": "other", "status": "completed", "conclusion": "success"}]):
            response.update(total_count=len(jobs), jobs=jobs)
            with self.assertRaises(ValueError):
                self.verify()


if __name__ == "__main__":
    unittest.main()
