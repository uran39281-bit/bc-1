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

## Automatic signing after QC

Existing permanent signing credentials remain only in the `black-ice-v160-signing` environment. Do not regenerate or expose the key, change the fingerprint, or copy secrets to repository scope. Keep the original encrypted backup offline.

### One-time owner setup

1. Review and merge the automatic-signing workflow and CODEOWNERS while existing owner approval remains enabled. For the exact `black-ice-v1.6.0-editor-update` branch, require pull requests, code-owner review for sensitive signing/QC files, the successful GitHub Actions `quality-qualification` check on the latest mergeable revision, strict/up-to-date checks, enforcement for administrators, no bypass, no force-push or deletion. Routine app-source PRs need QC, not a separate code-owner review unless they change protected files (including test suites and Gradle build configuration). The required quality check runs even when a prerequisite fails or is skipped, and explicitly rejects every non-success result.
2. Verify the existing signing environment still allows exactly that branch (not tags or wildcards), the two original credentials remain environment-only, and the public pin matches the committed fingerprint. Keep all other security restrictions. Only then remove its required-reviewer rule so an approved protected-head run can use the original key without a separate manual approval.
3. Start ordinary QC on the protected release head, leaving both dispatch inputs empty, or merge the next QC-passing PR. Do not use a manual signing dispatch lacking a successful prior QC run ID. If reverting this feature, first restore required-reviewer protection.

### Release sequence

1. An ordinary official-branch push or owner-requested ordinary QC compiles with CI-only signing; all emulator, editor regression, media, evidence and `quality-qualification` checks must pass. No delivery artifact is produced.
2. The narrowly scoped dispatch job uses the Actions token (not the signing key) to request the existing workflow for the exact current protected head and prior QC run ID. It skips superseded and duplicate requests.
3. The signed run independently checks the source run's repository, immutable commit, workflow, branch, conclusion and every required QC job before allowing the isolated signing job. PRs, other branches, missing or failed QC and stale commits cannot request permanent signing through this workflow.
4. The freshly signed application and instrumentation companion use the pinned Candidate certificate. Re-run the complete QC on those exact signed bytes. Only successful final release qualification publishes `BLACK-ICE-v1.6.0-candidate-qualified`; the ordinary test bundle is never for delivery.

The owner-only `tools/sign_editor.py` remains available to restore missing original credentials and request ordinary QC from a reviewed protected checkout; it will not rotate the existing key or pin. No key material is needed for routine builds.

Qualification checks hashes, source, package, version, ABIs, alignment, installed bytes and the complete regression evidence. Repackaging or signing again invalidates that evidence. Complete physical phone and DeX checks on the same app before distribution. Only the application APK is for users.
