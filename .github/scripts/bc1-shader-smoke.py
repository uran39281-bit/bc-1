#!/usr/bin/env python3
"""Host GLES3 smoke tests. Run from repo root with Python 3, libegl1,
libgles2 and Mesa software drivers. An optional argument selects the shader dir.
This checks shader behavior, not Android playback or encoded exports.
"""
import ctypes as C
import os
from pathlib import Path
import sys

os.environ.setdefault("EGL_PLATFORM", "surfaceless")
os.environ.setdefault("LIBGL_ALWAYS_SOFTWARE", "1")
egl = C.CDLL("libEGL.so.1")
gl = C.CDLL("libGLESv2.so.2")
P, I, U, F, S = C.c_void_p, C.c_int, C.c_uint, C.c_float, C.c_char_p
SIZE = 16


def bind(lib, name, result, *args):
    func = getattr(lib, name)
    func.restype, func.argtypes = result, args
    return func


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def context():
    def call(name, result, types, *args):
        value = bind(egl, name, result, *types)(*args)
        require(value, f"{name} failed, EGL error {egl.eglGetError():#x}")
        return value

    display = call("eglGetDisplay", P, (P,), None)
    call("eglInitialize", U, (P, P, P), display, None, None)
    call("eglBindAPI", U, (U,), 0x30A0)  # EGL_OPENGL_ES_API
    # Pbuffer, ES3, at least eight bits per RGBA channel.
    attrs = (I * 13)(0x3033, 1, 0x3040, 0x40, 0x3024, 8,
                     0x3023, 8, 0x3022, 8, 0x3021, 8, 0x3038)
    config, count = P(), I()
    call("eglChooseConfig", U, (P, P, P, I, P), display, attrs,
         C.byref(config), 1, C.byref(count))
    require(count.value == 1, "No RGBA8 ES3 pbuffer configuration")
    dims = (I * 5)(0x3057, SIZE, 0x3056, SIZE, 0x3038)
    surface = call("eglCreatePbufferSurface", P, (P, P, P), display, config, dims)
    version = (I * 3)(0x3098, 3, 0x3038)
    ctx = call("eglCreateContext", P, (P, P, P, P), display, config, None, version)
    call("eglMakeCurrent", U, (P, P, P, P), display, surface, surface, ctx)
    info = bind(gl, "glGetString", S, U)
    print(info(0x1F02).decode(), info(0x1F01).decode(), flush=True)
    gl.glDisable(0x0BD0)  # GL_DITHER
    gl.glViewport(0, 0, SIZE, SIZE)
    return display, surface, ctx


def check(obj, kind, status, label):
    result = I()
    getattr(gl, "glGet" + kind + "iv")(obj, status, C.byref(result))
    if not result.value:
        log = C.create_string_buffer(16384)
        getattr(gl, "glGet" + kind + "InfoLog")(obj, len(log), None, log)
        raise RuntimeError(label + ": " + log.value.decode(errors="replace"))


def compile_stage(stage, source, label):
    shader = gl.glCreateShader(stage)
    data = S(source.encode())
    gl.glShaderSource(shader, 1, C.byref(data), None)
    gl.glCompileShader(shader)
    check(shader, "Shader", 0x8B81, label)
    return shader


def link(vertex, source, label):
    fragment = compile_stage(0x8B30, source, label)
    program = gl.glCreateProgram()
    gl.glAttachShader(program, vertex)
    gl.glAttachShader(program, fragment)
    gl.glBindAttribLocation(program, 0, b"aPosition")
    gl.glLinkProgram(program)
    gl.glDeleteShader(fragment)
    check(program, "Program", 0x8B82, label)
    return program


def setup_quad():
    vertices = (F * 8)(-1, -1, 1, -1, -1, 1, 1, 1)
    vbo, tex = U(), U()
    gl.glGenBuffers(1, C.byref(vbo))
    gl.glBindBuffer(0x8892, vbo)
    gl.glBufferData(0x8892, C.c_ssize_t(C.sizeof(vertices)), vertices, 0x88E4)
    gl.glVertexAttribPointer(0, 2, 0x1406, 0, 0, None)
    gl.glEnableVertexAttribArray(0)
    gl.glGenTextures(1, C.byref(tex))
    gl.glBindTexture(0x0DE1, tex)
    for param in (0x2801, 0x2800):
        gl.glTexParameteri(0x0DE1, param, 0x2600)  # GL_NEAREST
    require(gl.glGetError() == 0, "Quad initialisation failed")


def render(program, effect, single, pixel, strength, opacity, matte, background=None):
    gl.glUseProgram(program)

    def uniform(name, *values):
        loc = gl.glGetUniformLocation(program, name.encode())
        getattr(gl, f"glUniform{len(values)}f")(loc, *(F(x) for x in values))

    gl.glTexImage2D(0x0DE1, 0, 0x1908, 1, 1, 0, 0x1908, 0x1401,
                    (C.c_ubyte * 4)(*pixel))
    gl.glUniform1i(gl.glGetUniformLocation(program, b"uEffect"), effect)
    uniform("uTransform", 0, 0, 1, 0)
    uniform("uShape", 1, 1, 0, 0)
    uniform("uAspect", 1)
    uniform("uTexel", 1 / SIZE, 1 / SIZE)
    uniform("uParams", 1 / 3 if effect == 69 else .5, .5, .5, 0)
    uniform("uIntensity", strength)
    uniform("uOpacity", opacity)
    # A nonblack lower layer lets us catch double attenuation and lost alpha.
    if background is None:
        gl.glDisable(0x0BE2)
        target = (255, 0, 255)
    else:
        require(not single, "Only the layered path blends over another clip")
        gl.glEnable(0x0BE2)
        gl.glBlendFuncSeparate(0x0302, 0x0303, 1, 0x0303)
        target = background
    gl.glClearColor(*(F(v / 255) for v in (*target, 255)))
    gl.glClear(0x4000)
    gl.glDrawArrays(5, 0, 4)
    out = (C.c_ubyte * 4)()
    gl.glReadPixels(SIZE // 2, SIZE // 2, 1, 1, 0x1908, 0x1401, out)
    label = f"effect={effect} single={single} rgba={pixel} k={strength} opacity={opacity} bg={background}"
    error = gl.glGetError()
    require(error == 0, f"{label} GLES error {error:#x}")
    alpha = opacity * matte * pixel[3] / 255
    if single or background is not None:
        bg = background or (0, 0, 0)
        expected = [round(pixel[i] * alpha + bg[i] * (1 - alpha)) for i in range(3)] + [255]
    else:
        expected = [*pixel[:3], round(255 * alpha)]
    require(all(abs(a - b) <= 2 for a, b in zip(out, expected)),
            f"{label} expected {expected}, got {list(out)}")


def pq_readbacks(root, vertex):
    program = link(vertex, (root / "pq-display.frag").read_text(), "PQ to SDR")
    gl.glUseProgram(program)
    gl.glDisable(0x0BE2)
    # Fixed ST 2084 inputs and expected BT.709 outputs. Cover the transfer
    # curve, neutral chroma, primary conversion, channel ordering and alpha.
    patches = [(0, 0), (38, 11), (76, 69), (130, 181), (173, 233), (192, 243), (255, 254)]
    cases = [((x,x,x), (y,y,y)) for x,y in patches]
    cases += [((130,0,0), (255,0,0)), ((0,130,0), (0,211,0)), ((0,0,130), (0,0,255))]
    for rgb, expected in cases:
        gl.glTexImage2D(0x0DE1, 0, 0x1908, 1, 1, 0, 0x1908, 0x1401,
                        (C.c_ubyte * 4)(*rgb, 255))
        gl.glDrawArrays(5, 0, 4)
        out = (C.c_ubyte * 4)()
        gl.glReadPixels(SIZE // 2, SIZE // 2, 1, 1, 0x1908, 0x1401, out)
        require(gl.glGetError() == 0 and out[3] == 255 and
                all(abs(a-b) <= 2 for a,b in zip(out, expected)),
                f"PQ input {rgb}, expected {expected}, got {list(out)}")
    gl.glUseProgram(0)
    gl.glDeleteProgram(program)
    print(f"PASS: {len(cases)} PQ to SDR readbacks matched")


def hdr_sdr_fragment(root):
    # Mirrors HdrSdrShader.fragment: the PQ conversion is spliced, not copied.
    pq = (root / "pq-display.frag").read_text()
    sample = (root / "hdr-p010-sample.glsl").read_text()
    for token in ("uniform sampler2D uInput;\n", "texture(uInput, vUV)", "void main()"):
        require(pq.count(token) == 1, f"Expected one {token.strip()!r} in pq-display.frag")
    require("void main()" not in sample, "Sampler must not define main")
    return (pq.replace("uniform sampler2D uInput;\n", "")
              .replace("texture(uInput, vUV)", "bcSampleCode()")
              .replace("void main()", sample + "void main()"))


def hdr_sdr_reference(y, cb, cr, full):
    """Independent BT.2020 Y'CbCr -> PQ R'G'B' -> BT.709 SDR, 8-bit."""
    if full:
        yn, b, r = y / 1023, (cb - 512) / 1023, (cr - 512) / 1023
    else:
        yn, b, r = (y - 64) / 876, (cb - 512) / 896, (cr - 512) / 896
    kr, kb = 0.2627, 0.0593
    kg = 1 - kr - kb
    code = [yn + 2 * (1 - kr) * r,
            yn - 2 * kb * (1 - kb) / kg * b - 2 * kr * (1 - kr) / kg * r,
            yn + 2 * (1 - kb) * b]
    m1, m2, c1, c2, c3 = 2610 / 16384, 2523 / 32, 3424 / 4096, 2413 / 128, 2392 / 128

    def nits(x):
        v = min(max(x, 0), 1) ** (1 / m2)
        return 10000 * (max(v - c1, 0) / (c2 - c3 * v)) ** (1 / m1)
    lin = [nits(x) for x in code]
    m = ((1.660491, -0.587641, -0.072850), (-0.124550, 1.132900, -0.008350),
         (-0.018151, -0.100579, 1.118730))
    rgb = [sum(m[i][j] * lin[j] for j in range(3)) for i in range(3)]
    lum = 0.2627 * lin[0] + 0.6780 * lin[1] + 0.0593 * lin[2]
    out = []
    for v in rgb:
        s = min(max(v / (100 + lum), 0), 1)
        out.append(round(255 * (4.5 * s if s < 0.018 else 1.099 * s ** 0.45 - 0.099)))
    return out


def hdr_p010_readbacks(root, vertex):
    program = link(vertex, hdr_sdr_fragment(root), "P010 to SDR")
    gl.glUseProgram(program)
    gl.glDisable(0x0BE2)
    textures = (U * 2)()
    gl.glGenTextures(2, textures)
    for unit, tex in ((1, textures[0]), (2, textures[1])):
        gl.glActiveTexture(0x84C0 + unit)
        gl.glBindTexture(0x0DE1, tex)
        for param in (0x2801, 0x2800):
            gl.glTexParameteri(0x0DE1, param, 0x2600)  # integer textures: GL_NEAREST
    gl.glActiveTexture(0x84C0)
    gl.glUniform1i(gl.glGetUniformLocation(program, b"uLuma"), 1)
    gl.glUniform1i(gl.glGetUniformLocation(program, b"uChroma"), 2)
    gl.glPixelStorei(0x0CF5, 2)  # GL_UNPACK_ALIGNMENT

    def upload(luma, chroma, lw, lh):
        gl.glActiveTexture(0x84C1)
        gl.glTexImage2D(0x0DE1, 0, 0x8234, lw, lh, 0, 0x8D94, 0x1403,  # R16UI
                        (C.c_ushort * len(luma))(*luma))
        gl.glActiveTexture(0x84C2)
        gl.glTexImage2D(0x0DE1, 0, 0x823A, max(1, lw // 2), max(1, lh // 2), 0, 0x8228, 0x1403,  # RG16UI
                        (C.c_ushort * len(chroma))(*chroma))
        gl.glActiveTexture(0x84C0)

    def read(row):
        out = (C.c_ubyte * 4)()
        gl.glReadPixels(SIZE // 2, row, 1, 1, 0x1908, 0x1401, out)
        return list(out)

    # Uniform patches: run 377/381 neutral fixture, black, full range and chroma.
    cases = [(723, 512, 512, 0), (64, 512, 512, 0), (940, 512, 512, 0), (770, 512, 512, 1),
             (500, 400, 700, 0), (600, 650, 450, 0), (420, 760, 300, 0), (650, 300, 600, 1)]
    for y, cb, cr, full in cases:
        gl.glUniform1i(gl.glGetUniformLocation(program, b"uFullRange"), full)
        upload([y] * 16, [cb, cr] * 4, 4, 4)
        gl.glDrawArrays(5, 0, 4)
        out, expected = read(SIZE // 2), hdr_sdr_reference(y, cb, cr, full)
        require(gl.glGetError() == 0 and out[3] == 255 and
                all(abs(a - b) <= 2 for a, b in zip(out, expected)),
                f"P010 Y={y} Cb={cb} Cr={cr} full={full}: expected {expected}, got {out[:3]}")
        if cb == cr == 512:
            require(max(out[:3]) - min(out[:3]) <= 1, f"Neutral P010 Y={y} not neutral: {out[:3]}")
    # Orientation: image row 0 (bright) must land at the top of the target.
    gl.glUniform1i(gl.glGetUniformLocation(program, b"uFullRange"), 0)
    upload([723, 723, 64, 64], [512, 512], 2, 2)
    gl.glDrawArrays(5, 0, 4)
    top, bottom = read(SIZE * 3 // 4), read(SIZE // 4)
    require(top[0] > 200 and bottom[0] < 5, f"P010 rows flipped: top {top}, bottom {bottom}")
    gl.glUseProgram(0)
    gl.glDeleteProgram(program)
    gl.glDeleteTextures(2, textures)
    print(f"PASS: {len(cases) + 1} P010 to SDR readbacks matched")


def run(root):
    vertex = compile_stage(0x8B31, (root / "video.vert").read_text(), "vertex")
    src = (root / "video.frag").read_text()
    version, body = src.split("\n", 1)
    require(version.startswith("#version"), "GLSL version must come first")
    setup_quad()
    # Pixel and independently known alpha factor for each effect.
    color = (200, 120, 60, 255)
    cases = {
        0: [(color, 0, 1), ((200, 120, 60, 128), 0, 1)],
        3: [((26, 214, 74, 255), 1, 0), (color, 1, 1)],
        5: [(color, k, k) for k in (0, .5, 1)],
        41: [((32, 32, 32, 255), .5, 0), ((225, 225, 225, 255), .5, 1)],
        65: [((18, 69, 217, 255), 1, 0), (color, 1, 1)],
        69: [((0, 255, 0, 255), .5, .5), ((0, 255, 0, 255), 1, 0), (color, 1, 1)],
    }
    linked = measured = 0
    for effect in range(81):
        for single in (False, True):
            defines = f"#define BC_EFFECT {effect}\n"
            fragment = body
            if single:
                require(body.count("void main()") == 1, "Expected one video shader entry point")
                fragment = body.replace("void main()", "void bcRenderLayer()") + "\n" + (root / "media3-opaque.glsl").read_text()
            program = link(vertex, version + "\n" + defines + fragment, defines.strip())
            linked += 1
            for pixel, strength, matte in cases.get(effect, ()):
                for opacity in (0, .5, 1):
                    for bg in ((None,) if single else (None, (20, 70, 180))):
                        render(program, effect, single, pixel, strength, opacity, matte, bg)
                        measured += 1
            gl.glUseProgram(0)
            gl.glDeleteProgram(program)
    pq_readbacks(root, vertex)
    hdr_p010_readbacks(root, vertex)
    gl.glDeleteShader(vertex)
    print(f"PASS: {linked} shader variants linked, {measured} RGBA readbacks matched")


if __name__ == "__main__":
    root = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("BC-1/app/src/main/assets/shaders")
    display, surface, ctx = context()
    try:
        run(root)
    finally:
        bind(egl, "eglMakeCurrent", U, P, P, P, P)(display, None, None, None)
        bind(egl, "eglDestroyContext", U, P, P)(display, ctx)
        bind(egl, "eglDestroySurface", U, P, P)(display, surface)
        bind(egl, "eglTerminate", U, P)(display)
