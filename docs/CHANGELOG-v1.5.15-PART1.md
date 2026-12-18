# BLACK ICE v1.5.15 — Part 1 (build 59)

**Opacity hotfix in testing.** This is the Part 1 follow-up to v1.5.14, build 58. No Part 2 changes are included. The archived test results at the bottom apply only to the earlier build.

## Installation status

The current test target uses package `com.blackice.bc1.preview59` and launcher BLACK ICE 59. A CI debug signature can differ from the one on an installed preview with the same package. Keep your existing app and original projects. An in-place upgrade has not been verified. The current build is awaiting qualification.

## Opacity and playback

- Pressing Play on an SDR project with animated opacity now prepares the preview with ICE Lite so the fade can be seen as it is during scrubbing. Old cached previews are rebuilt automatically.
- On the Media3 compatibility path, a single video stream is blended over black before it reaches an opaque output. Layers that still need to be composited retain their transparency.
- Video edits with animated transforms, effect strength keys, time-based effects, Color Mixer or Mirror now prepare a preview before playback. The first Play after an edit can take longer while BLACK ICE prepares the frames.
- Fixed dark or discolored edges in video previews and exports with Pixelate, Glitch, Gaussian Blur, Glow / Bloom, Sharpen, Box Blur, Motion Blur, Spin Blur, Unsharp Mask, VHS, RGB Split, Halftone and Clarity. The filters now reuse the outermost image pixels and preserve letterbox bars.
- On Android 12 and later, BLACK ICE requests decoder tone mapping for HDR media when the GPU lacks the YUV sampling extension. For a single compatible AV1 PQ clip on Android’s software decoder, a new shader handles conversion to SDR.
- If the AAC encoder stalls during preview preparation or export, BLACK ICE restarts the audio pass once from its original start point. A second failure stops the job.
- The new regression reproduces a still fading from transparent to fully visible at 3.883 seconds and holding through 6.743 seconds. It checks the playing screen and a new export. A separate 368-case suite covers effects, motion, audio and other cases. Results remain pending.

## Full in-app patch notes

### Part 1 · Editing and color
This build installs separately. Keep your older app and originals. For build 58, export an encrypted .ice project, then use Import project here. Projects saved with the new color controls require build 59 or later.

### Tone Copy
Open Color Looks and choose a reference image from Project Media or your device. Match the whole image or a region. Adjust color and contrast independently, protect skin and highlights, then animate Strength to fade the grade.

### Universal Color Picker
Sample the paused frame or a photo. Remove, keep or recolor a range with up to four samples. Refine edges and spill in the mask preview. Luma Key is available in the same card. Use the eyedropper in fill controls to reuse a color.

### Color Mixer and wheels
Edit eight color ranges independently, with separate shadow, midtone and highlight wheels in Color Balance. Color Essentials brings temperature, tint, saturation and vibrance together.

### RGB curves and LUTs
Use Tone Curve to edit master and RGB points, check clipping and set black and white levels. Color Looks accepts .cube files and stores a portable SDR lookup table with the project.

### Effect order and comparison
Select a stack entry to edit it. Reorder, duplicate or bypass effects and compare their contribution. Mix at zero leaves the input unchanged. Each visual layer can hold three effects.

### Opacity during Play
Opacity fades on SDR clips now use ICE Lite for playback. The editor rebuilds old previews automatically. The Media3 compatibility path blends a single video layer over black so transparency stays visible in the encoded picture.

### Saved settings
Switch modes without losing adjustments or strength keys. Existing edits keep their original effect IDs. Use Blending & Opacity for new opacity changes. Existing animated Opacity effects are preserved.

### Timeline and workspace
Move clips vertically by touch or mouse. On phones the next available lane stays within reach when the drawer is open. Selection borders, timecodes and the Files button have updated spacing.

### From the previous update
The following controls remain available in this version.

### Effects on every visual layer
Select a video, photo, title, shape or visual overlay and open Effects. An empty stack opens the catalog. A layer with effects opens its current stack. Audio has its own controls. If nothing is selected, the catalog explains how to choose a layer.

### Adjustment layers
Add an adjustment layer above the footage you want to change. Trim its duration, stack effects and change the mix to fade the treatment across the layers below.

### A more compact catalog
Browse 25 cards with animated previews. Lens Warp includes Swirl, Pixel & Print includes Halftone, and Glitch & CRT includes Scanlines. Search by an older name or preset to find its controls.

### Drag to reorder
Drag up or down with a finger or mouse. The timeline scrolls near the edge. Visual tracks, audio tracks and overlays keep their own ordering rules. Selection outlines are even on all sides, and empty tracks stay clear.

### Text and Cinema
Text replaces Favorites in Project Media and opens text settings. Edit a selected title or create a new one at the playhead. Shapes now includes Cinema, a pair of black letterbox bars that you can move, trim and style together.

### Keyframes and style
Add your first keyframe to reveal Previous, Next and the curve controls for that property. Removing the last key hides them. Copy style and Paste style let you transfer effects, gradients, transforms and optional animation.

### Frame accuracy
Frame buttons, keys and mapped actions follow the same frame grid. Turn on Frame counter in Settings to see the frame index. Split respects locks and selected overlays. Fit zooms out for long edits and a second tap restores the previous zoom.

### Speed ramps
Choose the start and end speeds and easing. The editor divides the ramp into 2–16 editable constant-speed pieces. Undo removes the whole ramp in one step. Pitch preservation is optional for supported speed changes.

### A simpler workspace
Projects brings Resume, New and Import together. Set the frame rate when creating a project. Compact screens hide redundant view switches and history buttons. The BLACK ICE wordmark no longer opens a menu. Save, Settings and Export keep their dedicated controls.

### Phone and DeX
The Add button has its own space. Preview quality stays clear of trim actions. Narrow layouts can reclaim space from an idle inspector. Tooltips help identify compact controls. Landscape uses one header row when space permits. You can hide the work clock and view total editing time in Project Settings.

### Import Media
Grant access to open the built-in browser directly. Use Files for the system picker. Drag the upper-right handle to resize the window. Search and selection clear separately. Import to Project Media or opt into timeline insertion in selection order.

### Voice-over and ducking
Record from the playhead after a three-second countdown. Playback stays paused during recording. Choose the narration clip to lower the Music track under speech, adjust attenuation and release, or bypass and restore ducking to compare.

### Beats, silence and dialogue
Analyze short audio windows to find beats. Listen to proposed cues and review additions before accepting them. Existing cues keep their places when the list fills up. Find silence marks quiet passages for review. Stereo conversion includes center dialogue from supported multichannel layouts.

### Captions
Start with Generate or Review. Resume and Discard appear when a matching job exists. Export subtitles groups SRT and VTT. The standard build keeps offline English transcription.

### Shorts and templates
Choose Duplicate as Shorts (9:16) from a project menu to create a vertical copy. Choose crop, fit or existing framing. Safe zone guides stay out of the render. Save a template to reuse an edit with shared local media.

### Nested timelines
Open Settings → Nested timelines to insert a saved SDR project as a rendered clip. You can open an editable copy and refresh the clip from a saved project. Nesting supports one level.

### Selected range export
Use the timeline loop range or press I and O to mark a highlight. Choose Selected range in Export for a video that starts at zero. Whole project remains the default. The original timeline stays intact.

### Output checks
Review resolution, negotiated frame rate, estimated storage and HDR warnings before rendering. Choose a preferred engine under Advanced. Export rechecks storage when the job starts. Updated still-image timing addresses missing frames in short compositions.

### Share an editable .ice project
Open Export → Export project (.ice). The encrypted file includes the timeline and all Project Media, including unused files and linked originals. Choose a passphrase of at least 12 characters. Send it separately and keep a safe copy. Lost passphrases cannot be recovered.

### Restore and protect originals
Choose Import project to open .ice files or older project bundles. Import makes an editable copy. Reverse backups now carry the forward source. For older projects with a missing original, use Locate original in Layer Tools → Reverse. The editor checks project size before saving the bundle.

### Preview and storage
Renames, locks, markers and unused media can reuse the playback preview. Eligible longer projects cache eight-second sections, starting near the playhead. Storage manager separates cache, media and speech files and checks for references before offering cleanup.

### Moving from build 57
This preview installs separately. Keep your previous app. In each old project, use Settings → Export project + media bundle. In this app, choose Import project and verify the transferred media before removing any originals.

## Archived qualification for the earlier build

These numbers and hashes predate the opacity fix. They cannot be used to qualify the updated APK.

- Qualified application commit: `71a06b7e6de4daf1b2f257b418eadaba4c7017b8`.
- [GitHub Actions run 50007342695](https://github.com/uran39281-bit/bc-1/actions/runs/50007342695), successful second attempt; previous attempts had failures. All eight latest build, emulator, regression and aggregation jobs succeeded.
- 405 JVM tests, zero failures/errors/skips; lint 0 errors, 165 warnings.
- 179 native Android tests (catalog 58, effects 11, video 36, workspace 74) and 62 overlapping preflight checks passed; separate 44-test editor regression passed. 99 required retained visual captures verified by automated gate. Media exports independently decoded, including ICE Lite H.264, HEVC and 60 fps.
- Download artifact [17094601725](https://github.com/uran39281-bit/bc-1/actions/runs/50007342695/artifacts/17094601725). Local archive SHA-256 matched GitHub's artifact digest; APK byte length and SHA-256 matched source build provenance and installed APK provenance. Android apksigner verified v2; 16 KB zip alignment check passed.
- APK SHA-256: `c6e2d43484240be14ce35586da0a14db075515d69dac8054d67aed514a5da36a`.
- Certificate SHA-256: `9587e64bcc09e184d30a46fc253984a3dd779f55e67380c3dd79f1a8e71498ef` (Android Debug).

## Limits of the earlier verification
No new physical Samsung/DeX, thermal, battery or sustained performance testing was performed. Automated tests are not a guarantee of zero bugs. The earlier verification did not establish compatibility with the previous signing key. New color control projects require build 59 or newer. Part 2 remains on hold.
