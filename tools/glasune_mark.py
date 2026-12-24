"""The Glasune mark, a moon of glass that holds a drop: logo.svg, launcher/glasune.ico, the capes and the picture for the web."""
import io, math, struct, sys
from PIL import Image, ImageChops, ImageDraw, ImageFilter

K = 0.5522847


def arc(cx, cy, r, a0, a1):
    """A circle's arc as cubic curves, degrees, y down."""
    n = max(1, math.ceil(abs(a1 - a0) / 60))
    out, step = [], math.radians(a1 - a0) / n
    h = 4 / 3 * math.tan(step / 4) * r
    for i in range(n):
        a = math.radians(a0) + step * i
        b = a + step
        out.append((cx + r * math.cos(a) - h * math.sin(a), cy + r * math.sin(a) + h * math.cos(a), cx + r * math.cos(b) + h * math.sin(b), cy + r * math.sin(b) - h * math.cos(b), cx + r * math.cos(b), cy + r * math.sin(b)))
    return out


def moon():
    # Outer and inner circle; the points where they meet are the tips.
    ox, oy, r, ix, iy, q = 11.6, 12.2, 10.2, 15.0, 9.4, 7.5
    d = math.hypot(ix - ox, iy - oy)
    a = (r * r - q * q + d * d) / (2 * d)
    h = math.sqrt(r * r - a * a)
    ux, uy = (ix - ox) / d, (iy - oy) / d
    p, s = (ox + a * ux - h * uy, oy + a * uy + h * ux), (ox + a * ux + h * uy, oy + a * uy - h * ux)
    deg = lambda x, y, c: math.degrees(math.atan2(y - c[1], x - c[0]))
    o0, o1 = deg(*p, (ox, oy)), deg(*s, (ox, oy))
    while o1 < o0: o1 += 360
    i0, i1 = deg(*s, (ix, iy)), deg(*p, (ix, iy))
    while i1 > i0: i1 -= 360
    return p, arc(ox, oy, r, o0, o1) + arc(ix, iy, q, i0, i1)


def drop():
    # Round below, drawn up to a tip.
    cx, cy, r, tip = 16.0, 9.5, 3.35, 3.1
    (x0, y0), (x1, y1) = [(cx + r * math.cos(math.radians(a)), cy + r * math.sin(math.radians(a))) for a in (-20, 200)]
    return (cx, tip), [(cx + 0.55, tip + 1.9, x0 - 0.62, y0 - 1.7, x0, y0)] + arc(cx, cy, r, -20, 200) + [(x1 + 0.62, y1 - 1.7, cx - 0.55, tip + 1.9, cx, tip)]


SHAPES = [moon(), drop()]


def text(shape):
    f = lambda v: ("%.2f" % v).rstrip("0").rstrip(".")
    (x, y), cs = shape
    return "M%s %s " % (f(x), f(y)) + " ".join("C" + " ".join("%s %s" % (f(c[i]), f(c[i + 1])) for i in (0, 2, 4)) for c in cs) + " Z"


def poly(shape, size, scale=1.0, dx=0, dy=0):
    (x, y), cs = shape
    pts = [(x, y)]
    for c in cs:
        for i in range(1, 25):
            t, u = i / 24, 1 - i / 24
            pts.append(tuple(u ** 3 * p0 + 3 * u * u * t * p1 + 3 * u * t * t * p2 + t ** 3 * p3 for p0, p1, p2, p3 in ((x, c[0], c[2], c[4]), (y, c[1], c[3], c[5]))))
        x, y = c[4], c[5]
    return [((((px - 12) * scale + 12) + dx) * size / 24, (((py - 12) * scale + 12) + dy) * size / 24) for px, py in pts]


def mask(size, scale=1.0, shapes=SHAPES):
    m = Image.new("L", (size, size), 0)
    for s in shapes: ImageDraw.Draw(m).polygon(poly(s, size, scale), fill=255)
    return m


def mix(a, b, t):
    return tuple(int(x + (y - x) * t) for x, y in zip(a, b))


def icon(size):
    n = 1024
    y0, stops = n, [(0, (120, 226, 255)), (0.42, (104, 112, 250)), (0.75, (168, 78, 236)), (1, (255, 112, 176))]
    small = Image.new("RGB", (64, 64))
    for y in range(64):
        for x in range(64):
            t = min(1, max(0, (x * 0.45 + y) / 63 / 1.45 + 0.05 * math.sin(x / 9 + y / 14)))
            for (a, c), (b, d) in zip(stops, stops[1:]):
                if t <= b: small.putpixel((x, y), mix(c, d, (t - a) / (b - a))); break
    im = small.resize((n, n), Image.BICUBIC).convert("RGBA")
    tile = Image.new("L", (n, n), 0)
    ImageDraw.Draw(tile).rounded_rectangle((8, 8, n - 9, n - 9), 262, fill=255)
    zoom = 0.72 if size > 32 else 0.84
    m = mask(n, zoom)
    # A soft shadow under the glass.
    sh = ImageChops.offset(m, 0, 26).filter(ImageFilter.GaussianBlur(26)).point(lambda v: int(v * 0.42))
    im = Image.composite(Image.new("RGBA", (n, n), (34, 12, 92, 255)), im, sh)
    if size > 32:
        # The glass: brighter towards the light, what is behind shines through.
        body = Image.new("L", (1, n))
        for y in range(n): body.putpixel((0, y), int(250 - 105 * min(1, max(0, (y / n - 0.18) / 0.66))))
        im = Image.composite(Image.new("RGBA", (n, n), (255, 255, 255, 255)), im, ImageChops.multiply(m, body.resize((n, n))))
        edge = ImageChops.subtract(m, m.filter(ImageFilter.GaussianBlur(9)).point(lambda v: max(0, min(255, int((v - 128) * 2)))))
        im = Image.composite(Image.new("RGBA", (n, n), (255, 255, 255, 255)), im, edge)
        # Light on the tile's own rim.
        rim = Image.new("L", (n, n), 0)
        ImageDraw.Draw(rim).rounded_rectangle((10, 10, n - 11, n - 11), 260, outline=255, width=12)
        fall = Image.new("L", (1, n))
        for y in range(n): fall.putpixel((0, y), int(190 * (1 - y / n) ** 1.4 + 40))
        im = Image.composite(Image.new("RGBA", (n, n), (255, 255, 255, 255)), im, ImageChops.multiply(rim, fall.resize((n, n))))
    else:
        im = Image.composite(Image.new("RGBA", (n, n), (255, 255, 255, 255)), im, m)
    im.putalpha(tile)
    return im.resize((size, size), Image.LANCZOS)


def cape(old, new):
    im = Image.open(old).convert("RGBA")
    k = im.width / 512
    box = tuple(int(v * k) for v in (102, 14, 170, 130))
    im.paste(im.crop(box), (int(14 * k), int(14 * k)))
    s = int(50 * k)
    m = mask(s * 4).resize((s, s), Image.LANCZOS)
    im.paste((244, 244, 246, 255), (int(48 * k) - s // 2, int(60 * k) - s // 2), m)
    im.save(new)


if __name__ == "__main__":
    print("\n".join(text(s) for s in SHAPES))
    if len(sys.argv) > 1 and sys.argv[1] == "look":
        W = Image.new("RGB", (1100, 540), (24, 24, 30)); x = 10
        for s in (512, 128, 64, 48, 32, 24, 16): i = icon(s); W.paste(i, (x, 10), i); x += s + 12
        W.paste((255, 255, 255), (560, 220), mask(1024).resize((256, 256), Image.LANCZOS)); W.save("build/mark.png"); sys.exit()
    roots = ["src"] + ["versions/%s/src" % v for v in ("26.1.2", "26.2", "26.3")]
    for r in roots:
        with open(r + "/client/resources/assets/halcyon/icons/logo.svg", "w", newline="\n") as f:
            f.write('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="currentColor">\n' + "".join('  <path d="%s"/>\n' % text(s) for s in SHAPES) + "</svg>\n")
    icon(512).save("launcher/glasune.png")
    sizes, pngs = (16, 24, 32, 48, 64, 128, 256), []
    for s in sizes: b = io.BytesIO(); icon(s).save(b, "PNG"); pngs.append(b.getvalue())
    head, at = struct.pack("<HHH", 0, 1, len(sizes)), 6 + 16 * len(sizes)
    for s, p in zip(sizes, pngs): head += struct.pack("<BBBBHHII", s % 256, s % 256, 0, 0, 1, 32, len(p), at); at += len(p)
    open("launcher/glasune.ico", "wb").write(head + b"".join(pngs))
