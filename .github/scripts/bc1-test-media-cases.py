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


BW_BASE_CASES = {f'effect/86/{layer}/{scenario}' for layer in ('image', 'video')
            for scenario in ('static', 'intensity-keys')}
BW_PARAMETER_CASES = {f'effect/86/{layer}/parameter-keys' for layer in ('image', 'video')}
BW_CASES = BW_BASE_CASES | BW_PARAMETER_CASES
DARK_BASE_CASES = {f'effect/87/{layer}/{scenario}' for layer in ('image', 'video')
                   for scenario in ('static', 'intensity-keys')}
DARK_PARAMETER_CASES = {f'effect/87/{layer}/parameter-keys' for layer in ('image', 'video')}
DARK_CASES = DARK_BASE_CASES | DARK_PARAMETER_CASES
PART2_PARAMETER_CASES = {f'effect/{effect}/{layer}/parameter-keys'
                         for effect in (81, 82, 83, 84, 85) for layer in ('image', 'video')}



TEXT_PATH_CASES = {f'text-path/{layer}/static' for layer in ('image','video')}

VISUALIZER_CASES = {f'audio-visualizer/{layer}/source-window' for layer in ('image','video')}

SPLIT_SCREEN_CASES = {f'split-screen/{count}/{layer}/static'
                      for count in (2,3,4) for layer in ('image','video')} | {
    f'split-screen/{count}/{layout}/{layer}/static'
    for count,layout in ((2,'stacked'),(3,'three-top')) for layer in ('image','video')}

DIRECTIONAL_MOTION_CASES = {f'motion-lab/{preset}/{layer}'
                            for preset in ('drift-down', 'pan-left', 'pan-right')
                            for layer in ('image', 'video')}

ROLL_MOTION_CASES = {f'motion-lab/{preset}/{layer}'
                     for preset in ('roll-in-left', 'roll-in-right')
                     for layer in ('image', 'video')}

DOLLY_CASES = {f'motion-lab/dolly-zoom/{layer}' for layer in ('image','video')}

COLOR_LOOK_CASES = {f'effect/{effect}/{layer}/{scenario}'
                    for effect in range(88,92) for layer in ('image','video')
                    for scenario in ('static','intensity-keys')}

def before_color_looks_plan():
    return [[batch for batch in shard if not (len(batch)==1 and batch[0] in COLOR_LOOK_CASES)]
            for shard in media['plan']()]

def before_dolly_plan():
    return [[batch for batch in shard if not (len(batch)==1 and batch[0] in DOLLY_CASES)]
            for shard in before_color_looks_plan()]

def before_roll_plan():
    return [[batch for batch in shard if not (len(batch)==1 and batch[0] in ROLL_MOTION_CASES)]
            for shard in before_dolly_plan()]

def before_directional_motion_plan():
    return [[batch for batch in shard if not (len(batch)==1 and batch[0] in DIRECTIONAL_MOTION_CASES)]
            for shard in before_roll_plan()]

def before_split_plan():
    # Run all earlier additive slot/count assertions against the same pre-growth inventory.
    return [[batch for batch in shard if not (len(batch)==1 and batch[0] in SPLIT_SCREEN_CASES)]
            for shard in before_directional_motion_plan()]

class CoverageTests(unittest.TestCase):
    def test_split_screen_adds_ten_routes_to_433(self):
        plan=before_directional_motion_plan()
        rows=[case for shard in plan for batch in shard for case in batch]
        self.assertEqual(len(rows)+1,443)
        self.assertEqual(len(set(rows)-SPLIT_SCREEN_CASES)+1,433)
        for n,case in enumerate(sorted(SPLIT_SCREEN_CASES)):
            self.assertEqual(rows.count(case),1)
        for n in range(len(plan)):
            tail=[[case] for i,case in enumerate(sorted(SPLIT_SCREEN_CASES)) if i % len(plan)==n]
            self.assertEqual(plan[n][-len(tail):],tail)
        self.assertTrue(SPLIT_SCREEN_CASES <= media['GATE']['inventory']()[0])

    def test_directional_motion_adds_six_routes_without_moving_443_cases(self):
        plan=before_roll_plan()
        old=before_directional_motion_plan()
        rows=[case for shard in plan for batch in shard for case in batch]
        self.assertEqual(len(rows)+1,449)
        self.assertEqual(len(set(rows)),len(rows))
        self.assertTrue(DIRECTIONAL_MOTION_CASES <= media['GATE']['inventory']()[0])
        for n in range(len(plan)):
            self.assertEqual(plan[n][:len(old[n])],old[n])
        for n,case in zip((6,7,4,5,2,3),sorted(DIRECTIONAL_MOTION_CASES)):
            self.assertEqual(plan[n][-1],[case])

    def test_color_looks_add_sixteen_routes_without_moving_455_cases(self):
        plan=media['plan']()
        old=before_color_looks_plan()
        rows=[case for shard in plan for batch in shard for case in batch]
        self.assertEqual(len(rows)+1,471)
        self.assertEqual(len(set(rows)),len(rows))
        self.assertTrue(COLOR_LOOK_CASES <= media['GATE']['inventory']()[0])
        for n in range(len(plan)):
            tail=[[case] for i,case in enumerate(sorted(COLOR_LOOK_CASES)) if i % len(plan)==n]
            self.assertEqual(plan[n],old[n]+tail)

    def test_dolly_adds_two_routes_without_moving_453_cases(self):
        plan=before_color_looks_plan()
        old=before_dolly_plan()
        rows=[case for shard in plan for batch in shard for case in batch]
        self.assertEqual(len(rows)+1,455)
        self.assertEqual(len(set(rows)),len(rows))
        self.assertTrue(DOLLY_CASES <= media['GATE']['inventory']()[0])
        for n in range(len(plan)):
            tail=[[case] for worker,case in zip((4,5),sorted(DOLLY_CASES)) if worker==n]
            self.assertEqual(plan[n],old[n]+tail)

    def test_roll_motion_adds_four_routes_without_moving_449_cases(self):
        plan=before_dolly_plan()
        old=before_roll_plan()
        rows=[case for shard in plan for batch in shard for case in batch]
        self.assertEqual(len(rows)+1,453)
        self.assertEqual(len(set(rows)),len(rows))
        self.assertTrue(ROLL_MOTION_CASES <= media['GATE']['inventory']()[0])
        for n in range(len(plan)):
            self.assertEqual(plan[n][:len(old[n])],old[n])
        for n,case in zip((0,1,6,7),sorted(ROLL_MOTION_CASES)):
            self.assertEqual(plan[n][-1],[case])

    def test_visualizer_adds_two_routes_to_431(self):
        plan = before_split_plan()
        rows = [case for shard in plan for batch in shard for case in batch]
        self.assertEqual(len(rows)+1, 433)
        self.assertEqual(len(set(rows)-VISUALIZER_CASES)+1, 431)
        for n,case in zip((5,7),sorted(VISUALIZER_CASES)):
            self.assertEqual(plan[n][-1], [case])
            self.assertEqual(rows.count(case), 1)
        self.assertTrue(VISUALIZER_CASES <= media['GATE']['inventory']()[0])

    def test_text_path_appends_two_routes_without_rotating_429(self):
        plan=[[batch for batch in shard if not (len(batch)==1 and batch[0] in VISUALIZER_CASES)] for shard in before_split_plan()]
        rows=[case for shard in plan for batch in shard for case in batch]
        self.assertEqual(len(rows)+1,431)
        self.assertEqual(len(set(rows)-TEXT_PATH_CASES)+1,429)
        for n,case in zip((7,6),sorted(TEXT_PATH_CASES)):
            self.assertEqual(plan[n][-1],[case])
            self.assertEqual(rows.count(case),1)
        self.assertTrue(TEXT_PATH_CASES <= media['GATE']['inventory']()[0])

    def test_rgb_split_angles_extend_existing_batches(self):
        plan = before_split_plan()
        rows = [case for shard in plan for batch in shard for case in batch]
        for n, layer in enumerate(('image', 'video')):
            case = f'effect/46/{layer}/parameter-keys'
            self.assertEqual(rows.count(case), 1)
            self.assertEqual(plan[4+n][7][-1], case)
        self.assertGreaterEqual(len(set(rows)), 374)

    def test_named_exposure_is_additive(self):
        rows = [case for shard in before_split_plan() for batch in shard for case in batch] + [media['OPACITY']]
        named = {f'effect/66/{layer}/parameter-keys' for layer in ('image', 'video')}
        self.assertTrue(named <= set(rows))
        self.assertGreaterEqual(len(set(rows) - named), 369)
        for effect in range(1, 88):
            for layer in ('image', 'video'):
                for scenario in ('static', 'intensity-keys'):
                    self.assertIn(f'effect/{effect}/{layer}/{scenario}', rows)

    def test_catalog_growth_appends_without_rotating_existing_slots(self):
        plan = before_split_plan()
        rows = [case for shard in plan for batch in shard for case in batch]
        growth = {f'effect/{effect}/{layer}/{scenario}'
                  for effect in (81, 82, 83, 84, 85)
                  for layer in ('image', 'video') for scenario in ('static', 'intensity-keys')}
        self.assertTrue(growth <= set(rows))
        self.assertTrue(all(rows.count(case) == 1 for case in growth))
        # These are the qualified pre-growth slots. Catalog additions must not
        # rotate them across emulator workers or overwrite prior evidence.
        for n, layer in enumerate(('image', 'video')):
            self.assertEqual(plan[n][7][-1], f'effect/66/{layer}/parameter-keys')
            self.assertEqual(plan[2+n][7][-1], f'effect/66/{layer}/preset-keys')
            self.assertEqual(plan[4+n][7][-1], f'effect/46/{layer}/parameter-keys')

    def test_paste_cases_keep_existing_batch_slots(self):
        plan = before_split_plan()
        rows = [case for shard in plan for batch in shard for case in batch]
        self.assertEqual(len(set(rows)), len(rows))
        for n, layer in enumerate(('image', 'video')):
            self.assertEqual(plan[n][7][-1], f'effect/66/{layer}/parameter-keys')
            self.assertEqual(plan[2+n][7][-1], f'effect/66/{layer}/preset-keys')
        self.assertGreaterEqual(len(rows), 372)

    def test_motion_lab_appends_eight_image_video_routes(self):
        batches = before_split_plan()
        expected = {f'motion-lab/{preset}/{layer}'
                    for preset in ('zoom-pulse', 'push-in', 'pull-out', 'drift-up')
                    for layer in ('image', 'video')}
        actual = [case for shard in batches for batch in shard for case in batch
                  if case.startswith('motion-lab/')]
        self.assertEqual(set(actual), expected)
        self.assertEqual(len(actual), len(expected))
        grain = {f'effect/42/{layer}/{variant}/static' for layer in ('image', 'video')
                 for variant in ('fine-grain', 'coarse-grain')}
        preceding = [[batch for batch in shard if not (len(batch) == 1 and batch[0] in grain)]
                     for shard in batches]
        preceding = [[batch for batch in shard if not (len(batch) == 1 and batch[0] in BW_CASES | DARK_CASES | PART2_PARAMETER_CASES | TEXT_PATH_CASES | VISUALIZER_CASES)] for shard in preceding]
        self.assertTrue(all(len(shard[-1]) == 1 and shard[-1][0] in expected for shard in preceding))
        self.assertEqual(sum(len(batch) for shard in preceding for batch in shard) + 1, 403)

    def test_grain_variants_append_four_image_video_routes(self):
        batches = [[batch for batch in shard if not (len(batch) == 1 and batch[0] in BW_CASES | DARK_CASES | PART2_PARAMETER_CASES | TEXT_PATH_CASES | VISUALIZER_CASES)]
                   for shard in before_split_plan()]
        expected = sorted(f'effect/42/{layer}/{variant}/static' for layer in ('image', 'video')
                          for variant in ('fine-grain', 'coarse-grain'))
        rows = [case for shard in batches for batch in shard for case in batch]
        for n, case in enumerate(expected):
            self.assertEqual(rows.count(case), 1)
            self.assertEqual(batches[n][-1], [case])
            self.assertTrue(batches[n][-2][0].startswith('motion-lab/'))
        self.assertEqual(len(rows) + 1, 407)

    def test_bw_levels_append_six_image_video_routes(self):
        batches = [[batch for batch in shard if not (len(batch) == 1 and batch[0] in DARK_CASES | PART2_PARAMETER_CASES | TEXT_PATH_CASES | VISUALIZER_CASES)]
                   for shard in before_split_plan()]
        rows = [case for shard in batches for batch in shard for case in batch]
        for n, case in enumerate(sorted(BW_BASE_CASES)):
            self.assertEqual(rows.count(case), 1)
            self.assertEqual(batches[n][-1], [case])
        for n, case in enumerate(sorted(BW_PARAMETER_CASES)):
            self.assertEqual(rows.count(case), 1)
            self.assertEqual(batches[n+4][-1], [case])
        self.assertEqual(len(rows) + 1, 413)

    def test_dark_mask_appends_six_image_video_routes(self):
        batches = [[batch for batch in shard if not (len(batch) == 1 and batch[0] in PART2_PARAMETER_CASES | TEXT_PATH_CASES | VISUALIZER_CASES)]
                   for shard in before_split_plan()]
        rows = [case for shard in batches for batch in shard for case in batch]
        for n, case in zip((6,7,4,5,2,3), sorted(DARK_CASES)):
            self.assertEqual(rows.count(case), 1)
            self.assertEqual(batches[n][-1], [case])
        self.assertEqual(len(rows) + 1, 419)

    def test_new_creative_parameters_append_ten_image_video_routes(self):
        plan = before_split_plan()
        rows = [case for shard in plan for batch in shard for case in batch]
        plan=[[batch for batch in shard if not (len(batch)==1 and batch[0] in TEXT_PATH_CASES | VISUALIZER_CASES)] for shard in plan]
        rows=[case for shard in plan for batch in shard for case in batch]
        self.assertEqual(len(rows)+1, 429)
        for n, shard in enumerate(plan):
            appended = [[case] for index, case in zip((6,4,2,5,3,0,1,7,6,4),
                                                     sorted(PART2_PARAMETER_CASES)) if index == n]
            self.assertEqual(shard[-len(appended):], appended)
        self.assertTrue(all(rows.count(case) == 1 for case in PART2_PARAMETER_CASES))
        self.assertEqual(len(set(rows) - PART2_PARAMETER_CASES)+1, 419)
        self.assertTrue(PART2_PARAMETER_CASES <= media['GATE']['inventory']()[0])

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
            for split_case in sorted(SPLIT_SCREEN_CASES):
                split = copy.deepcopy(original)
                split['id'] = split_case
                count = int(split_case.split('/')[1])
                extension = 'png' if '/image/' in split_case else 'mp4'
                with self.assertRaisesRegex(ValueError, 'Split Screen'):
                    media['verify_row'](folder, split, split_case)
                for key in ('playback','export'):
                    for i in range(count):
                        split[key]['evidence'].append(record(f'panel-{i}.{extension}'))
                    for sample in split[key]['samples']:
                        sample['panel_errors']=[1]*count
                media['verify_row'](folder, split, split_case)
                for key in ('playback','export'):
                    for errors in ([1]*(count-1),[1]*(count-1)+[16], [1]*(count-1)+[float('nan')]):
                        invalid=copy.deepcopy(split)
                        invalid[key]['samples'][1]['panel_errors']=errors
                        with self.assertRaisesRegex(ValueError, 'Split Screen'):
                            media['verify_row'](folder, invalid, split_case)
                # Distinct filenames and valid hashes are insufficient if they
                # are aliases for one source.
                duplicate=folder/f'panel-{count-1}.{extension}'
                prior=duplicate.read_bytes()
                repeated=(folder/f'panel-0.{extension}').read_bytes()
                try:
                    duplicate.write_bytes(repeated)
                    for key in ('playback','export'):
                        for item in split[key]['evidence']:
                            if item['path']==duplicate.name:
                                item['sha256']=hashlib.sha256(repeated).hexdigest()
                    with self.assertRaisesRegex(ValueError, 'Split Screen'):
                        media['verify_row'](folder, split, split_case)
                finally:duplicate.write_bytes(prior)
            for visual_case in sorted(VISUALIZER_CASES):
                visual = copy.deepcopy(original)
                visual['id'] = visual_case
                with self.assertRaisesRegex(ValueError, 'Audio Visualizer'):
                    media['verify_row'](folder, visual, visual_case)
                quiet = (folder/'reference-0.png').read_bytes()
                for phase_name in ('playback','export'):
                    visual[phase_name]['evidence'].append(record('visualizer-source.mp4'))
                    for item in visual[phase_name]['evidence']:
                        if item['path'] == 'reference-2.png':
                            item['sha256'] = hashlib.sha256(quiet).hexdigest()
                    for n, sample in enumerate(visual[phase_name]['samples']):
                        sample.update(reference_audio_active=n == 1, source_rms=.088,
                                      other_window_error=18, window_signal=12)
                last = folder/'reference-2.png'
                prior = last.read_bytes()
                try:
                    last.write_bytes(quiet)
                    media['verify_row'](folder, visual, visual_case)
                    for key in ('playback','export'):
                        for field, value in [('reference_audio_active',False),('source_rms',0),
                                             ('window_signal',0),('other_window_error',.5)]:
                            invalid = copy.deepcopy(visual)
                            invalid[key]['samples'][1][field] = value
                            with self.assertRaisesRegex(ValueError, 'Audio Visualizer'):
                                media['verify_row'](folder, invalid, visual_case)
                finally:
                    last.write_bytes(prior)
            for text_case in sorted(TEXT_PATH_CASES):
                title = copy.deepcopy(original)
                title['id'] = text_case
                # A renamed single-layer case cannot certify an overlay.
                with self.assertRaisesRegex(ValueError, 'Text Along Path'):
                    media['verify_row'](folder, title, text_case)
                for key in ('playback', 'export'):
                    title[key]['evidence'].append(record('no-title.png'))
                    for sample in title[key]['samples']:
                        sample.update(no_title_signal=19, straight_title_signal=17, no_title_error=18)
                media['verify_row'](folder, title, text_case)
                for key in ('playback', 'export'):
                    for field, value in [('reference_signal', 0), ('no_title_signal', 1),
                                         ('straight_title_signal', float('nan')), ('no_title_error', 1),
                                         ('no_title_error', float('inf'))]:
                        invalid = copy.deepcopy(title)
                        invalid[key]['samples'][0][field] = value
                        with self.assertRaisesRegex(ValueError, 'Text Along Path'):
                            media['verify_row'](folder, invalid, text_case)
                    for field in ('no_title_signal', 'straight_title_signal', 'no_title_error'):
                        invalid = copy.deepcopy(title)
                        del invalid[key]['samples'][1][field]
                        with self.assertRaisesRegex(ValueError, 'Text Along Path'):
                            media['verify_row'](folder, invalid, text_case)
                # A hash-correct but identical bare/straight/curve image is not a
                # control. Verify all three pairs with genuinely matching hashes.
                for name, same_as in [('bypass.png', 'no-title.png'), ('reference-0.png', 'no-title.png'),
                                      ('reference-0.png', 'bypass.png')]:
                    duplicate = copy.deepcopy(title)
                    path = folder / name
                    prior = path.read_bytes()
                    try:
                        payload = (folder / same_as).read_bytes()
                        path.write_bytes(payload)
                        for key in ('playback', 'export'):
                            for item in duplicate[key]['evidence']:
                                if item['path'] == name:
                                    item['sha256'] = hashlib.sha256(payload).hexdigest()
                        with self.assertRaisesRegex(ValueError, 'Text Along Path'):
                            media['verify_row'](folder, duplicate, text_case)
                    finally:
                        path.write_bytes(prior)
            for layer in ('image', 'video'):
                rgb = copy.deepcopy(original)
                rgb['id'] = f'effect/46/{layer}/parameter-keys'
                with self.assertRaises(ValueError):
                    media['verify_row'](folder, rgb, rgb['id'])
                for key in ('playback', 'export'):
                    for sample, value in zip(rgb[key]['samples'], (0., .5 * 600 / 1900, .5)):
                        sample.update(reference_angle=value, other_reference_error=30)
                media['verify_row'](folder, rgb, rgb['id'])
                for key in ('playback', 'export'):
                    for field, wrong in [('reference_angle', 0.), ('reference_angle', None),
                                         ('reference_angle', float('nan')), ('other_reference_error', 1),
                                         ('other_reference_error', float('inf'))]:
                        bad = copy.deepcopy(rgb)
                        bad[key]['samples'][1][field] = wrong
                        with self.assertRaises(ValueError):
                            media['verify_row'](folder, bad, bad['id'])
                exposure = copy.deepcopy(original)
                exposure['id'] = f'effect/66/{layer}/parameter-keys'
                # A renamed intensity or static result cannot qualify as a parameter ramp.
                with self.assertRaises(ValueError):
                    media['verify_row'](folder, exposure, exposure['id'])
                for key in ('playback', 'export'):
                    for sample, value in zip(exposure[key]['samples'], (.125, .125 + .75 * 600 / 1900, .875)):
                        sample.update(reference_exposure=value, other_reference_error=30)
                media['verify_row'](folder, exposure, exposure['id'])
                pasted = copy.deepcopy(exposure)
                pasted['id'] = f'effect/66/{layer}/preset-keys'
                with self.assertRaises(ValueError):
                    media['verify_row'](folder, pasted, pasted['id'])
                for key in ('playback', 'export'):
                    for sample, ms in zip(pasted[key]['samples'], (466, 1500, 3166)):
                        sample['reference_strength'] = .25 + .75 * min(1, (ms + 500) / 3300)**2
                media['verify_row'](folder, pasted, pasted['id'])
                for key in ('playback', 'export'):
                    for invalid in (1, None, float('nan')):
                        bad = copy.deepcopy(pasted)
                        bad[key]['samples'][0]['reference_strength'] = invalid
                        with self.assertRaises(ValueError):
                            media['verify_row'](folder, bad, bad['id'])
                    for field, invalid in [('reference_exposure', .5), ('reference_exposure', None),
                                           ('other_reference_error', 1), ('other_reference_error', float('inf'))]:
                        bad = copy.deepcopy(exposure)
                        bad[key]['samples'][1][field] = invalid
                        with self.assertRaises(ValueError):
                            media['verify_row'](folder, bad, bad['id'])
            for case_id in sorted(PART2_PARAMETER_CASES):
                creative = copy.deepcopy(original)
                creative['id'] = case_id
                # A renamed static/intensity result is not parameter evidence.
                with self.assertRaisesRegex(ValueError, 'Part 2 named-control'):
                    media['verify_row'](folder, creative, case_id)
                effect = int(case_id.split('/')[1])
                control = 1 if effect in (82, 83) else 0
                start, end = (.3, .7) if effect == 81 else (.1, .9)
                for phase in ('playback', 'export'):
                    for sample in creative[phase]['samples']:
                        progress = min(1, max(0, (sample['frame_time_us'] // 1000 - 900) / 1900))
                        sample.update(reference_part2_control=control, reference_part2_value=start+(end-start)*progress,
                                      reference_part2_strength=.92, reference_part2_trim_ms=1000 if "/image/" in case_id else 150,
                                      other_reference_error=30)
                media['verify_row'](folder, creative, case_id)
                for phase in ('playback', 'export'):
                    for field, invalid in [('reference_part2_control', 2), ('reference_part2_control', True),
                                           ('reference_part2_value', start), ('reference_part2_value', None),
                                           ('reference_part2_value', float('nan')), ('reference_part2_strength', 0),
                                           ('reference_part2_trim_ms', 0), ('reference_part2_trim_ms', None),
                                           ('other_reference_error', 1), ('other_reference_error', float('inf'))]:
                        bad = copy.deepcopy(creative)
                        bad[phase]['samples'][1][field] = invalid
                        with self.assertRaisesRegex(ValueError, 'Part 2 named-control'):
                            media['verify_row'](folder, bad, case_id)
            for dark_case in sorted(DARK_CASES):
                dark = copy.deepcopy(original)
                dark['id'] = dark_case
                with self.assertRaisesRegex(ValueError, 'Dark Mask'):
                    media['verify_row'](folder, dark, dark_case)
                for key in ('playback', 'export'):
                    for sample in dark[key]['samples']:
                        progress = min(1, max(0, (sample['frame_time_us'] // 1000 - 900) / 1900))
                        mix = .92 * progress if dark_case.endswith('/intensity-keys') else .92
                        dim = .1 + .8 * progress if dark_case in DARK_PARAMETER_CASES else .5
                        sample.update(reference_dark_strength=mix, reference_dark_dim=dim,
                                      reference_dark_factor=1-mix*dim)
                        if dark_case in DARK_PARAMETER_CASES:
                            sample['other_reference_error'] = 30
                media['verify_row'](folder, dark, dark_case)
                for key in ('playback', 'export'):
                    for field in ('reference_dark_strength', 'reference_dark_dim', 'reference_dark_factor'):
                        for invalid in (None, -1, float('nan')):
                            bad = copy.deepcopy(dark)
                            bad[key]['samples'][-1][field] = invalid
                            with self.assertRaisesRegex(ValueError, 'Dark Mask'):
                                media['verify_row'](folder, bad, dark_case)
                    if dark_case in DARK_PARAMETER_CASES:
                        for invalid in (None, 0, float('inf')):
                            bad = copy.deepcopy(dark)
                            bad[key]['samples'][1]['other_reference_error'] = invalid
                            with self.assertRaisesRegex(ValueError, 'Dark Mask'):
                                media['verify_row'](folder, bad, dark_case)
            for bw_case in sorted(BW_CASES):
                levels = copy.deepcopy(original)
                levels['id'] = bw_case
                with self.assertRaises(ValueError):
                    media['verify_row'](folder, levels, bw_case)
                for key in ('playback', 'export'):
                    levels[key]['evidence'].extend(record(f'neutral-levels-{n}.png') for n in range(3))
                    for sample in levels[key]['samples']:
                        ms = sample['frame_time_us'] // 1000
                        progress = min(1, max(0, (ms - 900) / 1900))
                        mix = .92 * progress if bw_case.endswith('/intensity-keys') else .92
                        mid = .15 + .75 * progress if bw_case in BW_PARAMETER_CASES else .7
                        sample.update(reference_bw_black=.25, reference_bw_white=.75, reference_bw_midtone=mid,
                                      reference_bw_strength=mix, neutral_levels_error=30, levels_control_signal=10)
                        if bw_case in BW_PARAMETER_CASES:
                            sample['other_reference_error'] = 30
                media['verify_row'](folder, levels, bw_case)
                for key in ('playback', 'export'):
                    for field, bad_value in [('reference_bw_black', None), ('reference_bw_white', 1),
                                             ('reference_bw_midtone', .5), ('reference_bw_strength', 0),
                                             ('neutral_levels_error', 1), ('levels_control_signal', 1)]:
                        bad = copy.deepcopy(levels)
                        bad[key]['samples'][-1][field] = bad_value
                        with self.assertRaisesRegex(ValueError, 'B&W Levels'):
                            media['verify_row'](folder, bad, bw_case)
                    if bw_case in BW_PARAMETER_CASES:
                        for invalid in (None, 0, float('inf')):
                            bad = copy.deepcopy(levels)
                            bad[key]['samples'][1]['other_reference_error'] = invalid
                            with self.assertRaisesRegex(ValueError, 'B&W Levels'):
                                media['verify_row'](folder, bad, bw_case)
            for variant, size in (('fine-grain', .45), ('coarse-grain', .95)):
                for layer in ('image', 'video'):
                    grain = copy.deepcopy(original)
                    grain['id'] = f'effect/42/{layer}/{variant}/static'
                    # Existing checks must refuse a renamed generic/static case.
                    with self.assertRaises(ValueError):
                        media['verify_row'](folder, grain, grain['id'])
                    for phase in ('playback', 'export'):
                        for n in range(3):
                            path = folder / f'alternate-grain-{n}.png'
                            path.write_bytes(b'negative-test-only')
                            grain[phase]['evidence'].append(dict(path=path.name,
                                sha256=hashlib.sha256(path.read_bytes()).hexdigest()))
                        for sample in grain[phase]['samples']:
                            sample.update(reference_grain_size=size, reference_grain_speed=.5,
                                          other_grain_error=30, grain_variant_signal=10)
                    media['verify_row'](folder, grain, grain['id'])
                    for phase in ('playback', 'export'):
                        for field, invalid in [('reference_grain_size', 0), ('reference_grain_speed', None),
                                               ('other_grain_error', 0), ('grain_variant_signal', 1)]:
                            bad = copy.deepcopy(grain)
                            bad[phase]['samples'][1][field] = invalid
                            with self.assertRaisesRegex(ValueError, 'grain variant'):
                                media['verify_row'](folder, bad, bad['id'])
            for name in ('zoom-pulse', 'push-in', 'pull-out', 'drift-up', 'drift-down', 'pan-left', 'pan-right',
                         'roll-in-left', 'roll-in-right', 'dolly-zoom'):
                for layer in ('image', 'video'):
                    lab = copy.deepcopy(original)
                    lab['id'] = f'motion-lab/{name}/{layer}'
                    values = {'zoom-pulse': (1., 1.2, 1.),
                              'push-in': (.65, .69375, 1.),
                              'pull-out': (1.4, 1.35, 1.),
                              'drift-up': (.35, .30625, 0.),
                              'drift-down': (-.35, -.30625, 0.),
                              'pan-left': (.35, .30625, 0.),
                              'pan-right': (-.35, -.30625, 0.),
                              'roll-in-left': (22., 19.25, 0.),
                              'roll-in-right': (-22., -19.25, 0.),
                              'dolly-zoom': (1.5, 45/31, 1.)}[name]
                    if name == 'dolly-zoom':
                        for phase in ('playback', 'export'):
                            for n,sample in enumerate(lab[phase]['samples']):
                                lab[phase]['evidence'].append(record(f'background-{n}.png'))
                                sample.update(foreground_signal=10,background_error=30)
                    for phase in ('playback', 'export'):
                        for n, (sample, value) in enumerate(zip(lab[phase]['samples'], values)):
                            sample['motion_lab_value'] = value
                            if name == 'zoom-pulse' and n != 1:
                                sample.update(reference_signal=0, bypass_error=sample['actual'])
                    media['verify_row'](folder, lab, lab['id'])
                    for phase in ('playback', 'export'):
                        bad = copy.deepcopy(lab)
                        del bad[phase]['samples'][1]['motion_lab_value']
                        with self.assertRaisesRegex(ValueError, 'Motion Lab reference'):
                            media['verify_row'](folder, bad, bad['id'])
                        bad = copy.deepcopy(lab)
                        bad[phase]['samples'][1]['motion_lab_value'] += .2
                        with self.assertRaisesRegex(ValueError, 'Motion Lab reference'):
                            media['verify_row'](folder, bad, bad['id'])
                        if name == 'dolly-zoom':
                            bad = copy.deepcopy(lab)
                            bad[phase]['evidence'].pop()
                            with self.assertRaisesRegex(ValueError,'Dolly Zoom'):
                                media['verify_row'](folder,bad,bad['id'])
                            for key,val in [('background_error',0),('foreground_signal',0),
                                            ('background_error',float('nan'))]:
                                bad = copy.deepcopy(lab)
                                bad[phase]['samples'][1][key]=val
                                with self.assertRaisesRegex(ValueError,'Dolly Zoom'):
                                    media['verify_row'](folder,bad,bad['id'])
                        if name == 'zoom-pulse':
                            bad = copy.deepcopy(lab)
                            bad[phase]['samples'][1].update(reference_signal=0, bypass_error=30)
                            with self.assertRaisesRegex(ValueError, 'visibly peak'):
                                media['verify_row'](folder, bad, bad['id'])
                            bad = copy.deepcopy(lab)
                            bad[phase]['samples'][2].update(reference_signal=5, bypass_error=30)
                            with self.assertRaisesRegex(ValueError, 'return to base'):
                                media['verify_row'](folder, bad, bad['id'])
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
        script = Path(__file__).with_name('bc1-v1516-apk-provenance.py')
        self.check = runpy.run_path(str(script))['installed']
        source = root / 'input.apk'
        source.write_bytes(self.apk)
        self.output = root / 'reports/androidTests/installed-apk-check.json'
        self.output.parent.mkdir(parents=True)
        self.output.write_text('stale report')
        self.package = 'com.blackice.bc1.candidate'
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

    def test_rejects_accepted_part1_package_before_touching_adb(self):
        # The old Part 2 package was also used by PRIME's accepted Part 1.
        # Even byte-identical input must not permit that installed package.
        self.package = 'com.blackice.bc1.preview60'
        self.pull = self.apk
        with patch.dict(os.environ, BC1_TEST_PACKAGE=self.package):
            with self.assertRaisesRegex(AssertionError, 'Unexpected test package'):
                self.check()
        self.assertEqual(self.paths, 0)
        self.assertEqual(self.transfers, [])
        self.assertFalse(self.output.exists())

    def test_rejects_previous_ci_package_before_touching_adb(self):
        verified = self.output.with_name('installed-apk-provenance.json')
        verified.write_text(json.dumps({'package': self.package}))
        with patch.dict(os.environ, BC1_TEST_PACKAGE='com.blackice.bc1.part2'):
            with self.assertRaisesRegex(AssertionError, 'Device package differs'):
                self.check()
        self.assertEqual(self.paths, 0)
        self.assertFalse(self.output.exists())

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
