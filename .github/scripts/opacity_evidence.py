"""Independently remeasure the reported opacity regression, never other cases."""
import hashlib
import json
import math
import re
import struct
import subprocess

TEST = 'com.blackice.bc1.PreviewScrubTest'
METHOD = 'playButtonShowsAnimatedOpacityOnImage'
CASE = 'scenario/opacity-0-to-100-3883ms'


def check(condition, message):
    if not condition:
        raise ValueError('Opacity evidence: ' + message)


def decode(path, x, y):
    # Convert before cropping so subsampled chroma does not shift odd pixel coordinates.
    return subprocess.check_output([
        'ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-i', str(path), '-map', '0:v:0',
        '-vf', f'format=rgb24,crop=1:1:{x}:{y}', '-fps_mode', 'passthrough',
        '-pix_fmt', 'rgb24', '-f', 'rawvideo', '-'], timeout=60)


def pixel(path, x, y):
    # FFmpeg silently clamps coordinates outside a screenshot, so check them first.
    with path.open('rb') as image:
        header = image.read(24)
    check(header[:8] == bytes.fromhex('89504e470d0a1a0a') and header[12:16] == b'IHDR',
          'invalid screenshot header')
    width, height = struct.unpack('>II', header[16:24])
    check(0 <= x < width and 0 <= y < height, 'sample is outside screenshot')
    raw = decode(path, x, y)
    check(len(raw) == 3, 'expected one decoded RGB pixel')
    return raw[0]


def evidence(path):
    check(path.is_file() and path.stat().st_size > 0, 'missing ' + path.name)
    return {'path': path.name, 'sha256': hashlib.sha256(path.read_bytes()).hexdigest()}


def expected(ms):
    return 255 * min(1, ms / 3883)


def check_record(sample, ms, tolerance):
    check(type(sample['time_ms']) is int and sample['time_ms'] == ms and
          type(sample['actual']) is int and 0 <= sample['actual'] <= 255 and
          math.isclose(sample['expected'], expected(ms), abs_tol=1e-6) and
          sample['tolerance'] == tolerance and abs(sample['actual'] - expected(ms)) <= tolerance,
          f'invalid Android measurement at {ms} ms')


def decode_export(video, samples):
    # Inspect every presentation timestamp, including the hold after the last key.
    # Three isolated probes would miss an intermittent flash or a frozen interval.
    probe = json.loads(subprocess.check_output([
        'ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries',
        'frame=best_effort_timestamp_time:stream=width,height,duration', '-of', 'json', str(video)
    ], timeout=60))
    stream, = probe['streams']
    times = [float(f['best_effort_timestamp_time']) * 1000 for f in probe['frames']]
    # FrameClock.frameCount uses ceil(duration * fps / 1000); every frame is
    # anchored to zero on its exact 30 fps grid. Allow 1 us for container rounding.
    count = (6743 * 30 + 999) // 1000
    check(abs(1000 * float(stream['duration']) - 6743) < 150 and len(times) == count and
          all(abs(ms * 1000 - i * 1_000_000 / 30) <= 1.001 for i, ms in enumerate(times)),
          'missing or invalid timestamps in 30 fps opacity export')
    rgb = decode(video, stream['width'] // 2, stream['height'] // 2)
    check(len(rgb) == 3 * len(times), 'decoded frame count differs from presentation timestamps')
    frames = []
    for ms, red in zip(times, rgb[0::3]):
        check(abs(red - expected(ms)) <= 22, f'independent export pixel mismatch at {ms} ms')
        frames.append(dict(time_ms=ms, expected=expected(ms), actual=red, tolerance=22))
    near = []
    for sample, ms in zip(samples, (200, 1942, 4500)):
        check_record(sample, ms, 22)
        frame = min(frames, key=lambda f: abs(f['time_ms'] - ms))
        check(abs(frame['actual'] - sample['actual']) <= 22, 'Android and FFmpeg measurements differ')
        near.append(frame['actual'])
    check(near[0] < near[1] < near[2], 'decoded fade is not increasing')
    return frames


def verify(folder, provenance):
    shard = folder / 'device/BC-1-GPU-test-reports-workspace'
    qa = shard / 'qa'
    receipt = qa / 'opacity-3883-measurements.json'
    check(json.loads((shard / 'installed-apk-provenance.json').read_text()) == provenance,
          'workspace and build provenance differ')
    installed = json.loads((shard / 'installed-apk-check.json').read_text())
    sha = provenance['files']['application']['sha256']
    check(installed.get('result') == 'PASS' and installed.get('package') == provenance['package']
          and installed.get('installed_apk_sha256') == installed.get('input_apk_sha256') == sha,
          'installed APK does not match provenance')
    log = (shard / 'instrumentation.txt').read_text()
    fields, statuses = {}, []
    for line in log.splitlines():
        if line.startswith('INSTRUMENTATION_STATUS: '):
            key, _, value = line.removeprefix('INSTRUMENTATION_STATUS: ').partition('=')
            fields[key] = value
        if line.startswith('INSTRUMENTATION_STATUS_CODE: '):
            if fields.get('class') == TEST and fields.get('test') == METHOD:
                statuses.append(int(line.split(': ')[1]))
            fields = {}
    check(statuses == [1, 0] and re.search(r'^OK \(\d+ tests?\)$', log, re.M),
          'expected exactly one successful instrumentation execution in a passing shard')
    report = json.loads(receipt.read_text())
    check(report.get('scenario') == CASE.split('/')[-1] and
          report.get('export_backend') == 'ICE Lite production exporter' and
          report.get('export_file') == 'opacity-3883-ice-export.mp4', 'wrong scenario or backend')
    playback, export = report['playback'], report['export']
    check(len(playback) == len(export) == 3, 'missing timed samples')
    play_samples, play_files = [], []
    for sample, (name, low, high) in zip(playback, [('early', 100, 700), ('middle', 1600, 2350), ('late', 4200, 5500)]):
        ms, before, after = (sample[k] for k in ('time_ms', 'before_ms', 'after_ms'))
        check(all(type(v) is int for v in (ms, before, after)) and low <= before <= after <= high
              and ms == (before + after) // 2, 'invalid playback timestamp')
        check_record(sample, ms, 38)
        x, y = sample['x'], sample['y']
        check(type(x) is int and type(y) is int and x >= 0 and y >= 0, 'invalid screenshot coordinates')
        check((x, y) == (playback[0]['x'], playback[0]['y']), 'playback sample moved')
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
    export_samples = decode_export(video, export)

    def phase(method, samples, files):
        return dict(method=method, test_id=TEST + '#' + METHOD, metric='red-channel brightness',
                    samples=samples, evidence=files)
    return dict(source_commit=provenance['source_commit'], apk_sha256=sha, cases=[dict(
        id=CASE, status='PASS', playback=phase('running-surface-or-audio-capture', play_samples, play_files + [evidence(receipt)]),
        export=phase('decoded-export', export_samples, export_files + [evidence(receipt)]))])
