#!/usr/bin/env bash
# Run once from a trusted computer authenticated to the repository owner via gh.
# Never commit any of the private files or paste their contents into chat.
set -euo pipefail
umask 077
repo=uran39281-bit/bc-1
backup="${BC1_SIGNING_HOME:-$HOME/.config/black-ice/part2-signing}"
command -v gh >/dev/null
command -v keytool >/dev/null
command -v openssl >/dev/null
gh auth status
mkdir -p "$backup"
chmod 700 "$backup"
keystore="$backup/part2.p12"
password_file="$backup/password"
# Check the existing pin before generating anything. A configured key may
# only be restored from its backup, never silently replaced.
pin=$(gh variable list -R "$repo" --json name,value --jq '.[] | select(.name=="BC1_PART2_SIGNER_SHA256") | .value')
existing=$(gh secret list -R "$repo" --json name --jq '.[] | select(.name=="BC1_PART2_KEYSTORE_B64" or .name=="BC1_PART2_KEYSTORE_PASSWORD") | .name')
if [[ -z $pin && -n $existing ]]; then
  echo "Signing secrets exist without a certificate pin. Inspect their original backup before changing them." >&2
  exit 1
fi
if [[ ! -f $keystore && ! -f $password_file ]]; then
  if [[ -n $pin ]]; then
    echo "A signing fingerprint already exists. Restore its original local signing backup; do not generate a replacement." >&2
    exit 1
  fi
  openssl rand -hex 32 > "$password_file"
  chmod 600 "$password_file"
  keytool -genkeypair -alias black-ice-part2 -storetype PKCS12 -keystore "$keystore" \
    -keyalg RSA -keysize 3072 -sigalg SHA256withRSA -validity 10000 \
    -dname 'CN=BLACK ICE Part 2,O=BLACK ICE' -storepass:file "$password_file" >/dev/null
  chmod 600 "$keystore"
fi
test -s "$keystore" && test -s "$password_file"
chmod 600 "$keystore" "$password_file"
fingerprint=$(keytool -exportcert -alias black-ice-part2 -storetype PKCS12 \
  -keystore "$keystore" -storepass:file "$password_file" | openssl dgst -sha256 | awk '{print $NF}')
[[ $fingerprint =~ ^[0-9a-f]{64}$ ]]
if [[ -n $pin && $pin != "$fingerprint" ]]; then
  echo "Certificate mismatch. Existing repository pin has been preserved." >&2
  exit 1
fi
# Pin first: any interrupted setup fails closed until rerun with the same key.
gh variable set BC1_PART2_SIGNER_SHA256 -R "$repo" --body "$fingerprint"
base64 < "$keystore" | tr -d '\n' | gh secret set BC1_PART2_KEYSTORE_B64 -R "$repo"
tr -d '\r\n' < "$password_file" | gh secret set BC1_PART2_KEYSTORE_PASSWORD -R "$repo"
echo "Permanent Part 2 certificate: $fingerprint"
echo "Signing configured. Keep a secure offline backup of $backup."
echo "GitHub Actions can now sign and qualify the exact APK. Earlier debug certificates cannot be recovered from APKs."
