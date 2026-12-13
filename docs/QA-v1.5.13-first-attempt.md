# v1.5.13 first qualification attempt

The first source attempt did **not** qualify for publication.

| Evidence | Identity |
| --- | --- |
| Source commit | `5ab67d30fd4472bf92e0f74394986f6fa6d84dfa` |
| Source run | [49057628013](https://github.com/uran39281-bit/bc-1/actions/runs/49057628013) |
| Build job | `150901452600` — passed |
| Native job | `150902460204` — failed |
| Source application SHA-256 | `2f47ae01111a53a56272e80f7f397a2173c317fa78e206ebd971649ed6ea40c0` |
| Failure artifact | `16652463118` (`BC-1-GPU-test-reports`) |
| Artifact ZIP SHA-256 | `2ebd1dfe4af6cb14f6b81b301e1ecd45d4c4588927d74eaab0bfb509107951aa` |

## Observed failure

Compilation and all 334 JVM tests passed. Lint reported zero errors and 132
warnings. The first focused native phase then failed in
`UiGuardianPhoneRegressionTest.phoneBackTargetAndModeBadgeRemainUsableAtNormalAndLargeFont`.
The normal-font inspector and catalog checks completed and produced their two
native captures. At font scale 1.3, `awaitLayout` exhausted its five-second wait
before it observed all required readiness conditions for the Effects Back view.

The failed predicate required a present, shown view with window focus, positive
dimensions, and no pending layout request on either the view or its root. The
original failure message did not report which condition remained unsatisfied.
The enlarged-font geometry, glyph and edge-touch assertions were therefore not
reached in that attempt. Neither the longer preflight nor the full native suite
ran; their absence must not be represented as a pass.

## Relevant native log evidence

The second editor Activity resumed at `02:47:33.353 UTC`. Its first preview frame
took 2,544 ms, including 2,392 ms of drawing. At `02:47:40.684 UTC`, Choreographer
reported 165 skipped frames. Test teardown began at `02:47:41.393 UTC`. No app
crash or focus-stealing Activity was observed before the timeout. Earlier
preview teardown also logged a Media3 OpenGL release timeout. These observations
support investigating readiness under a slow emulator; they do not identify a
production layout defect or establish physical-device performance.

The actual Effects Back target at font scale 1.3 remains 114 pixels at density
320 in both the Guardian baseline and this candidate. The new phone wrapper
height is also unchanged at that font scale. The larger normal-font targets do
not by themselves explain the failed enlarged-font readiness wait.

## Follow-up

The readiness wait is bounded at 15 seconds, matching the existing project-load
wait. All readiness conditions and subsequent touch, focus, glyph, accessibility
and project-preservation assertions remain required. On a future timeout, the
test records the actual predicates, current configuration and panel state,
alongside a native failure screenshot, before failing. It does not retry the
navigation action or treat a timeout as success.

A fresh exact-source build, separate retained-key signed qualification and both
visual reviews are required after that test change. The final release record
identifies the successful candidate if those gates complete.

The two newly reported lint warnings concern an allocation during the desktop
header's measurement and the absence of an XML-inflation constructor for that
programmatically created view. They remain warnings and are included in the
reported count; they are not described as pre-existing warnings.
