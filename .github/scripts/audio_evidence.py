"""Recompute sink and MP4 amplitudes independently using FFmpeg, with no Android dependencies."""
import array
import json
import math
import subprocess
import sys

AUDIO_IDS = {'keyframe/Volume/linear', 'keyframe/Volume/easing',
             'keyframe/Volume/trim-seek-resume', 'scenario/audio-volume'}
CENTERS = [220, 875, 1300, 1725, 2340]


def check(condition, reason):
    if not condition:
        raise ValueError('Audio evidence: ' + reason)


def decode(path):
    # Select the first channel explicitly to avoid stereo-to-mono normalization.
    return subprocess.check_output([
        'ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-i', str(path), '-map', '0:a:0',
        '-af', 'pan=mono|c0=c0', '-ar', '48000', '-t', '3.2', '-f', 's16le', '-'], timeout=30)


def decode_stereo(path):
    """Preserve native channel layout; do not synthesize a second mono channel."""
    count = int(subprocess.check_output([
        'ffprobe', '-v', 'error', '-select_streams', 'a:0', '-show_entries',
        'stream=channels', '-of', 'csv=p=0', str(path)], timeout=30).strip())
    check(count in (1, 2), 'unexpected export channel count')
    if count == 1:
        return None
    return subprocess.check_output([
        'ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-i', str(path), '-map', '0:a:0',
        '-ar', '48000', '-t', '3.2', '-f', 's16le', '-'], timeout=30)


def rms(data, center, width=75, rate=48000, channels=1, channel=None):
    lo, hi = ((center + delta) * rate // 1000 for delta in (-width, width))
    check(0 <= lo < hi <= len(data) // (2 * channels), 'missing PCM window')
    samples = array.array('h', data[2 * channels * lo:2 * channels * hi])
    if sys.byteorder != 'little':
        samples.byteswap()
    if channel is not None:
        check(0 <= channel < channels, 'invalid PCM channel')
        samples = samples[channel::channels]
    return math.sqrt(sum(v * v for v in samples) / len(samples)) / 32768


def verify(folder, row):
    """folder is the directory containing this Android case.json. Return only after every check."""
    case = row['id']
    check(case in AUDIO_IDS, 'unexpected volume case')
    trace = json.loads((folder / 'transport.json').read_text())
    transport = trace['transport']
    if case == 'keyframe/Volume/trim-seek-resume':
        seek, *transport = transport
        check(950 <= seek['paused_at_ms'] < 2600 and seek['seek_ms'] == 0, 'missing pause and seek')
    check(len(transport) == 3, 'expected three playback markers')
    check(all(start <= marker['playing_at_ms'] < start + 600
              for start, marker in zip([100, 1050, 2200], transport)), 'wrong transport windows')
    check(all(a['observed_at_elapsed_ms'] < b['observed_at_elapsed_ms']
              for a, b in zip(transport, transport[1:])), 'playback clock did not advance')
    rate, channels = trace['sample_rate'], trace['channels']
    check(trace['format'] == 's16le' and rate in (44100, 48000) and channels in (1, 2),
          'unexpected PCM format')
    sink = (folder / 'playing.s16le').read_bytes()
    check(0 <= transport[0]['captured_bytes'] <= transport[1]['captured_bytes'] <=
          transport[2]['captured_bytes'] <= len(sink) and
          transport[0]['captured_bytes'] < transport[2]['captured_bytes'], 'sink stalled')
    check(abs(len(sink) * 500 / (rate * channels) - 2600) <= 125, 'sink duration mismatch')
    reference = rms(decode(folder / 'sine.mp4'), 1500, 900)
    check(.078 < reference < .099, 'unexpected source signal')
    stereo = {'Play': sink if channels == 2 else None,
              'ICE Lite': decode_stereo(folder / 'ice.mp4'),
              'Media3': decode_stereo(folder / 'media3.mp4')}
    for engine, data, hz, count in [('Play', sink, rate, channels),
                                    ('ICE Lite', decode(folder / 'ice.mp4'), 48000, 1),
                                    ('Media3', decode(folder / 'media3.mp4'), 48000, 1)]:
        check(len(data) % (2 * count) == 0 and abs(len(data) * 500 / (hz * count) - 2600) <= 125,
              engine + ' audio duration or frame alignment mismatch')
        phase = row['playback' if engine == 'Play' else 'export']
        samples = [s for s in phase['samples'] if s['engine'] == engine]
        check([s['time_ms'] for s in samples] == CENTERS, engine + ' missing samples')
        for ms, sample in zip(CENTERS, samples):
            u = min(1, max(0, (ms - 450) / 1700))
            if case == 'keyframe/Volume/easing':
                u *= u
            if case == 'scenario/audio-volume':
                u = 1 - u
            limit = .025 if u == 0 else .075
            gain = rms(data, ms, rate=hz, channels=count) / reference
            check(sample['expected'] == u and sample['tolerance'] == limit and
                  sample['half_window_ms'] == 75 and abs(sample['actual'] - u) <= limit
                  and abs(gain - u) <= limit and abs(sample['actual'] - gain) <= limit,
                  f'{case} {engine} at {ms} ms expected gain {u:.4f}, remeasured {gain:.4f}')
            # The single-tone fixture must follow the gain curve in each channel.
            # Retain the aggregate/first-channel comparisons above, which can
            # hide silent or overdriven channels.
            pair = stereo[engine]
            if pair is not None:
                check(len(pair) % 4 == 0 and abs(len(pair) * 250 / hz - 2600) <= 125,
                      engine + ' stereo duration or frame alignment mismatch')
                for channel in range(2):
                    measured = rms(pair, ms, rate=hz, channels=2, channel=channel) / reference
                    check(abs(measured - u) <= limit,
                          f'{case} {engine} channel {channel} at {ms} ms '
                          f'expected gain {u:.4f}, remeasured {measured:.4f}')
