"""Independent, channel-preserving checks for two-source foreground exports."""
import array
import json
import math
import subprocess
import sys


def require(condition, message):
    if not condition:
        raise ValueError(message)


def command(*args):
    return subprocess.check_output(args, timeout=90)


def verify(path):
    command('ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-i', path, '-f', 'null', '-')
    info = json.loads(command('ffprobe', '-v', 'error', '-show_streams', '-show_format', '-of', 'json', path))
    video = next(s for s in info['streams'] if s['codec_type'] == 'video')
    audio = next(s for s in info['streams'] if s['codec_type'] == 'audio')
    require((video['codec_name'], video['width'], video['height']) == ('h264', 1920, 1080), 'wrong video format')
    require(audio['codec_name'] == 'aac' and 1 <= audio['channels'] <= 2, 'wrong audio format')
    require(abs(float(info['format']['duration']) - 3.5) < .15, 'wrong duration')
    require(abs(float(video['duration']) - float(audio['duration'])) < .15, 'A/V duration mismatch')
    for at, channel, hz in [('0.5', 0, 440), ('2.8', 2, 660)]:
        rgb = command('ffmpeg', '-nostdin', '-v', 'error', '-ss', at, '-i', path, '-frames:v', '1',
                      '-vf', 'crop=32:32,scale=1:1', '-pix_fmt', 'rgb24', '-f', 'rawvideo', '-')
        require(len(rgb) == 3 and rgb[channel] > 200 and rgb[2-channel] < 40, 'wrong endpoint at ' + at)
        for ch in range(audio['channels']):
            # Explicit channel selection avoids FFmpeg's stereo-to-mono gain matrix.
            pcm = array.array('h', command('ffmpeg', '-nostdin', '-v', 'error', '-ss', at, '-i', path,
                              '-t', '0.25', '-vn', '-af', f'pan=mono|c0=c{ch}', '-ar', '48000', '-f', 's16le', '-'))
            if sys.byteorder != 'little':
                pcm.byteswap()
            require(len(pcm) == 12000, 'short audio window at ' + at)
            rms = math.sqrt(sum(x*x for x in pcm) / len(pcm)) / 32768
            # Each synthetic source has measured single-channel RMS about 0.0615.
            require(.050 < rms < .075, f'wrong endpoint amplitude at {at}, channel {ch}: {rms}')
            def tone(f):
                angle = 2 * math.pi * f / 48000
                real = sum(x * math.cos(i * angle) for i, x in enumerate(pcm))
                imag = sum(x * math.sin(i * angle) for i, x in enumerate(pcm))
                return 2 * math.hypot(real, imag) / len(pcm) / 32768
            require(tone(hz) > .065 and tone(1100-hz) < .015, 'wrong source audio at ' + at)
            print(f'{path}: {at}s channel {ch}, RMS={rms:.5f}, {hz}Hz verified')


if __name__ == '__main__':
    require(len(sys.argv) > 1, 'missing exports')
    for filename in sys.argv[1:]:
        verify(filename)
