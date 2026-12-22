"""Regression controls for the independent overlap-audio gate (FFmpeg required)."""
import pathlib
import subprocess
import tempfile
import unittest

from transition_service_evidence import verify_overlap_audio, verify_transition_edges


class OverlapAudioTest(unittest.TestCase):
    def check_fixture(self, left, right, message=None):
        with tempfile.TemporaryDirectory() as tmp:
            path = str(pathlib.Path(tmp) / 'overlap.wav')
            subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-f', 'lavfi', '-i',
                            f'aevalsrc={left}|{right}:s=48000:d=2.2', '-c:a', 'pcm_s16le', path],
                           check=True, timeout=30)
            if message:
                with self.assertRaisesRegex(ValueError, message):
                    verify_overlap_audio(path, 2)
            else:
                verify_overlap_audio(path, 2)

    def test_both_sources(self):
        mixed = '0.087*(sin(2*PI*440*t)+sin(2*PI*660*t))'
        self.check_fixture(mixed, mixed)

    def test_silent_channel(self):
        mixed = '0.087*(sin(2*PI*440*t)+sin(2*PI*660*t))'
        self.check_fixture(mixed, '0', 'wrong overlap amplitude')

    def test_single_source_with_correct_rms(self):
        # RMS alone cannot distinguish a louder single source from the mix.
        single = '0.123*sin(2*PI*440*t)'
        self.check_fixture(single, single, 'wrong overlap tone')

    def test_wrong_frequency_with_correct_rms(self):
        mixed = '0.087*(sin(2*PI*440*t)+sin(2*PI*880*t))'
        self.check_fixture(mixed, mixed, 'wrong overlap tone 660Hz')


class TransitionEdgeTest(unittest.TestCase):
    def check_edge_fixture(self, left, right, message=None):
        with tempfile.TemporaryDirectory() as tmp:
            path = str(pathlib.Path(tmp) / 'edges.wav')
            subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-f', 'lavfi', '-i',
                            f'aevalsrc={left}|{right}:s=48000:d=3.5', '-c:a', 'pcm_s16le', path],
                           check=True, timeout=30)
            # The existing interior overlap gate must still pass these fixtures.
            verify_overlap_audio(path, 2)
            if message:
                with self.assertRaisesRegex(ValueError, message):
                    verify_transition_edges(path, 2)
            else:
                verify_transition_edges(path, 2)

    @staticmethod
    def sources(start='1.5', end='2.0'):
        return (f'0.087*(sin(2*PI*440*t)*lt(t\\,{end})+'
                f'sin(2*PI*660*t)*gte(t\\,{start}))')

    def test_correct_transition_edges(self):
        clean = self.sources()
        self.check_edge_fixture(clean, clean)

    def test_early_incoming_either_channel(self):
        clean, early = self.sources(), self.sources(start='1.44')
        self.check_edge_fixture(early, clean, 'wrong transition edge source at 1.38, channel 0')
        self.check_edge_fixture(clean, early, 'wrong transition edge source at 1.38, channel 1')

    def test_lingering_outgoing_either_channel(self):
        clean, late = self.sources(), self.sources(end='2.06')
        self.check_edge_fixture(late, clean, 'wrong transition edge source at 2.02, channel 0')
        self.check_edge_fixture(clean, late, 'wrong transition edge source at 2.02, channel 1')


if __name__ == '__main__':
    unittest.main()
