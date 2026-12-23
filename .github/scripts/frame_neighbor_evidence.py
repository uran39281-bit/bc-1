"""Offline failure triage only: never use neighboring scores to accept a case."""
import json
import math
import subprocess
import sys
from pathlib import Path

W, H = 160, 90
SIZE = W * H * 3


def decode(path):
    raw = subprocess.check_output([
        'ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-threads', '1', '-i', str(path),
        '-map', '0:v:0', '-filter_threads', '1', '-vf', 'scale=160:90:flags=bilinear,format=rgb24',
        '-fps_mode', 'passthrough', '-f', 'rawvideo', '-'], timeout=60)
    if not raw or len(raw) % SIZE:
        raise ValueError('Incomplete decoded frames')
    return [raw[i:i+SIZE] for i in range(0, len(raw), SIZE)]


def timestamps(path):
    info = json.loads(subprocess.check_output([
        'ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries',
        'frame=best_effort_timestamp_time', '-of', 'json', str(path)], timeout=60))
    pts = [round(float(f['best_effort_timestamp_time']) * 1e6) for f in info['frames']]
    if not pts or any(b <= a for a, b in zip(pts, pts[1:])):
        raise ValueError('Non-increasing frame timestamps')
    return pts


def blocks(frame):
    if len(frame) != SIZE:
        raise ValueError('Wrong RGB grid')
    return [(frame[i+k]+frame[i+k+3]+frame[i+k+W*3]+frame[i+k+W*3+3])/4
            for y in range(2,H-2,2) for x in range(2,W-2,2)
            for i in [(y*W+x)*3] for k in range(3)]


def rms(a,b):
    return math.sqrt(sum((x-y)**2 for x,y in zip(a,b))/len(a))


def analyze(folder):
    proxy = folder / 'diagnostic-playback-proxy.mp4'
    frames = decode(proxy)
    pts = timestamps(proxy)
    if len(frames) != len(pts):
        raise ValueError('Frame/PTS count mismatch')
    rows = json.loads((folder/'diagnostic-pixel-metrics.json').read_text())['samples']
    report = []
    for row in rows:
        i, index = row['index'], row['frame_index']
        if not isinstance(i,int) or i not in range(3) or not isinstance(index,int) or not 0 <= index < len(pts):
            raise ValueError('Invalid sample index')
        if abs(pts[index]-row['frame_time_us']) > 1000:
            raise ValueError('Receipt does not match encoded PTS')
        actual = decode(folder/f'play-{i}.png')
        if len(actual) != 1:
            raise ValueError('Expected one captured frame')
        a = blocks(actual[0])
        report.append({'sample':i, 'receipt_frame':index, 'receipt_us':pts[index],
                       'before_ms':row['before_ms'], 'after_ms':row['after_ms'],
                       'neighbors':[{'offset':j-index,'pts_us':pts[j],'rms':round(rms(a,blocks(frames[j])),3)}
                                    for j in range(max(0,index-3),min(len(pts),index+4))]})
    return {'diagnostic_only':True,'samples':report}


if __name__ == '__main__':
    print(json.dumps(analyze(Path(sys.argv[1])), indent=2))
