#!/usr/bin/env python3
"""Regression for every worker that runs the strict 1080x2340 phone fixture."""
from pathlib import Path
import re
import unittest

WORKFLOW = Path(".github/workflows/bc-1-android.yml").read_text()

# Accept only the simple branch/phase predicate that guards this emulator option.
# Do not interpret arbitrary GitHub expression code in the host test.
def skin_phases():
    options = re.findall(r"(?m)^\s*emulator-options:.*\$\{\{(.+?)\}\}", WORKFLOW)
    assert len(options) == 1, options
    match = re.fullmatch(
        r"\s*github\.ref_name == 'black-ice-v1\.5\.16-part2' && "
        r"(?:\(([^()]+)\)|([^()]+)) && '-skin 480x800' \|\| ''\s*",
        options[0])
    assert match, options
    clauses = (match.group(1) or match.group(2)).split(" || ")
    phases = []
    for clause in clauses:
        phase = re.fullmatch(r"matrix\.phase == '([a-z]+)'", clause)
        assert phase, clause
        phases.append(phase[1])
    return set(phases)


class NativeGeometryTest(unittest.TestCase):
    def test_preflight_uses_portrait_capable_base(self):
        self.assertIn("preflight", skin_phases())

    def test_workspace_uses_same_portrait_capable_base(self):
        self.assertIn("workspace", skin_phases())

    def test_unrelated_workers_unchanged(self):
        self.assertFalse(skin_phases() & {"catalog", "effects", "video"})

    def test_skin_is_branch_guarded(self):
        self.assertTrue(skin_phases() <= {"preflight", "workspace"})


if __name__ == "__main__":
    unittest.main()
