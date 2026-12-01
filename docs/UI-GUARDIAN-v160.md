# Black Ice Editor 1.6.0 — UI Guardian foundation (development)
Based on main at 6dd0fc29580f5ce381acecd3b61ef01edf6f8100 and the nine Android screenshots of Preview 1.5.6 supplied by the project owner.

## This changeset
- Centralize editor/inspector color and surface tokens; remove double highlight in Move & Transform.
- Preserve the existing circular PlaybackButton and effect assets.
- Open Settings directly from desktop/portrait/landscape header; replace legacy one-button settings panel with actual settings; remove workspace version watermark (version remains in Settings).
- Compact modal padding and catalog/search layout; separate search and result viewport; reduce preview width and use one column in narrow desktop library.
- Add media browser gaps, shared selected colors and compact search/close controls.
- Debug-only, bounded UI Guardian scans for registered inspector, catalog, Settings and device media surfaces. Checks are heuristic. User can share a text report from Settings > Developer tools > UI Guardian. Report stores component classes/structural indices, not content. Standard action constructors enforce centered gravity; no arbitrary runtime hierarchy modification.
- Add JVM geometry tests.

## Required verification
Run the existing Android build/GPU workflow. On phone, wide, rotated and split screen, validate gear opens one modal without modifying prior drawer state, close/back restores focus; effect category/search scroll and playback; device/media permission and system picker; transform tabs, keyframes, opacity and export; large font and tiny viewport. Test physical Samsung/DeX separately. Confirm existing project files, preview assets and export are unchanged.
This is an initial development branch; version and signed release pipeline intentionally unchanged. No APK qualification or screenshot comparison is implied.

## Remaining scope before 1.6.0 release
Unified project/device browser, complete shared-component migration (including custom-drawn controls), robust per-screen layout and accessibility assertions with explicit allowlists, screenshot baselines and visual review, wider responsive matrix and signed upgrade gate. Do not use heuristic UI Guardian warnings as a release gate until false positives are resolved. No AI or automatic arbitrary restructuring is implemented.

## Follow-up after first CI run
Run 46587318782 compiled and packaged successfully; 120/122 Android tests passed. The two failures asserted that legacy tab=4 still opens native Settings. This follow-up restores that compatibility without creating a settings inspector page, preserves prior workspace tab and drawer, defers restored Settings until project loading completes, and retains the modal scroll on refresh. The actual gear and legacy path are tested; diagnostics still exercised through the real gear. Added an explicit catalog search/list gap assertion, tight-action-spacing diagnostics and a real native hierarchy test for overlap, small targets and report privacy. These changes require a new successful CI run; not yet qualified.
