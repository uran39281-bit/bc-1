"""Run the existing UI and device checks on the exact Part 2 build 61.
Historical retained-key release and upgrade records belong to the older package only.
"""
import importlib.util
from pathlib import Path
import sys

here = Path(__file__).parent
spec = importlib.util.spec_from_file_location("qualification", here / "bc1-v1513-release-record.py")
qa = importlib.util.module_from_spec(spec)
spec.loader.exec_module(qa)
qa.VERSION, qa.CODE, qa.PACKAGE = "1.6.0", 61, "com.blackice.bc1.candidate"
qa.MANIFEST = here / "bc1-v1516-visual-manifest.json"
# Part 2 instruments the entire Guardian class in the focused, preflight and
# full native suites. Every named method must start and finish exactly once.
qa.GUARDIAN_FOCUSED_METHODS = (
    "phoneBackTargetAndModeBadgeRemainUsableAtNormalAndLargeFont",
    "splitScreenMenuArrangesSelectedImagesAndSupportsUndoRedoReload",
    "markerSwipeRejectedByLockDoesNotBecomeNativeClick",
    "backEdgeRequiresAClearFinalDispatcherRoute",
)
if __name__ == "__main__":
    command = sys.argv[1]
    if command == "matrix":
        qa.matrix(Path(sys.argv[2]) if len(sys.argv)>2 else qa.FINAL / "qa")
    elif command == "native":
        parts=sys.argv[2:]
        full, preflight=qa.native_suite(qa.FINAL, parts)
        assert full >= 179 and preflight >= 62
        print(f"{full} Android tests and {preflight} preflight checks passed")
    elif command == "capture-names":
        print(len(qa.screenshot_names()))
    else:
        check = {"guardian-focused":qa.guardian_focused, "ui-focused":qa.ui_focused,
                 "phone-focused":qa.phone_focused}[command]
        print(check(qa.FINAL, False))
