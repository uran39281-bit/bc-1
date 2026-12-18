"""Independently remeasure the reported opacity regression, never other cases."""
import hashlib
import json
import math
from pathlib import Path
import re
import subprocess

TEST = 'com.blackice.bc1.PreviewScrubTest'
METHOD = 'playButtonShowsAnimatedOpacityOnImage'
CASE = 'scenario/opacity-0-to-100-3883ms'


def check(condition, message):
    if not condition:
        raise ValueError('Opacity evidence: ' + message)


def pixel(path, x, y, ms=None):
    args = ['ffmpeg', '-v', 'error']
    if ms is not None:
        args += ['-ss', str(ms / 1000)]
    args += ['-i', str(path), '-vf', f'format=rgb24,crop=1:1:{x}:{y}',
             '-frames:v', '1', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-']
    raw = subprocess.check_output(args, timeout=30)
    check(len(raw) == 3, 'expected one decoded RGB pixel')
    return raw[0]


def evidence(path):
    check(path.is_file() and path.stat().st_size > 0, 'missing ' + path.name)
    return {'path': path.name, 'sha256': hashlib.sha256(path.read_bytes()).hexdigest()}


def expected(ms):
    return 255 * min(1, ms / 3883)


def verify(folder, provenance):
    shard = folder / 'device/BC-1-GPU-test-reports-workspace'
    qa = shard / 'qa'
    receipt = qa / 'opacity-3883-measurements.json'
    installed = json.loads((shard / 'installed-apk-check.json').read_text())
    sha = provenance['files']['application']['sha256']
    check(installed.get('result') == 'PASS' and installed.get('package') == provenance['package']
          and installed.get('installed_apk_sha256') == installed.get('input_apk_sha256') == sha,
          'installed APK does not match provenance')
    log = (shard / 'instrumentation.txt').read_text()
    statuses = []
    for block, status in re.findall(r'(.*?)INSTRUMENTATION_STATUS_CODE:\s*(-?\d+)', log, re.S):
        if ('class=' + TEST in block and 'test=' + METHOD in block):
            statuses.append(int(status))
    check(statuses == [1, 0], 'expected exactly one successful instrumentation execution')
    report = json.loads(receipt.read_text())
    check(report.get('scenario') == CASE.split('/')[-1] and
          report.get('export_backend') == 'ICE Lite production exporter' and
          report.get('export_file') == 'opacity-3883-ice-export.mp4', 'wrong scenario or backend')
    playback, export = report['playback'], report['export']
    check(len(playback) == len(export) == 3, 'missing timed samples')
    play_samples, play_files, export_samples = [], [], []
    for sample, (name, low, high) in zip(playback, [('early', 100, 700), ('middle', 1600, 2350), ('late', 4200, 5500)]):
        ms, before, after = (sample[k] for k in ('time_ms', 'before_ms', 'after_ms'))
        check(all(type(v) is int for v in (ms, before, after)) and low <= before <= after <= high
              and ms == (before + after) // 2, 'invalid playback timestamp')
        x, y = sample['x'], sample['y']
        check(type(x) is int and type(y) is int and x >= 0 and y >= 0, 'invalid screenshot coordinates')
        filename = f'opacity-3883-play-{name}.png'
        check(sample['file'] == filename, 'wrong screenshot')
        path = qa / filename
        play_files.append(evidence(path))
        actual = pixel(path, x, y)
        check(actual == sample['actual'] and abs(actual - expected(ms)) <= 38, 'playback pixel mismatch')
        play_samples.append(dict(time_ms=ms, expected=expected(ms), actual=actual, tolerance=38))
    early, middle, late = [s['actual'] for s in play_samples]
    check(early < 65 and 65 < middle < 185 and late > 215 and early < middle and late > middle + 40,
          'displayed fade is not increasing')
    video = qa / report['export_file']
    export_files = [evidence(video)]
    duration = float(subprocess.check_output(['ffprobe', '-v', 'error', '-show_entries', 'format=duration',
                                             '-of', 'default=noprint_wrappers=1:nokey=1', str(video)],
                                            text=True, timeout=30)) * 1000
    check(math.isfinite(duration) and abs(duration - 6743) < 150, 'wrong export duration')
    for sample, ms in zip(export, [200, 1942, 4500]):
        check(sample['time_ms'] == ms and abs(sample['actual'] - expected(ms)) <= 22,
              'invalid Android decoded sample')
        actual = pixel(video, 'floor(iw/2)', 'floor(ih/2)', ms)
        check(abs(actual - expected(ms)) <= 22, 'independent export pixel mismatch')
        export_samples.append(dict(time_ms=ms, expected=expected(ms), actual=actual, tolerance=22))
    check(export_samples[0]['actual'] < export_samples[1]['actual'] < export_samples[2]['actual'],
          'decoded fade is not increasing')
    def phase(method, samples, files):
        return dict(method=method, test_id=TEST + '#' + METHOD, metric='red-channel brightness',
                    samples=samples, evidence=files)
    return dict(source_commit=provenance['source_commit'], apk_sha256=sha, cases=[dict(
        id=CASE, status='PASS', playback=phase('running-surface-or-audio-capture', play_samples, play_files + [evidence(receipt)]),
        export=phase('decoded-export', export_samples, export_files + [evidence(receipt)]))])
