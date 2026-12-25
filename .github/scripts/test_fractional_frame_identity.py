"""Regression for independent frame-counter verification at exact fractional speed."""
import json
from pathlib import Path
import runpy
import struct
import subprocess
import tempfile
import unittest
import zlib

CHECK = runpy.run_path(str(Path(__file__).with_name("bc1-frame-id-check.py")))
W, H, COUNT = (CHECK[k] for k in ("W", "H", "COUNT"))


def counter(index):
    row = b""
    for cell in range(16):
        high = bool(index & (1 << (cell % 8))) != (cell >= 8)
        row += bytes([235 if high else 16]) * (W * 3 // 16)
    return row * H


def png(path, index):
    raw = counter(index)
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    path.write_bytes(b"\x89PNG\r\n\x1a\n" +
                     chunk(b"IHDR", struct.pack(">IIBBBBB", W, H, 8, 2, 0, 0, 0)) +
                     chunk(b"IDAT", zlib.compress(b"".join(b"\x00" + raw[y*W*3:(y+1)*W*3] for y in range(H)))) +
                     chunk(b"IEND", b""))


class FractionalFrameIdentityTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.path = Path(cls.tmp.name)
        for rate in (100, 99):
            subprocess.run(["ffmpeg","-nostdin","-v","error","-f","rawvideo",
                            "-pix_fmt","rgb24","-s",f"{W}x{H}","-r","30","-i","-",
                            "-c:v","libx264","-threads","1","-pix_fmt","yuv420p",
                            str(cls.path / f"{rate}.mp4")],
                           input=b"".join(counter(i * rate // 100) for i in range(COUNT)), check=True)
    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def test_normal_and_fractional_decoded_ids(self):
        CHECK["verify"](self.path / "100.mp4")
        CHECK["verify"](self.path / "99.mp4", 99)

    def test_fractional_must_not_accept_normal_speed(self):
        with self.assertRaisesRegex(ValueError, "incorrect source frame IDs"):
            CHECK["verify"](self.path / "100.mp4", 99)

    def samples(self, folder):
        rows = []
        for i, index in enumerate((12, 48, 105)):
            pts = round(index * 1_000_000 / 30)
            source = index * 99 // 100
            row = dict(sample=i, receipt_us=pts, released_us=pts, receipt_index=index,
                       before_ms=pts // 1000, after_ms=pts // 1000 + 10)
            for kind in ("play", "screen", "proxy", "export"):
                png(folder / f"{kind}-{i}.png", source)
                row[kind + "_index"] = source
            rows.append(row)
        report = dict(status="PASS", rate_percent=99, samples=rows)
        (folder / "frame-identity.json").write_text(json.dumps(report))
        return report

    def test_fractional_play_pixels_and_receipts(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp)
            self.samples(folder)
            CHECK["verify_captures"](folder, 99)

    def test_same_wrong_frame_in_pixels_and_report_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp)
            report = self.samples(folder)
            png(folder / "play-0.png", 12)
            report["samples"][0]["play_index"] = 12
            (folder / "frame-identity.json").write_text(json.dumps(report))
            with self.assertRaisesRegex(ValueError, "play pixels identify frame"):
                CHECK["verify_captures"](folder, 99)


if __name__ == "__main__":
    unittest.main()
