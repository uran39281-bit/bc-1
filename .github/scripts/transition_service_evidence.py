"""Independent, channel-preserving checks for two-source foreground exports."""
import array
import json
import math
import subprocess
import sys
from pathlib import Path


def require(condition, message):
    if not condition:
        raise ValueError(message)


def command(*args):
    return subprocess.check_output(args, timeout=90)


# The fixture overlaps red and blue from 1.5 to 2.0 seconds. Transition 3
# reveals blue radially (aspect-corrected distance); sample well away from
# the moving edge and the upper-left source marker, not just its endpoints.
RADIAL_POINTS = ((.5,.5), (.25,.5), (.75,.5), (.125,.5), (.875,.5), (.5,.1), (.5,.9))
RADIAL_SAMPLES = (('1.65', 'BRRRRRR'), ('1.75', 'BBBRRBB'), ('1.85', 'BBBBBBB'))


def verify_transition_pixels(path, radial, size=(1920, 1080)):
    width, height = size
    samples = RADIAL_SAMPLES if radial else (('1.75', 'MMMMMMM'),)
    for at, expected in samples:
        rgb = command('ffmpeg', '-nostdin', '-v', 'error', '-ss', at, '-i', path,
                      '-frames:v', '1', '-pix_fmt', 'rgb24', '-f', 'rawvideo', '-')
        require(len(rgb) == width * height * 3, 'missing transition frame at ' + at)
        for (x, y), color in zip(RADIAL_POINTS, expected):
            offset = 3 * (int(y * height) * width + int(x * width))
            r, g, b = rgb[offset:offset+3]
            matches = (r > 200 and b < 40 if color == 'R' else
                       b > 200 and r < 40 if color == 'B' else
                       60 < r < 200 and 60 < b < 200)
            require(matches and g < 40, f'wrong transition at {at}, ({x},{y}): {(r,g,b)}, expected {color}')
        print(f'{path}: {at}s transition geometry verified ({expected})')


def verify_overlap_audio(path, channels):
    # Both trimmed source clips play at full gain during the 1.5–2.0s
    # overlap. Keep away from codec/track boundaries, and check every channel.
    # Include both interior overlap edges as well as the original three windows.
    # Run 533 ICE service exports lost the incoming tone until ~1.56s;
    # the original 1.60s first window missed that audio/video timing defect.
    for at in ('1.52', '1.60', '1.70', '1.80', '1.88'):
        for ch in range(channels):
            pcm = array.array('h', command('ffmpeg', '-nostdin', '-v', 'error', '-ss', at, '-i', path,
                              '-t', '0.10', '-vn', '-af', f'pan=mono|c0=c{ch}', '-ar', '48000', '-f', 's16le', '-'))
            if sys.byteorder != 'little':
                pcm.byteswap()
            require(len(pcm) == 4800, f'short overlap audio at {at}, channel {ch}')
            rms = math.sqrt(sum(x*x for x in pcm) / len(pcm)) / 32768
            require(.070 < rms < .105, f'wrong overlap amplitude at {at}, channel {ch}: {rms}')
            for hz in (440, 660):
                angle = 2 * math.pi * hz / 48000
                real = sum(x * math.cos(i * angle) for i, x in enumerate(pcm))
                imag = sum(x * math.sin(i * angle) for i, x in enumerate(pcm))
                amplitude = 2 * math.hypot(real, imag) / len(pcm) / 32768
                require(.065 < amplitude < .105,
                        f'wrong overlap tone {hz}Hz at {at}, channel {ch}: {amplitude}')
            print(f'{path}: {at}s channel {ch}, RMS={rms:.5f}, both source tones verified')


def verify_transition_edges(path, channels):
    # The original endpoints at 0.5s and 2.8s miss an early incoming or
    # lingering outgoing source close to the overlap. Keep a 20ms guard
    # at each transition boundary and the original single-source limits.
    for at, hz in (('1.38', 440), ('2.02', 660)):
        for ch in range(channels):
            pcm = array.array('h', command('ffmpeg', '-nostdin', '-v', 'error', '-ss', at, '-i', path,
                              '-t', '0.10', '-vn', '-af', f'pan=mono|c0=c{ch}', '-ar', '48000', '-f', 's16le', '-'))
            if sys.byteorder != 'little':
                pcm.byteswap()
            require(len(pcm) == 4800, f'short transition edge audio at {at}, channel {ch}')
            def tone(f):
                angle = 2 * math.pi * f / 48000
                real = sum(x * math.cos(i * angle) for i, x in enumerate(pcm))
                imag = sum(x * math.sin(i * angle) for i, x in enumerate(pcm))
                return 2 * math.hypot(real, imag) / len(pcm) / 32768
            require(tone(hz) > .065 and tone(1100-hz) < .015,
                    f'wrong transition edge source at {at}, channel {ch}')
            rms = math.sqrt(sum(x*x for x in pcm) / len(pcm)) / 32768
            require(.050 < rms < .075, f'wrong transition edge amplitude at {at}, channel {ch}: {rms}')
            print(f'{path}: {at}s channel {ch}, RMS={rms:.5f}, only {hz}Hz source verified')


def verify_fade_progress(path, transition_type, size=(320, 180)):
    width, height = size
    # Midpoint-only checks accept a frozen blend or black frame for the whole
    # overlap. Verify both shoulders, away from codec/transition boundaries.
    for at, incoming in (('1.60', False), ('1.90', True)):
        rgb = command('ffmpeg', '-nostdin', '-v', 'error', '-ss', at, '-i', path,
                      '-frames:v', '1', '-pix_fmt', 'rgb24', '-f', 'rawvideo', '-')
        require(len(rgb) == width * height * 3, 'missing fade progress frame at ' + at)
        for x, y in RADIAL_POINTS:
            offset = 3 * (int(y * height) * width + int(x * width))
            r, g, b = rgb[offset:offset+3]
            dominant, other = (b, r) if incoming else (r, b)
            if transition_type == 6:
                matches = dominant > 100 and other < 40
            else:
                matches = dominant - other > 80 and other > 20
            require(matches and g < 40,
                    f'wrong fade progress type {transition_type} at {at}, ({x},{y}): {(r,g,b)}')
        print(f'{path}: {at}s fade progress verified (type {transition_type})')


def verify_spatial_progress(path, transition_type):
    # A valid midpoint alone cannot distinguish an animated spatial transition
    # from the midpoint held throughout the overlap. Sample both shoulders.
    width, height = 320, 180
    counts = []
    for at, incoming in (('1.60', False), ('1.90', True)):
        rgb = command('ffmpeg', '-nostdin', '-v', 'error', '-ss', at, '-i', path,
                      '-frames:v', '1', '-pix_fmt', 'rgb24', '-f', 'rawvideo', '-')
        require(len(rgb) == width * height * 3, 'missing spatial progress frame at ' + at)
        def pixel(x, y):
            offset = 3 * (int(y * height) * width + int(x * width))
            return rgb[offset:offset+3]
        def red(color):
            r, g, b = color
            return r > 200 and g < 40 and b < 40
        def blue(color):
            r, g, b = color
            return b > 200 and r < 40 and g < 40
        if transition_type == 2:
            cells = [pixel((x + .5)/12, (y + .5)/7)
                     for x in range(2, 10) for y in range(1, 6)]
            r, b = sum(map(red, cells)), sum(map(blue, cells))
            require(r + b >= 32, f'wrong dissolve progress colors at {at}: {r} red, {b} blue')
            counts.append(b)
        else:
            # Both interior columns should still be outgoing early and incoming
            # late, regardless of whether the edge moves left or right.
            color = blue if incoming else red
            for x in (.375, .625):
                for y in (.25, .5, .75):
                    require(color(pixel(x, y)),
                            f'wrong spatial progress type {transition_type} at {at}, ({x},{y})')
    if transition_type == 2:
        require(counts[0] <= 20 <= counts[1] and counts[1] - counts[0] >= 8,
                f'wrong dissolve progress: blue counts {counts}')
    print(f'{path}: direct type {transition_type} spatial progress verified')


def verify_direct_pixels(path, transition_type):
    # The same source pair and 500 ms overlap as the foreground test, but
    # the direct Transformer uses the 320x180 canvas and each transition type.
    if transition_type in (0, 3, 5):
        verify_transition_pixels(path, transition_type == 3, (320, 180))
        if transition_type in (0, 5):
            verify_fade_progress(path, transition_type)
        return
    width, height = 320, 180
    rgb = command('ffmpeg', '-nostdin', '-v', 'error', '-ss', '1.75', '-i', path,
                  '-frames:v', '1', '-pix_fmt', 'rgb24', '-f', 'rawvideo', '-')
    require(len(rgb) == width * height * 3, 'missing direct transition midpoint')
    def pixel(x, y):
        offset = 3 * (int(y * height) * width + int(x * width))
        return rgb[offset:offset+3]
    def red(color):
        r, g, b = color
        return r > 200 and g < 40 and b < 40
    def blue(color):
        r, g, b = color
        return b > 200 and r < 40 and g < 40
    if transition_type == 1:
        require(blue(pixel(.125, .5)) and red(pixel(.875, .5)), 'wrong wipe midpoint')
    elif transition_type == 2:
        # GPU float precision can vary at individual pseudo-random cell boundaries.
        # Require a substantial mix of both source colors at interior cell centers.
        cells = [pixel((x + .5)/12, (y + .5)/7) for x in range(2, 10) for y in range(1, 6)]
        require(sum(map(red, cells)) >= 8 and sum(map(blue, cells)) >= 8, 'wrong dissolve midpoint')
    elif transition_type == 4:
        require(red(pixel(.125, .5)) and blue(pixel(.875, .5)), 'wrong slide midpoint')
    elif transition_type == 6:
        require(max(pixel(.5, .5)) < 35, 'wrong dip-to-black midpoint')
        verify_fade_progress(path, transition_type)
    else:
        raise ValueError('unknown direct transition type')
    if transition_type in (1, 2, 4):
        verify_spatial_progress(path, transition_type)
    print(f'{path}: direct type {transition_type} midpoint geometry verified')


def verify_recovery_pixels(path):
    # The recovered service export must animate through the overlap, not
    # merely contain the correct midpoint. Keep the full-resolution samples.
    verify_transition_pixels(path, False)
    verify_fade_progress(path, 0, (1920, 1080))


def verify(path, direct_type=None):
    command('ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-i', path, '-f', 'null', '-')
    info = json.loads(command('ffprobe', '-v', 'error', '-show_streams', '-show_format', '-of', 'json', path))
    video = next(s for s in info['streams'] if s['codec_type'] == 'video')
    audio = next(s for s in info['streams'] if s['codec_type'] == 'audio')
    size = (1920, 1080) if direct_type is None else (320, 180)
    require((video['codec_name'], video['width'], video['height']) == ('h264', *size), 'wrong video format')
    require(audio['codec_name'] == 'aac' and 1 <= audio['channels'] <= 2, 'wrong audio format')
    require(abs(float(info['format']['duration']) - 3.5) < .15, 'wrong duration')
    require(abs(float(video['duration']) - float(audio['duration'])) < .15, 'A/V duration mismatch')
    if direct_type is None:
        if path.rsplit('/', 1)[-1].startswith('transition3-service-'):
            verify_transition_pixels(path, True)
        else:
            verify_recovery_pixels(path)
    else:
        verify_direct_pixels(path, direct_type)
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

    verify_overlap_audio(path, audio['channels'])
    verify_transition_edges(path, audio['channels'])


if __name__ == '__main__':
    require(len(sys.argv) > 1, 'missing exports')
    if sys.argv[1] == '--direct-dir':
        require(len(sys.argv) == 3, 'expected one direct evidence directory')
        folder = Path(sys.argv[2])
        for transition_type in range(7):
            verify(str(folder / f'transition-direct-{transition_type}.mp4'), transition_type)
    else:
        for filename in sys.argv[1:]:
            verify(filename)
