# Permanent BLACK ICE Part 2 signing

GitHub-hosted runners previously used Gradle's generated Android debug key. A different runner could generate a different certificate for the same package, which Android rejects as an update. The private key cannot be obtained from an APK, signature receipt, or public certificate.

## v1.6.0 editor release

Use your own trusted computer. You need Git, Python 3, JDK 17+ (keytool) and the GitHub CLI authenticated as the repository owner. Windows users can use WSL. Never send a keystore, password or token in chat. Do not use the older branch's repository signing script for the editor.

1. After ordinary CI finishes, review the exact editor commit, especially the workflow, signing code and setup helper. From a clean checkout of that commit, run the commands below. Use a fresh directory if you already have a checkout with changes.

   ```bash
   gh auth login --hostname github.com
   gh repo clone uran39281-bit/bc-1 black-ice-sign -- --single-branch --branch black-ice-v1.6.0-editor-update
   cd black-ice-sign
   git log -1
   python3 tools/sign_editor.py
   ```

2. Confirm the commit before typing `SIGN`. The helper configures a new GitHub environment named `black-ice-v160-signing` with owner review and a branch restriction. It stops if existing rules are incompatible. If setup stopped midway, check Settings → Environments. Require `uran39281-bit` as the only reviewer, allow self-review and select only branch `black-ice-v1.6.0-editor-update` (no tags). Rerun the helper.
3. Reuse your original `~/.config/black-ice/part2-signing/part2.p12` (PKCS#12 alias `black-ice-part2`) and `password`. Restore them there first if you stored them elsewhere. Type `CREATE` only for the first signing identity for this package. Secure an encrypted offline backup of both files, then type `BACKED UP`. The helper compares the public fingerprint to `BC1_PART2_SIGNER_SHA256`, creates this repository variable only if missing, and sends missing `BLACK_ICE_V160_P12` and `BLACK_ICE_V160_PASSWORD` secrets to the protected environment through GitHub CLI. It never replaces an existing pin or uploads a new key over existing secrets.
4. Open [Actions](https://github.com/uran39281-bit/bc-1/actions) and approve only the owner-requested run for the exact reviewed commit. The script dispatches this run once. Ordinary pushes use a temporary signer for QC and cannot qualify for delivery. For subsequent releases rerun the helper from the newly reviewed checkout. With both environment secrets and the pin set it needs no local private key.

The signing job runs on a separate runner after Gradle. The job verifies both the app and instrumentation APK against the pinned certificate before recording hashes for Android QC. Only the application is distributable. The job rejects a debuggable editor, wrong package/version, mismatched signer, or changed bytes. Complete all QC including physical touchscreen and DeX checks before distribution.

## Existing installations

The first APK signed with the permanent key cannot replace an installed APK signed by another key, unless the original private key is available and a compatible migration is explicitly implemented. Before removing a previous Part 2 installation, use the encrypted .ice project export workflow and verify backup contents, including all project media. Retain the previous Part 1 app and originals. Import the projects into the permanently signed Part 2 installation and verify them. Subsequent APK updates with the same package and certificate can install over this build without deleting app data.
