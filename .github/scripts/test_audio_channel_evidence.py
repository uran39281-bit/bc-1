"""Independent channel acceptance tests using actual AAC MP4 and PCM fixtures."""
import array
import json
import math
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from audio_evidence import CENTERS, verify

RATE = 48000


def signal(duration, scales, ramp=True):
    data = array.array('h')
    for i in range(round(duration * RATE)):
        gain = min(1, max(0, (i * 1000 / RATE - 450) / 1700)) if ramp else 1
        v = 4096 * math.sin(2 * math.pi * 440 * i / RATE) * gain
        data.extend(round(v * scale) for scale in scales)
    if sys.byteorder != 'little':
        data.byteswap()
    return data.tobytes()


def encode(path, data, channels):
    subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-y', '-f', 's16le',
                    '-ar', str(RATE), '-ac', str(channels), '-i', 'pipe:0',
                    '-c:a', 'aac', '-b:a', '192k', str(path)], input=data, check=True, timeout=30)


class AudioChannelEvidenceTest(unittest.TestCase):
    def verify_case(self, playing=(1, 1), ice=(1, 1), media=(1, 1)):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp)
            encode(folder / 'sine.mp4', signal(3.2, (1,), False), 1)
            pcm = signal(2.6, playing)
            (folder / 'playing.s16le').write_bytes(pcm)
            for name, scales in [('ice', ice), ('media3', media)]:
                encode(folder / (name + '.mp4'), signal(2.6, scales), len(scales))
            markers = [{'playing_at_ms': ms, 'observed_at_elapsed_ms': ms + 100,
                        'captured_bytes': int(ms * RATE / 1000) * 2 * len(playing)}
                       for ms in (100, 1050, 2200)]
            (folder / 'transport.json').write_text(json.dumps({
                'transport': markers, 'sample_rate': RATE, 'channels': len(playing), 'format': 's16le'}))
            def samples(engine):
                result = []
                for ms in CENTERS:
                    u = min(1, max(0, (ms - 450) / 1700))
                    result.append(dict(engine=engine, time_ms=ms, expected=u, actual=u,
                                       tolerance=.025 if u == 0 else .075, half_window_ms=75))
                return result
            verify(folder, {'id': 'keyframe/Volume/linear', 'playback': {'samples': samples('Play')},
                            'export': {'samples': samples('ICE Lite') + samples('Media3')}})

    def test_correct_stereo(self):
        self.verify_case()

    def test_correct_mono(self):
        self.verify_case((1,), (1,), (1,))

    def test_ice_right_silent(self):
        with self.assertRaisesRegex(ValueError, 'ICE Lite channel 1'):
            self.verify_case(ice=(1, 0))

    def test_media_right_silent(self):
        with self.assertRaisesRegex(ValueError, 'Media3 channel 1'):
            self.verify_case(media=(1, 0))

    def test_play_silent_channel_masked_by_boost(self):
        with self.assertRaisesRegex(ValueError, 'Play channel'):
            self.verify_case(playing=(math.sqrt(2), 0))

    def test_media_wrong_right_gain(self):
        with self.assertRaisesRegex(ValueError, 'Media3 channel 1'):
            self.verify_case(media=(1, .5))


if __name__ == '__main__':
    unittest.main()
