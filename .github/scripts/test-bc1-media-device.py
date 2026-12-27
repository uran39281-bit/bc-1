#!/usr/bin/env python3
"""Exercise the actual media runner with a deterministic, disposable fake ADB."""
import os
import runpy
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPT = Path(os.environ.get("BC1_MEDIA_RUNNER", Path(__file__).with_name("bc1-media-device.sh"))).resolve()

WAIT = runpy.run_path(str(Path(__file__).with_name("bc1-media-boot.py")))["wait_for_boot"]

ADB = r'''#!/usr/bin/env bash
set -eu
printf 'adb %s\n' "$*" >> calls
case "$*" in
  'logcat '*'-v threadtime '*)
    # A warning from another process must not fail our preview teardown.
    echo '12-20 22:03:20.341  2485  2485 W MessageQueue:   at other.LivePreview.onSurfaceTextureDestroyed(LivePreview.java:111)'
    if [ "$SCENARIO" = late_destroy ]; then
      echo '12-20 22:03:20.341  2512  2512 W MessageQueue: Handler sending message to a Handler on a dead thread'
      echo '12-20 22:03:20.341  2512  2512 W MessageQueue:   at com.blackice.bc1.engine.bc.LivePreview.onSurfaceTextureDestroyed(LivePreview.java:111)'
    fi
    # Real logcat is a long-lived stream. Simulate premature clean exit and
    # transport error separately from intentional runner shutdown.
    case "$SCENARIO" in
      logger_eof) exit 0 ;;
      logger_error) exit 1 ;;
    esac
    if [ "$SCENARIO" = logger_reconnect ]; then
      if [ ! -f logger_started ]; then
        echo "$$" > logger_started
        echo 'MediaQC: before transport loss'
      else
        echo 'MediaQC: after transport loss'
      fi
    fi
    exec sleep 60 ;;
  'get-state')
    if [ -f offline ]; then echo offline; exit 1; fi
    echo device; exit 0 ;;
  'wait-for-device')
    if [ "$SCENARIO" = persistent ]; then exit 1; fi
    rm -f offline; exit 0 ;;
  'shell settings get global hide_error_dialogs') echo 1 ;;
  'shell am wait-for-broadcast-barrier')
    if [ "$SCENARIO" = barrier_error ]; then exit 1; fi ;;
  get-serialno) echo emulator-5554 ;;
  'shell dumpsys window')
    if [[ $SCENARIO == normal && ( ! -e cleared || ( -e running && ! -e late_cleared ) ) ]]; then
      echo 'mCurrentFocus=Window{99d2bfb u0 Application Not Responding: com.google.android.apps.nexuslauncher}'
    elif [[ $SCENARIO == app_anr && -e running ]]; then
      touch app_anr_seen
      echo 'mCurrentFocus=Window{abc u0 Application Not Responding: com.blackice.bc1.candidate}'
    else
      echo 'mCurrentFocus=Window{abc u0 com.blackice.bc1.candidate/.MainActivity}'
    fi ;;
  'shell am force-stop --user 0 com.google.android.apps.nexuslauncher')
    if [[ -e running ]]; then touch late_cleared; else touch cleared; fi ;;
  'shell am instrument '*CatalogLayoutTest*)
    touch running
    if [[ $GITHUB_ACTIONS == true && ( $SCENARIO == normal || $SCENARIO == app_anr ) ]]; then
      for ((i=0; i<150; i++)); do
        [[ -e late_cleared || -e app_anr_seen ]] && break
        sleep 0.02
      done
    fi
    if [[ $SCENARIO == instrument ]]; then echo 'FAILURES!!!'; else echo 'OK (76 tests)'; fi ;;
  'shell am instrument '*VideoEditorTest*)
    if [ "$SCENARIO" = instrument ]; then echo 'FAILURES!!!'; else echo 'OK (42 tests)'; fi ;;
  'shell am instrument '*FullMediaTest*)
    if [[ "$*" == *'mediaBatch 0 '* ]] && [ "$SCENARIO" = logger_reconnect ]; then
      for ((i=0; i<100; i++)); do [ -s logger_started ] && break; sleep 0.01; done
      kill "$(cat logger_started)"
      sleep 0.1
      touch offline; echo 'adb: device offline' >&2; exit 1
    fi
    if [ "$SCENARIO" = logger_reconnect ]; then sleep 0.1; fi
    if [[ "$*" == *'mediaBatch 0 '* ]] && [[ "$SCENARIO" == transient || "$SCENARIO" == persistent ]]; then
      touch offline; echo 'adb: device offline' >&2; exit 1
    fi
    if [ -f offline ]; then exit 1; fi
    if [[ "$*" == *'mediaBatch 0 '* ]] && [ "$SCENARIO" = instrument ]; then
      echo 'FAILURES!!!'; exit 1
    fi
    echo 'OK (1 test)'; exit 0 ;;
  'shell am instrument '*FrameIdPlaybackTest*)
    if [ -f offline ]; then exit 1; fi
    echo 'OK (1 test)'; exit 0 ;;
  'shell input keyevent KEYCODE_WAKEUP')
    if [ "$SCENARIO" = prep ] && [ ! -f prep_failed ]; then touch prep_failed; exit 1; fi ;;
  'shell wm size') echo 'Override size: 720x1280' ;;
  'shell wm density') echo 'Override density: 320' ;;
esac
if [ -f offline ]; then exit 1; fi
'''

PYTHON = r'''#!/usr/bin/env bash
set -eu
printf 'python %s\n' "$*" >> calls
case "$*" in
  *' batches '*) echo 3 ;;
  *'bc1-v1516-shards.py list video') echo com.blackice.bc1.VideoEditorTest ;;
  *'bc1-v1516-shards.py list catalog') echo com.blackice.bc1.AccessibilityPolishTest,com.blackice.bc1.CatalogLayoutTest ;;
  *'bc1-media-boot.py '*) if [ "$SCENARIO" = boot_error ]; then exit 1; fi ;;
  *'bc1-frame-id-check.py '*frame-identity-fractional' 99') if [ "$SCENARIO" = fractional ]; then exit 1; fi ;;
esac
'''


class MediaDeviceTest(unittest.TestCase):
    def test_candidate_uses_editor_provenance_and_companion_on_every_worker(self):
        for shard in ('video', 'catalog', 0):
            with self.subTest(shard=shard):
                calls = self.run_scenario('normal', shard=shard)
                provenance = [c for c in calls if c.endswith('apk-provenance.py installed')]
                self.assertEqual(['python .github/scripts/bc1-v1516-apk-provenance.py installed'], provenance)
                commands = [c for c in calls if 'am instrument' in c]
                self.assertTrue(commands)
                for command in commands:
                    self.assertTrue(command.endswith(
                        ' com.blackice.bc1.candidate.test/androidx.test.runner.AndroidJUnitRunner'), command)

    def test_each_batch_and_frame_probe_get_fresh_window_preparation(self):
        calls = self.run_scenario('normal', shard=0)
        events = [c for c in calls if c in ('adb shell input keyevent KEYCODE_WAKEUP',
                  'adb shell wm dismiss-keyguard', 'launcher') or 'am instrument' in c]
        self.assertEqual(16, len(events))
        for i in range(4):
            self.assertEqual(['adb shell input keyevent KEYCODE_WAKEUP',
                              'adb shell wm dismiss-keyguard', 'launcher'], events[4*i:4*i+3])
            self.assertIn('FrameIdPlaybackTest' if i == 3 else f'mediaBatch {i} ', events[4*i+3])

    def test_fractional_frame_identity_is_mandatory_without_replaying_instrumentation(self):
        calls = self.run_scenario('fractional', shard=0)
        self.assertEqual(1, sum('FrameIdPlaybackTest' in c for c in calls))
        self.assertEqual(1, sum('bc1-frame-id-check.py ' in c and c.endswith('/frame-identity') for c in calls))
        self.assertEqual(1, sum('bc1-frame-id-check.py ' in c and c.endswith('/frame-identity-fractional 99') for c in calls))
        self.assertIn('python .github/scripts/test_fractional_frame_identity.py', calls)
        self.assertIn('collect-qa', calls)

    def test_video_shard_waits_for_broadcasts_and_quiet_once(self):
        calls = self.run_scenario('normal', shard='video')
        barrier = calls.index('adb shell am wait-for-broadcast-barrier')
        waits = [i for i, c in enumerate(calls) if 'bc1-media-boot.py' in c]
        self.assertEqual(1, len(waits))
        self.assertLess(barrier, waits[0])
        self.assertIn('--include-gms-config', calls[waits[0]])
        self.assertLess(waits[0], next(i for i, c in enumerate(calls) if 'am instrument' in c))
        self.assertEqual(1, sum(c.endswith(' -c') for c in calls))
        self.assertIn('collect-qa', calls)

    def test_video_shard_keeps_gms_probe_scoped_to_actions(self):
        calls = self.run_scenario('normal', shard='video', ci=False)
        boot = next(c for c in calls if 'bc1-media-boot.py' in c)
        self.assertNotIn('--include-gms-config', boot)

    def test_video_shard_retains_probe_and_instrumentation_failures(self):
        for scenario in ('barrier_error', 'boot_error', 'instrument'):
            with self.subTest(scenario=scenario):
                calls = self.run_scenario(scenario, shard='video')
                self.assertIn('collect-qa', calls)

    def test_catalog_recovers_foreign_focus_before_and_during_one_run(self):
        calls = self.run_scenario('normal', shard='catalog')
        recovery = 'adb shell am force-stop --user 0 com.google.android.apps.nexuslauncher'
        self.assertEqual([recovery, recovery], [c for c in calls if 'force-stop' in c])
        first, second = [i for i, c in enumerate(calls) if c == recovery]
        start = next(i for i, c in enumerate(calls) if 'am instrument' in c)
        self.assertLess(calls.index('adb shell am wait-for-broadcast-barrier'), first)
        boot = next(i for i, c in enumerate(calls) if 'bc1-media-boot.py' in c)
        self.assertLess(boot, first)
        self.assertNotIn('--include-gms-config', calls[boot])
        self.assertLess(first, start)
        self.assertLess(start, second)
        self.assertLess(second, calls.index('collect-qa'))

    def test_catalog_preserves_app_anr_setup_and_instrumentation_failures(self):
        for scenario in ('app_anr', 'prep', 'instrument', 'barrier_error', 'boot_error'):
            with self.subTest(scenario=scenario):
                calls = self.run_scenario(scenario, shard='catalog')
                self.assertFalse(any('force-stop' in c for c in calls))
                self.assertIn('collect-qa', calls)

    def test_catalog_leaves_devices_outside_actions_alone(self):
        calls = self.run_scenario('normal', shard='catalog', ci=False)
        for command in ('dumpsys window', 'force-stop', 'KEYCODE_WAKEUP', 'dismiss-keyguard'):
            self.assertFalse(any(command in c for c in calls), command)

    def run_scenario(self, scenario, shard=6, ci=True):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            bin_dir = root / 'bin'
            bin_dir.mkdir()
            scripts = root / '.github/scripts'
            scripts.mkdir(parents=True)
            for name, code in [('adb', ADB), ('python3', PYTHON)]:
                executable = bin_dir / name
                executable.write_text(code)
                executable.chmod(0o755)
            (scripts / 'bc1-recover-launcher.sh').write_text('echo launcher >> calls\n')
            (scripts / 'bc1-collect-qa.sh').write_text(
                'echo collect-qa >> calls\n[ "$SCENARIO" != collect ]\n')
            env = dict(os.environ, PATH=str(bin_dir) + os.pathsep + os.environ['PATH'],
                       SCENARIO=scenario, MEDIA_SHARD=str(shard))
            script = SCRIPT
            if shard in ('video', 'catalog'):
                script = Path(__file__).resolve().with_name('bc1-device-checks.sh')
                env.update(BC1_USE_PREBUILT='1', BC1_TEST_PACKAGE='com.blackice.bc1.candidate',
                           BC1_RUN_PHASE=shard, GITHUB_ACTIONS='true' if ci else 'false')
                if shard == 'catalog':
                    helper = 'bc1-recover-launcher.sh'
                    (scripts / helper).write_text(script.with_name(helper).read_text())
            run = subprocess.run(['bash', str(script)], cwd=root, env=env,
                                 capture_output=True, text=True, timeout=15)
            calls = (root / 'calls').read_text().splitlines()
            self.assertEqual(0 if scenario == 'normal' else 1, run.returncode,
                             run.stdout + run.stderr)
            if shard in ('video', 'catalog'):
                self.assertEqual(1, sum('am instrument' in c for c in calls), calls)
                expected = 'VideoEditorTest' if shard == 'video' else 'CatalogLayoutTest'
                self.assertTrue(any('am instrument' in c and expected in c for c in calls))
                if scenario == 'app_anr':
                    self.assertTrue((root / 'app_anr_seen').exists())
                return calls
            if scenario.startswith('logger_'):
                self.assertIn('crash evidence incomplete', run.stderr)
            for batch in range(3):
                self.assertEqual(1, sum('FullMediaTest' in c and f'mediaBatch {batch} ' in c
                                        for c in calls), calls)
                self.assertTrue((root / f'BC-1/app/build/reports/androidTests/batch-{batch}.txt').is_file())
            self.assertEqual(1, sum('bc1-media-cases.py collect' in c for c in calls), calls)
            if scenario == 'logger_reconnect':
                log = (root / 'BC-1/app/build/reports/androidTests/media-log.txt').read_text()
                self.assertIn('MediaQC: before transport loss', log)
                self.assertIn('MediaQC: after transport loss', log)
                self.assertEqual(1, sum(c.endswith(' -c') for c in calls), calls)
            return calls

    def test_normal_run(self):
        calls = self.run_scenario('normal')
        self.assertIn('collect-qa', calls)
        self.assertNotIn('adb wait-for-device', calls)

    def test_startup_wait_is_once_before_first_batch_and_preserves_log(self):
        calls = self.run_scenario('normal')
        waits = [i for i, call in enumerate(calls) if 'bc1-media-boot.py' in call]
        self.assertEqual(1, len(waits))
        self.assertLess(waits[0], next(i for i, call in enumerate(calls) if 'FullMediaTest' in call))
        self.assertEqual(1, sum(c.endswith(' -c') for c in calls))

    def test_startup_probe_error_keeps_all_batches_and_fails_run(self):
        self.run_scenario('boot_error')

    def test_late_preview_destroy_fails_without_losing_media_evidence(self):
        calls = self.run_scenario('late_destroy')
        self.assertIn('collect-qa', calls)
        self.assertNotIn('adb wait-for-device', calls)

    def test_logcat_eof_fails_without_losing_evidence(self):
        calls = self.run_scenario('logger_eof', shard=0)
        self.assertIn('collect-qa', calls)
        self.assertTrue(any('bc1-frame-id-check.py ' in c for c in calls))

    def test_logcat_transport_error_fails_without_losing_evidence(self):
        calls = self.run_scenario('logger_error')
        self.assertIn('collect-qa', calls)

    def test_logcat_restarts_after_midrun_disconnect_but_shard_still_fails(self):
        calls = self.run_scenario('logger_reconnect', shard=0)
        self.assertEqual(2, sum('logcat ' in c and '-v threadtime' in c for c in calls))
        self.assertIn('adb wait-for-device', calls)
        self.assertIn('collect-qa', calls)
        self.assertTrue(any('FrameIdPlaybackTest' in c for c in calls))

    def test_transient_offline_does_not_abandon_batches(self):
        calls = self.run_scenario('transient')
        self.assertIn('adb wait-for-device', calls)
        self.assertIn('adb shell am force-stop com.blackice.bc1.candidate', calls)
        self.assertIn('collect-qa', calls)

    def test_persistent_offline_still_attempts_every_batch_and_host_checks(self):
        calls = self.run_scenario('persistent', shard=0)
        self.assertTrue(any('FrameIdPlaybackTest' in c for c in calls))
        self.assertTrue(any('test-bc1-frame-id-check.py' in c for c in calls))
        self.assertTrue(any('bc1-frame-id-check.py ' in c for c in calls))
        self.assertNotIn('collect-qa', calls)

    def test_instrumentation_failure_is_not_replayed_or_cleared(self):
        calls = self.run_scenario('instrument')
        self.assertIn('adb shell am force-stop com.blackice.bc1.candidate', calls)
        self.assertNotIn('adb wait-for-device', calls)

    def test_preparation_failure_retains_failure_and_remaining_batches(self):
        self.run_scenario('prep')

    def test_collection_failure_does_not_skip_host_checks(self):
        calls = self.run_scenario('collect', shard=0)
        self.assertIn('collect-qa', calls)
        self.assertTrue(any('test-bc1-frame-id-check.py' in c for c in calls))
        self.assertTrue(any('bc1-frame-id-check.py ' in c for c in calls))


class MediaBootTest(unittest.TestCase):
    def check_wait(self, records, expected, quiet=True, **options):
        class Log:
            elapsed = 0

            def read(self):
                return records.get(self.elapsed, b"")

            def sleep(self, seconds):
                self.elapsed += seconds
                if self.elapsed > 180:
                    raise AssertionError("Unbounded startup wait")

        log = Log()
        self.assertEqual(quiet, WAIT(log, lambda: log.elapsed, log.sleep, **options))
        self.assertEqual(expected, log.elapsed)

    def test_quiet_and_unrelated_warnings(self):
        self.check_wait({20: b"12-22 01:22:03.000 10 10 W Other: Slow dispatch\n"}, 25)

    def test_busy_startup_and_split_log_records(self):
        self.check_wait({
            3: b"12-22 01:22:03.000 571 571 W ActivityManager: Slow operation: 140ms\n",
            27: b"12-22 01:22:27.000 571 571 W Looper  : Slow dis",
            28: b"patch took 120ms main\n",
            52: b"12-22 01:22:52.000 571 590 W Looper  : Slow delivery took 150ms\n",
        }, 77)

    def test_codec_transfer_error_and_boot_completion_restart_quiet_window(self):
        self.check_wait({
            19: b' E Codec2-types: Failed to receive buffer from bufferpool -- resultStatus = 4.\n',
            26: b' I ActivityManager: Finished processing BOOT_COMPLETED for u0\n',
        }, 51)

    def test_deferred_gms_commits_hold_video_startup(self):
        commit = b" I MlBenchmarkInstaller: COMMITTED Extra package name: com.google.android.gms.people\n"
        # Recreate the failed CI window: configuration is visible before the
        # old quiet decision and continues into the first codec checks.
        records = {
            22: b" W Looper  : Slow delivery took 120ms\n",
            24: commit,
            40: commit,
            47: commit,
            62: commit,
            80: b" I MlBenchmarkInstaller: COMMITTED Extra package name: other.app\n",
        }
        self.check_wait(records, 47)
        self.check_wait(records, 87, include_gms_config=True)

    def test_persistent_load_does_not_skip_tests(self):
        self.check_wait({t: b" W Looper  : Slow delivery took 130ms\n"
                         for t in range(0, 181, 10)}, 180, quiet=False)


if __name__ == '__main__':
    unittest.main()
