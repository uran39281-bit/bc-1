#!/usr/bin/env python3
import importlib.util
import json
import sys
from pathlib import Path
import subprocess
import tempfile
import unittest

spec = importlib.util.spec_from_file_location('frame_check', Path(__file__).with_name('bc1-frame-id-check.py'))
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)


def frame(i):
    bits = [(i >> bit) & 1 for bit in range(8)]
    return b''.join(bytes([232 if bit else 24]) * (check.W // 16 * 3)
                    for bit in bits + [1 - bit for bit in bits]) * check.H


class FrameCheckTest(unittest.TestCase):
    def test_counter(self):
        for i in range(check.COUNT):
            self.assertEqual(i, check.decode_id(frame(i)))
        with self.assertRaises(ValueError):
            check.decode_id(bytes(check.SIZE))

    def encode(self, path, indices):
        subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-y', '-f', 'rawvideo',
                        '-pixel_format', 'rgb24', '-video_size', '160x90', '-framerate', '30',
                        '-i', '-', '-an', '-c:v', 'libx264', '-pix_fmt', 'yuv420p', str(path)],
                       input=b''.join(frame(i) for i in indices), timeout=60, check=True)

    def test_real_encoded_correct_and_duplicate_frames(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'test.mp4'
            self.encode(path, range(120))
            check.verify(path)
            self.encode(path, [i if i % 3 == 0 else i - 1 for i in range(120)])
            with self.assertRaisesRegex(ValueError, '80/120 incorrect'):
                check.verify(path)
            self.encode(path, range(119))
            with self.assertRaisesRegex(ValueError, 'Incorrect encoded'):
                check.verify(path)


    def test_cli_rejects_false_play_evidence(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp)
            self.encode(path / 'diagnostic-playback-proxy.mp4', range(120))
            (path / 'export.mp4').write_bytes((path / 'diagnostic-playback-proxy.mp4').read_bytes())
            rows = []
            for i, index in enumerate((15, 50, 100)):
                pts = round(index * 1_000_000 / 30)
                rows.append(dict(sample=i, receipt_us=pts, receipt_index=index,
                                 released_us=round((index - 1) * 1_000_000 / 30),
                                 before_ms=pts // 1000, after_ms=pts // 1000 + 5,
                                 play_index=index, screen_index=index + 1,
                                 proxy_index=index, export_index=index))
                for kind in ('play', 'screen', 'proxy', 'export'):
                    self.png(path / f'{kind}-{i}.png', index + (kind == 'screen'))
            report = path / 'frame-identity.json'
            def save(status='PASS', samples=rows):
                report.write_text(json.dumps(dict(status=status, samples=samples)))
            def cli():
                return subprocess.run([sys.executable, check.__file__, str(path)],
                                      capture_output=True, text=True, timeout=60)
            save()
            valid = cli()
            self.assertEqual(valid.returncode, 0, valid.stderr)
            self.png(path / 'play-1.png', 51)
            bad = cli()
            with self.subTest('mismatched Play pixels'):
                self.assertNotEqual(bad.returncode, 0)
                self.assertIn('play pixels identify frame 51', bad.stderr)
            self.png(path / 'play-1.png', 50)
            self.png(path / 'screen-1.png', 52)
            with self.subTest('mismatched compositor pixels'):
                self.assertNotEqual(cli().returncode, 0)
            self.png(path / 'screen-1.png', 51)
            save(samples=rows[:2])
            with self.subTest('missing sample'):
                self.assertNotEqual(cli().returncode, 0)
            save(status='FAIL')
            with self.subTest('failed Android probe'):
                self.assertNotEqual(cli().returncode, 0)
            save()
            (path / 'play-0.png').unlink()
            with self.subTest('missing capture'):
                self.assertNotEqual(cli().returncode, 0)

    def test_receipts_match_encoded_timeline(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp)
            rows = []
            for i, index in enumerate((15, 50, 100)):
                pts = round(index * 1_000_000 / 30)
                rows.append(dict(sample=i, receipt_us=pts, receipt_index=index,
                                 released_us=round((index - 1) * 1_000_000 / 30),
                                 before_ms=pts // 1000, after_ms=pts // 1000 + 5,
                                 play_index=index, screen_index=index + 1,
                                 proxy_index=index, export_index=index))
                for kind in ('play', 'screen', 'proxy', 'export'):
                    self.png(path / f'{kind}-{i}.png', index + (kind == 'screen'))
            report = path / 'frame-identity.json'
            def save(samples):
                report.write_text(json.dumps(dict(status='PASS', samples=samples)))
            save(rows)
            check.verify_captures(path)
            for key, value in (('receipt_us', 501000), ('released_us', 467666),
                               ('released_us', 200000), ('released_us', 633333),
                               ('released_us', None)):
                with self.subTest(key=key, value=value):
                    changed = [row.copy() for row in rows]
                    if value is None:
                        del changed[0][key]
                    else:
                        changed[0][key] = value
                    save(changed)
                    with self.assertRaises(ValueError):
                        check.verify_captures(path)

    def png(self, path, index):
        subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-y', '-f', 'rawvideo',
                        '-pixel_format', 'rgb24', '-video_size', '160x90', '-i', '-',
                        '-frames:v', '1', '-threads', '1', '-update', '1', str(path)],
                       input=frame(index), timeout=30, check=True)


if __name__ == '__main__':
    unittest.main()
