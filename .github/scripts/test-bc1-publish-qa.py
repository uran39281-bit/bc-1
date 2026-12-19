#!/usr/bin/env python3
"""Exercise actual local Git commits and refs under simulated transport faults."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).with_name('bc1-publish-qa.sh').resolve()
TARGET = 'refs/heads/qa-screenshots/test'
REAL_GIT = subprocess.check_output(['which', 'git'], text=True).strip()


class PublishTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.remote = self.root / 'remote.git'
        self.work = self.root / 'work'
        self.work.mkdir()
        self.git('init', '-q', '--bare', str(self.remote))
        self.git('init', '-q', str(self.work))
        (self.work / 'evidence.txt').write_text('first')
        self.git('add', '.', cwd=self.work)
        self.bin = self.root / 'bin'
        self.bin.mkdir()
        wrapper = self.bin / 'git'
        wrapper.write_text('''#!/usr/bin/env bash
set -eu
case "$1:$FAULT" in
  ls-remote:lookup|fetch:fetch|push:push)
    if [[ ! -f "$FAULT_FLAG" ]]; then touch "$FAULT_FLAG"; exit 128; fi ;;
  push:lost)
    if [[ ! -f "$FAULT_FLAG" ]]; then
      touch "$FAULT_FLAG"; "$REAL_GIT" "$@"; exit 128
    fi ;;
  push:concurrent)
    if [[ ! -f "$FAULT_FLAG" ]]; then
      touch "$FAULT_FLAG"
      "$REAL_GIT" --git-dir="$REMOTE" update-ref "$TARGET" "$COMPETING"
      exit 128
    fi ;;
  push:persistent) exit 128 ;;
  ls-remote:denied) exit 128 ;;
esac
exec "$REAL_GIT" "$@"
''')
        wrapper.chmod(0o755)

    def git(self, *args, cwd=None):
        return subprocess.check_output([REAL_GIT, *args], cwd=cwd, text=True).strip()

    def publish(self, fault='', competing=''):
        flag = self.root / 'fault'
        flag.unlink(missing_ok=True)
        env = dict(os.environ, PATH=str(self.bin)+os.pathsep+os.environ['PATH'],
                   REAL_GIT=REAL_GIT, FAULT=fault, FAULT_FLAG=str(flag),
                   REMOTE=str(self.remote), TARGET=TARGET, COMPETING=competing,
                   BC1_QA_RETRY_DELAY='0')
        return subprocess.run(['bash', str(SCRIPT), str(self.remote), TARGET, 'QA snapshot'],
                              cwd=self.work, env=env, capture_output=True, timeout=25)

    def head(self):
        return self.git('--git-dir', str(self.remote), 'rev-parse', TARGET)

    def stage_second(self):
        (self.work / 'evidence.txt').write_text('second')
        self.git('add', '.', cwd=self.work)

    def test_initial_lookup_retry_and_history(self):
        self.assertEqual(self.publish('lookup').returncode, 0)
        first = self.head()
        self.stage_second()
        self.assertEqual(self.publish('fetch').returncode, 0)
        self.assertEqual(self.git('--git-dir', str(self.remote), 'rev-parse', TARGET+'^'), first)
        self.assertEqual(self.git('--git-dir', str(self.remote), 'show', TARGET+':evidence.txt'), 'second')

    def test_push_retry(self):
        self.assertEqual(self.publish('push').returncode, 0)
        self.assertEqual(self.git('--git-dir', str(self.remote), 'rev-list', '--count', TARGET), '1')

    def test_lost_push_response_is_idempotent(self):
        self.assertEqual(self.publish('lost').returncode, 0)
        self.assertEqual(self.git('--git-dir', str(self.remote), 'rev-list', '--count', TARGET), '1')

    def test_concurrent_writer_preserved(self):
        self.assertEqual(self.publish().returncode, 0)
        first = self.head()
        tree = self.git('--git-dir', str(self.remote), 'rev-parse', first+'^{tree}')
        competing = self.git('--git-dir', str(self.remote), '-c', 'user.name=other', '-c',
                             'user.email=other@example.invalid', 'commit-tree', tree, '-p', first, '-m', 'Other run')
        self.stage_second()
        self.assertNotEqual(self.publish('concurrent', competing).returncode, 0)
        self.assertEqual(self.head(), competing)

    def test_persistent_failure_preserves_existing_ref(self):
        self.assertEqual(self.publish().returncode, 0)
        first = self.head()
        self.stage_second()
        for fault in ('persistent', 'denied'):
            self.assertNotEqual(self.publish(fault).returncode, 0)
            self.assertEqual(self.head(), first)


if __name__ == '__main__':
    unittest.main(verbosity=2)
