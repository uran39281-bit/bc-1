#!/usr/bin/env python3
"""Prove a completed ordinary QC run for the exact still-current protected release head."""
import json
import os
from pathlib import Path
import re
import subprocess

REPO = "uran39281-bit/bc-1"
BRANCH = "black-ice-v1.6.0-editor-update"
WORKFLOW = ".github/workflows/bc-1-android.yml"
REQUIRED = {"compile", "build", "verify-device-results", "editor-regressions",
            "quality-qualification", "request-permanent-signing"}
REQUIRED.update(f"gpu-tests ({phase})" for phase in
                ("preflight", "catalog", "effects", "video", "workspace"))
REQUIRED.update(f"media-playback-export ({shard})" for shard in range(8))


def require(ok, message):
    if not ok:
        raise ValueError(message)


def api(path):
    return json.loads(subprocess.check_output(
        ["gh", "api", "--hostname", "github.com", "repos/" + REPO + "/" + path],
        text=True, timeout=45))


def verify(env, get=api):
    sha = env.get("GITHUB_SHA", "")
    source = env.get("QC_RUN_ID", "")
    current = env.get("GITHUB_RUN_ID", "")
    require(re.fullmatch(r"[0-9a-f]{40}", sha) and env.get("REQUESTED_SHA") == sha,
            "Signing request must match the full checkout SHA")
    require(re.fullmatch(r"[1-9][0-9]*", source) and
            re.fullmatch(r"[1-9][0-9]*", current) and source != current,
            "A different, real QC run ID is required")
    actor = env.get("GITHUB_ACTOR")
    require(env.get("GITHUB_REPOSITORY") == REPO and
            env.get("GITHUB_REF") == "refs/heads/" + BRANCH and
            env.get("GITHUB_REF_PROTECTED") == "true" and
            env.get("GITHUB_EVENT_NAME") == "workflow_dispatch" and
            actor == env.get("GITHUB_TRIGGERING_ACTOR") and
            actor in ("uran39281-bit", "github-actions[bot]"),
            "Protected release dispatch only")
    head = get("branches/" + BRANCH)
    require(head.get("protected") is True and head["commit"]["sha"] == sha,
            "Release head moved or is not protected")
    run = get("actions/runs/" + source)
    workflow = get("actions/workflows/bc-1-android.yml")
    require(run.get("id") == int(source) and run.get("workflow_id") == workflow.get("id") and
            run.get("path") == WORKFLOW and run.get("head_branch") == BRANCH and
            run.get("head_sha") == sha and run.get("event") in ("push", "workflow_dispatch") and
            run.get("repository", {}).get("full_name") == REPO and
            run.get("head_repository", {}).get("full_name") == REPO and
            run.get("status") == "completed" and run.get("conclusion") == "success",
            "Prior QC must be a successful ordinary release-branch run for these exact sources")
    response = get("actions/runs/" + source + "/jobs?filter=latest&per_page=100")
    jobs = response.get("jobs", [])
    require(response.get("total_count") == len(jobs) < 100,
            "Incomplete prior QC job inventory")
    require(len({j["name"] for j in jobs}) == len(jobs),
            "Duplicate job names in prior QC run")
    by_name = {j["name"]: j for j in jobs}
    require(set(by_name) == REQUIRED | {"release-qualification"},
            "Unexpected or missing prior QC jobs")
    for name in sorted(REQUIRED):
        job = by_name[name]
        require(job.get("status") == "completed" and job.get("conclusion") == "success",
                "Prior QC job did not pass: " + name)
    require(by_name["release-qualification"].get("status") == "completed" and
            by_name["release-qualification"].get("conclusion") == "skipped",
            "Only an ordinary QC run may authorize signing")
    return sha


if __name__ == "__main__":
    verified = verify(os.environ)
    with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as output:
        output.write("verified_sha=" + verified + "\n")
    print("Verified completed ordinary QC for protected release commit " + verified)
