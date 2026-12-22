"""Host regression controls for the additional direct-transition decode gate."""
import math
import random
from pathlib import Path
import subprocess
import tempfile
import unittest

from transition_service_evidence import verify, verify_overlap_audio, verify_recovery_pixels


class DirectTransitionTest(unittest.TestCase):
    def fixture(self, folder, transition_type, omit_second_tone=False, frozen=False):
        path = Path(folder) / f'transition-direct-{transition_type}.mp4'
        width, height = 320, 180
        red, blue, mix, black = bytes((255, 0, 0)), bytes((0, 0, 255)), bytes((128, 0, 128)), bytes(3)
        solid = {c: c * width * height for c in (red, blue, mix, black)}
        # Independent synthetic controls, not app-rendered evidence. Each frame
        # contains the expected spatial structure away from transition edges.
        cells = list(range(84))
        random.Random(522).shuffle(cells)
        frames = []
        for n in range(105):
            p = (n / 30 - 1.5) * 2
            if p <= 0:
                frame = solid[red]
            elif p >= 1:
                frame = solid[blue]
            elif transition_type in (0, 5):
                frame = solid[mix] if frozen else bytes((round(255*(1-p)), 0, round(255*p))) * width * height
            elif transition_type == 6:
                frame = solid[black] if frozen else bytes((round(255*max(0, 1-2*p)), 0, round(255*max(0, 2*p-1)))) * width * height
            elif transition_type in (1, 4):
                k = round(width * (.5 if frozen else p))
                row = blue * k + red * (width - k) if transition_type == 1 else red * (width - k) + blue * k
                frame = row * height
            elif transition_type == 2:
                threshold = 84 * (.5 if frozen else p)
                frame = b''.join(blue if cells[(y * 7 // height) * 12 + x * 12 // width] < threshold else red
                                 for y in range(height) for x in range(width))
            else:
                radius = math.hypot(width / height, 1) * .5 * p
                frame = b''.join(blue if math.hypot((x / width - .5) * width / height, y / height - .5) < radius else red
                                 for y in range(height) for x in range(width))
            frames.append(frame)
        tone = '0.087*sin(2*PI*440*t)*lt(t\\,2)'
        if not omit_second_tone:
            tone += '+0.087*sin(2*PI*660*t)*gte(t\\,1.5)'
        subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-f', 'rawvideo', '-pixel_format', 'rgb24',
                        '-video_size', '320x180', '-framerate', '30', '-i', '-', '-f', 'lavfi', '-i',
                        f'aevalsrc={tone}:s=48000:d=3.5', '-c:v', 'libx264', '-threads', '1',
                        '-pix_fmt', 'yuv420p', '-c:a', 'aac', '-b:a', '128k', '-shortest', str(path)],
                       input=b''.join(frames), check=True, timeout=90)
        return str(path)

    def test_all_direct_types(self):
        with tempfile.TemporaryDirectory() as folder:
            for transition_type in range(7):
                with self.subTest(transition_type=transition_type):
                    verify(self.fixture(folder, transition_type), transition_type)

    def test_frozen_fade_rejected(self):
        with tempfile.TemporaryDirectory() as folder:
            for transition_type in (0, 5, 6):
                with self.subTest(transition_type=transition_type):
                    path = self.fixture(folder, transition_type, frozen=True)
                    with self.assertRaisesRegex(ValueError, 'wrong fade progress'):
                        verify(path, transition_type)

    def test_frozen_spatial_rejected(self):
        with tempfile.TemporaryDirectory() as folder:
            for transition_type in (1, 2, 4):
                with self.subTest(transition_type=transition_type):
                    path = self.fixture(folder, transition_type, frozen=True)
                    with self.assertRaisesRegex(ValueError, 'wrong (spatial|dissolve) progress'):
                        verify(path, transition_type)

    def test_recovery_crossfade_progress_at_service_resolution(self):
        for frozen in (False, True):
            with self.subTest(frozen=frozen), tempfile.TemporaryDirectory() as folder:
                source = self.fixture(folder, 0, frozen=frozen)
                path = str(Path(folder) / 'recovery-1080p.mp4')
                subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-i', source,
                                '-vf', 'scale=1920:1080', '-c:v', 'libx264', '-threads', '2',
                                '-pix_fmt', 'yuv420p', '-an', path], check=True, timeout=90)
                if frozen:
                    with self.assertRaisesRegex(ValueError, 'wrong fade progress'):
                        verify_recovery_pixels(path)
                else:
                    verify_recovery_pixels(path)

    def test_wrong_midpoint_rejected(self):
        with tempfile.TemporaryDirectory() as folder:
            path = self.fixture(folder, 1)
            with self.assertRaisesRegex(ValueError, 'wrong slide midpoint'):
                verify(path, 4)

    def test_missing_source_audio_rejected(self):
        with tempfile.TemporaryDirectory() as folder:
            path = self.fixture(folder, 0, omit_second_tone=True)
            with self.assertRaisesRegex(ValueError, 'wrong endpoint amplitude|wrong overlap'):
                verify(path, 0)


class TransitionOverlapAudioTest(unittest.TestCase):
    def fixture(self, folder, channels, dropout=None):
        path = str(Path(folder) / 'overlap.m4a')
        first = '0.087*sin(2*PI*440*t)*lt(t\\,2)'
        second = '0.087*sin(2*PI*660*t)*gte(t\\,1.5)'
        bounds = {'early': ('1.512', '1.589'), 'late': ('1.911', '1.988')}
        start, end = bounds.get(dropout, ('1.712', '1.788'))
        gap = f'1-between(t\\,{start}\\,{end})'
        good = first + '+' + second
        if dropout == 'both':
            bad = f'({good})*({gap})'
        else:
            bad = f'{first}+({second})*({gap})'
        expression = good if not dropout else bad
        if channels == 2:
            # A single bad channel must not be hidden by the other channel.
            expression = good + '|' + expression
        subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-y', '-f', 'lavfi', '-i',
                        f'aevalsrc={expression}:s=48000:d=3.5', '-c:a', 'aac', '-b:a', '192k', path],
                       check=True, timeout=90)
        return path

    def test_continuous_overlap_mono_and_stereo(self):
        for channels in (1, 2):
            with self.subTest(channels=channels), tempfile.TemporaryDirectory() as folder:
                verify_overlap_audio(self.fixture(folder, channels), channels)

    def test_both_tones_missing_in_middle(self):
        with tempfile.TemporaryDirectory() as folder:
            path = self.fixture(folder, 1, 'both')
            with self.assertRaisesRegex(ValueError, 'wrong overlap amplitude at 1.70'):
                verify_overlap_audio(path, 1)

    def test_one_source_missing_at_overlap_edges_of_one_channel(self):
        for dropout, at in (('early', '1.52'), ('late', '1.88')):
            with self.subTest(dropout=dropout), tempfile.TemporaryDirectory() as folder:
                path = self.fixture(folder, 2, dropout)
                with self.assertRaisesRegex(ValueError, f'wrong overlap (amplitude|tone .*Hz) at {at}, channel 1'):
                    verify_overlap_audio(path, 2)

    def test_one_source_missing_in_middle_of_one_channel(self):
        with tempfile.TemporaryDirectory() as folder:
            path = self.fixture(folder, 2, 'second')
            with self.assertRaisesRegex(ValueError, 'wrong overlap (amplitude|tone .*Hz) at 1.70, channel 1'):
                verify_overlap_audio(path, 2)


if __name__ == '__main__':
    unittest.main()
