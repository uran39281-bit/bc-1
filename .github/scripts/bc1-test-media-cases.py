"""Host-side planner and negative tests. No simulated cases are published as device evidence."""
from pathlib import Path
from tempfile import TemporaryDirectory
import copy
import hashlib
import json
import runpy
import unittest

media = runpy.run_path(str(Path(__file__).with_name('bc1-media-cases.py')))


class CoverageTests(unittest.TestCase):
    def test_rgb_split_angles_extend_existing_batches(self):
        plan = media['plan']()
        rows = [case for shard in plan for batch in shard for case in batch]
        for n, layer in enumerate(('image', 'video')):
            case = f'effect/46/{layer}/parameter-keys'
            self.assertEqual(rows.count(case), 1)
            self.assertEqual(plan[4+n][7][-1], case)
        self.assertGreaterEqual(len(set(rows)), 374)

    def test_named_exposure_is_additive(self):
        rows = [case for shard in media['plan']() for batch in shard for case in batch] + [media['OPACITY']]
        named = {f'effect/66/{layer}/parameter-keys' for layer in ('image', 'video')}
        self.assertTrue(named <= set(rows))
        self.assertGreaterEqual(len(set(rows) - named), 369)
        for effect in range(1, 86):
            for layer in ('image', 'video'):
                for scenario in ('static', 'intensity-keys'):
                    self.assertIn(f'effect/{effect}/{layer}/{scenario}', rows)

    def test_catalog_growth_appends_without_rotating_existing_slots(self):
        plan = media['plan']()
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
        plan = media['plan']()
        rows = [case for shard in plan for batch in shard for case in batch]
        self.assertEqual(len(set(rows)), len(rows))
        for n, layer in enumerate(('image', 'video')):
            self.assertEqual(plan[n][7][-1], f'effect/66/{layer}/parameter-keys')
            self.assertEqual(plan[2+n][7][-1], f'effect/66/{layer}/preset-keys')
        self.assertGreaterEqual(len(rows), 372)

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
            success = block + '1\n' + block + '0\nOK (1 test)\n'
            path.write_text(success)
            media['check_batch'](path)
            for invalid in [success * 2, success.replace('CODE: 0', 'CODE: -3'),
                            success + 'Process crashed\n', success.replace('FullMediaTest', 'OtherTest')]:
                path.write_text(invalid)
                with self.assertRaises(ValueError):
                    media['check_batch'](path)

    def test_recheck_existing_aggregate(self):
        import contextlib
        import io
        from unittest.mock import patch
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


if __name__ == '__main__':
    unittest.main()
