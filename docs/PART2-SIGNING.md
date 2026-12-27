# BLACK ICE Candidate signing

The v1.6.0 editor and future updates use the existing Candidate identity.

| Field | Required value |
| --- | --- |
| Android package | `com.blackice.bc1.candidate` |
| Launcher | BLACK ICE Candidate |
| PKCS#12 alias | `black-ice-candidate` |
| Certificate SHA-256 | [Public fingerprint](../tools/candidate-cert.sha256) |
| Current version | 1.6.0, build 61 |

The public fingerprint identifies the certificate. Signing requires the matching private key. The owner helper refuses to generate a replacement or rotate the pin. Keep the original encrypted backup and password outside the repository, build logs and artifacts.

## Installing updates

Candidate builds 51 and 61 use the same package and certificate. Verify an in-place upgrade on a device with a backed-up test project before distributing. Increase the version code for every subsequent update. Build 60, Preview and the earlier Part 2 package are separate installations. Keep them and the original media. To transfer edits, use **Private export** in the old app, choose the destination and import the encrypted .ice project into Candidate. Verify the contents and playback before removing any originals.

## Owner signing

Ordinary pushes use a temporary certificate for automated checks. Do not install these artifacts over a signed Candidate. The final gate blocks their distribution even when the device tests pass.

1. Wait for active runs to finish. Review the exact editor branch head, the Android workflow, signing scripts and the public certificate fingerprint. Use a clean checkout on a trusted owner computer with Git, Python 3, JDK 17+ and GitHub CLI authenticated as the repository owner.
2. For first setup, restore the original `black-ice-candidate.p12` and the single-line file `password` under `~/.config/black-ice/candidate-signing/`. Do not use a Preview or Part 2 key. If both protected credentials and the matching pin already exist, the helper can request the run without local key files.
3. From the reviewed checkout, run `python3 tools/sign_editor.py` only when authorized to configure protected signing and request a run. Confirm the SHA before typing `SIGN`. The helper checks or creates the `black-ice-v160-signing` environment with owner review and deployment limited to branch `black-ice-v1.6.0-editor-update`. It refuses conflicting restrictions, repository-level editor secrets and mismatched pins.
4. On initial setup, confirm a safe offline backup before typing `BACKED UP`. The helper checks the certificate against the committed fingerprint and the public repository variable `BC1_PART2_SIGNER_SHA256`. It can set a missing pin and send missing `BLACK_ICE_V160_P12` and `BLACK_ICE_V160_PASSWORD` secrets to the protected environment. It never replaces a configured key or pin.
5. Approve only the matching owner-requested SHA in [Actions](https://github.com/uran39281-bit/bc-1/actions/workflows/bc-1-android.yml?query=branch%3Ablack-ice-v1.6.0-editor-update). A fresh runner signs the non-debuggable app and its instrumentation companion before Android checks. Both must use the pinned certificate.

Qualification checks hashes, source, package, version, ABIs, alignment, installed bytes and the complete regression evidence. Repackaging or signing again invalidates that evidence. Complete physical phone and DeX checks on the same app before distribution. Only the application APK is for users.
