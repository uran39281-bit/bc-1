"""Create a four-second, 30 fps diagnostic clip with independent frame IDs."""
import subprocess
import sys
from pathlib import Path

W, H, COUNT = 320, 180, 120


def frame(index):
    if not 0 <= index < COUNT:
        raise ValueError('frame index out of range')
    bits = [(index >> bit) & 1 for bit in range(8)]
    values = bits + [1 - bit for bit in bits]
    return b''.join(bytes([232 if bit else 24]) * (W // 16 * 3) for bit in values) * H


def create(path):
    subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-y', '-f', 'rawvideo',
                    '-pixel_format', 'rgb24', '-video_size', f'{W}x{H}', '-framerate', '30',
                    '-i', '-', '-an', '-c:v', 'libx264', '-pix_fmt', 'yuv420p',
                    '-g', '15', '-bf', '2', '-crf', '16', str(path)],
                   input=b''.join(frame(i) for i in range(COUNT)), check=True, timeout=60)


if __name__ == '__main__':
    create(Path(sys.argv[1]))
