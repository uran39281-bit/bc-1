"""Create the same static 16:9 QC chart as lossless PNG and SDR H.264 video."""
from pathlib import Path
import subprocess

WIDTH, HEIGHT = 320, 180
ASSETS = Path("BC-1/app/src/androidTest/assets")
# Pure chips for sampled colors. The other four straddle the old green and
# blue chroma-key tolerances as strength moves from its minimum to maximum.
KEYS = (
    (0, 255, 0), (56, 192, 46), (26, 214, 74),
    (18, 69, 217), (51, 58, 173), (0, 0, 255),
)
# The eight mixer bands at 0, 30, 60, 120, 180, 240, 270 and 300 degrees.
HUES = (
    (232, 32, 32), (232, 132, 32), (232, 232, 32), (32, 232, 32),
    (32, 232, 232), (32, 32, 232), (132, 32, 232), (232, 32, 232),
)


def pixel(x, y):
    if y < 56:
        # 64px pure chips at both edges, four 48px calibrated chips between.
        return KEYS[max(0, min(5, (x - 16) // 48))]
    if y < 112:
        return HUES[x // 40]
    if y < 152:
        # Asymmetry and detail at several scales make flips and blurs visible.
        if x < 128:
            step = 4 if x < 64 else 8
            v = 80 if (x // step + (y - 112) // step) % 2 else 176
            return v, v, v
        if x < 224:
            v = ((8, 248), (184, 56))[y >= 132][x >= 176]
            return v, v, v
        if x < 232 + 2 * (y - 112):
            return 255, 244, 220
        return 28, 19, 36
    # Continuous black-to-white ramp and a reversed low-saturation ramp.
    if y < 166:
        v = x * 255 // (WIDTH - 1)
        return v, v, v
    v = 231 - x * 207 // (WIDTH - 1)
    return v - 14, v, v + 18


def main():
    ASSETS.mkdir(parents=True, exist_ok=True)
    png = ASSETS / "qc-chart.png"
    video = ASSETS / "qc-chart.mp4"
    rgb = bytes(c for y in range(HEIGHT) for x in range(WIDTH) for c in pixel(x, y))
    ffmpeg = ["ffmpeg", "-hide_banner", "-loglevel", "error", "-y"]
    subprocess.run(ffmpeg + [
        "-f", "rawvideo", "-pixel_format", "rgb24", "-video_size", f"{WIDTH}x{HEIGHT}",
        "-i", "pipe:0", "-frames:v", "1", "-threads", "1", "-update", "1", str(png),
    ], input=rgb, check=True)
    # Constant quantization and all-intra frames remove temporal drift from
    # the control, so only the editor should introduce motion into the chart.
    subprocess.run(ffmpeg + [
        "-loop", "1", "-framerate", "30", "-i", str(png), "-frames:v", "126", "-an",
        "-vf", "scale=out_color_matrix=bt709:out_range=tv,format=yuv420p,setsar=1,"
               "setparams=color_primaries=bt709:color_trc=bt709:colorspace=bt709",
        "-color_range", "tv", "-colorspace", "bt709", "-color_primaries", "bt709",
        "-color_trc", "bt709", "-c:v", "libx264", "-threads", "1", "-g", "1",
        "-qp", "12", "-movflags", "+faststart", str(video),
    ], check=True)


if __name__ == "__main__":
    main()
