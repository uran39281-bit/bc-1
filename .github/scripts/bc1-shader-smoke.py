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
    if effect == 69:
        uniform("uParams", 1 / 3, .5, .5, 0)
    elif effect == 82:
        uniform("uParams", 0, .55, .5, .5)
    elif effect == 83:
        uniform("uParams", 0, .5, .35, 0)
    elif effect == 84:
        uniform("uParams", .55, .08, .5, .55)
    elif effect == 85:
        uniform("uParams", .65, 0, .5, .7)
    else:
        uniform("uParams", .5, .5, .5, 0)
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


def echo_copy_readback(program):
    """Copies must remain independently visible when Fade is at its minimum."""
    gl.glUseProgram(program)

    def uniform(name, *values):
        loc = gl.glGetUniformLocation(program, name.encode())
        getattr(gl, f"glUniform{len(values)}f")(loc, *(F(x) for x in values))

    pixels = []
    for y in range(SIZE):
        for x in range(SIZE):
            checker = 190 if (x // 3 + y // 3) % 2 else 35
            pixels.extend((checker, 30 + 12 * x, 20 + 13 * y, 255))
    gl.glTexImage2D(0x0DE1, 0, 0x1908, SIZE, SIZE, 0, 0x1908, 0x1401,
                    (C.c_ubyte * len(pixels))(*pixels))
    gl.glUniform1i(gl.glGetUniformLocation(program, b"uEffect"), 84)
    uniform("uTransform", 0, 0, 1, 0)
    uniform("uShape", 1, 1, 0, 0)
    uniform("uAnchor", 0, 0)
    uniform("uAspect", 1)
    uniform("uTexel", 1 / SIZE, 1 / SIZE)
    uniform("uIntensity", .6)
    uniform("uOpacity", 1)
    outputs = []
    for copies in (0, 1):
        uniform("uParams", .55, .08, copies, 0)
        gl.glClearColor(0, 0, 0, 1)
        gl.glClear(0x4000)
        gl.glDrawArrays(5, 0, 4)
        out = (C.c_ubyte * (SIZE * SIZE * 4))()
        gl.glReadPixels(0, 0, SIZE, SIZE, 0x1908, 0x1401, out)
        outputs.append(bytes(out))
    changed = sum(any(abs(outputs[0][p + c] - outputs[1][p + c]) >= 8 for c in range(3))
                  for p in range(0, len(outputs[0]), 4))
    require(changed >= 8, f"Echo Copies changed only {changed} pixels at minimum Fade")
    require(gl.glGetError() == 0, "Echo Copies readback failed")
    print(f"PASS: Echo Copies changed {changed} pixels at minimum Fade")


def motion_readbacks(program, effect):
    """Exercise time, seek stability, alpha and bypass on a nonuniform source."""
    gl.glUseProgram(program)
    gl.glDisable(0x0BE2)
    gl.glUniform1i(gl.glGetUniformLocation(program, b"uEffect"), effect)

    def uniform(name, *values):
        loc = gl.glGetUniformLocation(program, name.encode())
        getattr(gl, f"glUniform{len(values)}f")(loc, *(F(v) for v in values))

    chart = bytes(channel for y in range(SIZE) for x in range(SIZE)
                  for channel in (x * 15, y * 15, 220 if (x + y) % 2 else 30, 163))
    gl.glTexImage2D(0x0DE1, 0, 0x1908, SIZE, SIZE, 0, 0x1908, 0x1401,
                    (C.c_ubyte * len(chart)).from_buffer_copy(chart))
    uniform("uTransform", 0, 0, 1, 0)
    uniform("uShape", 1, 1, 0, 0)
    uniform("uTexel", 1 / SIZE, 1 / SIZE)
    uniform("uOpacity", 1)

    def frame(t, strength=1, speed=.35, radius=.75):
        uniform("uIntensity", strength)
        uniform("uTime", t)
        uniform("uParams", radius, speed, .38, .2)
        gl.glDrawArrays(5, 0, 4)
        out = (C.c_ubyte * len(chart))()
        gl.glReadPixels(0, 0, SIZE, SIZE, 0x1908, 0x1401, out)
        require(gl.glGetError() == 0, f"Motion mode {effect} readback failed")
        require(bytes(out)[3::4] == chart[3::4], f"Motion mode {effect} lost source coverage")
        return bytes(out)

    for aspect in (16 / 9, 1.0, 9 / 16):
        uniform("uAspect", aspect)
        label = f"Motion mode {effect}, aspect {aspect:.3f}"
        require(frame(.37, strength=0) == chart, f"{label} changed the zero-strength frame")
        first = frame(.37)
        require(len({first, frame(.91), frame(1.89), frame(2.5)}) >= 2, f"{label} is static")
        require(frame(.37) == first, f"{label} changed on seek")
        require(frame(.13, speed=0) == frame(3.61, speed=0), f"{label} moved at zero speed")
        if effect == 96:
            # Check the protected disk away from the image centre. A plain
            # zoom would move its interior. A no-op would miss the background.
            locked = frame(0, speed=0, radius=.6)
            distant = frame(0, speed=0, radius=0)
            held = changed = released = 0
            for y in range(SIZE):
                for x in range(SIZE):
                    p = (y * SIZE + x) * 4
                    dx = ((x + .5) / SIZE - .38) * max(1., aspect)
                    dy = ((y + .5) / SIZE - .2) * max(1., 1. / aspect)
                    same = chart[p:p + 3] == locked[p:p + 3]
                    if dx*dx + dy*dy < .30**2:
                        require(same, f"{label} moved a protected pixel at {x},{y}")
                        held += 1
                        released += chart[p:p + 3] != distant[p:p + 3]
                    else:
                        changed += not same
            require(held > 20 and released > 5 and changed > 40,
                    f"{label} expected a fixed subject and moving background: {held}, {released}, {changed}")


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


def run(root):
    vertex = compile_stage(0x8B31, (root / "video.vert").read_text(), "vertex")
    src = (root / "video.frag").read_text()
    version, body = src.split("\n", 1)
    require(version.startswith("#version"), "GLSL version must come first")
    setup_quad()
    # Pixel and independently known alpha factor for each effect.
    color = (200, 120, 60, 255)
    feather = .01 + (.25 - .01) * .35
    gradient_t = max(0, min(1, (((SIZE // 2 + .5) / SIZE - .5) + feather) / (2 * feather)))
    gradient_center = gradient_t * gradient_t * (3 - 2 * gradient_t)
    cases = {
        0: [(color, 0, 1), ((200, 120, 60, 128), 0, 1)],
        3: [((26, 214, 74, 255), 1, 0), (color, 1, 1)],
        5: [(color, k, k) for k in (0, .5, 1)],
        41: [((32, 32, 32, 255), .5, 0), ((225, 225, 225, 255), .5, 1)],
        65: [((18, 69, 217, 255), 1, 0), (color, 1, 1)],
        69: [((0, 255, 0, 255), .5, .5), ((0, 255, 0, 255), 1, 0), (color, 1, 1)],
        82: [(color, 1, 1)],
        83: [(color, 0, 1), (color, 1, gradient_center)],
        84: [(color, 0, 1), ((200, 120, 60, 128), 1, 1)],
        85: [(color, 0, 1), ((200, 120, 60, 128), 1, 1)],
    }
    linked = measured = 0
    for effect in range(97):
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
            if effect == 84 and not single:
                echo_copy_readback(program)
            if 86 <= effect <= 96 and not single:
                motion_readbacks(program, effect)
            gl.glUseProgram(0)
            gl.glDeleteProgram(program)
    print("PASS: 11 Motion Lab modes including Dolly Zoom subject lock at three aspect ratios")
    pq_readbacks(root, vertex)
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
