#!/usr/bin/env python3
import importlib.util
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


if __name__ == '__main__':
    unittest.main()
