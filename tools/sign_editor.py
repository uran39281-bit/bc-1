"""Owner workstation only. Prepare protected signing and request one exact editor build."""
import base64
import hashlib
import json
import os
from pathlib import Path
import secrets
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
    require(gh(API + "/branches/" + BRANCH)["commit"]["sha"] == sha,
            "The editor branch moved. Fetch, review and retry.")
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
    require(len(rules) == 1 and not rules[0].get("prevent_self_review")
            and [(r["type"], r["reviewer"]["id"]) for r in rules[0]["reviewers"]] == [("User", uid)]
            and (config.get("deployment_branch_policy") or {}).get("custom_branch_policies"),
            "Check the environment's owner review and branch restrictions before proceeding.")
    policies = gh(PROTECTED + "/deployment-branch-policies")
    # Older list responses omit type. The workflow independently requires refs/heads/.
    require(policies["total_count"] == 1 and policies["branch_policies"][0]["name"] == BRANCH
            and policies["branch_policies"][0].get("type", "branch") == "branch",
            "Allow only the editor branch in the signing environment.")
    require(PIN not in gh(PROTECTED + "/variables", select=".variables[].name"),
            "Remove the environment override of the public repository pin.")
    return set(gh(PROTECTED + "/secrets", select=".secrets[].name"))


def credentials(home, pin):
    require(not home.is_symlink(), "Refusing a linked signing directory.")
    home.mkdir(mode=0o700, parents=True, exist_ok=True)
    key, password = home / "part2.p12", home / "password"
    require(not key.is_symlink() and not password.is_symlink(), "Refusing linked key files.")
    home.chmod(0o700)
    options = ["-alias", "black-ice-part2", "-storetype", "PKCS12",
               "-keystore", str(key), "-storepass:file", str(password)]
    if not key.exists() and not password.exists():
        require(not pin, "Restore the original signing backup. A certificate is already pinned.")
        require(input("Only for a first release with no previous signing key. Type CREATE to generate one: ") == "CREATE",
                "Stopped before key generation.")
        with password.open("x") as stream:
            stream.write(secrets.token_hex(32) + "\n")
        call("keytool", "-genkeypair", *options, "-keyalg", "RSA", "-keysize", "3072",
             "-sigalg", "SHA256withRSA", "-validity", "10000", "-dname", "CN=BLACK ICE Part 2,O=BLACK ICE")
    require(key.is_file() and password.is_file(), "Incomplete backup. Restore both original files.")
    key.chmod(0o600)
    password.chmod(0o600)
    der = call("keytool", "-exportcert", *options)
    digest = hashlib.sha256(der).hexdigest()
    require(der and (not pin or digest == pin), "Certificate mismatch. Existing pin preserved.")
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
    require(input("Type SIGN to prepare protected signing for this commit: ") == "SIGN", "Cancelled.")
    names = set(gh(API + "/actions/secrets", select=".secrets[].name"))
    require(not names.intersection({KEY, PASSWORD}), "Editor secrets must be environment-only.")
    pins = gh(API + "/actions/variables", select=f'.variables[] | select(.name=="{PIN}") | .value')
    require(not pins or (len(pins) == 1 and len(pins[0]) == 64
                         and all(c in "0123456789abcdef" for c in pins[0].lower())), "Invalid repository pin.")
    pin = pins[0].strip().lower() if pins else ""
    existing = protected_secrets(user["id"]).intersection({KEY, PASSWORD})
    require(pin or not (names.intersection(LEGACY) or existing),
            "Credentials exist without a pin. Confirm the original certificate before continuing.")
    if existing != {KEY, PASSWORD}:
        home = Path.home() / ".config/black-ice/part2-signing"
        require(root not in (home.resolve(), *home.resolve().parents), "Keep the key outside the repository.")
        digest, values = credentials(home, pin)
        check_head(sha)
        if not pin:
            gh(API + "/actions/variables", "POST", {"name": PIN, "value": digest})
        for name in (KEY, PASSWORD):
            if name not in existing:
                call("gh", "secret", "set", name, "-R", "github.com/" + REPO, "--env", ENV, data=values[name])
    check_head(sha)
    gh(API + "/actions/workflows/bc-1-android.yml/dispatches", "POST",
       {"ref": BRANCH, "inputs": {"release_sha": sha}})
    print("Requested. Approve only the matching SHA in https://github.com/" + REPO + "/actions")


if __name__ == "__main__":
    main()
