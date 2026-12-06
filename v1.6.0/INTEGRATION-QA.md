# BLACK ICE 1.6.0 — build 52, based on 1.5.8

**Status: integrated source; new build and exact-source QC pending. No build 52 APK has been qualified at the time of this record.**

## Source ancestry

- First parent / foundation: [published 1.5.8 source (build 51)](https://github.com/uran39281-bit/bc-1/commit/f1ef20c0988d9ddd11833f03788e9332bc3466e8).
- Integrated major-feature source: [previous 1.6.0 branch](https://github.com/uran39281-bit/bc-1/commit/cc2e94350f51ec0bf2daca05b213507ade24f629). Its prior source qualification used 1.5.6, not 1.5.8.
- The integration is a merge commit, retaining both histories. The published 1.5.8 APK and earlier 1.6.0 candidate are unchanged.

## Integration decisions

- Keep 1.5.8 UI Guardian, geometry and native test coverage, shared palette and surfaces, standard action centering, compact dialogs, direct Settings and legacy compatibility, retained modal scroll, removal of overlay version label, and device media spacing.
- Incorporate BLACK ICE branding, startup patch notes, ICE Lite initialization/default export, compatible overlay reordering, interactive keyboard/mouse input mapping, green tab titles, wider catalog and equal two-column effect cards.
- Resolve the shared theme to use 1.5.8 surface tokens and 1.6.0 green title/disabled-state handling. Retain single-outline transform selection (no duplicate underline). Keep the newer responsive thumbnail sizing and full-card application, with the 1.5.8 search/header spacing and UI Guardian checks.
- VersionName 1.6.0, versionCode 52. Keep existing Preview package identifiers and the isolated candidate variant.
- Reuse the existing BI logo asset matching the supplied design; the newly attached PNG has not been uploaded as a replacement binary.
- Do not remove any unspecified features. Full unified project/device browser and advanced arbitrary UI auto-repair/AI inspection remain outside this implementation.

## Qualification gate

The Android workflow must pass on the combined source, including JVM, lint, native UI/GPU, independent export, screenshot collection and package-verification jobs. The existing isolated candidate publication job now targets this integration branch and verifies build 52 identity before publishing a direct APK under a unique test-apk branch. Do not advertise a new direct download until publication succeeds.

The earlier [build 51 qualification](QA.md), its SHA256SUMS.txt and package-verification.json refer only to the historical 1.5.6-based build. They are not evidence of this integration passing. Review the fresh screenshots and test report. Physical Samsung/DeX, input-device and sustained resource tests remain outstanding. Original retained Preview signing key and in-place upgrade are not qualified; the isolated test build uses a separate package and project-bundle export/import.

## First integration QC and corrective change
[Run 47611708558](https://github.com/uran39281-bit/bc-1/actions/runs/47611708558) passed JVM, lint and APK assembly. The focused Android stage passed 30/31 tests; CatalogLayoutTest found first-row label clipping (37 px measured, 31 px visible). The full Android/export suite and publication did not run after that failure. This correction reduces catalog horizontal gutters, retains a 4dp search/list separation, removes excess vertical margins, and reserves a readable catalog-specific portrait drawer height subject to the existing preview/transport/timeline boundary. It preserves the two-column grid, wrapped names, preview aspect, other drawer heights and original assertions. The strengthened six-configuration test now identifies the failing display and checks search/list separation directly. Fresh exact-source QC is required.
