"""Builds the assets the client ships: display font, cosmetic textures and interface sounds.
Run from the project root:  python tools/make_assets.py
"""
import math, os, struct, subprocess, sys, wave
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

OUT = "src/client/resources/assets/halcyon/"
for d in ("font", "textures/cosmetic", "sounds"):
    os.makedirs(OUT + d, exist_ok=True)

# ---------------------------------------------------------------- font
# Veyra Display: chamfered on one diagonal, sharp on the other, with middle bars that float free of the stem.
S = 112  # stroke
C = 165  # chamfer


def offset(points, closed, d):
    """Miter offset of a polyline to its left by d."""
    n, out = len(points), []
    for i in range(n):
        p = np.array(points[i], float)
        a = np.array(points[i - 1], float) if i > 0 or closed else None
        b = np.array(points[(i + 1) % n], float) if i < n - 1 or closed else None
        u = (p - a) / np.linalg.norm(p - a) if a is not None else None
        v = (b - p) / np.linalg.norm(b - p) if b is not None else None
        u = v if u is None else u
        v = u if v is None else v
        nu, nv = np.array([-u[1], u[0]]), np.array([-v[1], v[0]])
        m = nu + nv
        m /= np.linalg.norm(m)
        out.append(p + m * d / max(0.35, m.dot(nu)))
    return [tuple(p) for p in out]


def area(p):
    return sum(p[i - 1][0] * p[i][1] - p[i][0] * p[i - 1][1] for i in range(len(p))) / 2


def stroke(points, closed=False, s=S):
    l, r = offset(points, closed, s / 2), offset(points, closed, -s / 2)
    if closed:
        big, small = (l, r) if abs(area(l)) > abs(area(r)) else (r, l)
        return [big if area(big) < 0 else big[::-1], small if area(small) > 0 else small[::-1]]
    c = l + r[::-1]
    return [c if area(c) < 0 else c[::-1]]


def glyphs():
    h = S / 2
    L, B, T, M = h, h, 700 - h, 350

    def box(w):
        return w - h

    g = {}
    W = 540
    R = box(W)
    ring = [(L, T), (R - C, T), (R, T - C), (R, B), (L + C, B), (L, B + C)]
    g["A"] = W, [([(L, 0), (L, T - C), (L + C, T), (R, T), (R, 0)], 0), ([(L + 135, 240), (R, 240)], 0)]
    g["B"] = W, [([(L, B), (L, T), (R - 130, T), (R - 30, T - 100), (R - 30, M + 80), (R - 90, M), (R, M - 90), (R, B), (L, B)][:-1], 1), ([(L + 135, M), (R - 90, M)], 0)]
    g["C"] = 520, [([(505, T), (L + C, T), (L, T - C), (L, B), (505, B)], 0)]
    g["D"] = W, [([(L, T), (R - C, T), (R, T - C), (R, B + C), (R - C, B), (L, B)], 1)]
    g["E"] = 500, [([(485, T), (L + C, T), (L, T - C), (L, B), (485, B)], 0), ([(L + 135, M), (430, M)], 0)]
    g["F"] = 490, [([(480, T), (L + C, T), (L, T - C), (L, 0)], 0), ([(L + 135, M - 20), (420, M - 20)], 0)]
    g["G"] = W, [([(R + h - 15, T), (L + C, T), (L, T - C), (L, B), (R, B), (R, 330), (R - 190, 330)], 0)]
    g["H"] = W, [([(L, 0), (L, 700)], 0), ([(R, 0), (R, 700)], 0), ([(L + 135, M), (R, M)], 0)]
    g["I"] = 2 * h, [([(L, 0), (L, 700)], 0)]
    g["J"] = 470, [([(414, 700), (414, B), (L + 120, B), (L, B + 120), (L, 260)], 0)]
    g["K"] = 540, [([(L, 0), (L, 700)], 0), ([(480, 700), (225, 350), (490, 0)], 0)]
    g["L"] = 460, [([(L, 700), (L, B), (450, B)], 0)]
    g["M"] = 660, [([(L, 0), (L, T), (330, 270), (604, T), (604, 0)], 0)]
    g["N"] = 560, [([(L, 0), (L, T - 20), (504, 80), (504, 700)], 0)]
    g["O"] = W, [(ring, 1)]
    g["P"] = W, [([(L, 0), (L, T), (R - C, T), (R, T - C), (R, 270), (L + 135, 270)], 0)]
    g["Q"] = W, [(ring, 1), ([(R - 190, 230), (R + 45, -45)], 0)]
    g["R"] = W, [([(L, 0), (L, T), (R - C, T), (R, T - C), (R, 300), (L + 135, 300)], 0), ([(R - 190, 280), (R + 5, 0)], 0)]
    g["S"] = 520, [([(500, T), (L + C, T), (L, T - C), (L, M), (464, M), (464, B + C), (464 - C, B), (20, B)], 0)]
    g["T"] = 500, [([(0, T), (500, T)], 0), ([(250, T), (250, 0)], 0)]
    g["U"] = W, [([(L, 700), (L, B + C), (L + C, B), (R, B), (R, 700)], 0)]
    g["V"] = 560, [([(45, 700), (280, 60), (515, 700)], 0)]
    g["W"] = 760, [([(45, 700), (205, 70), (380, 520), (555, 70), (715, 700)], 0)]
    g["X"] = 540, [([(50, 700), (490, 0)], 0), ([(490, 700), (50, 0)], 0)]
    g["Y"] = 540, [([(45, 700), (270, 330), (495, 700)], 0), ([(270, 360), (270, 0)], 0)]
    g["Z"] = 520, [([(10, T), (445, T), (75, B), (510, B)], 0)]
    g["0"] = W, [(ring, 1), ([(215, 270), (325, 430)], 0)]
    g["1"] = 300, [([(20, 560), (190, T), (190, 0)], 0)]
    g["2"] = 520, [([(20, T), (464 - C, T), (464, T - C), (464, M), (L, M), (L, B), (505, B)], 0)]
    g["3"] = 510, [([(15, T), (454, T), (454, B), (15, B)], 0), ([(150, M), (454, M)], 0)]
    g["4"] = 540, [([(L, 700), (L, 230), (530, 230)], 0), ([(410, 460), (410, 0)], 0)]
    g["5"] = 520, [([(500, T), (L, T), (L, M), (464, M), (464, B + C), (464 - C, B), (15, B)], 0)]
    g["6"] = W, [([(R, T), (L + C, T), (L, T - C), (L, B), (R, B), (R, M), (L + 135, M)], 0)]
    g["7"] = 490, [([(10, T), (420, T), (190, 0)], 0)]
    g["8"] = W, [(ring, 1), ([(L + 135, M), (R, M)], 0)]
    g["9"] = W, [([(R - 135, M), (L, M), (L, T), (R, T), (R, B + C), (R - C, B), (30, B)], 0)]
    g["."] = S, [([(h, 0), (h, S)], 0)]
    g["-"] = 340, [([(20, M), (320, M)], 0)]
    g["/"] = 380, [([(50, 0), (330, 700)], 0)]
    g[":"] = S, [([(h, 120), (h, 232)], 0), ([(h, 430), (h, 542)], 0)]
    g["!"] = S, [([(h, 230), (h, 700)], 0), ([(h, 0), (h, S)], 0)]
    return g


def font():
    from fontTools.fontBuilder import FontBuilder
    from fontTools.pens.ttGlyphPen import TTGlyphPen
    g = glyphs()
    order, cmap, table, metrics = [".notdef", "space"], {32: "space"}, {}, {".notdef": (400, 0), "space": (260, 0)}
    for n in order:
        table[n] = TTGlyphPen(None).glyph()
    for ch, (w, strokes) in g.items():
        name = "u%04X" % ord(ch)
        pen = TTGlyphPen(None)
        for pts, closed in strokes:
            for contour in stroke(pts, bool(closed)):
                pen.moveTo((round(contour[0][0]) + 45, round(contour[0][1])))
                for p in contour[1:]:
                    pen.lineTo((round(p[0]) + 45, round(p[1])))
                pen.closePath()
        order.append(name)
        table[name] = pen.glyph()
        metrics[name] = (int(w) + 90, 45)
        cmap[ord(ch)] = name
        cmap[ord(ch.lower())] = name
    fb = FontBuilder(1000, isTTF=True)
    fb.setupGlyphOrder(order)
    fb.setupCharacterMap(cmap)
    fb.setupGlyf(table)
    fb.setupHorizontalMetrics(metrics)
    fb.setupHorizontalHeader(ascent=800, descent=-200)
    fb.setupNameTable({"familyName": "Veyra Display", "styleName": "Regular", "uniqueFontIdentifier": "VeyraDisplay-1.0",
                        "fullName": "Veyra Display", "psName": "VeyraDisplay-Regular", "version": "Version 1.0"})
    fb.setupOS2(sTypoAscender=800, sTypoDescender=-200, usWinAscent=800, usWinDescent=200, sCapHeight=700)
    fb.setupPost()
    fb.save(OUT + "font/veyra-display.ttf")


# ---------------------------------------------------------------- textures
rng = np.random.default_rng(7)


def noise(w, h, cell, octaves=4):
    out, amp, total = np.zeros((h, w)), 1.0, 0.0
    for _ in range(octaves):
        gw, gh = max(2, int(w / cell) + 2), max(2, int(h / cell) + 2)
        small = Image.fromarray((rng.random((gh, gw)) * 255).astype(np.uint8))
        out += np.asarray(small.resize((w, h), Image.BICUBIC), float) / 255 * amp
        total += amp
        amp *= 0.55
        cell = max(2, cell / 2)
    return out / total


def cells(n, count):
    """Distance to the nearest and second nearest of some random points, wrapping around: the creases of leather."""
    pts = rng.random((count, 2)) * n
    pts = np.concatenate([pts + (a * n, b * n) for a in (-1, 0, 1) for b in (-1, 0, 1)])
    pts = pts[((pts > -n * 0.2) & (pts < n * 1.2)).all(1)].astype(np.float32)
    first, second = np.zeros((n, n), np.float32), np.zeros((n, n), np.float32)
    xs = np.arange(n, dtype=np.float32)
    for y in range(n):
        near = pts[np.abs(pts[:, 1] - y) < n * 5 / math.sqrt(count)]
        d = np.sqrt((xs[:, None] - near[:, 0]) ** 2 + (y - near[:, 1]) ** 2)
        two = np.partition(d, 1, axis=1)[:, :2]
        first[y], second[y] = two[:, 0], two[:, 1]
    return first, second


def save(name, rgb, height):
    out = np.dstack([np.clip(rgb, 0, 255), np.clip(height, 0.02, 1) * 255]).astype(np.uint8)
    Image.fromarray(out, "RGBA").save(OUT + "textures/cosmetic/" + name + ".png")


def veins(n, trunks):
    img = Image.new("L", (n, n))
    d = ImageDraw.Draw(img)

    def grow(x, y, a, width, life):
        while life > 0:
            nx, ny = x + math.cos(a) * 9, y + math.sin(a) * 9
            for ox in (-n, 0, n):
                d.line([x + ox, y, nx + ox, ny], fill=int(90 + 34 * width), width=max(1, round(width)))
            x, y, a = nx, ny, a + rng.uniform(-0.22, 0.22)
            width *= 0.985
            life -= 1
            if width > 1.1 and rng.random() < 0.13:
                grow(x, y, a + rng.choice([-1, 1]) * rng.uniform(0.4, 0.9), width * 0.62, life * 0.6)

    for k in range(trunks):
        grow((k + 0.5) * n / trunks + rng.uniform(-9, 9), 0, math.pi / 2 + rng.uniform(-0.15, 0.15), 4.4, n / 8)
    return np.asarray(img.filter(ImageFilter.GaussianBlur(1.3)), float) / 255


def skin(name, deep, mid, pale, vein):
    n = 768
    f1, f2 = cells(n, 2600)
    g1, g2 = cells(n, 380)
    fine, coarse = np.clip((f2 - f1) / 7, 0, 1), np.clip((g2 - g1) / 13, 0, 1)
    v = veins(n, 8)
    height = 0.30 + 0.30 * fine ** 0.6 + 0.16 * coarse ** 0.5 + 0.30 * v + 0.08 * noise(n, n, 6, 2)
    tone = np.clip((noise(n, n, 150, 4) - 0.5) * 2.2 + 0.5, 0, 1)[..., None]
    rgb = np.array(deep) * (1 - tone) + np.array(mid) * tone
    thin = np.clip((noise(n, n, 90, 3) - 0.52) * 3, 0, 1)[..., None]
    rgb = rgb * (1 - thin * 0.45) + np.array(pale) * thin * 0.45
    rgb = rgb * (0.70 + 0.30 * fine[..., None] ** 0.7) * (0.84 + 0.16 * coarse[..., None])
    rgb = rgb * (1 - 0.6 * v[..., None]) + np.array(vein) * 0.6 * v[..., None]
    save(name, rgb, height)


def feather():
    w, h = 192, 1024
    Y, X = np.mgrid[0:h, 0:w].astype(float)
    t, x = Y / h, (X / w - 0.5) * 2
    half = np.minimum(1, (t * 9) ** 0.6) * (1 - np.clip((t - 0.66) / 0.34, 0, 1) ** 2.1) ** 0.62
    lead = np.where(x > 0, 0.80, 0.97)  # The leading side is narrower, as on a real flight feather.
    # Barbs leave the shaft at an angle; here and there two of them part.
    barb = (t * 46 + np.abs(x) * -3.6) * 2 * math.pi
    split = np.zeros((h, w))
    for _ in range(9):
        at, side, deep = rng.uniform(0.25, 0.92), rng.choice([-1, 1]), rng.uniform(0.3, 0.75)
        line = t * 1.0 - np.abs(x) * 0.078
        split = np.maximum(split, (np.abs(line - at) < 0.0042 * np.clip((np.abs(x) - 1 + deep) / deep, 0, 1)) & (np.sign(x) == side))
    edge = half * lead - np.abs(x) + 0.006 * np.sin(barb * 0.5)
    quill = (t < 0.09) & (np.abs(x) < 0.06)
    alpha = np.clip(edge * w / 6 + 0.5, 0, 1) * (1 - split) * np.clip((t - 0.045) * 40, 0, 1)
    alpha = np.maximum(alpha, quill)
    tone = 0.93 + 0.018 * np.sin(barb) + 0.014 * np.sin(barb * 3.1 + noise(w, h, 20, 2) * 6)
    tone *= 0.88 + 0.14 * noise(w, h, 60, 3)
    tone *= 1 - 0.20 * np.exp(-(np.abs(x) / 0.13) ** 2)
    tone *= 0.80 + 0.20 * np.clip(edge * 5, 0, 1)
    tone *= 0.82 + 0.18 * np.clip(t * 2.4, 0, 1)
    rgb = np.dstack([tone * 247, tone * 242, tone * 233])
    shaft = np.clip(1 - np.abs(x) / (0.055 * (1.15 - t)), 0, 1)[..., None] ** 0.5
    rgb = rgb * (1 - shaft) + np.array([226, 208, 176]) * (0.75 + 0.25 * shaft) * shaft
    # Colour runs past the edge so filtering never pulls in black.
    out = np.dstack([np.clip(rgb, 0, 255), alpha * 255]).astype(np.uint8)
    Image.fromarray(out, "RGBA").save(OUT + "textures/cosmetic/feather.png")


def horn():
    n = 512
    fibre = np.asarray(Image.fromarray((rng.random((8, n)) * 255).astype(np.uint8)).resize((n, n), Image.BICUBIC), float) / 255
    y = np.arange(n)[:, None] / n
    ring = 0.5 + 0.5 * np.sin(y * 2 * math.pi * 15 + noise(n, n, 90, 3) * 4)
    tone = np.clip(0.15 + 0.45 * noise(n, n, 60, 4) + 0.28 * fibre + 0.18 * ring, 0, 1)[..., None]
    rgb = np.array((38, 30, 27)) * (1 - tone) + np.array((158, 134, 108)) * tone
    crack = np.clip(1 - np.abs(noise(n, n, 34, 3) - 0.5) * 26, 0, 1)[..., None]
    rgb *= 1 - 0.45 * crack
    save("horn", rgb, 0.25 + 0.35 * ring + 0.25 * fibre - 0.2 * crack[..., 0])


def gold():
    n = 512
    brushed = np.asarray(Image.fromarray((rng.random((n, 10)) * 255).astype(np.uint8)).resize((n, n), Image.BICUBIC), float) / 255
    dents = noise(n, n, 70, 2)
    rgb = np.dstack([np.full((n, n), k) for k in (232, 190, 110)]) * (0.80 + 0.2 * dents)[..., None]
    save("gold", rgb, 0.3 + 0.12 * brushed + 0.5 * dents)


def textures():
    for old in ("demon_wings", "membrane_wings", "feather_wings", "tail"):
        if os.path.exists(OUT + "textures/cosmetic/" + old + ".png"):
            os.remove(OUT + "textures/cosmetic/" + old + ".png")
    skin("demon_skin", (58, 14, 16), (132, 30, 28), (184, 74, 58), (44, 8, 14))
    skin("leather_skin", (74, 52, 40), (136, 100, 72), (190, 148, 112), (62, 36, 30))
    feather()
    horn()
    gold()
    n = 64
    save("gem", np.dstack([np.full((n, n), 196.0), np.full((n, n), 26.0), np.full((n, n), 48.0)]), np.full((n, n), 0.5))


# ---------------------------------------------------------------- sounds
RATE = 44100


def soften(x, cutoff):
    """Two gentle low-pass stages, forwards only."""
    k = 1 - math.exp(-2 * math.pi * cutoff / RATE)
    for _ in range(2):
        y = 0.0
        out = np.empty_like(x)
        for n in range(len(x)):
            y += k * (x[n] - y)
            out[n] = y
        x = out
    return x


def keys(freq, seconds, decay=4.0, touch=1.1):
    """An old electric piano played softly: a bell in the first moment, then a round, slightly wobbling tone."""
    t = np.arange(int(RATE * seconds)) / RATE
    wow = 0.0022 * np.sin(2 * np.pi * 4.1 * t + freq) / (2 * np.pi * 4.1) * 2 * np.pi * freq
    a = 2 * np.pi * freq * t + wow
    body = np.sin(a + touch * np.exp(-t * decay * 1.7) * np.sin(a)) + 0.10 * np.exp(-t * 16) * np.sin(a * 7)
    low = 0.35 * np.sin(a / 2) * np.exp(-t * decay * 1.4)
    return (body + low) * np.exp(-t * decay) * (1 - np.exp(-t / 0.006))


def tap(freq=170, seconds=0.09, noise=0.35):
    """A fingertip on wood."""
    t = np.arange(int(RATE * seconds)) / RATE
    thud = np.sin(2 * np.pi * (freq * t + freq * 0.012 * (1 - np.exp(-t * 90)))) * np.exp(-t * 55)
    return (thud + noise * soften(rng.standard_normal(len(t)), 1400) * 3 * np.exp(-t * 130)) * (1 - np.exp(-t / 0.0012))


def mix(length, cutoff, *parts):
    out = np.zeros(int(RATE * length))
    for at, gain, s in parts:
        i = int(at * RATE)
        s = s[: len(out) - i]
        out[i:i + len(s)] += s * gain
    # A small, dark room.
    wet = np.zeros_like(out)
    for d, g in ((0.019, 0.20), (0.031, 0.17), (0.047, 0.14), (0.071, 0.11), (0.103, 0.08), (0.149, 0.06)):
        k = int(d * RATE)
        wet[k:] += out[:-k] * g if k < len(out) else 0
    out = soften(out, cutoff) + soften(wet, cutoff * 0.55)
    return out * np.minimum(1, np.arange(len(out))[::-1] / (0.05 * RATE)) ** 1.5


def note(n):
    return 440 * 2 ** ((n - 69) / 12)


def sounds(encoder):
    F3, A3, C4, D4, E4, G4, A4, C5 = (note(n) for n in (53, 57, 60, 62, 64, 67, 69, 72))
    s = {
        "hover": (0.045, mix(0.12, 1500, (0, 0.5, tap(230, 0.06, 0.2)))),
        "click": (0.30, mix(0.22, 1900, (0, 0.8, tap(175)))),
        "slide": (0.05, mix(0.10, 1500, (0, 0.5, tap(260, 0.05, 0.15)))),
        "on": (0.26, mix(0.95, 2300, (0, 0.55, keys(C4, 0.9, 4.6)), (0.085, 0.6, keys(G4, 0.85, 4.4)))),
        "off": (0.24, mix(0.85, 1700, (0, 0.55, keys(G4, 0.8, 6.0)), (0.085, 0.6, keys(D4, 0.75, 5.4)))),
        "success": (0.26, mix(1.2, 2300, (0, 0.5, keys(A4, 1.1, 4.0)), (0.11, 0.5, keys(C5, 1.05, 3.8)))),
        "fail": (0.26, mix(0.8, 1100, (0, 0.6, keys(A3, 0.75, 6.0)), (0.10, 0.6, keys(F3, 0.7, 5.6)))),
        "open": (0.28, mix(1.9, 2000, (0, 0.5, keys(F3, 1.8, 2.4)), (0.05, 0.42, keys(A3, 1.8, 2.4)), (0.10, 0.42, keys(C4, 1.75, 2.4)), (0.15, 0.46, keys(E4, 1.7, 2.3)))),
        "close": (0.22, mix(1.1, 1500, (0, 0.5, keys(E4, 1.0, 4.4)), (0.07, 0.5, keys(A3, 1.0, 4.0)))),
    }
    os.makedirs("launcher/sounds", exist_ok=True)
    for name, (level, data) in s.items():
        data = data / np.max(np.abs(data)) * level
        encoder(OUT + "sounds/" + name + ".ogg", data)
        with wave.open("launcher/sounds/" + name + ".wav", "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes((np.clip(data, -1, 1) * 32767).astype("<i2").tobytes())


def lofi():
    """Half a minute of slow chords and dust that loops without a seam, for the launcher."""
    beat, bars = 60 / 66, 8
    size = int(RATE * beat * 4 * bars)
    out = np.zeros(size)

    def put(at, gain, s):
        i = np.arange(len(s)) + int(at * RATE)
        np.add.at(out, i % size, s * gain)

    chords = [(41, 57, 60, 64, 67), (40, 55, 59, 62, 67), (38, 57, 60, 65, 69), (43, 53, 59, 62, 69)]
    melody = [(0, 2.5, 76), (0, 3.5, 72), (1, 2, 74), (2, 1.5, 72), (2, 3, 69), (3, 2.5, 71), (4, 2.5, 79), (4, 3.5, 76), (5, 2, 74), (6, 2.5, 72), (7, 1.5, 74), (7, 3, 67)]
    for bar in range(bars):
        c = chords[bar % 4]
        at = bar * 4 * beat
        put(at, 0.55, keys(note(c[0]), 4.5, 0.9, 0.5))
        for k, n in enumerate(c[1:]):
            put(at + 0.03 * k + 0.02, 0.17, keys(note(n), 4.2, 1.0, 0.8))
            put(at + 2.5 * beat + 0.02 * k, 0.09, keys(note(n), 2.5, 1.8, 0.6))
    for bar, b, n in melody:
        put((bar * 4 + b) * beat, 0.12, keys(note(n), 2.2, 1.7, 0.9))
    spec = np.fft.rfft(out)
    f = np.fft.rfftfreq(size, 1 / RATE)
    spec *= 1 / (1 + (f / 1500) ** 4)
    out = np.fft.irfft(spec, size)
    out /= np.max(np.abs(out))
    # Tape hush and a few specks of dust, made on a ring as well.
    hush = np.fft.irfft(np.fft.rfft(rng.standard_normal(size)) / (1 + (f / 900) ** 2), size)
    out += 0.012 * hush / np.std(hush)
    for _ in range(70):
        i = rng.integers(0, size - 200)
        out[i:i + 90] += rng.uniform(-0.03, 0.03) * np.exp(-np.arange(90) / 14)
    half = np.interp(np.arange(0, size, 2), np.arange(size), out) * 0.8
    with wave.open("launcher/sounds/lofi.wav", "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE // 2)
        w.writeframes((np.clip(half, -1, 1) * 32767).astype("<i2").tobytes())


def encoder():
    try:
        import soundfile
        return lambda path, d: soundfile.write(path, d, RATE, format="OGG", subtype="VORBIS")
    except ImportError:
        pass
    import shutil
    exe = shutil.which("ffmpeg")
    if exe is None:
        import imageio_ffmpeg
        exe = imageio_ffmpeg.get_ffmpeg_exe()

    def run(path, d):
        pcm = (np.clip(d, -1, 1) * 32767).astype("<i2").tobytes()
        subprocess.run([exe, "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "6", path], input=pcm, check=True)

    return run


if __name__ == "__main__":
    # "python tools/make_assets.py sounds" makes only the sounds.
    if "sounds" not in sys.argv:
        font()
        textures()
    sounds(encoder())
    lofi()
    print("assets written")
