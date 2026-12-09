#!/usr/bin/env bash
set -euo pipefail

# Use working runner tools before APT; the normal fixture/export QC still runs.
bc1_verify() {
  ffmpeg -version >/dev/null 2>&1 && ffprobe -version >/dev/null 2>&1 && rg --version >/dev/null 2>&1
}
if bc1_verify; then exit 0; fi
bc1_packages=()
if ! { ffmpeg -version >/dev/null 2>&1 && ffprobe -version >/dev/null 2>&1; }; then bc1_packages+=(ffmpeg); fi
if ! rg --version >/dev/null 2>&1; then bc1_packages+=(ripgrep); fi
bc1_apt_options=(-o Acquire::Retries=1 -o Acquire::http::Timeout=20 -o Acquire::https::Timeout=20 -o DPkg::Lock::Timeout=30)
# Two regional runner mirrors stalled on package payloads. For missing tools,
# use the authenticated official HTTPS sources directly, without replaying them.
echo 'Installing missing media tools through authenticated Ubuntu HTTPS sources.'
bc1_temp=$(mktemp -d)
trap 'rm -rf "$bc1_temp"' EXIT
mkdir "$bc1_temp/parts"
chmod 755 "$bc1_temp" "$bc1_temp/parts"
test -r /usr/share/keyrings/ubuntu-archive-keyring.gpg
python3 - /etc/apt/sources.list.d "$bc1_temp/ubuntu.sources" <<'BC1_UBUNTU_SOURCES'
import pathlib
import re
import sys
import urllib.parse

def stanzas(text):
    fields, previous = {}, None
    for line in text.splitlines() + [""]:
        if not line.strip():
            if fields:
                yield fields
            fields, previous = {}, None
        elif line.lstrip().startswith("#"):
            continue
        elif line[0].isspace():
            if previous is None:
                raise ValueError("Invalid Deb822 continuation")
            fields[previous] += " " + line.strip()
        else:
            key, separator, value = line.partition(":")
            key = key.lower()
            if not separator or not re.fullmatch(r"[a-z][a-z0-9-]*", key) or key in fields:
                raise ValueError("Invalid or duplicate Deb822 field")
            fields[key], previous = value.strip(), key

def official_uri(uri):
    parsed = urllib.parse.urlsplit(uri)
    host = (parsed.hostname or "").rstrip(".")
    if parsed.scheme == "mirror+file":
        mirror = pathlib.Path(urllib.parse.unquote(parsed.path)).resolve()
        apt_root = pathlib.Path(sys.argv[1]).resolve().parent
        if parsed.netloc or parsed.query or parsed.fragment or mirror.parent != apt_root or not re.fullmatch(r"[A-Za-z0-9._-]*mirror[A-Za-z0-9._-]*\.txt", mirror.name):
            raise ValueError("Unsupported local APT mirror-list location")
        canonical = set()
        for line in mirror.read_text(encoding="utf-8").splitlines():
            tokens = line.split()
            if not tokens or tokens[0].startswith("#"):
                continue
            if not tokens[0].startswith(("http://", "https://")) or any(not re.fullmatch(r"(?:priority|arch|codename|component|lang|suite|type):[A-Za-z0-9_.+/*,-]+", token) for token in tokens[1:]):
                raise ValueError("Unsupported local APT mirror-list entry")
            mapped = official_uri(tokens[0])
            if mapped is None:
                raise ValueError("APT mirror list contains a non-Ubuntu endpoint")
            canonical.add(mapped)
        if not canonical:
            raise ValueError("APT mirror list has no Ubuntu endpoints")
        # Runner images use this same list for archive and security stanzas.
        # The full official archive serves both suites; retain each stanza's
        # original suites/components/architectures/Signed-By unchanged.
        for endpoint in ("https://archive.ubuntu.com/ubuntu/", "https://security.ubuntu.com/ubuntu/", "https://ports.ubuntu.com/ubuntu-ports/"):
            if endpoint in canonical:
                return endpoint
    if parsed.scheme not in ("http", "https") or parsed.username or parsed.password or parsed.port or parsed.query or parsed.fragment:
        return None
    if parsed.path.rstrip("/") == "/ubuntu" and re.fullmatch(r"(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)*archive\.ubuntu\.com", host):
        return "https://archive.ubuntu.com/ubuntu/"
    if parsed.path.rstrip("/") == "/ubuntu" and host == "security.ubuntu.com":
        return "https://security.ubuntu.com/ubuntu/"
    if parsed.path.rstrip("/") == "/ubuntu-ports" and host == "ports.ubuntu.com":
        return "https://ports.ubuntu.com/ubuntu-ports/"
    return None

try:
    output = []
    for path in sorted(pathlib.Path(sys.argv[1]).glob("*.sources")):
        for fields in stanzas(path.read_text(encoding="utf-8")):
            enabled = fields.get("enabled", "yes").lower()
            if enabled in ("no", "false", "0") or "deb" not in fields.get("types", "").split():
                continue
            uris = [official_uri(uri) for uri in fields.get("uris", "").split()]
            if not any(uris):
                continue
            if not all(uris):
                raise ValueError("Mixed or unsupported Ubuntu source URIs")
            if enabled not in ("yes", "true", "1"):
                raise ValueError("Unsupported Ubuntu source Enabled value")
            signed_by = fields.get("signed-by", "").split()
            if not signed_by or signed_by[0] != "/usr/share/keyrings/ubuntu-archive-keyring.gpg" or any(not re.fullmatch(r"[0-9A-Fa-f]{40}!?", token) for token in signed_by[1:]):
                raise ValueError("Ubuntu source lacks its explicit trusted archive keyring")
            for key in ("trusted", "allow-insecure", "allow-weak", "allow-downgrade-to-insecure"):
                if key in fields and fields[key].lower() not in ("no", "false", "0"):
                    raise ValueError("Ubuntu source contains an authentication override")
            for key in ("check-date", "check-valid-until"):
                if key in fields and fields[key].lower() not in ("yes", "true", "1"):
                    raise ValueError("Ubuntu source disables release-date verification")
            if not fields.get("suites") or not fields.get("components"):
                raise ValueError("Ubuntu suites or components are absent")
            lines = ["Types: deb", "URIs: " + " ".join(dict.fromkeys(uris))]
            for key in ("suites", "components", "architectures", "architectures-add", "architectures-remove", "signed-by"):
                if key in fields:
                    lines.append(key + ": " + fields[key])
            if fields.get("trusted", "").lower() in ("no", "false", "0"):
                lines.append("Trusted: no")
            output.append("\n".join(lines))
    if not output:
        raise ValueError("No enabled, explicitly signed Ubuntu Deb822 source could be derived")
    pathlib.Path(sys.argv[2]).write_text("\n\n".join(output) + "\n", encoding="utf-8")
except (OSError, ValueError) as error:
    sys.exit("Cannot derive a trusted Ubuntu-only fallback: " + str(error))
BC1_UBUNTU_SOURCES
chmod 644 "$bc1_temp/ubuntu.sources"
# Only this installation uses the derived source set. Keep normal TLS, Ubuntu keyring,
# release-signature and expiry checks; leave the runner's source files untouched.
bc1_apt_options+=(-o "Dir::Etc::sourcelist=$bc1_temp/ubuntu.sources" -o "Dir::Etc::sourceparts=$bc1_temp/parts")
sudo timeout --kill-after=10s 180s apt-get "${bc1_apt_options[@]}" -o APT::Update::Error-Mode=any update
sudo timeout --kill-after=10s 600s apt-get "${bc1_apt_options[@]}" install -y --no-install-recommends "${bc1_packages[@]}"
bc1_verify
