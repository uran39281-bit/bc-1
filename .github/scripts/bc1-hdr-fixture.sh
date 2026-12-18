#!/usr/bin/env bash
set -euo pipefail
target=${1:-BC-1/app/src/androidTest/assets/hdr-opacity.mp4}
mkdir -p "$(dirname "$target")"
# Limited-range 10-bit Y=723 is a 1000-nit neutral gray under SMPTE ST 2084.
# Generate the samples in PQ code space. Never retag an SDR fixture as HDR.
ffmpeg -nostdin -hide_banner -loglevel error -y \
  -f lavfi -i "nullsrc=s=320x180:r=30:d=4.5,format=yuv420p10le,geq=lum=723:cb=512:cr=512" \
  -c:v libx265 -preset ultrafast -profile:v main10 -pix_fmt yuv420p10le \
  -color_range tv -color_primaries bt2020 -colorspace bt2020nc -color_trc smpte2084 \
  -x265-params "pools=none:frame-threads=1:log-level=error:keyint=30:repeat-headers=1:hdr10=1:colorprim=bt2020:transfer=smpte2084:colormatrix=bt2020nc:master-display=G(8500,39850)B(6550,2300)R(35400,14600)WP(15635,16450)L(10000000,1):max-cll=1000,1000" \
  -tag:v hvc1 -movflags +faststart "$target"
python3 - "$target" <<'PY'
import json, struct, subprocess, sys
path = sys.argv[1]
info = json.loads(subprocess.check_output([
    'ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_streams',
    '-of', 'json', path]))['streams'][0]
expected = dict(codec_name='hevc', profile='Main 10', pix_fmt='yuv420p10le',
                color_transfer='smpte2084', color_primaries='bt2020', color_space='bt2020nc',
                color_range='tv', nb_frames='135', width=320, height=180)
for name, value in expected.items():
    if info.get(name) != value:
        raise SystemExit(f"Invalid HDR fixture {name}: got {info.get(name)}, expected {value}")
raw = subprocess.check_output(['ffmpeg', '-v', 'error', '-i', path, '-vf',
                               'crop=2:2:160:90', '-pix_fmt', 'yuv420p10le', '-f', 'rawvideo', '-'])
if len(raw) != 135 * 12 or any(abs(v - expected) > 3
        for frame in struct.iter_unpack('<6H', raw)
        for v, expected in zip(frame, (723, 723, 723, 723, 512, 512))):
    raise SystemExit('Unexpected decoded PQ or neutral chroma values in HDR fixture')
print('Verified 135 HEVC Main10 1000-nit PQ frames')
PY

# An independent 10-bit AV1 source lets a target without Main10 HEVC exercise
# real ten-bit PQ tone mapping. Its output never supplies HEVC qualification.
av1="$(dirname "$target")/hdr-opacity-av1.mp4"
ffmpeg -nostdin -hide_banner -loglevel error -y \
  -f lavfi -i "nullsrc=s=320x180:r=30:d=4.5,format=yuv420p10le,geq=lum=723:cb=512:cr=512" \
  -vf "setparams=range=tv:color_primaries=bt2020:color_trc=smpte2084:colorspace=bt2020nc" -c:v libaom-av1 -cpu-used 8 -crf 0 -b:v 0 -threads 1 -lag-in-frames 0 -g 30 -pix_fmt yuv420p10le \
  -color_range tv -color_primaries bt2020 -colorspace bt2020nc -color_trc smpte2084 \
  -movflags +faststart+write_colr "$av1"
python3 - "$av1" <<'PY'
import json, struct, subprocess, sys
path = sys.argv[1]
info = json.loads(subprocess.check_output([
    'ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_streams',
    '-of', 'json', path]))['streams'][0]
expected = dict(codec_name='av1', profile='Main', pix_fmt='yuv420p10le',
                color_transfer='smpte2084', color_primaries='bt2020', color_space='bt2020nc',
                color_range='tv', nb_frames='135', width=320, height=180)
for name, value in expected.items():
    if info.get(name) != value:
        raise SystemExit(f"Invalid diagnostic AV1 fixture {name}: got {info.get(name)}, expected {value}")
raw = subprocess.check_output(['ffmpeg', '-v', 'error', '-i', path, '-vf',
                               'crop=2:2:160:90', '-pix_fmt', 'yuv420p10le', '-f', 'rawvideo', '-'])
if raw != struct.pack('<6H',723,723,723,723,512,512) * 135:
    raise SystemExit('Unexpected decoded AV1 PQ or neutral chroma values')
print('Verified 135 AV1 10-bit 1000-nit PQ frames for HDR compatibility')
PY
