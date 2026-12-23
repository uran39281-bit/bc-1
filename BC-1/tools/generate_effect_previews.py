#!/usr/bin/env python3
"""Build truthful effect-menu previews with BC-1's shipping GLES shader.

Requirements: Python 3 + Pillow + numpy, a Java runtime with jdk.compiler,
and an EGL implementation offering an OpenGL ES 3 pbuffer (Mesa works headless).
No Android device, independently reimplemented filters, or image model is used.

    python3 tools/generate_effect_previews.py --artwork BLACK-ICE-Effect-Previews-25-44-16x9.zip
    python3 tools/generate_effect_previews.py --validate-only

The Java exporter invokes EffectCatalog.resolve/defaultStrength and
LayerShader.forEffect directly. The resulting *unmodified* specialized shader
runs against a 384x216 texture with uTexel=(1/384,1/216), matching an editor
project at that resolution. Frames are then downsampled to 192x108. Pixel-sized
effects therefore illustrate a 384x216 project, not a false claim that blur or
grain is resolution-independent. CPU composition adds the checkerboard, a
labelled before/after comparison wipe, and no additional effect equations.
Animated shaders receive strictly increasing uTime. They are hidden behind the
original at the loop boundary rather than played backwards. Only compact GIFs,
WebP posters and the provenance manifest are packaged, never the full-size photographs.
"""

from __future__ import annotations

import argparse
import colorsys
import ctypes as C
import ctypes.util
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile

import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageOps, __version__ as PILLOW_VERSION


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
CORE = ROOT / "app/src/main/java/com/blackice/bc1/core"
WIDTH, HEIGHT, RENDER_WIDTH, RENDER_HEIGHT = 192, 108, 384, 216
FPS, LOGICAL_FRAMES, DURATION_MS = 12, 36, 3000
PALETTE_COLORS = 128
MOTION_LAB = set(range(86, 97))
ANIMATED = {28, 32, 33, 37, 42, 44, 45, 62, 81} | MOTION_LAB
ALPHA_DEMOS = {3, 5, 41, 65, 69, 82, 83}

SOURCES = {
    "25": ("25_ocean_waves.jpg", (0.5, 0.5)),
    "26": ("26_blue_ice.jpg", (0.5, 0.5)),
    "27": ("27_northern_lights.jpg", (0.5, 0.5)),
    "28": ("28_green_parrot.jpg", (0.5, 0.5)),
    "29": ("29_autumn_road.jpg", (0.5, 0.5)),
    "30": ("30_jellyfish.jpg", (0.5, 0.5)),
    "31": ("31_volcanic_lava.jpg", (0.5, 0.5)),
    "32": ("32_sahara_sunset.jpg", (0.5, 0.5)),
    "33": ("33_golden_wheat.jpg", (0.5, 0.5)),
    "34": ("34_snowy_peaks.jpg", (0.5, 0.5)),
    "35": ("35_daylight_portrait.jpg", (0.5, 0.5)),
    "36": ("36_neon_alley.jpg", (0.5, 0.5)),
    "37": ("37_color_pencils.jpg", (0.5, 0.5)),
    "38": ("38_skateboard_action.jpg", (0.5, 0.5)),
    "39": ("39_geometric_facade.jpg", (0.5, 0.5)),
    "40": ("40_rail_tunnel.jpg", (0.5, 0.5)),
    "41": ("41_spice_palette.jpg", (0.5, 0.5)),
    "42": ("42_outdoor_portrait.jpg", (0.5, 0.5)),
    "43": ("43_patterned_textiles.jpg", (0.5, 0.5)),
    "44": ("44_pocket_watch.jpg", (0.5, 0.5)),
}
SOURCE_BY_EFFECT = {
    1: "35", 2: "36", 3: "28", 4: "42", 5: "30", 6: "32", 7: "26", 8: "37",
    9: "34", 10: "41", 11: "26", 12: "43", 13: "38", 14: "44", 15: "40", 16: "39",
    17: "35", 18: "33", 19: "42", 20: "31", 21: "37", 22: "34", 23: "32", 24: "28",
    25: "39", 26: "35", 27: "30", 28: "36", 29: "44", 30: "39", 31: "40", 32: "25",
    33: "25", 34: "39", 35: "29", 36: "43", 37: "38", 38: "44", 39: "26", 40: "39",
    41: "30", 42: "35", 43: "36", 44: "36", 45: "38", 46: "40", 47: "42", 48: "34",
    49: "27", 50: "29", 51: "42", 52: "35", 53: "28", 54: "26", 55: "34", 56: "29",
    57: "35", 58: "41", 59: "36", 60: "33", 61: "42", 62: "27", 63: "30", 64: "32",
    65: "28", 66: "34", 67: "42", 68: "37", 69: "35", 70: "31", 71: "29", 72: "33",
    73: "28", 74: "25", 75: "26", 76: "30", 77: "43", 78: "36", 79: "35", 80: "34",
    81: "44", 82: "39", 83: "36", 84: "38", 85: "38",
    86: "36", 87: "44", 88: "28", 89: "30", 90: "34",
    91: "38", 92: "42", 93: "29", 94: "40", 95: "37", 96: "42",
}

EXPORTER = r'''import com.blackice.bc1.core.EffectCatalog;
import com.blackice.bc1.core.LayerShader;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
public final class PreviewCatalogExporter {
    static String quote(String s) { return "\""+s.replace("\\","\\\\").replace("\"","\\\"")+"\""; }
    public static void main(String[] args) throws Exception {
        Path out=Paths.get(args[0]); Files.createDirectories(out);
        String fragment=Files.readString(Paths.get(args[1]),StandardCharsets.UTF_8);
        StringBuilder b=new StringBuilder("[");
        for(int id=0;id<EffectCatalog.count();id++) {
            if(id>0)b.append(',');
            b.append("{\"id\":").append(id).append(",\"name\":").append(quote(EffectCatalog.name(id)))
             .append(",\"category\":").append(quote(EffectCatalog.CATEGORIES[EffectCatalog.category(id)]))
             .append(",\"centered\":").append(EffectCatalog.centered(id))
             .append(",\"strength\":").append(EffectCatalog.defaultStrength(id)).append(",\"params\":[");
            float[] values=EffectCatalog.resolve(id,null);
            for(int p=0;p<values.length;p++){if(p>0)b.append(',');b.append(values[p]);}
            b.append("],\"controls\":[");
            EffectCatalog.Param[] params=EffectCatalog.params(id);
            for(int p=0;p<params.length;p++){
                if(p>0)b.append(',');
                b.append("{\"name\":").append(quote(params[p].name)).append(",\"default\":")
                 .append(params[p].def).append(",\"angle\":").append(params[p].angle).append('}');
            }
            b.append("]}");
            Files.writeString(out.resolve(String.format("effect-%03d.frag",id)),LayerShader.forEffect(fragment,id),StandardCharsets.UTF_8);
        }
        b.append(']'); Files.writeString(out.resolve("catalog.json"),b.toString(),StandardCharsets.UTF_8);
    }
}'''


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def export_catalog(work: Path) -> list[dict]:
    java = shutil.which("java")
    if not java:
        raise RuntimeError("Java with the jdk.compiler module is required")
    helper = work / "PreviewCatalogExporter.java"
    helper.write_text(EXPORTER, encoding="utf-8")
    classes = work / "classes"
    classes.mkdir()
    subprocess.run([java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-d", str(classes),
                    str(CORE / "EffectCatalog.java"), str(CORE / "LayerShader.java"), str(helper)], check=True)
    shaders = work / "specialized"
    subprocess.run([java, "-cp", str(classes), "PreviewCatalogExporter", str(shaders),
                    str(ASSETS / "shaders/video.frag")], check=True)
    return json.loads((shaders / "catalog.json").read_text())


class Renderer:
    """Minimal EGL/GLES binding; all effect arithmetic remains in video.frag."""
    def __init__(self):
        self.egl = C.CDLL(ctypes.util.find_library("EGL") or "libEGL.so.1")
        self._functions = {}
        self.eglGetProcAddress = self._egl("eglGetProcAddress", C.c_void_p, C.c_char_p)
        get_platform = self.eglGetProcAddress(b"eglGetPlatformDisplayEXT")
        if get_platform:
            self.display = C.CFUNCTYPE(C.c_void_p, C.c_uint, C.c_void_p, C.POINTER(C.c_int))(get_platform)(0x31DD, None, None)
        else:
            self.display = self._egl("eglGetDisplay", C.c_void_p, C.c_void_p)(None)
        major, minor = C.c_int(), C.c_int()
        if not self._egl("eglInitialize", C.c_uint, C.c_void_p, C.POINTER(C.c_int), C.POINTER(C.c_int))(self.display, C.byref(major), C.byref(minor)):
            raise RuntimeError("Cannot initialize EGL (headless Mesa surfaceless platform recommended)")
        self._egl("eglBindAPI", C.c_uint, C.c_uint)(0x30A0)  # EGL_OPENGL_ES_API
        attrs = (C.c_int * 17)(0x3033, 1, 0x3040, 0x40, 0x3024, 8, 0x3023, 8, 0x3022, 8, 0x3021, 8, 0x3025, 0, 0x3026, 0, 0x3038)
        config, count = C.c_void_p(), C.c_int()
        choose = self._egl("eglChooseConfig", C.c_uint, C.c_void_p, C.POINTER(C.c_int), C.POINTER(C.c_void_p), C.c_int, C.POINTER(C.c_int))
        if not choose(self.display, attrs, C.byref(config), 1, C.byref(count)) or not count.value:
            raise RuntimeError("No GLES 3 RGBA pbuffer config")
        self.surface = self._egl("eglCreatePbufferSurface", C.c_void_p, C.c_void_p, C.c_void_p, C.POINTER(C.c_int))(
            self.display, config, (C.c_int * 5)(0x3057, RENDER_WIDTH, 0x3056, RENDER_HEIGHT, 0x3038))
        self.context = self._egl("eglCreateContext", C.c_void_p, C.c_void_p, C.c_void_p, C.c_void_p, C.POINTER(C.c_int))(
            self.display, config, None, (C.c_int * 3)(0x3098, 3, 0x3038))
        if not self.surface or not self.context:
            raise RuntimeError("Cannot create GLES 3 context/pbuffer")
        if not self._egl("eglMakeCurrent", C.c_uint, C.c_void_p, C.c_void_p, C.c_void_p, C.c_void_p)(self.display, self.surface, self.surface, self.context):
            raise RuntimeError("Cannot activate GLES context")
        get_string = self.gl("glGetString", C.c_char_p, C.c_uint)
        self.info = {"vendor": get_string(0x1F00).decode(), "renderer": get_string(0x1F01).decode(),
                     "version": get_string(0x1F02).decode(), "glslVersion": get_string(0x8B8C).decode(),
                     "eglVersion": f"{major.value}.{minor.value}"}
        self.gl("glViewport", None, C.c_int, C.c_int, C.c_int, C.c_int)(0, 0, RENDER_WIDTH, RENDER_HEIGHT)
        self.gl("glDisable", None, C.c_uint)(0x0BE2)  # Preserve straight shader alpha for checker composition.
        self.texture = C.c_uint()
        self.gl("glGenTextures", None, C.c_int, C.POINTER(C.c_uint))(1, C.byref(self.texture))
        self.gl("glActiveTexture", None, C.c_uint)(0x84C0)
        self.gl("glBindTexture", None, C.c_uint, C.c_uint)(0x0DE1, self.texture.value)
        set_tex = self.gl("glTexParameteri", None, C.c_uint, C.c_uint, C.c_int)
        for name, value in ((0x2801, 0x2601), (0x2800, 0x2601), (0x2802, 0x812F), (0x2803, 0x812F)):
            set_tex(0x0DE1, name, value)
        self.vao, self.vbo = C.c_uint(), C.c_uint()
        self.gl("glGenVertexArrays", None, C.c_int, C.POINTER(C.c_uint))(1, C.byref(self.vao))
        self.gl("glBindVertexArray", None, C.c_uint)(self.vao.value)
        self.gl("glGenBuffers", None, C.c_int, C.POINTER(C.c_uint))(1, C.byref(self.vbo))
        self.gl("glBindBuffer", None, C.c_uint, C.c_uint)(0x8892, self.vbo.value)
        vertices = np.array([[-1, -1, 0, 1], [1, -1, 0, 1], [-1, 1, 0, 1], [1, 1, 0, 1]], dtype=np.float32)
        self.gl("glBufferData", None, C.c_uint, C.c_ssize_t, C.c_void_p, C.c_uint)(0x8892, vertices.nbytes, vertices.ctypes.data, 0x88E4)
        self.programs = {}

    def _egl(self, name, result, *args):
        function = getattr(self.egl, name)
        function.restype, function.argtypes = result, args
        return function

    def gl(self, name, result, *args):
        if name not in self._functions:
            address = self.eglGetProcAddress(name.encode())
            if not address:
                raise RuntimeError(f"Missing GLES function {name}")
            self._functions[name] = C.CFUNCTYPE(result, *args)(address)
        return self._functions[name]

    def compile(self, vertex: str, fragment: str) -> int:
        shaders = []
        for kind, source in ((0x8B31, vertex), (0x8B30, fragment)):
            shader = self.gl("glCreateShader", C.c_uint, C.c_uint)(kind)
            code = C.c_char_p(source.encode())
            self.gl("glShaderSource", None, C.c_uint, C.c_int, C.POINTER(C.c_char_p), C.POINTER(C.c_int))(shader, 1, C.byref(code), None)
            self.gl("glCompileShader", None, C.c_uint)(shader)
            ok = C.c_int()
            self.gl("glGetShaderiv", None, C.c_uint, C.c_uint, C.POINTER(C.c_int))(shader, 0x8B81, C.byref(ok))
            if not ok.value:
                log = C.create_string_buffer(32768)
                self.gl("glGetShaderInfoLog", None, C.c_uint, C.c_int, C.POINTER(C.c_int), C.c_void_p)(shader, len(log), None, log)
                raise RuntimeError(log.value.decode())
            shaders.append(shader)
        program = self.gl("glCreateProgram", C.c_uint)()
        for shader in shaders:
            self.gl("glAttachShader", None, C.c_uint, C.c_uint)(program, shader)
        self.gl("glBindAttribLocation", None, C.c_uint, C.c_uint, C.c_char_p)(program, 0, b"aPosition")
        self.gl("glLinkProgram", None, C.c_uint)(program)
        ok = C.c_int()
        self.gl("glGetProgramiv", None, C.c_uint, C.c_uint, C.POINTER(C.c_int))(program, 0x8B82, C.byref(ok))
        if not ok.value:
            log = C.create_string_buffer(32768)
            self.gl("glGetProgramInfoLog", None, C.c_uint, C.c_int, C.POINTER(C.c_int), C.c_void_p)(program, len(log), None, log)
            raise RuntimeError(log.value.decode())
        for shader in shaders:
            self.gl("glDeleteShader", None, C.c_uint)(shader)
        return program

    def upload(self, source: Image.Image):
        # PIL top row becomes texture top (v=1); readback is flipped once below.
        pixels = np.ascontiguousarray(np.asarray(source.convert("RGBA"))[::-1])
        self.gl("glTexImage2D", None, C.c_uint, C.c_int, C.c_int, C.c_int, C.c_int, C.c_int,
                C.c_uint, C.c_uint, C.c_void_p)(0x0DE1, 0, 0x1908, RENDER_WIDTH, RENDER_HEIGHT, 0, 0x1908, 0x1401, pixels.ctypes.data)

    def render(self, effect: dict, time: float, work: Path) -> Image.Image:
        effect_id = effect["id"]
        if effect_id not in self.programs:
            self.programs[effect_id] = self.compile((ASSETS / "shaders/video.vert").read_text(),
                                                   (work / "specialized" / f"effect-{effect_id:03d}.frag").read_text())
        program = self.programs[effect_id]
        self.gl("glUseProgram", None, C.c_uint)(program)
        locate = self.gl("glGetUniformLocation", C.c_int, C.c_uint, C.c_char_p)
        integers = {"uInput": 0, "uEffect": effect_id, "uTransition": 0, "uRole": 0, "uTop": 0}
        for name, value in integers.items():
            self.gl("glUniform1i", None, C.c_int, C.c_int)(locate(program, name.encode()), value)
        floats = {"uTexel": [1 / RENDER_WIDTH, 1 / RENDER_HEIGHT], "uAspect": [RENDER_WIDTH / RENDER_HEIGHT],
                  "uIntensity": [effect["strength"]], "uOpacity": [1], "uProgress": [0],
                  "uTransform": [0, 0, 1, 0], "uShape": [1, 1, 0, 0], "uAnchor": [0, 0],
                  "uChroma": [0, 0, 0, 0], "uKeyColor": [0, 1, 0], "uTime": [time], "uParams": effect["params"]}
        for name, values in floats.items():
            self.gl(f"glUniform{len(values)}f", None, C.c_int, *([C.c_float] * len(values)))(locate(program, name.encode()), *values)
        self.gl("glEnableVertexAttribArray", None, C.c_uint)(0)
        self.gl("glVertexAttribPointer", None, C.c_uint, C.c_int, C.c_uint, C.c_ubyte, C.c_int, C.c_void_p)(0, 4, 0x1406, 0, 0, None)
        self.gl("glDrawArrays", None, C.c_uint, C.c_int, C.c_int)(0x0005, 0, 4)
        pixels = np.empty((RENDER_HEIGHT, RENDER_WIDTH, 4), dtype=np.uint8)
        self.gl("glReadPixels", None, C.c_int, C.c_int, C.c_int, C.c_int, C.c_uint, C.c_uint, C.c_void_p)(
            0, 0, RENDER_WIDTH, RENDER_HEIGHT, 0x1908, 0x1401, pixels.ctypes.data)
        error = self.gl("glGetError", C.c_uint)()
        if error:
            raise RuntimeError(f"GLES error 0x{error:04x} rendering effect {effect_id}")
        return Image.fromarray(pixels[::-1].copy(), "RGBA")

    def close(self):
        for program in self.programs.values():
            self.gl("glDeleteProgram", None, C.c_uint)(program)
        self.gl("glDeleteTextures", None, C.c_int, C.POINTER(C.c_uint))(1, C.byref(self.texture))
        self.gl("glDeleteBuffers", None, C.c_int, C.POINTER(C.c_uint))(1, C.byref(self.vbo))
        self.gl("glDeleteVertexArrays", None, C.c_int, C.POINTER(C.c_uint))(1, C.byref(self.vao))
        self._egl("eglMakeCurrent", C.c_uint, C.c_void_p, C.c_void_p, C.c_void_p, C.c_void_p)(self.display, None, None, None)
        self._egl("eglDestroySurface", C.c_uint, C.c_void_p, C.c_void_p)(self.display, self.surface)
        self._egl("eglDestroyContext", C.c_uint, C.c_void_p, C.c_void_p)(self.display, self.context)
        self._egl("eglTerminate", C.c_uint, C.c_void_p)(self.display)


def artwork_paths(artwork: Path, work: Path) -> dict[str, Path]:
    if artwork.is_file():
        destination = work / "artwork"
        destination.mkdir()
        with zipfile.ZipFile(artwork) as archive:
            for member in archive.infolist():
                if member.is_dir():
                    continue
                target = (destination / member.filename).resolve()
                if destination.resolve() not in target.parents or ((member.external_attr >> 16) & 0o170000) == 0o120000:
                    raise ValueError("Unsafe artwork ZIP member")
                if member.file_size > 64 * 1024 * 1024:
                    raise ValueError("Unexpectedly large artwork ZIP member")
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(archive.read(member))
        artwork = destination
    paths = {}
    for key, (filename, _) in SOURCES.items():
        matches = list(artwork.rglob(filename))
        if len(matches) != 1:
            raise ValueError(f"Expected exactly one artwork {filename}; found {len(matches)}")
        paths[key] = matches[0]
    return paths


def source_image(effect_id: int, paths: dict[str, Path]) -> tuple[Image.Image, dict]:
    key = SOURCE_BY_EFFECT[effect_id]
    path = paths[key]
    with Image.open(path) as opened:
        original = ImageOps.exif_transpose(opened).convert("RGB")
    center = SOURCES[key][1]
    source = ImageOps.fit(original, (RENDER_WIDTH, RENDER_HEIGHT), method=Image.Resampling.LANCZOS, centering=center)
    meta = {"file": path.name, "sha256": sha256(path), "originalWidth": original.width,
            "originalHeight": original.height, "fit": "cover", "cropCenter": list(center), "preprocessing": "Lanczos resize only"}
    if effect_id in {3, 65, 69}:
        # A deliberate solid field around an unmodified artwork makes the real
        # keying alpha visible. No segmentation or substitute key equations.
        key_rgb = {3: (26, 214, 74), 65: (18, 69, 217), 69: (0, 255, 0)}[effect_id]
        source = Image.new("RGB", (RENDER_WIDTH, RENDER_HEIGHT), key_rgb)
        portrait = ImageOps.contain(original, (RENDER_WIDTH - 120, RENDER_HEIGHT - 28), Image.Resampling.LANCZOS)
        source.paste(portrait, ((RENDER_WIDTH - portrait.width) // 2, (RENDER_HEIGHT - portrait.height) // 2))
        meta.update({"fit": "contain_on_key_color", "keyFieldRgb": list(key_rgb),
                     "preprocessing": "Unmodified photograph centered on a solid key-color demonstration field"})
    if 70 <= effect_id <= 77:
        # Some of these photographs contain almost no green/purple/magenta. A
        # labelled input reference strip demonstrates that band at defaults
        # without secretly recolouring the painting or altering effect params.
        # These are SOURCE pixels; the shipping shader processes the entire
        # painting + reference strip exactly as it processes any other image.
        degrees = [0, 30, 60, 120, 180, 240, 270, 300][effect_id - 70]
        source = Image.new("RGB", (RENDER_WIDTH, RENDER_HEIGHT), (19, 24, 29))
        painting = ImageOps.fit(original, (RENDER_WIDTH, 164), method=Image.Resampling.LANCZOS, centering=center)
        source.paste(painting, (0, 0))
        draw = ImageDraw.Draw(source)
        draw.text((8, 166), "COLOR SAMPLE", font=ImageFont.load_default(size=12), fill=(224, 231, 237))
        samples = []
        for i, saturation in enumerate([.25, .40, .55, .70]):
            rgb = tuple(round(channel * 255) for channel in colorsys.hsv_to_rgb(degrees / 360, saturation, .90))
            draw.rectangle((i * 96, 184, (i + 1) * 96 - 1, RENDER_HEIGHT - 1), fill=rgb)
            samples.append({"hueDegrees": degrees, "saturation": saturation, "value": .90, "rgb": list(rgb)})
        meta.update({"fit": "painting_with_labelled_color_reference_strip", "colorSamples": samples,
                     "preprocessing": "Unmodified photograph above a labelled COLOR SAMPLE input strip; the actual shader processes both at catalog defaults"})
    return source, meta


def composite_alpha(frame: Image.Image) -> Image.Image:
    array = np.asarray(frame, dtype=np.float32)
    y, x = np.indices((RENDER_HEIGHT, RENDER_WIDTH))
    check = ((x // 16 + y // 16) % 2).astype(np.float32)
    checker = np.stack([54 + check * 30, 59 + check * 30, 65 + check * 30], axis=-1)
    alpha = array[:, :, 3:4] / 255
    rgb = np.rint(array[:, :, :3] * alpha + checker * (1 - alpha)).astype(np.uint8)
    return Image.fromarray(rgb).resize((WIDTH, HEIGHT), Image.Resampling.LANCZOS)


def reveal(frame: int) -> float:
    if frame < 5:
        return 0.0
    if frame < 13:
        t = (frame - 4) / 8
        return t * t * (3 - 2 * t)
    if frame < 26:
        return 1.0
    if frame < 34:
        t = (frame - 25) / 8
        return 1 - t * t * (3 - 2 * t)
    return 0.0


def comparison(before: Image.Image, after: Image.Image, amount: float) -> Image.Image:
    cut = round(WIDTH * amount)
    result = before.copy()
    if cut:
        result.paste(after.crop((0, 0, cut, HEIGHT)), (0, 0))
    draw = ImageDraw.Draw(result)
    if 0 < cut < WIDTH:
        draw.line([(cut, 0), (cut, HEIGHT)], fill=(213, 229, 238), width=1)
    # The comparison itself is explicitly identified so its wipe is never
    # confused with the visual behaviour of a colour/blur effect.
    label = "BEFORE" if cut == 0 else "AFTER" if cut == WIDTH else "BEFORE / AFTER"
    font = ImageFont.load_default(size=9)
    bounds = draw.textbbox((0, 0), label, font=font)
    box_width = bounds[2] - bounds[0] + 8
    draw.rectangle((4, 4, 4 + box_width, 17), fill=(16, 20, 25))
    draw.text((8, 5), label, font=font, fill=(235, 240, 245))
    return result


def encode_gif(frames: list[Image.Image], destination: Path):
    # A single palette prevents flicker and allows changed-column GIF subrects.
    sheet = Image.new("RGB", (WIDTH * 6, HEIGHT * 6))
    for i, frame in enumerate(frames):
        sheet.paste(frame, ((i % 6) * WIDTH, (i // 6) * HEIGHT))
    palette = sheet.quantize(colors=PALETTE_COLORS, method=Image.Quantize.MEDIANCUT)
    indexed = [frame.quantize(palette=palette, dither=Image.Dither.NONE) for frame in frames]
    # GIF stores centiseconds: 80/80/90 ms yields exact 3 s and mean 12 fps.
    durations = [80 if i % 3 != 2 else 90 for i in range(LOGICAL_FRAMES)]
    indexed[0].save(destination, save_all=True, append_images=indexed[1:], duration=durations,
                    loop=0, optimize=True, disposal=1)


def gif_metadata(path: Path, *, require_motion: bool = False) -> dict:
    with Image.open(path) as gif:
        durations = []
        first = None
        last = None
        halfway = None
        motion_frames = set()
        elapsed = 0
        for i in range(gif.n_frames):
            gif.seek(i)
            if gif.size != (WIDTH, HEIGHT):
                raise AssertionError(f"Wrong dimensions in {path.name}")
            durations.append(gif.info.get("duration", 0))
            last = np.asarray(gif.convert("RGB")).copy()
            # From frames 12 to 25 the wipe is fully open. Only the shader
            # can move the picture here. Ignore the fixed comparison label.
            if require_motion and 1000 <= elapsed < 2100:
                motion_frames.add(hashlib.sha256(last[20:]).digest())
            if first is None:
                first = last.copy()
            if elapsed <= 1500 < elapsed + durations[-1]:
                halfway = last.copy()
            elapsed += durations[-1]
        if gif.info.get("loop") != 0:
            raise AssertionError(f"Missing infinite loop in {path.name}")
        if sum(durations) != DURATION_MS:
            raise AssertionError(f"Wrong duration in {path.name}: {sum(durations)}")
        if not np.array_equal(first, last):
            raise AssertionError(f"Discontinuous loop in {path.name}")
        if require_motion and len(motion_frames) < 2:
            raise AssertionError(f"Static Motion Lab preview in {path.name}")
        # Exclude the BEFORE/AFTER caption so an invisible effect cannot pass
        # this check merely because the comparison label changed.
        difference = np.abs(halfway[20:].astype(np.float32) - first[20:].astype(np.float32))
        return {"frameCount": len(durations), "durationMs": sum(durations), "frameDurationsMs": durations,
                "loop": 0, "firstLastFramesIdentical": True, "sizeBytes": path.stat().st_size, "sha256": sha256(path),
                "encodedComparison": {"meanAbsoluteDifferenceRgb255": round(float(difference.mean()), 6),
                                      "fractionPixelsChangedAtLeast2": round(float((difference.max(axis=2) >= 2).mean()), 6)}}


def source_hashes() -> dict:
    return {str(path.relative_to(ROOT)): sha256(path) for path in [
        ASSETS / "shaders/video.vert", ASSETS / "shaders/video.frag",
        CORE / "EffectCatalog.java", CORE / "LayerShader.java"]}


def validate(destination: Path) -> dict:
    manifest = json.loads((destination / "manifest.json").read_text())
    if manifest["sourceHashes"] != source_hashes():
        raise AssertionError("Preview manifest is stale relative to shipping shaders/catalog")
    ids = [entry["id"] for entry in manifest["effects"]]
    if ids != list(range(1, max(SOURCE_BY_EFFECT) + 1)):
        raise AssertionError(f"Expected every mapped effect ID exactly once; got {ids}")
    for entry in manifest["effects"]:
        if entry["animatedShader"] != (entry["id"] in ANIMATED):
            raise AssertionError(f"Incorrect animation metadata for effect {entry['id']}")
        result = gif_metadata(destination / entry["gif"], require_motion=entry["id"] in MOTION_LAB)
        for key in ["frameCount", "durationMs", "sizeBytes", "sha256"]:
            if result[key] != entry[key]:
                raise AssertionError(f"Manifest mismatch: effect {entry['id']} {key}")
        with Image.open(destination / entry["poster"]) as poster:
            poster.load()
            if poster.size != (WIDTH, HEIGHT):
                raise AssertionError("Wrong poster dimensions")
        if sha256(destination / entry["poster"]) != entry["posterSha256"]:
            raise AssertionError("Poster hash mismatch")
        if entry["comparison"]["meanAbsoluteDifferenceRgb255"] <= 0:
            raise AssertionError(f"Invisible preview for effect {entry['id']}")
        if result["encodedComparison"]["meanAbsoluteDifferenceRgb255"] < 1:
            raise AssertionError(f"Effect {entry['id']} is too subtle after GIF encoding; choose an appropriate source input")
    total = sum(path.stat().st_size for path in destination.iterdir() if path.is_file())
    if total > 10 * 1024 * 1024:
        raise AssertionError(f"Preview assets exceed 10 MiB budget: {total} bytes")
    return {"effectCount": len(ids), "gifCount": len(ids), "posterCount": len(ids),
            "allLoopsSeamless": True, "allDurationsMs": DURATION_MS, "totalBytes": total,
            "allSourceHashesMatch": True, "allEffectsVisiblyDifferent": True}


def generate(artwork: Path, destination: Path):
    destination.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="bc1-effect-previews-") as temp:
        work = Path(temp)
        catalog = export_catalog(work)
        if set(SOURCE_BY_EFFECT) != set(range(1, len(catalog))):
            raise AssertionError("Update the explicit source mapping when the effect catalog changes")
        paths = artwork_paths(artwork, work)
        renderer = Renderer()
        print(json.dumps({"renderer": renderer.info}), flush=True)
        manifest = {"schemaVersion": 1, "width": WIDTH, "height": HEIGHT, "fps": FPS,
                    "logicalFrameCount": LOGICAL_FRAMES, "durationMs": DURATION_MS,
                    "renderWidth": RENDER_WIDTH, "renderHeight": RENDER_HEIGHT,
                    "uTexel": [1 / RENDER_WIDTH, 1 / RENDER_HEIGHT], "paletteColors": PALETTE_COLORS,
                    "format": "GIF89a", "posterFormat": "WebP", "sourceHashes": source_hashes(),
                    "renderer": renderer.info, "pillowVersion": PILLOW_VERSION,
                    "defaults": "All effect parameters and strengths come directly from compiled EffectCatalog.",
                    "comparisonSequence": "Labelled original hold, reveal effect, effect hold, restore original, original hold; real effect time always increases.",
                    "alphaBackground": "16px checkerboard at render resolution; straight shader alpha composited only after rendering.",
                    "resolutionNote": "Exact shipping shader at 384x216; uTexel matches that project size; Lanczos output at 192x108.",
                    "sourceArtworkIncludedInApk": False, "effects": []}
        try:
            for effect in catalog[1:]:
                effect_id = effect["id"]
                source, source_meta = source_image(effect_id, paths)
                renderer.upload(source)
                raw_before = renderer.render(catalog[0], 0, work)
                # This verifies the GLES texture/readback orientation and identity
                # render independently from the effect output.
                identity_error = np.abs(np.asarray(raw_before.convert("RGB"), dtype=np.int16) - np.asarray(source, dtype=np.int16)).max()
                if identity_error > 1:
                    raise AssertionError(f"Identity shader/orientation mismatch: {identity_error}")
                before = composite_alpha(raw_before)
                raw_after = renderer.render(effect, 1.5, work)
                after = composite_alpha(raw_after)
                rgb_delta = np.abs(np.asarray(after, dtype=np.float32) - np.asarray(before, dtype=np.float32))
                alpha = np.asarray(raw_after)[:, :, 3]
                metrics = {"meanAbsoluteDifferenceRgb255": round(float(rgb_delta.mean()), 6),
                           "maxDifferenceRgb255": int(rgb_delta.max()),
                           "fractionPixelsChangedAtLeast2": round(float((rgb_delta.max(axis=2) >= 2).mean()), 6),
                           "alphaMin": int(alpha.min()), "alphaMax": int(alpha.max()),
                           "transparentPixelFraction": round(float((alpha < 250).mean()), 6),
                           "identityMaxErrorRgb255": int(identity_error)}
                frames = []
                for frame in range(LOGICAL_FRAMES):
                    amount = reveal(frame)
                    animated_after = composite_alpha(renderer.render(effect, frame / FPS, work)) if effect_id in ANIMATED and amount > 0 else after
                    frames.append(comparison(before, animated_after, amount))
                stem = f"effect-{effect_id:03d}"
                gif_path, poster_path = destination / (stem + ".gif"), destination / (stem + ".webp")
                encode_gif(frames, gif_path)
                # Poster is a real effected frame, without a misleading wipe.
                after.save(poster_path, "WEBP", quality=84, method=6)
                entry = dict(effect)
                entry.update({"gif": gif_path.name, "poster": poster_path.name, "source": source_meta,
                              "settings": "Default settings", "animatedShader": effect_id in ANIMATED,
                              "timeStartSeconds": 0, "timeStepSeconds": 1 / FPS, "posterTimeSeconds": 1.5,
                              "comparison": metrics, "posterSizeBytes": poster_path.stat().st_size,
                              "posterSha256": sha256(poster_path), "alphaDemo": effect_id in ALPHA_DEMOS})
                entry.update(gif_metadata(gif_path))
                manifest["effects"].append(entry)
                print(json.dumps({"id": effect_id, "name": effect["name"], "gifBytes": entry["sizeBytes"],
                                  "meanDifference": metrics["meanAbsoluteDifferenceRgb255"]}), flush=True)
        finally:
            renderer.close()
        (destination / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"validation": validate(destination)}), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--artwork", type=Path, help="Original supplied ZIP or extracted artwork directory")
    parser.add_argument("--output", type=Path, default=ASSETS / "effect-previews")
    parser.add_argument("--validate-only", action="store_true", help="Check packaged assets and shader/catalog provenance without GLES or artwork")
    args = parser.parse_args()
    if args.validate_only:
        print(json.dumps(validate(args.output), indent=2))
    elif args.artwork:
        generate(args.artwork, args.output)
    else:
        parser.error("--artwork is required unless --validate-only is used")


if __name__ == "__main__":
    main()
