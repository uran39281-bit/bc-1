# v1.5.13 native preflight corrections

The second source attempt did **not** qualify for publication. Its build passed
334 JVM tests with zero lint errors and 132 warnings. The focused Guardian,
inspector and phone checks passed. The longer preflight completed 54 tests with
six failures; the full native suite and export gates were not reached.

| Evidence | Identity |
| --- | --- |
| Source commit | `11c94219eca469464c6f5b40d3bec0c71aed5b4e` |
| Source run | [49058548539](https://github.com/uran39281-bit/bc-1/actions/runs/49058548539) |
| Native job | `150905316924` |
| Failure artifact | `16652714959` (`BC-1-GPU-test-reports`) |
| Artifact ZIP SHA-256 | `f76f0662eca56a72250a1c235dd8945f1a76f6b99dfa1521bd4683b0b13a2d3f` |

## Header presentation after a live resize

The first desktop capture passed. After the same Activity resized from
1920 × 1080 to 1000 × 800, the measured header already used the smaller geometry,
but the saved native screenshot still showed the previous desktop frame cropped
to the new screen dimensions. The clock's measured bounds contained zero of the
required eight text-color pixels. The saved image visibly lacked the relocated
clock, Save, status, Settings and Export actions.

The capture now waits, for at most 15 seconds, for an actual UiAutomation
screenshot that matches the measured header and all ten control bounds, the
configured screen dimensions, and the same seven label-ink thresholds. It saves
that exact bitmap and records presentation attempts and elapsed time. It does
not synthesize a screenshot, reposition pixels, relax the text threshold or
retry the resize. A timeout still saves the last actual frame and fails. Native
focus, target size, full text geometry, engine identity, project, history and
selection checks remain required.

## Native scrollbar over the sampled outline

The idle Settings screenshot showed the native scrollbar over the right edge
of the Project Settings action. Its top pixel at `(412, 246)` and left pixel at
`(49, 281)` both matched the expected outline `#4D6A82` exactly. The right sample
at `(774, 281)` was `#7089A0`, inside the visible scrollbar strip spanning
`x = 768…775`. The fill matched `#0C1825`; focused, hovered, pressed and selected
were all false. This was an occluded sample, not a changed control state.

The native test and its independent host receipt check now sample the top,
left and bottom outline edges. The bottom pixel at `(412, 315)` is exactly
`#4D6A82`. All nine available bottom samples across the failed artifact's idle,
disabled and selection captures matched their required colors. The three-sample
count, color tolerance, contrast thresholds, text/icon pixels, native state and
geometry requirements are unchanged. Failure diagnostics now retain all samples
before asserting. No production theme change was made for this failure.

## Keyboard state shared with subsequent tests

The new accessibility test used native keyboard input but did not restore the
incoming Android touch mode. Later screenshots therefore included native focus
highlights. In the failed catalog capture, the fixture color became `#3787A6`.
In the filled phone preview, both 8 × 8 black letterbox patches were entirely
`#0D2633`, the result of the existing 20% cyan focus overlay. The mapping Close
action's receipt explicitly reported `focused=true`, with neither hover nor
press; its actual `#112A30` fill included the existing focus foreground.

`AccessibilityPolishTest` now snapshots the incoming native touch mode before
its first input and restores exactly that mode in teardown, including failure
paths. It preserves the initial mode across its three font profiles. The
existing catalog, phone and template pixel assertions remain unchanged.

The sixth failure was the existing DocumentsUI selected-check presentation
check. Its actual image showed the selected card, the selection count and the
check indicator, but a dark focus overlay also covered the card. The blue
`#1769B1` and gray `#C5C5C5` indicator pixels were approximately 77% of their
normal blue `#1E88E5` and white values. The accessibility tree still exposed
the selected check. This supports a shared presentation-state cause rather
than a lost selection. The next isolated source and signed runs must pass the
unchanged indicator check; this record does not convert that explanation into
a successful test result.

## Required follow-up

These are test isolation, frame observation and visible sampling corrections.
A fresh exact-source build, separate retained-key signed qualification, complete
native and media gates, and independent reviews of both screenshot sets are
still required. The previous retained-signed attempt's successful in-place
upgrade check is useful evidence of project preservation, but does not qualify
the failed source attempt for release.

## Third attempt: pointer inside the scrollbar target

The third source and retained-signed attempts each completed 54 preflight tests
with one failure. The earlier six failures were resolved: the header's six
captures and both native keyboard flags passed, the idle and focused control
pixels passed, and the catalog, phone, template and DocumentsUI tests passed.
The new remaining failure was the actual hover-state assertion in
`ControlAppearanceTest`. Neither attempt reached the full suite or export gates.

| Evidence | Source | Retained-signed |
| --- | --- | --- |
| Workflow run | [49060398728](https://github.com/uran39281-bit/bc-1/actions/runs/49060398728) | [49060758146](https://github.com/uran39281-bit/bc-1/actions/runs/49060758146) |
| Head | `ce3b0f7bf6d17492e877a06175e9feb401a11c18` | `2ad8a9c78949c3b62860a5a858d99c7d3bfefb78` |
| Native artifact | `16654416607` | `16653939795` |
| Artifact ZIP SHA-256 | `f50ae9e9ee072e9b11f647bf12c12ed6c66fd82f217102ec315d50c529d06e45` | `46462485a8261885561142b3abcee87b9414eb9f7ce1ab4fe8e00fd21e694578` |

The actual Project Settings target bounds were `[48, 233, 776, 329]` at density
2. The old pointer helper chose `(744, 281)`, 16 dp inside the right edge. That
position falls within the scrollbar's expanded input target. Android's
[ViewGroup hover dispatch](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android15-release/core/java/android/view/ViewGroup.java)
intercepts mouse hover on scrollbar bounds, and
[View's scrollbar bounds calculation](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android15-release/core/java/android/view/View.java)
uses an expanded touch region. The
[Android 15 default minimum](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android15-release/core/res/res/values/config.xml)
is 48 dp: 96 pixels at this density, giving the right-edge region `[680, 776)`.
The observed native routing therefore explains why the button never acquired
hover while its preceding idle/focus pixels and enabled state were valid.

The test now injects the same real mouse events at the actual control center,
`(412, 281)`, outside the scrollbar region. Its mouse-down point uses the same
helper. No synthetic `setHovered`, different event type, retry, additional delay,
or weaker assertion is introduced. State failures now report all enabled,
focused, hovered, pressed and selected flags. Production code, native event
labels, receipt schema, target geometry, three outline samples, color tolerances,
contrast thresholds, and text/icon checks remain unchanged. A fresh source and
signed qualification is required to exercise the corrected hover/press path and
then complete all remaining gates.

## Fourth attempt: native long-press tooltip over the restored controls

Source run [49062675877](https://github.com/uran39281-bit/bc-1/actions/runs/49062675877),
head `a5cf605aaef5b9216d7e3201401ead83118eaf43`, completed 54 preflight tests
with one failure. The corrected native hover and press states passed. The
remaining failure was the restored-state screenshot in `ControlAppearanceTest`;
the full suite and export gates were not reached. Artifact `16655153228` has
ZIP SHA-256 `c4c4a760db2ef88df598f7400510b95dbfbd72c33bd3489190d9f4553318199d`.

The corresponding retained-signed run
[49063102130](https://github.com/uran39281-bit/bc-1/actions/runs/49063102130),
head `ec3af9c9b3debba6190602ad30d66ca05ed96a7f`, reproduced the same one failure
in 54 preflight tests. Its artifact `16655651438` has ZIP SHA-256
`8c0b34d9b62c5901c80ea5744454ace9059ecc7fa1d517f917e80db252ef7068`.
The focused Guardian, UI and phone phases, exact installed APK check and
retained-key Guardian upgrade passed; the full suite and media gates were not
reached, so those partial successes do not qualify this attempt for release.

The original `v1513-control-restored.png` visibly contains Android's white
“Project Settings” tooltip over the second settings action. Its background
occupies the unchanged fill sample at `(412, 359)`, producing `#E7E8EA` instead
of the underlying navy `#0C1825`. The second action's native focus, hover and
pressed flags were all false; its left and bottom outline samples remained
exactly `#4D6A82`. All eight other control observations passed their native,
geometry, pixel, contrast and same-bitmap checks.

The pressed screenshot was acquired before the tooltip appeared. The test kept
the mouse down while encoding the PNG, hashing and auditing it; that work
crossed the platform long-press threshold. Logcat records Tooltip creation at
03:49:00.747 UTC. Pointer cancellation and exit did not dismiss it. Removal at
03:49:01.454 occurred during ActivityScenario failure teardown, after the
restored screenshot, not before it.

[Android 15 View](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-15.0.0_r5/core/java/android/view/View.java)
retains a long-click tooltip on hover exit, and pointer cancellation does not
hide an already displayed tooltip. Its key handler hides an active tooltip on
the first key-down. [ViewRootImpl's native input stage](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android15-release/core/java/android/view/ViewRootImpl.java)
delivers that event to the active tooltip host before ordinary view dispatch.

The test cleanup therefore uses an actual Shift key down/up after cancellation
and pointer exit, then restores touch mode and observes the native tooltip
window disappearing before capturing the restored controls. Bare Shift has no
editor action under the test's cleared mappings. The receipt and host validator
name this additional native input explicitly. This does not suppress tooltips,
change app code, force hover/pressed flags, alter expected colors, increase
pixel tolerances, or weaken geometry, contrast, glyph and same-bitmap checks.
A fresh exact-source and retained-key qualification pair remains required.
