"""Bind the Android HDR source to a ten-bit PQ fixture in the signed test APK."""
import json
from pathlib import Path
import subprocess
import zipfile

APK = Path('BC-1/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk')
PROFILES = {
    'SELECTED': ('hdr-opacity.mp4', 'video/hevc', 'hevc', 'Main 10'),
    'UNSUPPORTED_ON_TARGET': ('hdr-opacity-av1.mp4', 'video/av01', 'av1', 'Main'),
}


def verify(folder, row, apk=APK):
    asset, mime, codec, profile = PROFILES[row['hevc_main10']]
    if (asset != row['input_asset'] or mime != row['input_mime']
            or not row['supported_decoder'].strip()):
        raise ValueError('Inconsistent HDR decoder or fixture record')
    source = folder / 'hdr-opacity.mp4'
    with zipfile.ZipFile(apk) as archive:
        if archive.read('assets/' + asset) != source.read_bytes():
            raise ValueError('HDR source differs from signed instrumentation asset')
    info = json.loads(subprocess.check_output([
        'ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_streams', '-of', 'json', str(source)
    ], timeout=30))['streams'][0]
    expected = dict(codec_name=codec, profile=profile, pix_fmt='yuv420p10le',
                    color_transfer='smpte2084', color_primaries='bt2020', color_space='bt2020nc',
                    color_range='tv', nb_frames='135', width=320, height=180)
    if any(info.get(key) != value for key, value in expected.items()):
        raise ValueError('Expected a 10-bit 135-frame BT.2020 PQ input')
    for target, s in zip((250, 1850, 3450), row['playback']['samples']):
        a, b = s['before_ms'], s['after_ms']
        if not (target <= a <= b <= target+500 and s['time_ms'] == (a+b)//2
                and s['file'] == f'play-{target}.png'):
            raise ValueError('Invalid HDR Play capture bracket')
    if [s['time_ms'] for s in row['export']['samples']] != [250, 1850, 3450]:
        raise ValueError('Missing HDR export probes')
