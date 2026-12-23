"""Host-side planner and negative tests. No simulated cases are published as device evidence."""
from pathlib import Path
from tempfile import TemporaryDirectory
import copy
import hashlib
import json
import os
import runpy
import shlex
import subprocess
import unittest
from unittest.mock import patch

media = runpy.run_path(str(Path(__file__).with_name('bc1-media-cases.py')))


class CoverageTests(unittest.TestCase):
    def test_exact_partition(self):
        plan = media['plan']()
        self.assertEqual(len(plan), 8)
        rows = [case for shard in plan for batch in shard for case in batch] + [media['OPACITY']]
        self.assertEqual(len(set(rows)), len(rows))
        self.assertSetEqual(set(rows), media['GATE']['inventory']()[0])
        self.assertGreaterEqual(len(rows), 369)
        self.assertTrue(all(0 < len(batch) <= 6 for shard in plan for batch in shard))
        for shard in plan:
            self.assertLess(sum(map(len, shard)), 99)

    def test_instrumentation(self):
        with TemporaryDirectory() as tmp:
            path = Path(tmp) / 'instrumentation.txt'
            block = ('INSTRUMENTATION_STATUS: class=com.blackice.bc1.FullMediaTest\n'
                     'INSTRUMENTATION_STATUS: test=actualPlaybackAndExport\n'
                     'INSTRUMENTATION_STATUS_CODE: ')
            success = block + '1\n' + block + '0\nINSTRUMENTATION_RESULT: stream=\n\nOK (1 test)\n\nINSTRUMENTATION_CODE: -1\n'
            path.write_text(success)
            media['check_batch'](path)
            for invalid in [success * 2, success.replace('CODE: 0', 'CODE: -3'),
                            success + 'Process crashed\n', success.replace('FullMediaTest', 'OtherTest')]:
                path.write_text(invalid)
                with self.assertRaises(ValueError):
                    media['check_batch'](path)

    def test_instrumentation_terminal_result(self):
        # Recorded stdout format from run 483, shard 0, successful batch.
        success = (
            'INSTRUMENTATION_STATUS: class=com.blackice.bc1.FullMediaTest\n'
            'INSTRUMENTATION_STATUS: current=1\n'
            'INSTRUMENTATION_STATUS: id=AndroidJUnitRunner\n'
            'INSTRUMENTATION_STATUS: numtests=1\n'
            'INSTRUMENTATION_STATUS: stream=\n'
            'INSTRUMENTATION_STATUS: test=actualPlaybackAndExport\n'
            'INSTRUMENTATION_STATUS_CODE: 1\n'
            'INSTRUMENTATION_STATUS: class=com.blackice.bc1.FullMediaTest\n'
            'INSTRUMENTATION_STATUS: current=1\n'
            'INSTRUMENTATION_STATUS: id=AndroidJUnitRunner\n'
            'INSTRUMENTATION_STATUS: numtests=1\n'
            'INSTRUMENTATION_STATUS: stream=.\n'
            'INSTRUMENTATION_STATUS: test=actualPlaybackAndExport\n'
            'INSTRUMENTATION_STATUS_CODE: 0\n'
            'INSTRUMENTATION_RESULT: stream=\n\nTime: 220.179\n\n'
            'OK (1 test)\n\n\nINSTRUMENTATION_CODE: -1\n')
        truncated = success.split('INSTRUMENTATION_CODE:')[0]
        invalid = {
            'truncated': truncated,
            'canceled': success.replace('INSTRUMENTATION_CODE: -1', 'INSTRUMENTATION_CODE: 0'),
            'duplicate terminal': success + 'INSTRUMENTATION_CODE: -1\n',
            'early terminal': 'INSTRUMENTATION_CODE: -1\n' + truncated,
            'duplicate summary': success.replace('OK (1 test)', 'OK (1 test)\nOK (1 test)'),
            'transport after terminal': success + 'adb: device offline\n',
            'early summary': 'OK (1 test)\n' + success.replace('OK (1 test)', ''),
            'failed test with normal terminal': success.replace('STATUS_CODE: 0', 'STATUS_CODE: -2'),
        }
        with TemporaryDirectory() as tmp:
            path = Path(tmp) / 'instrumentation.txt'
            for valid in (success, success + '\n \t\n'):
                path.write_text(valid)
                media['check_batch'](path)
            for name, contents in invalid.items():
                with self.subTest(name=name):
                    path.write_text(contents)
                    with self.assertRaises(ValueError):
                        media['check_batch'](path)

    def test_recheck_existing_aggregate(self):
        import contextlib
        import io
        # Test only the report lifecycle. No synthetic results enter device reports.
        case = 'effect/25/image/static'
        provenance = dict(source_commit='unit', package='test', files=dict(application=dict(sha256='abc')))
        with TemporaryDirectory() as tmp, contextlib.redirect_stdout(io.StringIO()), patch.dict(
                media['collect'].__globals__, {'plan': lambda: [[[case]]], 'SHARDS': 1,
                'check_batch': lambda path: None, 'verify_row': lambda *args: None}):
            base = Path(tmp)
            output = base / 'media/BC-1-media-0'
            evidence = output / 'qa/media/0-0-0'
            evidence.mkdir(parents=True)
            (output / 'installed-apk-provenance.json').write_text(json.dumps(provenance))
            (output / 'installed-apk-check.json').write_text(json.dumps(dict(result='PASS', package='test',
                input_apk_sha256='abc', installed_apk_sha256='abc')))
            row = dict(id=case, playback=dict(evidence=[]), export=dict(evidence=[]))
            (evidence / 'case.json').write_text(json.dumps(row))
            report = evidence.parent / 'full-media-qc.json'
            aggregate = media['collect'](output, provenance, 0)
            report.write_text(json.dumps(aggregate))
            self.assertEqual(list(media['reports'](base, provenance)), [(report, aggregate)])
            report.write_text('{}')
            with self.assertRaises(ValueError):
                list(media['reports'](base, provenance))
            report.write_text(json.dumps(aggregate))
            (evidence.parent / 'unexpected').mkdir()
            with self.assertRaises(ValueError):
                list(media['reports'](base, provenance))

    def test_visual_evidence_integrity(self):
        with TemporaryDirectory() as tmp:
            folder = Path(tmp)
            def record(name):
                payload = ('test-only-' + name).encode()
                (folder / name).write_bytes(payload)
                return dict(path=name, sha256=hashlib.sha256(payload).hexdigest())
            def phase(play):
                files = [f'{k}-{i}.png' for k in ('play', 'screen') for i in range(3)] if play else ['export.mp4']
                files.extend(['reference-0.png', 'reference-1.png', 'reference-2.png', 'bypass.png'])
                return dict(method='running-surface-or-audio-capture' if play else 'decoded-export',
                            metric='test', test_id='test', evidence=list(map(record, files)),
                            samples=[dict(time_ms=t if play else frame*1000//30, before_ms=t-10, after_ms=t+10,
                                          frame_index=frame, frame_time_us=frame*1_000_000//30,
                                          frame_source='ExoPlayer.metadata', presentation_us=frame*1_000_000//30,
                                          capture='PixelCopy.SurfaceView', reference_transfer='unchanged', expected=0, actual=1,
                                          tolerance=9, border_error=2, reference_signal=20, bypass_error=18)
                                     for t, frame in [(450, 14), (1510, 45), (3151, 95)]])
            case = 'effect/25/image/intensity-keys'
            original = dict(id=case, status='PASS', playback=phase(True), export=phase(False))
            media['verify_row'](folder, original, case)
            # The explicit visual-only waiver is not a fabricated Play pass.
            export_only = copy.deepcopy(original)
            export_only['playback'] = dict(media['VISUAL_PLAYBACK_WAIVER'])
            for sample, index in zip(export_only['export']['samples'], (12, 54, 102)):
                sample.update(time_ms=index*1000//30, frame_index=index,
                              frame_time_us=index*1_000_000//30)
            media['verify_row'](folder, export_only, case)
            for bad in ({}, {'status': 'PASS'}, {'status': 'WAIVED_BY_USER'},
                        dict(media['VISUAL_PLAYBACK_WAIVER'], samples=[])):
                row = copy.deepcopy(export_only)
                row['playback'] = bad
                with self.assertRaises((ValueError, KeyError)):
                    media['verify_row'](folder, row, case)
            for field, value in [('frame_index', 55), ('frame_time_us', 1833333),
                                 ('time_ms', 1833), ('border_error', 11), ('tolerance', 11),
                                 ('bypass_error', 0)]:
                row = copy.deepcopy(export_only)
                row['export']['samples'][1][field] = value
                with self.assertRaises((ValueError, SystemExit)):
                    media['verify_row'](folder, row, case)
            for other in ('scenario/opacity-hdr-compat', 'scenario/opacity-0-to-100-3883ms',
                          'scenario/audio-volume', 'keyframe/Volume/linear'):
                self.assertFalse(media['visual_playback_waived'](export_only, other))
            row = copy.deepcopy(export_only)
            row['export']['evidence'] = []
            with self.assertRaises(ValueError):
                media['verify_row'](folder, row, case)
            for phase_key in ('playback', 'export'):
                for bad in [None, '1', -1, 10, float('nan'), float('inf')]:
                    row = copy.deepcopy(original)
                    row[phase_key]['samples'][0]['border_error'] = bad
                    with self.assertRaisesRegex(ValueError, 'border comparison'):
                        media['verify_row'](folder, row, case)
            row = copy.deepcopy(original)
            del row['export']['samples'][1]['border_error']
            with self.assertRaisesRegex(ValueError, 'border comparison'):
                media['verify_row'](folder, row, case)
            # An actual queued frame may lead the Play clock by a frame. Both
            # the reference and the exported frame must follow that timestamp.
            shifted = copy.deepcopy(original)
            for phase in ('playback', 'export'):
                shifted[phase]['samples'][1].update(frame_index=46, frame_time_us=1533333)
            shifted['playback']['samples'][1]['presentation_us'] = 1533333
            shifted['export']['samples'][1]['time_ms'] = 1533
            media['verify_row'](folder, shifted, case)
            shifted['export']['samples'][1].update(frame_index=45, frame_time_us=1500000, time_ms=1500)
            with self.assertRaises(ValueError):
                media['verify_row'](folder, shifted, case)
            direct = copy.deepcopy(original)
            direct['id'] = 'effect/25/video/static'
            for sample in direct['playback']['samples']:
                sample.update(frame_source='direct-clock', presentation_us=-1)
            media['verify_row'](folder, direct, direct['id'])
            for invalid in [case, 'effect/42/video/static', 'effect/25/video/intensity-keys']:
                direct['id'] = invalid
                with self.assertRaises(ValueError):
                    media['verify_row'](folder, direct, invalid)
            for attr, val in [('presentation_us', None), ('presentation_us', 1512000),
                              ('presentation_us', 1933333), ('frame_source', 'direct-clock'),
                              ('reference_transfer', 'BT709-to-sRGB'), ('frame_index', 46), ('frame_time_us', 1508000), ('capture', 'file'), ('reference_transfer', 'invalid'), ('time_ms', 400), ('before_ms', 0), ('tolerance', 999), ('bypass_error', 0),
                              ('expected', 1), ('actual', float('nan'))]:
                row = copy.deepcopy(original)
                row['playback']['samples'][1][attr] = val
                with self.assertRaises((ValueError, SystemExit)):
                    media['verify_row'](folder, row, case)
            row = copy.deepcopy(original)
            row['export']['samples'][1]['time_ms'] = 1508
            with self.assertRaises(ValueError):
                media['verify_row'](folder, row, case)
            (folder / 'export.mp4').write_bytes(b'tampered')
            with self.assertRaises(ValueError):
                media['verify_row'](folder, original, case)


class InstalledApkTests(unittest.TestCase):
    """Exercise the same installed-byte check used before each device batch."""
    apk = b'PK\x03\x04\x00\xff\r\n' * 4096

    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        root = Path(temp.name)
        script = Path(__file__).with_name('bc1-v1515-apk-provenance.py')
        self.check = runpy.run_path(str(script))['installed']
        source = root / 'input.apk'
        source.write_bytes(self.apk)
        self.output = root / 'reports/androidTests/installed-apk-check.json'
        self.output.parent.mkdir(parents=True)
        self.output.write_text('stale report')
        self.package = 'com.blackice.bc1.preview60'
        self.paths = 0
        self.transfers = []
        for change in (patch.dict(self.check.__globals__, ROOT=root, APKS={'application': source}),
                       patch.dict(os.environ, BC1_TEST_PACKAGE=self.package),
                       patch('time.sleep'), patch('subprocess.run', side_effect=self.adb)):
            change.start()
            self.addCleanup(change.stop)

    def adb(self, cmd, **options):
        self.assertTrue(options['check'])
        self.assertGreater(options['timeout'], 0)
        if cmd[1:3] == ['shell', 'pm']:
            self.assertEqual(cmd[3:], ['path', self.package])
            self.paths += 1
            self.remote = f'/data/app/~~{self.paths}==/{self.package}-xyz==/base.apk'
            return subprocess.CompletedProcess(cmd, 0, stdout=f'package:{self.remote}\r\n')
        self.transfers.append(cmd[1])
        if cmd[1] == 'pull':
            self.assertEqual(cmd[2], self.remote)
            target = Path(cmd[3])
            self.assertFalse(target.exists())
            if self.pull is None:
                target.write_bytes(self.apk[:2048])
                raise subprocess.CalledProcessError(1, cmd, stderr='[ 15%] interrupted')
            target.write_bytes(self.pull)
        elif cmd[3] == 'dd':
            self.assertEqual(cmd[:4], ['adb', 'shell', '-T', 'dd'])
            self.assertEqual(shlex.split(cmd[4]), ['if=' + self.remote])
            self.assertEqual(cmd[5:], ['bs=2097152', 'skip=0', 'count=1'])
            options['stdout'].write(self.apk)
            if self.fail_blocks:
                raise subprocess.TimeoutExpired(cmd, 60)
        else:
            self.assertEqual(cmd[:4], ['adb', 'shell', '-T', 'cat'])
            self.assertEqual(shlex.split(cmd[4]), [self.remote])
            options['stdout'].write(self.stream)
            if self.fail_stream:
                raise subprocess.TimeoutExpired(cmd, 60)
        return subprocess.CompletedProcess(cmd, 0)

    pull = None
    stream = apk
    fail_stream = False
    fail_blocks = False

    def test_interrupted_pulls_switch_transport_and_recheck_exact_bytes(self):
        self.check()
        self.assertEqual(self.transfers, ['pull', 'pull', 'shell'])
        self.assertEqual(self.paths, 3)
        report = json.loads(self.output.read_text())
        self.assertEqual(report['installed_apk_sha256'], hashlib.sha256(self.apk).hexdigest())
        self.assertEqual(report['result'], 'PASS')

    def test_successful_pull_needs_no_fallback(self):
        self.pull = self.apk
        self.check()
        self.assertEqual(self.transfers, ['pull'])

    def test_completed_mismatch_never_retried(self):
        self.pull = b'X' + self.apk[1:]
        with self.assertRaisesRegex(AssertionError, 'Installed APK differs'):
            self.check()
        self.assertEqual(self.transfers, ['pull'])
        self.assertFalse(self.output.exists())

    def test_short_stream_cannot_publish(self):
        self.stream = self.apk[:-1]
        with self.assertRaisesRegex(AssertionError, 'Installed APK differs'):
            self.check()
        self.assertFalse(self.output.exists())

    def test_transport_failure_even_after_all_bytes_is_fatal(self):
        self.fail_stream = True
        self.fail_blocks = True
        with self.assertRaises(subprocess.TimeoutExpired):
            self.check()
        self.assertEqual(self.transfers, ['pull', 'pull', 'shell', 'shell'])
        self.assertEqual(self.paths, 4)
        self.assertFalse(self.output.exists())

    def test_failed_full_stream_can_recover_with_successful_blocks(self):
        self.fail_stream = True
        self.check()
        self.assertEqual(self.transfers, ['pull', 'pull', 'shell', 'shell'])
        self.assertEqual(self.paths, 4)
        report = json.loads(self.output.read_text())
        self.assertEqual(report['installed_apk_sha256'], hashlib.sha256(self.apk).hexdigest())
        self.assertEqual(report['result'], 'PASS')


if __name__ == '__main__':
    unittest.main()
