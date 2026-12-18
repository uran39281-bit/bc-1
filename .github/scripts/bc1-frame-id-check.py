#!/usr/bin/env python3
"""Independent host check of every encoded diagnostic frame, not Android's receipt."""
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


def verify(path):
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
             if (actual := decode_id(raw[i * SIZE:(i + 1) * SIZE])) != i]
    if wrong:
        raise ValueError(f'{len(wrong)}/{COUNT} incorrect source frame IDs, first: {wrong[:8]}')
    print(f'{path.name}: {COUNT}/{COUNT} exact decoded frame IDs and timestamps')


if __name__ == '__main__':
    folder = Path(sys.argv[1])
    failed = False
    for name in ('diagnostic-playback-proxy.mp4', 'export.mp4'):
        try:
            verify(folder / name)
        except (ValueError, KeyError, OSError, subprocess.SubprocessError) as error:
            print(f'{name}: {error}', file=sys.stderr)
            failed = True
    sys.exit(int(failed))
