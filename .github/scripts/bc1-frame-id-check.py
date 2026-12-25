#!/usr/bin/env python3
"""Independent host check of encoded diagnostic frames and saved Play captures."""
import json
from pathlib import Path
import subprocess
import sys

W, H, COUNT = 160, 90, 120
SIZE = W * H * 3


def decode_id(raw):
    if len(raw) != SIZE:
        raise ValueError('Wrong frame byte count')
    means = []
    for cell in range(16):
        x0, x1 = (4 * cell + 1) * W // 64, (4 * cell + 3) * W // 64
        total = sum(sum(raw[(y * W + x0) * 3:(y * W + x1) * 3])
                    for y in range(H // 4, 3 * H // 4))
        means.append(total / ((x1 - x0) * (3 * H // 4 - H // 4) * 3))
    value = 0
    for bit in range(8):
        a, b = means[bit], means[bit + 8]
        if a >= 150 and b <= 100:
            value |= 1 << bit
        elif not (a <= 100 and b >= 150):
            raise ValueError(f'Unreadable counter bit {bit}: {a:.1f}/{b:.1f}')
    if value >= COUNT:
        raise ValueError(f'Counter outside fixture: {value}')
    return value


def verify(path, rate_percent=100):
    info = json.loads(subprocess.check_output(['ffprobe', '-v', 'error', '-select_streams', 'v:0',
        '-show_entries', 'frame=best_effort_timestamp_time', '-of', 'json', str(path)], timeout=60))
    times = [round(float(f['best_effort_timestamp_time']) * 1_000_000) for f in info['frames']]
    if len(times) != COUNT or any(abs(t - i * 1_000_000 / 30) > 1 for i, t in enumerate(times)):
        raise ValueError('Incorrect encoded 30 fps timeline')
    raw = subprocess.check_output(['ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-threads', '1',
        '-i', str(path), '-map', '0:v:0', '-filter_threads', '1', '-vf', f'scale={W}:{H},format=rgb24',
        '-fps_mode', 'passthrough', '-f', 'rawvideo', '-'], timeout=60)
    if len(raw) != COUNT * SIZE:
        raise ValueError('Incomplete decoded diagnostic frames')
    wrong = [(i, actual) for i in range(COUNT)
             if (actual := decode_id(raw[i * SIZE:(i + 1) * SIZE])) != i * rate_percent // 100]
    if wrong:
        raise ValueError(f'{len(wrong)}/{COUNT} incorrect source frame IDs, first: {wrong[:8]}')
    print(f'{path.name}: {COUNT}/{COUNT} exact decoded frame IDs and timestamps')


def verify_captures(folder, rate_percent=100):
    # The video files alone do not prove which frame was visible during Play.
    # Decode the saved SurfaceView and compositor images independently; never
    # search adjacent frames for the best match or equate their capture times.
    report = json.loads((folder / 'frame-identity.json').read_text())
    if report.get('status') != 'PASS':
        raise ValueError('Android frame identity probe did not pass')
    if report.get('rate_percent', 100) != rate_percent:
        raise ValueError('Wrong frame identity playback rate')
    rows = report['samples']
    if not isinstance(rows, list) or len(rows) != 3:
        raise ValueError('Expected all three Play samples')
    for i, (row, start, limit) in enumerate(zip(rows, (300, 1500, 3120), (880, 2060, 3820))):
        keys = ('sample', 'receipt_us', 'released_us', 'receipt_index', 'before_ms', 'after_ms',
                'play_index', 'screen_index', 'proxy_index', 'export_index')
        if any(type(row.get(k)) is not int for k in keys) or row['sample'] != i:
            raise ValueError('Invalid or out-of-order Play sample')
        pts, before, after = row['receipt_us'], row['before_ms'], row['after_ms']
        expected = (pts * 30 + 500_000) // 1_000_000
        released = row['released_us']
        released_index = (released * 30 + 500_000) // 1_000_000
        if not (start <= before <= after <= limit and start * 1000 <= pts <= limit * 1000
                and abs(pts - before * 1000) <= 100_000 and 0 <= expected < COUNT
                and abs(pts * 30 - expected * 1_000_000) <= 30
                and start * 1000 <= released <= limit * 1000
                and abs(released - before * 1000) <= 100_000
                and 0 <= released_index < COUNT
                and abs(released * 30 - released_index * 1_000_000) <= 30
                and row['receipt_index'] == expected):
            raise ValueError(f'Sample {i}: invalid presentation receipt or clock window')
        for kind in ('play', 'screen', 'proxy', 'export'):
            path = folder / f'{kind}-{i}.png'
            raw = subprocess.check_output(['ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-threads', '1',
                '-i', str(path), '-map', '0:v:0', '-filter_threads', '1',
                '-vf', f'scale={W}:{H},format=rgb24', '-fps_mode', 'passthrough',
                '-f', 'rawvideo', '-'], timeout=30)
            actual = decode_id(raw)
            if actual != row[kind + '_index'] or (kind != 'screen' and actual != expected * rate_percent // 100):
                raise ValueError(f'Sample {i}: {kind} pixels identify frame {actual}, '
                                 f'reported {row[kind + "_index"]}, receipt {expected}')
    print('Play evidence: 3/3 samples independently decoded, including compositor images')


if __name__ == '__main__':
    folder = Path(sys.argv[1])
    rate = int(sys.argv[2]) if len(sys.argv) > 2 else 100
    if rate not in (100, 99):
        raise SystemExit('Expected diagnostic rate 100 or 99')
    failed = False
    for name in ('diagnostic-playback-proxy.mp4', 'export.mp4'):
        try:
            verify(folder / name, rate)
        except (ValueError, KeyError, OSError, subprocess.SubprocessError) as error:
            print(f'{name}: {error}', file=sys.stderr)
            failed = True
    try:
        verify_captures(folder, rate)
    except (ValueError, KeyError, TypeError, OSError, subprocess.SubprocessError) as error:
        print(f'Play captures: {error}', file=sys.stderr)
        failed = True
    sys.exit(int(failed))
