# Permanent BLACK ICE Part 2 signing

GitHub-hosted runners previously used Gradle's generated Android debug key. A different runner could generate a different certificate for the same package, which Android rejects as an update. The private key cannot be obtained from an APK, signature receipt, or public certificate.

## One-time repository owner setup

On a trusted computer, authenticate GitHub CLI as an account authorized to manage Actions repository secrets and variables for `uran39281-bit/bc-1`. Install/use the JDK's `keytool`, OpenSSL and Bash. From the checked-out `black-ice-v1.5.16-part2` branch run:

```bash
bash .github/scripts/bc1-setup-part2-signing.sh
```

The script creates a password-protected PKCS#12 key (alias `black-ice-part2`) only if no existing certificate has been configured. It uses the GitHub CLI to set Actions secrets `BC1_PART2_KEYSTORE_B64` (base64 PKCS#12) and `BC1_PART2_KEYSTORE_PASSWORD`, plus variable `BC1_PART2_SIGNER_SHA256` (public certificate SHA-256). It refuses to overwrite a different pinned certificate. Re-running with the same backup safely completes an interrupted setup.

Keep an offline encrypted backup of the key and password in the script's private backup directory, printed after setup. Never commit either file, make them an Actions artifact, or share them in chat. Losing this key prevents in-place updates signed by it. Do not rotate it simply to fix a CI failure.

After setup, rerun the workflow on the Part 2 branch. Both APKs must match the pinned signer before their hashes are recorded and all Android tests run. The final delivery gate rejects any debug-only candidate, wrong signer, or changed APK bytes.

## Existing installations

The first APK signed with the permanent key cannot replace an installed APK signed by another key, unless the original private key is available and a compatible migration is explicitly implemented. Before removing a previous Part 2 installation, use the encrypted .ice project export workflow and verify backup contents, including all project media. Retain the previous Part 1 app and originals. Import the projects into the permanently signed Part 2 installation and verify them. Subsequent APK updates with the same package and certificate can install over this build without deleting app data.
