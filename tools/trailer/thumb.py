"""Edits the thumbnail: sky, bloom, sparks, colours and words. python tools/trailer/thumb.py render.png out.png"""
import sys, numpy as np, cv2
from PIL import Image, ImageDraw, ImageFont, ImageFilter
W, H = 1920, 1080; F = "C:/Windows/Fonts/impact.ttf"
rng = np.random.default_rng(8)
y, x = np.mgrid[0:H, 0:W].astype(np.float32); cx, cy = 1230, 560; r = np.hypot(x - cx, y - cy)
c = lambda *v: np.array(v, np.float32) / 255
g = lambda s: np.exp(-(r / s) ** 2)[..., None]
cloud = sum(cv2.resize(rng.random((3 * 2 ** k, 5 * 2 ** k)).astype(np.float32), (W, H), interpolation=cv2.INTER_CUBIC) / 2 ** k for k in range(6)) / 2
sky = c(14, 6, 38) + np.clip(cloud - .72, 0, 1)[..., None] * c(170, 40, 255) * 1.1 + g(900) * c(110, 10, 90) + g(480) * c(255, 90, 20)
t = np.arctan2(y - cy, x - cx); rays = np.zeros((H, W), np.float32)
for _ in range(30):
    m, w = rng.uniform(-np.pi, np.pi), rng.uniform(.01, .06); rays += np.clip((w - np.abs((t - m + np.pi) % (2 * np.pi) - np.pi)) * 60, 0, 1) * rng.uniform(.2, 1)
sky += (rays * np.exp(-r / 700) * .3)[..., None] * c(255, 130, 90)
o = np.asarray(Image.open(sys.argv[1]).convert("RGBA").resize((W, H), Image.LANCZOS)).astype(np.float32) / 255
img = sky * (1 - o[..., 3:]) + o[..., :3] * o[..., 3:]
hot = np.clip(img - .72, 0, 1)
for s, k in ((9, .5), (40, .45), (130, .5)): img += cv2.GaussianBlur(hot, (0, 0), s) * k
sp = np.zeros((H, W, 3), np.float32)
for _ in range(260):
    a, d = rng.uniform(0, 2 * np.pi), rng.uniform(260, 1300); l = rng.uniform(4, 26); p = np.array((cx + np.cos(a) * d, cy + np.sin(a) * d * .7)); q = p + np.array((np.cos(a), np.sin(a))) * l
    cv2.line(sp, tuple(int(v) for v in p), tuple(int(v) for v in q), tuple(float(v) for v in c(255, rng.integers(90, 210), 50)), int(rng.integers(1, 4)), cv2.LINE_AA)
img += sp + cv2.GaussianBlur(sp, (0, 0), 8) * 1.5
img = np.clip(img, 0, 1); img = img + (img - cv2.GaussianBlur(img, (0, 0), 2)) * .5
grey = img.mean(2, keepdims=True); img = grey + (img - grey) * 1.18; img = (img - .5) * 1.08 + .5
img *= 1 - .45 * np.clip((900 - x) / 900, 0, 1)[..., None]
img *= (1 - .35 * np.clip(np.hypot((x - W / 2) / W, (y - H / 2) / H) * 2 - .75, 0, 1))[..., None]
pic = Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8)).convert("RGBA")

def blur(m, k): return m.filter(ImageFilter.GaussianBlur(k))
def words(text, size, top, low, glow, edge=16, plate=None):
    """Tall slanted letters: glossy two part fill, lit upper edge, dark lower edge, thick outline and a coloured glow."""
    f = ImageFont.truetype(F, size); gap = size * .018; w = int(sum(f.getlength(k) + gap for k in text)) + 240; h = int(size * 1.15) + 240
    m = Image.new("L", (w, h)); d = ImageDraw.Draw(m); at = 120
    for ch in text: d.text((at, 120 + size), ch, 255, f, anchor="ls", stroke_width=max(1, size // 110), stroke_fill=255); at += f.getlength(ch) + gap
    m = m.transform(m.size, Image.AFFINE, (1, .13, -.13 * h / 2, 0, 1, 0), Image.BICUBIC)
    b = m.getbbox(); k = np.clip((np.arange(h) - b[1]) / (b[3] - b[1]), 0, 1)[:, None, None]
    A, L = np.array(top, np.float32), np.array(low, np.float32)
    fill = np.where(k < .5, A * (1 - k * .5) + L * k * .5, L * (1 - (k - .5) * .55) + A * .12)
    n = np.asarray(m).astype(np.float32) / 255; z = max(3, size // 45)
    up = np.clip(n - np.roll(n, z, 0), 0, 1)[..., None]; dn = np.clip(n - np.roll(n, -z, 0), 0, 1)[..., None]
    fill = fill * np.ones((h, w, 1)); fill = fill * (1 - up * .85) + 255 * up * .85; fill = fill * (1 - dn * .5)
    fill = Image.fromarray(np.clip(fill, 0, 255).astype(np.uint8)).convert("RGBA")
    e = m.filter(ImageFilter.MaxFilter(2 * (edge // 2) + 1)); e = blur(e, 2).point(lambda v: 255 if v > 150 else int(v * 1.7))
    o = Image.new("RGBA", (w, h)); o.paste((*glow, 255), (0, 0), blur(e, 26).point(lambda v: int(v * .8)))
    for q in range(16, -1, -2): o.paste((*(int(v * .22) for v in glow), 255) if q else (10, 3, 20, 255), (0, q), e)
    o.paste(fill, (0, 0), m); return o
def place(l, px, py, deg):
    """px, py = where the middle of the left edge of the letters goes."""
    l = l.rotate(deg, Image.BICUBIC, expand=True); b = l.point(lambda v: v).getchannel("A").point(lambda v: 255 if v > 250 else 0).getbbox()
    l = l.crop((max(0, b[0] - px), max(0, b[1] - py), l.width, l.height)); pic.alpha_composite(l, (max(0, px - b[0]), max(0, py - b[1])))
    return b[2] - b[0], b[3] - b[1]
print(place(words("BEST FREE", 218, (255, 255, 255), (196, 176, 255), (150, 40, 255)), 48, 330, 4))
print(place(words("CLIENT", 330, (255, 244, 90), (255, 158, 0), (255, 90, 0), 20), 44, 520, 4))
f = ImageFont.truetype(F, 104); t = "OPEN SOURCE"; w = int(f.getlength(t)) + 120
tag = Image.new("RGBA", (w + 40, 190)); d = ImageDraw.Draw(tag)
d.polygon([(38, 12), (w + 34, 12), (w + 4, 166), (8, 166)], (10, 3, 20, 255)); d.polygon([(48, 22), (w + 21, 22), (w - 5, 154), (22, 154)], (24, 206, 88, 255)); d.polygon([(48, 22), (w + 21, 22), (w + 8, 88), (35, 88)], (74, 236, 126, 255))
d.text((w / 2 + 21, 89), t, (255, 255, 255, 255), f, anchor="mm", stroke_width=7, stroke_fill=(6, 60, 28, 255))
place(tag, 50, 880, 4)
pic.convert("RGB").resize((1280, 720), Image.LANCZOS).save(sys.argv[2])
