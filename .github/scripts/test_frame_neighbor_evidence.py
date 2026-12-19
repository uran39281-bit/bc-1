import json
import subprocess
import tempfile
import unittest
from pathlib import Path
from frame_neighbor_evidence import analyze, W, H


class NeighborTest(unittest.TestCase):
    def test_actual_encoded_neighbors_and_wrong_receipt(self):
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)
            raw=b''.join(bytes([16+20*i])*(W*H*3) for i in range(10))
            subprocess.run(['ffmpeg','-nostdin','-v','error','-f','rawvideo','-pix_fmt','rgb24',
                            '-s',f'{W}x{H}','-r','30','-i','-','-c:v','libx264','-pix_fmt','yuv420p',
                            str(p/'diagnostic-playback-proxy.mp4')],input=raw,check=True)
            subprocess.run(['ffmpeg','-nostdin','-v','error','-i',str(p/'diagnostic-playback-proxy.mp4'),
                            '-vf',r'select=eq(n\,6)','-frames:v','1',str(p/'play-0.png')],check=True)
            receipt={'samples':[{'index':0,'frame_index':4,'frame_time_us':133333,'before_ms':130,'after_ms':140}]}
            f=p/'diagnostic-pixel-metrics.json'
            f.write_text(json.dumps(receipt))
            report=analyze(p)
            self.assertTrue(report['diagnostic_only'])
            scores={n['offset']:n['rms'] for n in report['samples'][0]['neighbors']}
            self.assertLess(scores[2],2)
            self.assertGreater(scores[0],30)
            self.assertEqual(set(scores),set(range(-3,4)))
            receipt['samples'][0]['frame_time_us']=166667
            f.write_text(json.dumps(receipt))
            with self.assertRaisesRegex(ValueError,'Receipt does not match'):
                analyze(p)


if __name__ == '__main__':
    unittest.main()
