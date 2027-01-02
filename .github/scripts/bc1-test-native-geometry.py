#!/usr/bin/env python3
"""Regression for every worker that runs the strict 1080x2340 phone fixture."""
from pathlib import Path
import importlib.util
import re
import tempfile
import unittest
from unittest.mock import patch

WORKFLOW = Path(".github/workflows/bc-1-android.yml").read_text()

# Accept only the simple branch/phase predicate that guards this emulator option.
# Do not interpret arbitrary GitHub expression code in the host test.
def skin_phases(workflow=WORKFLOW):
    options = re.findall(r"(?m)^\s*emulator-options:.*\$\{\{(.+?)\}\}", workflow)
    assert len(options) == 1, options
    match = re.fullmatch(
        r"\s*\(github\.ref_name == 'black-ice-v1\.5\.16-part2' \|\| "
        r"github\.ref_name == 'black-ice-v1\.6\.0-editor-update' \|\| "
        r"github\.ref_name == 'black-ice-mobile-effect-ruler-cards' \|\| "
        r"\(github\.event_name == 'pull_request' && github\.base_ref == 'black-ice-v1\.6\.0-editor-update'\) \|\| "
        r"github\.ref_name == 'black-ice-automatic-signing'\) && "
        r"(?:\(([^()]+)\)|([^()]+)) && '-skin 480x800' \|\| ''\s*",
        options[0])
    assert match, options
    clauses = (match.group(1) or match.group(2)).split(" || ")
    phases = []
    for clause in clauses:
        phase = re.fullmatch(r"matrix\.phase == '([a-z]+)'", clause)
        assert phase, clause
        phases.append(phase[1])
    assert len(phases) == len(set(phases)), phases
    return set(phases)


class NativeGeometryTest(unittest.TestCase):
    def test_preflight_uses_portrait_capable_base(self):
        self.assertIn("preflight", skin_phases())

    def test_workspace_uses_same_portrait_capable_base(self):
        self.assertIn("workspace", skin_phases())

    def test_unrelated_workers_unchanged(self):
        self.assertFalse(skin_phases() & {"catalog", "effects", "video"})

    def test_skin_is_branch_guarded(self):
        self.assertEqual(skin_phases(), {"preflight", "workspace"})

    def test_skin_rejects_unapproved_or_incomplete_branch_guards(self):
        first = "github.ref_name == 'black-ice-v1.5.16-part2'"
        second = "github.ref_name == 'black-ice-v1.6.0-editor-update'"
        third = "github.ref_name == 'black-ice-mobile-effect-ruler-cards'"
        pr = "(github.event_name == 'pull_request' && github.base_ref == 'black-ice-v1.6.0-editor-update')"
        rollout = "github.ref_name == 'black-ice-automatic-signing'"
        clauses = [first, second, third, pr, rollout]
        allowed = "(" + " || ".join(clauses) + ")"
        self.assertIn(allowed, WORKFLOW)
        incomplete = ["(" + " || ".join(c for c in clauses if c != missing) + ")"
                      for missing in clauses]
        for replacement in (*clauses, *incomplete, "true", " || ".join(clauses),
                            allowed.replace(pr, "github.event_name == 'pull_request'"),
                            allowed.replace(pr, pr.replace("black-ice-v1.6.0-editor-update", "main")),
                            allowed[:-1] + " || github.ref_name == 'main')",
                            allowed[:-1] + " || true)"):
            with self.subTest(replacement=replacement), self.assertRaises(AssertionError):
                skin_phases(WORKFLOW.replace(allowed, replacement))

    def test_skin_rejects_other_resolutions_and_duplicate_phases(self):
        for old, new in (("-skin 480x800", "-skin 720x1280"),
                         ("matrix.phase == 'workspace'", "matrix.phase == 'preflight'")):
            with self.subTest(new=new), self.assertRaises(AssertionError):
                skin_phases(WORKFLOW.replace(old, new))


# These synthetic status records test the parser, not Android or visual
# evidence. A separate real emulator run must still satisfy all the gates.
def load_gate(filename):
    spec = importlib.util.spec_from_file_location("guardian_gate", Path(__file__).with_name(filename))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class GuardianGateTest(unittest.TestCase):
    required = (
        "phoneBackTargetAndModeBadgeRemainUsableAtNormalAndLargeFont",
        "splitScreenMenuArrangesSelectedImagesAndSupportsUndoRedoReload",
        "markerSwipeRejectedByLockDoesNotBecomeNativeClick",
        "backEdgeRequiresAClearFinalDispatcherRoute",
    )
    identity = "com.blackice.bc1.UiGuardianPhoneRegressionTest"

    def setUp(self):
        self.root = tempfile.TemporaryDirectory()
        self.addCleanup(self.root.cleanup)
        self.directory = Path(self.root.name) / "guardian-focused"
        self.directory.mkdir()
        self.transcript = self.directory / "instrumentation.txt"
        self.gate = load_gate("bc1-v1516-checks.py").qa

    def write_status(self, methods, end_code=0, identity=None):
        lines = []
        for method in methods:
            for code in (1, end_code):
                lines += [f"INSTRUMENTATION_STATUS: class={identity or self.identity}",
                          f"INSTRUMENTATION_STATUS: test={method}",
                          f"INSTRUMENTATION_STATUS_CODE: {code}"]
        lines += [f"OK ({len(methods)} tests)", "INSTRUMENTATION_CODE: -1"]
        self.transcript.write_text("\n".join(lines) + "\n")

    def test_part2_all_four_guardian_methods_required(self):
        self.write_status(self.required[::-1])
        self.assertEqual(self.gate.guardian_focused(self.directory.parent, False), 4)

    def test_source_inventory_matches_focused_gate(self):
        src = Path("BC-1/app/src/androidTest/java/com/blackice/bc1/UiGuardianPhoneRegressionTest.java")
        methods = re.findall(r"@Test\b\s*(?:\([^)]*\))?\s*public\s+void\s+(\w+)", src.read_text())
        self.assertCountEqual(methods, self.required)
        self.assertCountEqual(self.gate.GUARDIAN_FOCUSED_METHODS, self.required)

    def test_missing_regression_cannot_pass(self):
        # The old one-test success must not qualify Part 2.
        self.write_status(self.required[:1])
        with self.assertRaises(AssertionError):
            self.gate.guardian_focused(self.directory.parent, False)
        for method in self.required:
            with self.subTest(method=method), self.assertRaises(AssertionError):
                self.write_status([m for m in self.required if m != method])
                self.gate.guardian_focused(self.directory.parent, False)

    def test_duplicate_or_wrong_method_with_same_total_cannot_pass(self):
        for replacement in (self.required[0], "unrelatedMethod"):
            with self.subTest(replacement=replacement), self.assertRaises(AssertionError):
                self.write_status((*self.required[:-1], replacement))
                self.gate.guardian_focused(self.directory.parent, False)

    def test_wrong_class_or_nonpassing_completion_cannot_pass(self):
        self.write_status(self.required, identity="com.blackice.bc1.OtherTest")
        with self.assertRaises(AssertionError):
            self.gate.guardian_focused(self.directory.parent, False)
        for code in (-2, -3, -4):
            with self.subTest(code=code), self.assertRaises(AssertionError):
                self.write_status(self.required, end_code=code)
                self.gate.guardian_focused(self.directory.parent, False)

    def test_full_gate_retains_captures_and_clean_reset(self):
        self.write_status(self.required)
        with patch.object(self.gate, "guardian_captures") as captures:
            with self.assertRaises(FileNotFoundError):
                self.gate.guardian_focused(self.directory.parent)
            (self.directory / "reset.txt").write_text("Failure")
            with self.assertRaises(AssertionError):
                self.gate.guardian_focused(self.directory.parent)
            (self.directory / "reset.txt").write_text("Success")
            self.assertEqual(self.gate.guardian_focused(self.directory.parent), 4)
            self.assertEqual(captures.call_count, 3)

    def test_legacy_guardian_gate_still_requires_exactly_one_method(self):
        legacy = load_gate("bc1-v1513-release-record.py")
        self.write_status(self.required[:1])
        self.assertEqual(legacy.guardian_focused(self.directory.parent, False), 1)
        self.write_status(self.required)
        with self.assertRaises(AssertionError):
            legacy.guardian_focused(self.directory.parent, False)


if __name__ == "__main__":
    unittest.main()
