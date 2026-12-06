# BLACK ICE 1.5.9 — build 53

## Continuation of 1.5.8
The first parent and starting tree are the exact v1.5.8 source (f1ef20c0988d9ddd11833f03788e9332bc3466e8). This is not a renamed 1.6.0 build. Selected feature files were brought across from the earlier working feature implementation, but the existing 1.5.8 component styling is authoritative. Preserve home/editor layout, bottom sheets, preview/timeline arrangement, spacing, rounded surfaces and UI Guardian. Only requested UI areas change.

- New BLACK ICE name and BI launcher/splash artwork (existing supplied design asset).
- ICE Lite startup initialization and default export choice; existing explicit preferences and HDR compatibility remain.
- Compatible shape/text/image layer up/down and drag reorder with undo/redo.
- Green tab titles: text color only, keeping original component backgrounds, typography and alignment.
- Visual keyboard and mouse mapping, persistent assignments and conflict handling.
- Two-column effect cards and 10% wider desktop catalog; keep the 1.5.8 search spacing and bounded visible-only animation. Catalog-only viewport correction retained.
- Startup patch notes with acknowledgement.

New native tests enforce the unchanged tab styling and rounded mobile media controls. Existing QC, layout, project, media and export tests remain. Actual physical Samsung/DeX qualification and retained-key upgrade remain outstanding. The test package installs separately to protect existing projects; the actual Preview package ID remains unchanged in source. See [QA](../v1.5.9/QA.md).
