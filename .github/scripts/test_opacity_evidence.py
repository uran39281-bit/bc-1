import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from opacity_evidence import verify, expected, TEST, METHOD, decode_export

class OpacityTest(unittest.TestCase):
    def test_valid_and_tampered_receipts(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder=Path(tmp); shard=folder/'device/BC-1-GPU-test-reports-workspace'; qa=shard/'qa'; qa.mkdir(parents=True)
            prov={'source_commit':'a'*40,'package':'preview','files':{'application':{'sha256':'b'*64}}}
            installed={'result':'PASS','package':'preview','installed_apk_sha256':'b'*64,'input_apk_sha256':'b'*64}
            (shard/'installed-apk-provenance.json').write_text(json.dumps(prov))
            (shard/'installed-apk-check.json').write_text(json.dumps(installed))
            log=''.join(f'INSTRUMENTATION_STATUS: class={TEST}\nINSTRUMENTATION_STATUS: test={METHOD}\nINSTRUMENTATION_STATUS_CODE: {i}\n' for i in (1,0)) + 'OK (1 test)\n'
            (shard/'instrumentation.txt').write_text(log)
            samples=[]
            for name,ms in [('early',200),('middle',1942),('late',4500)]:
                v=round(expected(ms)); f=f'opacity-3883-play-{name}.png'
                subprocess.run(['ffmpeg','-v','error','-y','-f','lavfi','-i',f'color=c=0x{v:02x}{v:02x}{v:02x}:s=32x32','-frames:v','1','-threads','1',str(qa/f)],check=True)
                from opacity_evidence import pixel
                samples.append(dict(time_ms=ms,before_ms=ms-10,after_ms=ms+10,x=10,y=10,file=f,expected=expected(ms),tolerance=38,actual=pixel(qa/f,10,10)))
            video=qa/'opacity-3883-ice-export.mp4'
            subprocess.run(['ffmpeg','-v','error','-y','-f','lavfi','-i','color=white:s=32x32:r=30:d=6.743','-vf','fade=t=in:st=0:d=3.883','-c:v','libx264','-pix_fmt','yuv420p',str(video)],check=True)
            receipt=dict(scenario='opacity-0-to-100-3883ms',export_backend='ICE Lite production exporter',export_file=video.name,playback=samples,export=[dict(time_ms=ms,expected=expected(ms),tolerance=22,actual=round(expected(ms))) for ms in [200,1942,4500]])
            p=qa/'opacity-3883-measurements.json';p.write_text(json.dumps(receipt))
            row=verify(folder,prov)['cases'][0]
            self.assertEqual(row['status'], 'PASS')
            self.assertEqual(len(row['export']['samples']), 203)
            for field, bad, error in [('x', 32, 'outside screenshot'), ('tolerance', 99, 'invalid Android')]:
                saved = samples[0][field]
                samples[0][field] = bad
                p.write_text(json.dumps(receipt))
                with self.assertRaisesRegex(ValueError, error):
                    verify(folder,prov)
                samples[0][field] = saved
            (shard/'installed-apk-provenance.json').write_text(json.dumps(dict(prov, source_commit='d'*40)))
            with self.assertRaisesRegex(ValueError,'provenance differ'): verify(folder,prov)
            (shard/'installed-apk-provenance.json').write_text(json.dumps(prov))
            samples[1]['actual']+=1;p.write_text(json.dumps(receipt))
            with self.assertRaisesRegex(ValueError,'playback pixel mismatch'): verify(folder,prov)
            samples[1]['actual']-=1;p.write_text(json.dumps(receipt))
            installed['installed_apk_sha256']='c'*64;(shard/'installed-apk-check.json').write_text(json.dumps(installed))
            with self.assertRaisesRegex(ValueError,'installed APK'): verify(folder,prov)
            installed['installed_apk_sha256']='b'*64;(shard/'installed-apk-check.json').write_text(json.dumps(installed))
            (shard/'instrumentation.txt').write_text(log.replace('CODE: 0','CODE: -2'))
            with self.assertRaisesRegex(ValueError,'successful instrumentation'): verify(folder,prov)
            (shard/'instrumentation.txt').write_text(log.replace(METHOD, METHOD+'Other'))
            with self.assertRaisesRegex(ValueError,'successful instrumentation'): verify(folder,prov)
            (shard/'instrumentation.txt').write_text(log)
            # Corrupt just one frame in the full-opacity hold, away from Android's three probes.
            subprocess.run(['ffmpeg','-v','error','-y','-f','lavfi','-i','color=white:s=32x32:r=30:d=6.743',
                            '-vf', "fade=t=in:st=0:d=3.883,drawbox=color=black:t=fill:enable='eq(n,180)'",
                            '-c:v','libx264','-pix_fmt','yuv420p',str(video)],check=True)
            with self.assertRaisesRegex(ValueError,'export pixel mismatch'): verify(folder,prov)
            subprocess.run(['ffmpeg','-v','error','-y','-f','lavfi','-i','color=white:s=32x32:r=30:d=6.743','-c:v','libx264','-pix_fmt','yuv420p',str(video)],check=True)
            with self.assertRaisesRegex(ValueError,'export pixel mismatch'): verify(folder,prov)


    def test_export_frame_cadence(self):
        # Real decoded MP4s; an almost-correct count or monotonically increasing
        # timestamps cannot qualify a different frame rate or a drifting clock.
        samples = [dict(time_ms=ms, expected=expected(ms), actual=round(expected(ms)), tolerance=22)
                   for ms in (200, 1942, 4500)]
        with tempfile.TemporaryDirectory() as tmp:
            for rate in ('30', '59/2', '31', '151/5', '297/10', '3001/100'):
                with self.subTest(rate=rate):
                    video = Path(tmp) / 'cadence.mp4'
                    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'lavfi',
                                    '-i', f'color=white:s=32x32:r={rate}:d=6.743',
                                    '-vf', 'fade=t=in:st=0:d=3.883', '-c:v', 'libx264',
                                    '-pix_fmt', 'yuv420p', str(video)], check=True)
                    if rate == '30':
                        self.assertEqual(len(decode_export(video, samples)), 203)
                    else:
                        with self.assertRaisesRegex(ValueError, 'invalid timestamps'):
                            decode_export(video, samples)

if __name__=='__main__': unittest.main()
