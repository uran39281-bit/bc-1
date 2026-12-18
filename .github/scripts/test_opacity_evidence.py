import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from opacity_evidence import verify, expected, TEST, METHOD

class OpacityTest(unittest.TestCase):
    def test_valid_and_tampered_receipts(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder=Path(tmp); shard=folder/'device/BC-1-GPU-test-reports-workspace'; qa=shard/'qa'; qa.mkdir(parents=True)
            prov={'source_commit':'a'*40,'package':'preview','files':{'application':{'sha256':'b'*64}}}
            installed={'result':'PASS','package':'preview','installed_apk_sha256':'b'*64,'input_apk_sha256':'b'*64}
            (shard/'installed-apk-check.json').write_text(json.dumps(installed))
            log=''.join(f'INSTRUMENTATION_STATUS: class={TEST}\nINSTRUMENTATION_STATUS: test={METHOD}\nINSTRUMENTATION_STATUS_CODE: {i}\n' for i in (1,0))
            (shard/'instrumentation.txt').write_text(log)
            samples=[]
            for name,ms in [('early',200),('middle',1942),('late',4500)]:
                v=round(expected(ms)); f=f'opacity-3883-play-{name}.png'
                subprocess.run(['ffmpeg','-v','error','-y','-f','lavfi','-i',f'color=c=0x{v:02x}{v:02x}{v:02x}:s=32x32','-frames:v','1','-threads','1',str(qa/f)],check=True)
                from opacity_evidence import pixel
                samples.append(dict(time_ms=ms,before_ms=ms-10,after_ms=ms+10,x=10,y=10,file=f,actual=pixel(qa/f,10,10)))
            video=qa/'opacity-3883-ice-export.mp4'
            subprocess.run(['ffmpeg','-v','error','-y','-f','lavfi','-i','color=white:s=32x32:r=30:d=6.743','-vf','fade=t=in:st=0:d=3.883','-c:v','libx264','-pix_fmt','yuv420p',str(video)],check=True)
            receipt=dict(scenario='opacity-0-to-100-3883ms',export_backend='ICE Lite production exporter',export_file=video.name,playback=samples,export=[dict(time_ms=ms,actual=round(expected(ms))) for ms in [200,1942,4500]])
            p=qa/'opacity-3883-measurements.json';p.write_text(json.dumps(receipt))
            self.assertEqual(verify(folder,prov)['cases'][0]['status'],'PASS')
            samples[1]['actual']+=1;p.write_text(json.dumps(receipt))
            with self.assertRaisesRegex(ValueError,'playback pixel mismatch'): verify(folder,prov)
            samples[1]['actual']-=1;p.write_text(json.dumps(receipt))
            installed['installed_apk_sha256']='c'*64;(shard/'installed-apk-check.json').write_text(json.dumps(installed))
            with self.assertRaisesRegex(ValueError,'installed APK'): verify(folder,prov)
            installed['installed_apk_sha256']='b'*64;(shard/'installed-apk-check.json').write_text(json.dumps(installed))
            (shard/'instrumentation.txt').write_text(log.replace('CODE: 0','CODE: -2'))
            with self.assertRaisesRegex(ValueError,'successful instrumentation'): verify(folder,prov)
            (shard/'instrumentation.txt').write_text(log)
            subprocess.run(['ffmpeg','-v','error','-y','-f','lavfi','-i','color=white:s=32x32:r=30:d=6.743','-c:v','libx264','-pix_fmt','yuv420p',str(video)],check=True)
            with self.assertRaisesRegex(ValueError,'export pixel mismatch'): verify(folder,prov)

if __name__=='__main__': unittest.main()
