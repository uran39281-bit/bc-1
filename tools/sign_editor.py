"""Owner workstation only. Restore existing keys if needed and request QC, not direct signing."""
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess

OWNER = "uran39281-bit"
REPO = OWNER + "/bc-1"
BRANCH = "black-ice-v1.6.0-editor-update"
ENV = "black-ice-v160-signing"
PIN = "BC1_PART2_SIGNER_SHA256"
KEY, PASSWORD = "BLACK_ICE_V160_P12", "BLACK_ICE_V160_PASSWORD"
LEGACY = {"BC1_PART2_KEYSTORE_B64", "BC1_PART2_KEYSTORE_PASSWORD"}
API = "repos/" + REPO
PROTECTED = API + "/environments/" + ENV


def require(ok, message):
    if not ok:
        raise SystemExit(message)


def call(*args, data=None):
    return subprocess.run(args, input=data, stdout=subprocess.PIPE, check=True).stdout


def gh(path, method="GET", body=None, select=None):
    args = ["gh", "api", "--hostname", "github.com", path, "--method", method]
    if select:
        args += ["--paginate", "--jq", select]
    if body is not None:
        args += ["--input", "-"]
    raw = call(*args, data=json.dumps(body).encode() if body is not None else None)
    return raw.decode().splitlines() if select else json.loads(raw or b"{}")


def check_head(sha):
    head = gh(API + "/branches/" + BRANCH)
    require(head["commit"]["sha"] == sha and head.get("protected") is True,
            "The editor branch moved or is not protected. Fetch, review and retry.")
    runs = gh(API + "/actions/workflows/bc-1-android.yml/runs?branch=" + BRANCH + "&per_page=100")
    require(not any(run["status"] != "completed" for run in runs["workflow_runs"]),
            "An editor workflow is already active. Wait for it to finish.")
    require(not any(run["head_sha"] == sha and run["event"] == "workflow_dispatch"
                    and run["conclusion"] == "success" for run in runs["workflow_runs"]),
            "A successful manual run already exists for this commit. Check its release evidence.")


def protected_secrets(uid):
    if ENV not in gh(API + "/environments", select=".environments[].name"):
        gh(PROTECTED, "PUT", {
            "reviewers": [{"type": "User", "id": uid}], "prevent_self_review": False,
            "deployment_branch_policy": {"protected_branches": False, "custom_branch_policies": True},
        })
        gh(PROTECTED + "/deployment-branch-policies", "POST", {"name": BRANCH, "type": "branch"})
    config = gh(PROTECTED)
    rules = [r for r in config["protection_rules"] if r["type"] == "required_reviewers"]
    require((config.get("deployment_branch_policy") or {}).get("custom_branch_policies"),
            "Check the environment's branch restrictions before proceeding.")
    if rules:
        require(len(rules) == 1 and not rules[0].get("prevent_self_review")
                and [(r["type"], r["reviewer"]["id"]) for r in rules[0]["reviewers"]] == [("User", uid)],
                "Check the environment's owner review before proceeding.")
    else:
        protection = gh(API + "/branches/" + BRANCH + "/protection")
        review = protection.get("required_pull_request_reviews") or {}
        checks = protection.get("required_status_checks") or {}
        contexts = set(checks.get("contexts") or []) | {c["context"] for c in checks.get("checks", [])}
        require(review.get("require_code_owner_reviews") is True
                and checks.get("strict") is True and "quality-qualification" in contexts
                and (protection.get("enforce_admins") or {}).get("enabled") is True
                and not (protection.get("allow_force_pushes") or {}).get("enabled")
                and not (protection.get("allow_deletions") or {}).get("enabled"),
                "Automatic signing requires protected PR-only release updates, QC and code-owner reviews.")
    policies = gh(PROTECTED + "/deployment-branch-policies")
    # Older list responses omit type. The workflow independently requires refs/heads/.
    require(policies["total_count"] == 1 and policies["branch_policies"][0]["name"] == BRANCH
            and policies["branch_policies"][0].get("type", "branch") == "branch",
            "Allow only the editor branch in the signing environment.")
    require(PIN not in gh(PROTECTED + "/variables", select=".variables[].name"),
            "Remove the environment override of the public repository pin.")
    return set(gh(PROTECTED + "/secrets", select=".secrets[].name"))


def candidate_pin():
    digest = Path(__file__).with_name("candidate-cert.sha256").read_text(encoding="ascii").strip()
    require(re.fullmatch("[0-9a-f]{64}", digest), "Invalid Candidate certificate fingerprint.")
    return digest


def repository_pin():
    pins = gh(API + "/actions/variables", select=f'.variables[] | select(.name=="{PIN}") | .value')
    expected = candidate_pin()
    require(not pins or (len(pins) == 1 and pins[0].lower() == expected),
            "The repository pin differs from the approved Candidate certificate. No rotation allowed.")
    return expected if pins else ""


def credentials(home, pin):
    require(not home.is_symlink(), "Refusing a linked signing directory.")
    key, password = home / "black-ice-candidate.p12", home / "password"
    require(not key.is_symlink() and not password.is_symlink(), "Refusing linked key files.")
    require(key.is_file() and password.is_file(),
            "Restore the original black-ice-candidate.p12 and password in " + str(home))
    home.chmod(0o700)
    options = ["-alias", "black-ice-candidate", "-storetype", "PKCS12",
               "-keystore", str(key), "-storepass:file", str(password)]
    key.chmod(0o600)
    password.chmod(0o600)
    der = call("keytool", "-exportcert", *options)
    digest = hashlib.sha256(der).hexdigest()
    require(der and digest == candidate_pin() and (not pin or digest == pin),
            "Certificate mismatch. Existing pin preserved.")
    pwd = password.read_bytes().rstrip(b"\r\n")
    require(pwd and b"\n" not in pwd and b"\r" not in pwd, "Expected a single password line.")
    print("Public certificate SHA-256", digest)
    print("Keep an encrypted offline backup of both files in", home)
    require(input("After securing your backup, type BACKED UP to continue: ") == "BACKED UP",
            "Stopped before uploading credentials.")
    return digest, {KEY: base64.b64encode(key.read_bytes()), PASSWORD: pwd}


def main():
    os.umask(0o077)
    os.environ.pop("GH_DEBUG", None)
    require(os.name == "posix" and not os.getenv("CI"), "Use a trusted local Linux, macOS or WSL terminal.")
    root = Path(call("git", "rev-parse", "--show-toplevel").decode().strip()).resolve()
    require(Path(__file__).resolve() == root / "tools/sign_editor.py"
            and not call("git", "status", "--porcelain", "--untracked-files=no"), "Use a clean editor checkout.")
    sha = call("git", "rev-parse", "HEAD").decode().strip()
    user = gh("user")
    require(user["login"] == OWNER, "Authenticate GitHub CLI as the repository owner.")
    check_head(sha)
    print("Editor commit to review", sha)
    require(input("Type SIGN to request QC and automatic signing for this commit: ") == "SIGN", "Cancelled.")
    names = set(gh(API + "/actions/secrets", select=".secrets[].name"))
    require(not names.intersection({KEY, PASSWORD}), "Editor secrets must be environment-only.")
    pin = repository_pin()
    existing = protected_secrets(user["id"]).intersection({KEY, PASSWORD})
    require(pin or not (names.intersection(LEGACY) or existing),
            "Credentials exist without a pin. Confirm the original certificate before continuing.")
    if existing != {KEY, PASSWORD}:
        home = Path.home() / ".config/black-ice/candidate-signing"
        require(root not in (home.resolve(), *home.resolve().parents), "Keep the key outside the repository.")
        digest, values = credentials(home, pin)
        check_head(sha)
        if not pin:
            gh(API + "/actions/variables", "POST", {"name": PIN, "value": digest})
        require(repository_pin() == digest, "Confirm the Candidate repository pin before uploading credentials.")
        for name in (KEY, PASSWORD):
            if name not in existing:
                call("gh", "secret", "set", name, "-R", "github.com/" + REPO, "--env", ENV, data=values[name])
    check_head(sha)
    gh(API + "/actions/workflows/bc-1-android.yml/dispatches", "POST",
       {"ref": BRANCH, "inputs": {"release_sha": "", "qc_run_id": ""}})
    print("Requested ordinary QC. The protected workflow must qualify this commit before signing.")
    print("Check https://github.com/" + REPO + "/actions for delivery evidence.")


if __name__ == "__main__":
    main()
