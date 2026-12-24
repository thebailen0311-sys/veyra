"""Cuts the trailer: every cut on a bar of the song, the song muffled under the voice, its drop on the fight.
usage: edit.py [audio|video|all]   VEYRA_SONG = the song"""
import hashlib, math, os, pathlib, subprocess, sys
from concurrent.futures import ProcessPoolExecutor
import cv2, numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter
from scipy.io import wavfile
from scipy.signal import butter, sosfiltfilt, stft, fftconvolve
sys.path.insert(0, str(pathlib.Path(__file__).parent))
from script import SHOTS
FILM, VOICE, OUT = pathlib.Path("build/film/trailer"), pathlib.Path("build/film/voice"), pathlib.Path("build/film/cut")
W, H, FPS, R = 1920, 1080, 60, 48000
# How far the picture goes in on a menu, on what point, and from when to when (seconds into the shot).
ZOOM = {"panel": (1.66, 1050, 545, -2, 0), "pages": (1.52, 1200, 540, -2, 0), "search": (1.66, 960, 545, -2, 0), "themes": (1.32, 960, 670, -2, 0), "delays": (1.66, 1050, 545, -2, 0), "totem": (1.45, 960, 500, .6, 1.6)}
LOW = ("overlays", "anchor", "totem", "hands", "drop", "worlds", "emotes", "walks")
FONT = "src/client/resources/assets/halcyon/font/inter-bold.ttf"
MEDIUM = "src/client/resources/assets/halcyon/font/inter-medium.ttf"
LEAD, DROP = 0.3, "drop"

def wav(p):
    r, a = wavfile.read(p); a = a.astype(np.float32) / (32768 if a.dtype == np.int16 else 1)
    if a.ndim == 1: a = np.stack([a, a], 1)
    if r != R:
        n = int(len(a) * R / r); x = np.linspace(0, len(a) - 1, n); a = np.stack([np.interp(x, np.arange(len(a)), a[:, c]) for c in (0, 1)], 1).astype(np.float32)
    return a

def song():
    OUT.mkdir(parents=True, exist_ok=True)
    f = OUT / "song.wav"
    if not f.exists(): subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", os.environ["VEYRA_SONG"], "-map", "0:a:0", "-ac", "2", "-ar", str(R), f], check=True)
    a = wav(f); m = a.mean(1)
    _, _, Z = stft(m, R, nperseg=2048, noverlap=1536)
    S = np.log1p(100 * np.abs(Z)); flux = np.maximum(0, np.diff(S, axis=1)).sum(0)
    flux = np.maximum(0, flux - np.convolve(flux, np.ones(43) / 43, "same")); fr = R / 512
    def score(b):
        p = 60 / b * fr; n = np.arange(0, len(flux) - p - 1, p)
        return max((flux[(n + k).astype(int)].sum() / len(n), k) for k in np.arange(0, p, 1.0))
    bpm = max(np.arange(155, 158, .02), key=lambda b: score(b)[0]); beat = 60 / bpm; phase = score(bpm)[1] / fr
    lo = sosfiltfilt(butter(4, 120, "low", fs=R, output="sos"), m); w = R // 50
    e = np.sqrt(np.convolve(lo ** 2, np.ones(w) / w, "same")); i0, i1 = int(85.5 * R), int(92 * R)
    drop = (i0 + int(np.argmax(e[i0:i1] > 0.5 * e[i0:i1].max()))) / R
    drop = phase + round((drop - phase) / beat) * beat
    return a, bpm, beat, drop

def plan(beat):
    bar, t, rows = beat * 4, 0.0, []
    for name, clip, start, tag, cap, line, bars in SHOTS:
        v = 0.0
        if line: v = len(wav(VOICE / (name + ".wav"))) / R
        n = (math.ceil((LEAD + v + .1) / bar * 2) / 2 if line else 0) + bars
        rows.append(dict(name=name, clip=clip, start=start, tag=tag, cap=cap, line=line, at=t, len=n * bar, voice=v)); t += n * bar
    return rows, t

def whoosh(seconds=.55):
    n = int(seconds * R); g = np.random.default_rng(4); x = g.standard_normal((n, 2)); t = np.linspace(0, 1, n)[:, None]
    lo = sosfiltfilt(butter(2, [250, 1200], "band", fs=R, output="sos"), x, axis=0); hi = sosfiltfilt(butter(2, [1500, 7000], "band", fs=R, output="sos"), x, axis=0)
    return ((lo * (1 - t) + hi * t * .6) * np.sin(np.pi * t ** 1.6) ** 2 * .5).astype(np.float32)

def audio():
    a, bpm, beat, drop = song(); rows, total = plan(beat); bar = 4 * beat; n = int(total * R)
    want = next(r["at"] for r in rows if r["name"] == DROP)
    # The song starts on a bar; whole bars are taken out under a spoken line so that its drop meets the fight.
    begin = drop % bar; skip = drop - begin - want; k = round(skip / bar) * bar
    print(f"bpm {bpm:.2f}, drop {drop:.2f} s, fight at {want:.2f} s, taking out {k:.2f} s, length {total:.1f} s")
    if k < 0: sys.exit("the part before the fight is longer than the song's: shorten it")
    r0 = next(r for r in rows if r["name"] == "themes"); cut = r0["at"]
    left = len(a) / R - drop - (total - want)
    if left < 0: print(f"! the song ends {-left:.1f} s before the picture")
    x = np.zeros((n, 2), np.float32); c, f = int(cut * R), int(.03 * R); b = int(begin * R)
    x[:c + f] = a[b:b + c + f]; tail = a[b + int(k * R) + c - f:][:n - c + f].copy(); ramp = np.linspace(0, 1, 2 * f)[:, None]
    x[c - f:c + f] *= 1 - ramp; tail[:2 * f] *= ramp; x[c - f:c - f + len(tail)] += tail
    # Muffled: the filter closes before a line and opens again after it.
    env = np.zeros(n)
    for r in rows:
        if r["line"]:
            s, e = int((r["at"] + LEAD - .28) * R), int((r["at"] + LEAD + r["voice"] + .05) * R)
            env[max(0, s):e] = 1
    w = np.hanning(int(.34 * R)); env = np.clip(fftconvolve(env, w / w.sum(), "same"), 0, 1)[:, None]
    steps = [x] + [sosfiltfilt(butter(2, hz, "low", fs=R, output="sos"), x, axis=0) for hz in (3500, 1100, 380)]
    p = env[:, 0] * 3; mix = np.zeros((n, 2))
    for i, s in enumerate(steps): mix += s * np.clip(1 - np.abs(p - i), 0, 1)[:, None]
    mix *= .62 * 10 ** (-11 * env / 20)
    def add(s, t, g):
        i = int(t * R)
        if i < 0: s, i = s[-i:], 0
        s = s[:max(0, n - i)]; mix[i:i + len(s)] += s * g
    S = {k: wav(f"launcher/sounds/{k}.wav") for k in ("click", "open", "close", "slide", "tick")}
    kinds = {"click": ("click", .5), "open": ("open", .4), "menu": ("open", .5), "shut": ("close", .45), "key": ("tick", .5), "slide": ("slide", .3)}
    air = whoosh()
    for r in rows:
        if r["at"] > 0: add(air, r["at"] - .36, .8)
        if r["line"]: add(wav(VOICE / (r["name"] + ".wav")), r["at"] + LEAD, 1.0)
        notes = FILM / (r["clip"] + ".txt")
        if notes.exists():
            for l in notes.read_text().splitlines():
                t, what = l.split()[:2]; t = float(t) - r["start"]
                if 0 <= t < r["len"] - .1: add(S[kinds[what][0]], r["at"] + t, kinds[what][1])
    mix[-int(1.6 * R):] *= np.linspace(1, 0, int(1.6 * R))[:, None] ** 1.5
    wavfile.write(OUT / "mix.wav", R, np.clip(mix, -1.4, 1.4).astype(np.float32))
    np.save(OUT / "env.npy", env[::R // 100, 0])

def ease(x): x = min(1, max(0, x)); return 1 - (1 - x) ** 4

def words(text, path, size, colour, glow=0, track=0):
    f = ImageFont.truetype(path, size); w = int(f.getlength(text)) + 160; im = Image.new("RGBA", (w, size * 2 + 80)); d = ImageDraw.Draw(im)
    if glow:
        d.text((80, 40 + size // 3), text, font=f, fill=glow); im = im.filter(ImageFilter.GaussianBlur(size / 5)); d = ImageDraw.Draw(im)
    d.text((80, 40 + size // 3), text, font=f, fill=colour); return np.asarray(im).astype(np.float32)

def put(img, s, cx, cy, a, k=1.0):
    if a <= .003: return
    if k != 1: s = cv2.resize(s, None, fx=k, fy=k, interpolation=cv2.INTER_LINEAR)
    h, w = s.shape[:2]; x, y = int(round(cx - w / 2)), int(round(cy - h / 2)); x0, y0, x1, y1 = max(0, x), max(0, y), min(W, x + w), min(H, y + h)
    if x0 >= x1 or y0 >= y1: return
    s = s[y0 - y:y1 - y, x0 - x:x1 - x]; m = s[..., 3:] / 255 * a; d = img[y0:y1, x0:x1]
    d[:] = (d * (1 - m) + s[..., 2::-1] * m).astype(np.uint8)

def cuts(text, pieces, pad=80):
    """Where each letter of a drawn line begins and ends, so letters can move one after the other."""
    x, out = pad, []
    for part, f in pieces:
        out += [x + f.getlength(part[:k]) for k in range(len(part))]; x += f.getlength(part)
    out[0] = 0; return [int(round(v)) for v in out]

def letters(img, s, at, cx, cy, t, gap, time, rise, a=1.0, k=1.0):
    w = s.shape[1]; edge = at + [w]
    for j in range(len(at)):
        if edge[j + 1] <= edge[j]: continue
        e = ease((t - j * gap) / time)
        put(img, s[:, edge[j]:edge[j + 1]], cx + ((edge[j] + edge[j + 1]) / 2 - w / 2) * k, cy + rise * (1 - e), e * a, k)

DUST = np.random.default_rng(7).uniform(0, 1, (110, 4))

def pulse(img, t, beat):
    """Rings on the beat and drifting dust behind the title."""
    o = np.zeros((H // 2, W // 2, 3), np.uint8)
    for b in range(int(t / beat) + 1):
        u = (t - b * beat) / 1.5
        if u >= 1 or b % 2: continue
        v = (1 - u) ** 2 * .55; cv2.circle(o, (W // 4, H // 4 - 25), int(60 + 620 * ease(u * .8)), (int(255 * v), int(120 * v), int(185 * v)), 2, cv2.LINE_AA)
    for x, y, z, q in DUST:
        v = (.25 + .5 * z) * (.6 + .4 * math.sin(t * 2 + q * 6)); cv2.circle(o, (int((x + .02 * math.sin(t * .6 + q * 6)) * W / 2), int((y - t * (.015 + .05 * z)) % 1 * H / 2)), 1 + int(z * 1.6), (int(255 * v), int(170 * v), int(215 * v)), -1, cv2.LINE_AA)
    return cv2.add(img, cv2.resize(o, (W, H), interpolation=cv2.INTER_LINEAR))

HUES = {"panel": ((255, 70, 150), (90, 60, 255)), "delays": ((255, 90, 60), (255, 40, 140)), "pages": ((40, 130, 255), (150, 60, 255)), "search": ((0, 170, 220), (60, 70, 255)),
        "themes": ((255, 60, 110), (255, 140, 40)), "dropdown": ((0, 200, 150), (30, 90, 255)), "totem": ((255, 170, 40), (240, 60, 90))}
ROUND = None

def floor(t, name):
    """A bright moving gradient, its own colours for every part."""
    p, q = HUES.get(name, ((130, 60, 255), (255, 60, 160))); y, x = np.mgrid[0:68, 0:120].astype(np.float32); x /= 120; y /= 68
    w = .5 + .5 * np.sin(x * 2.6 + y * 1.7 + t * .5 + .7 * np.sin(y * 3 - t * .35)); l = .42 + .52 * np.exp(-((x - .5 - .35 * math.sin(t * .4)) ** 2 * 3 + (y - .4 - .3 * math.cos(t * .33)) ** 2 * 4))
    c = (w[..., None] * np.array(p[::-1]) + (1 - w[..., None]) * np.array(q[::-1])) * l[..., None]
    return spread(c, 0, 0)

def spread(small, gx, gy):
    """A small soft picture over the whole frame, in sixteen bits with grain, so it shows no steps."""
    global GRAIN
    if GRAIN is None: GRAIN = np.random.default_rng(1).integers(0, 192, (H + 64, W + 64, 3), np.uint16)
    big = cv2.resize(cv2.resize((np.clip(small, 0, 255) * 64).astype(np.uint16), (W // 4, H // 4), interpolation=cv2.INTER_CUBIC), (W, H), interpolation=cv2.INTER_LINEAR)
    return cv2.convertScaleAbs(cv2.add(big, GRAIN[gy:gy + H, gx:gx + W]), alpha=1 / 64)

def float_(img, back, t, u, side):
    """The picture as a rounded card floating in space. u = 1 far away, 0 in place; it never stands quite still."""
    global ROUND
    if ROUND is None:
        ROUND = np.zeros((H, W), np.uint8); cv2.rectangle(ROUND, (0, 34), (W, H - 34), 255, -1); cv2.rectangle(ROUND, (34, 0), (W - 34, H), 255, -1)
        for x, y in ((34, 34), (W - 35, 34), (34, H - 35), (W - 35, H - 35)): cv2.circle(ROUND, (x, y), 34, 255, -1, cv2.LINE_AA)
    an = math.radians(5 * math.sin(t * .7 + side) + 42 * u * side); tip = math.radians(3 * math.cos(t * .55) + 12 * u); k = .80 * (1 - .45 * u); pts = []
    for x, y in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
        x, y = x * W / 2, y * H / 2; X, Z = x * math.cos(an), x * math.sin(an); Y, Z = y * math.cos(tip) - Z * math.sin(tip), y * math.sin(tip) + Z * math.cos(tip)
        q = 2400 / (2400 + Z) * k; pts.append((W / 2 + X * q - side * 900 * u, H * .555 + Y * q + 6 * math.sin(t * 1.1)))
    M = cv2.getPerspectiveTransform(np.float32([(0, 0), (W, 0), (W, H), (0, H)]), np.float32(pts))
    hole = cv2.warpPerspective(ROUND, M, (W, H), flags=cv2.INTER_AREA); low = cv2.resize(hole, (W // 8, H // 8))
    dark = cv2.resize(cv2.GaussianBlur(np.roll(low, 4, 0), (0, 0), 7), (W, H))
    back = cv2.multiply(back, cv2.merge([255 - (dark * .62).astype(np.uint8)] * 3), scale=1 / 255)
    pic = cv2.warpPerspective(img, M, (W, H), flags=cv2.INTER_LINEAR); rim = cv2.findNonZero(cv2.inRange(hole, 1, 254)).reshape(-1, 2)
    # Only the soft rim needs mixing; the inside is simply copied.
    y, x = rim[:, 1], rim[:, 0]; m = hole[y, x][:, None].astype(np.float32) / 255; edge = back[y, x] * (1 - m) + pic[y, x] * m
    back = cv2.copyTo(pic, cv2.inRange(hole, 255, 255), back); back[y, x] = np.rint(edge).astype(np.uint8); return back

def grade(img, sat=1.22, con=1.08, lift=6):
    """A little more colour and contrast than the game gives."""
    M = np.hstack([np.eye(3) * sat * con + (1 - sat) * con * np.array([.114, .587, .299]), np.full((3, 1), lift)]); return cv2.transform(img, M)

WALL = [("crystals", 5), ("dropdown", 3), ("worlds", 0), ("panel", 4), ("emotes", 1), ("anchor", 1), ("hands", 0), ("themes", 5), ("walks", 2), ("worlds", 6), ("totem", 1), ("search", 3)]
TW, TH = 640, 360

def tiles():
    out = []
    for k, (c, at) in enumerate(WALL):
        f = OUT / f"tile{k}.mp4"
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-ss", str(at), "-t", "7", "-i", FILM / f"{c}.mp4", "-vf", f"fps=30,scale={TW}:{TH}:flags=area", "-c:v", "h264_qsv", "-global_quality", "20", f], check=True)

def wall(t, length, pics, back, near=0.0):
    """All clips side by side on a slanted wall that glides past, then comes close."""
    g = 26; cw, ch = 4 * (TW + g) + g, 3 * (TH + g) + g; can = np.zeros((ch, cw, 3), np.uint8); hole = np.zeros((ch, cw), np.uint8)
    for k, p in enumerate(pics):
        e = ease((t - .05 * k) / .5); x, y = g + k % 4 * (TW + g), g + k // 4 * (TH + g); h = int(TH * e)
        if h > 1: can[y + (TH - h) // 2:y + (TH - h) // 2 + h, x:x + TW] = cv2.resize(p, (TW, h)); hole[y + (TH - h) // 2:y + (TH - h) // 2 + h, x:x + TW] = 255
    u = t / length; s = u * u * (3 - 2 * u); an, tip, roll = math.radians(-26 + 34 * s), math.radians(24 - 12 * s), math.radians(-9 + 9 * s); far = 2050 - 500 * s; pts = []
    for x, y in ((-cw / 2, -ch / 2), (cw / 2, -ch / 2), (cw / 2, ch / 2), (-cw / 2, ch / 2)):
        x, y = x + 330 - 620 * s, y + 60 - 80 * s; x, y = x * math.cos(roll) - y * math.sin(roll), x * math.sin(roll) + y * math.cos(roll)
        X, Z = x * math.cos(an), x * math.sin(an); Y, Z = y * math.cos(tip) - Z * math.sin(tip), y * math.sin(tip) + Z * math.cos(tip); q = 1750 / max(250, far + Z); pts.append((W / 2 + X * q, H / 2 + Y * q))
    M = cv2.getPerspectiveTransform(np.float32([(0, 0), (cw, 0), (cw, ch), (0, ch)]), np.float32(pts))
    m = cv2.merge([cv2.warpPerspective(hole, M, (W, H), flags=cv2.INTER_LINEAR)] * 3)
    return cv2.add(cv2.multiply(back, 255 - m, scale=1 / 255), cv2.multiply(cv2.warpPerspective(can, M, (W, H), flags=cv2.INTER_LINEAR), m, scale=1 / 255))

CARDS = ("panel", "pages", "search", "themes", "dropdown", "delays", "totem")
SHOUT = ("", "Place.", "Break.", "Repeat.", "")

GRAIN = None

def shade(t):
    """Black into violet, slowly turning."""
    y, x = np.mgrid[0:135, 0:240].astype(np.float32); x = x / 240 * 1.78; y = y / 135; v = np.zeros((135, 240, 3), np.float32)
    for i, (r, g, b, s) in enumerate([(120, 60, 255, .55), (190, 70, 230, .42), (60, 40, 190, .6)]):
        cx, cy = .89 + .62 * math.cos(t * .5 + i * 2.1), .62 + .42 * math.sin(t * .62 + i * 1.7); d = np.exp(-((x - cx) ** 2 + (y - cy) ** 2) / (s * s * .5))
        v += d[..., None] * np.array([b, g, r]) * .5
    k = int(t * 60); return spread(v, k * 37 % 64, k * 23 % 64)

def render(job):
    i, r, bar, last = job; cv2.setNumThreads(2)
    a, b = round(r["at"] * FPS), round((r["at"] + r["len"]) * FPS); n = b - a; out = OUT / f"{i:02d}-{r['name']}.mp4"
    enc = subprocess.Popen(["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "bgr24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-", "-c:v", "h264_qsv", "-global_quality", "21", "-g", "60", "-bf", "0", "-pix_fmt", "nv12", "-colorspace", "bt709", "-vf", "scale=out_color_matrix=bt709", out], stdin=subprocess.PIPE)
    cap = None; warn = ""
    if r["clip"] == "wall":
        caps = [cv2.VideoCapture(str(OUT / f"tile{k}.mp4")) for k in range(len(WALL))]; pics = [np.zeros((TH, TW, 3), np.uint8)] * len(WALL)
        T = [(words(w, FONT, 150, (255, 255, 255, 255), (0, 0, 0, 200)), cuts("", [(w, ImageFont.truetype(FONT, 150))])) for w in r["cap"].split("|")]
        for k in range(n):
            t = k / FPS
            if k % 2 == 0:
                for j, c in enumerate(caps):
                    ok, g = c.read()
                    if ok: pics[j] = grade(g)
            img = wall(t, r["len"], pics, cv2.convertScaleAbs(floor(t, ""), alpha=.45)); left = (n - k) / FPS
            step = r["len"] / len(T); j = min(len(T) - 1, int(t / step)); u = t - j * step
            img = cv2.convertScaleAbs(img, alpha=.72); letters(img, *T[j], W / 2, H / 2, u, .03, .4, 110, min(1, max(0, (step - u) / .14)), 1 + .03 * math.exp(-((t % (bar / 4)) / .1)))
            if left < .2: img = cv2.addWeighted(img, 1, np.full_like(img, 255), .8 * (1 - left / .2) ** 2, 0)
            enc.stdin.write(img.tobytes())
        enc.stdin.close(); enc.wait(); return out, warn
    if r["clip"] == "card":
        big, small = r["cap"].split("|"); A = words(big, FONT, 190, (255, 255, 255, 255), (170, 110, 255, 170)); B = words(small, MEDIUM, 50, (226, 216, 246, 255))
        AC = cuts("", [(big, ImageFont.truetype(FONT, 190))])
    else:
        cap = cv2.VideoCapture(str(FILM / (r["clip"] + ".mp4"))); have = int(cap.get(cv2.CAP_PROP_FRAME_COUNT)); first = round(r["start"] * FPS)
        cap.set(cv2.CAP_PROP_POS_FRAMES, first)
        if have - first < n: warn = f"{r['name']}: clip is {(n - have + first) / FPS:.1f} s short"
        if r["tag"]:
            size = 86 if r["name"] in CARDS else 74; f = ImageFont.truetype(FONT, size); C = words(r["cap"], FONT, size, (255, 255, 255, 255), (0, 0, 0, 150)); CC = cuts("", [(r["cap"], f)])
    shouts = [(words(v, FONT, 210, (255, 255, 255, 255), (150, 90, 255, 200)), cuts("", [(v, ImageFont.truetype(FONT, 210))])) if v else None for v in SHOUT] if r["name"] == DROP else []
    side = 1 if i % 2 else -1; flat = r["name"] in CARDS
    frame = np.zeros((H, W, 3), np.uint8); menu = r["name"] in ("panel", "pages", "search", "themes", "dropdown", "delays")
    for k in range(n):
        t = k / FPS; left = (n - k) / FPS
        if cap:
            ok, g = cap.read()
            if ok: frame = g
            img = frame; z = 1 + (.045 if menu else .02) * t / r["len"] + .14 * (1 - ease(t / .38)) + .10 * max(0, 1 - left / .12) ** 2
            if r["name"] == DROP: z += .035 * math.exp(-((t % bar) / .12))
            q, fx, fy = 1.0, W / 2, H / 2
            if r["name"] in ZOOM:
                q, px, py, t0, t1 = ZOOM[r["name"]]; u = min(1, max(0, (t - t0) / (t1 - t0))); u = u * u * (3 - 2 * u)
                q = 1 + (q - 1) * u; fx += (px - fx) * u; fy += (py - fy) * u
            z *= q; fx = min(max(fx, W / 2 / z), W - W / 2 / z); fy = min(max(fy, H / 2 / z), H - H / 2 / z)
            if z > 1.0005: img = cv2.warpAffine(img, np.float32([[z, 0, W / 2 - z * fx], [0, z, H / 2 - z * fy]]), (W, H), flags=cv2.INTER_CUBIC)
            else: img = img.copy()
            img = grade(img)
            if flat:
                u = (1 - min(1, t / .8)) ** 3 - (max(0, 1 - left / .22) ** 2) * .55; img = float_(img, floor(t + i * 3, r["name"]), t + i, abs(u), side if u >= 0 else -side)
            elif not flat and t < .3 and r["name"] not in ("intro", DROP):
                u = (1 - t / .3) ** 3; img = cv2.warpAffine(img, np.float32([[1, 0, side * u * W * .55], [0, 1, 0]]), (W, H), borderMode=cv2.BORDER_REFLECT)
                if u > .02: img = cv2.blur(img, (2 * int(u * 130) + 1, 1))
            if r["name"] == DROP and t < .3: img = cv2.addWeighted(img, 1, np.full_like(img, 255), .75 * (1 - t / .3) ** 2, 0)
            if r["name"] == DROP:
                b0 = int(t / bar); u = t - b0 * bar
                if b0 < len(shouts) and shouts[b0]:
                    q = 1 + .05 * math.exp(-((t % (bar / 4)) / .1)); letters(img, *shouts[b0], W / 2, H * .36, u, .035, .3, 90, min(1, max(0, (bar - u) / .16)), q)
            if r["tag"]:
                u = t - (.3 if flat else .12); a0 = min(1, left / .15)
                letters(img, C, CC, W / 2 if flat else 90 - 80 + C.shape[1] / 2, 82 if flat else H - 215, u, .028, .5, 70, a0)
        else:
            img = pulse(floor(t + i * 3, "") if not last else shade(t + i * 3), t, bar / 4); e = ease(t / .7); e2 = ease((t - .45) / .7); s = (1.12 - .12 * e) * (1 + .012 * t)
            letters(img, A, AC, W / 2, H / 2 - 50, t - .1, .07, .7, 130, 1, s * (1 + .025 * math.exp(-((t % (bar / 4)) / .12)))); put(img, B, W / 2, H / 2 + 92 + 18 * (1 - e2), e2)
            if i == 0 and t < .5: img = (img * (t / .5)).astype(np.uint8)
            if last and left < 1: img = (img * left).astype(np.uint8)
        enc.stdin.write(img.tobytes())
    enc.stdin.close(); enc.wait(); return out, warn

def stamp(job):
    """Changes whenever anything a part is made of changes: this file, its words and times, its clips."""
    i, r, bar, last = job; clips = [c for c, _ in WALL] if r["clip"] == "wall" else [r["clip"]] if r["clip"] != "card" else []
    h = hashlib.sha256(pathlib.Path(__file__).read_bytes() + repr((i, sorted(r.items()), bar, last)).encode())
    for c in sorted(set(clips)): q = (FILM / f"{c}.mp4").stat(); h.update(f"{c} {q.st_size} {q.st_mtime_ns}".encode())
    return h.hexdigest()

def main():
    what = sys.argv[1] if len(sys.argv) > 1 else "all"
    if what in ("audio", "all"): audio()
    if what == "audio": return
    _, _, beat, _ = song(); rows, _ = plan(beat); only = os.environ.get("ONLY", "").split(",") if os.environ.get("ONLY") else None
    jobs = [(i, r, beat * 4, i == len(rows) - 1) for i, r in enumerate(rows) if not only or r["name"] in only]
    # A part whose ingredients are the same as last time is kept.
    done = {j[0]: (OUT / f"{j[0]:02d}-{j[1]['name']}.key", stamp(j)) for j in jobs}
    if "--fresh" not in sys.argv: jobs = [j for j in jobs if not (done[j[0]][0].exists() and done[j[0]][0].read_text() == done[j[0]][1] and (OUT / f"{j[0]:02d}-{j[1]['name']}.mp4").exists())]
    print("parts to render:", ", ".join(j[1]["name"] for j in jobs) or "none"); jobs.sort(key=lambda j: -j[1]["len"])
    if any(j[1]["clip"] == "wall" for j in jobs): tiles()
    with ProcessPoolExecutor(3) as pool:
        for j, (_, warn) in zip(jobs, pool.map(render, jobs)):
            done[j[0]][0].write_text(done[j[0]][1])
            if warn: print("!", warn)
    (OUT / "list.txt").write_text("".join(f"file '{i:02d}-{r['name']}.mp4'\n" for i, r in enumerate(rows)))
    if all((OUT / f"{i:02d}-{r['name']}.mp4").exists() for i, r in enumerate(rows)):
        pathlib.Path("dist").mkdir(exist_ok=True)
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-i", OUT / "list.txt", "-i", OUT / "mix.wav", "-map", "0:v", "-map", "1:a", "-c:v", "copy", "-af", "loudnorm=I=-14:TP=-1.2:LRA=9,aresample=48000", "-c:a", "aac", "-b:a", "256k", "-shortest", "-movflags", "+faststart", "dist/veyra-trailer.mp4"], check=True)
        print("dist/veyra-trailer.mp4")

if __name__ == "__main__": main()
