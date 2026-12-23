"""Builds launcher/veyra.ico from the Veyra mark (same shape as assets/halcyon/icons/logo.svg)."""
import math, os, struct, zlib

SIZES = [16, 24, 32, 48, 64, 128, 256]

# Mark paths in a 24x24 view box.
ARM_L = [(1.2, 4), (7.6, 4), (12.9, 16.6), (11.6, 22.2)]
ARM_R = [(22.8, 4), (17.4, 4), (13.9, 12.4), (15.3, 15.8)]


def cubic(p0, p1, p2, p3, steps=24):
    out = []
    for i in range(steps + 1):
        t = i / steps
        u = 1 - t
        x = u * u * u * p0[0] + 3 * u * u * t * p1[0] + 3 * u * t * t * p2[0] + t * t * t * p3[0]
        y = u * u * u * p0[1] + 3 * u * u * t * p1[1] + 3 * u * t * t * p2[1] + t * t * t * p3[1]
        out.append((x, y))
    return out


STAR = (cubic((12.5, 1.6), (12.8, 4.7), (13.7, 5.6), (16.4, 6)) +
        cubic((16.4, 6), (13.7, 6.4), (12.8, 7.3), (12.5, 10.4)) +
        cubic((12.5, 10.4), (12.2, 7.3), (11.3, 6.4), (8.6, 6)) +
        cubic((8.6, 6), (11.3, 5.6), (12.2, 4.7), (12.5, 1.6)))
POLYS = [ARM_L, ARM_R, STAR]


def inside(x, y, poly):
    c = False
    j = len(poly) - 1
    for i in range(len(poly)):
        xi, yi = poly[i]
        xj, yj = poly[j]
        if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi:
            c = not c
        j = i
    return c


def rounded(x, y, r):
    # point in a rounded square covering the full 24x24 box
    dx = max(r - x, 0.0, x - (24 - r))
    dy = max(r - y, 0.0, y - (24 - r))
    return dx * dx + dy * dy <= r * r


def render(size):
    ss = 4 if size <= 64 else 2
    w = size * ss
    rows = []
    mark_scale = 0.80
    for py in range(size):
        row = bytearray()
        for px in range(size):
            bg = fg = 0
            for sy in range(ss):
                for sx in range(ss):
                    u = (px + (sx + 0.5) / ss) / size * 24.0
                    v = (py + (sy + 0.5) / ss) / size * 24.0
                    if rounded(u, v, 5.4):
                        bg += 1
                        mu = (u - 12.0) / mark_scale + 12.0
                        mv = (v - 12.0) / mark_scale + 12.0
                        if any(inside(mu, mv, p) for p in POLYS):
                            fg += 1
            n = ss * ss
            a = bg / n
            if a <= 0:
                row += bytes((0, 0, 0, 0))
                continue
            t = fg / bg
            # dark tile (#151517) that lifts a little at the top, white mark (#F4F4F6)
            shade = 21 + int(10 * (1 - (py + 0.5) / size))
            r = int(shade + (244 - shade) * t)
            g = int(shade + (244 - shade) * t)
            b = int((shade + 2) + (246 - shade - 2) * t)
            row += bytes((r, g, b, int(a * 255)))
        rows.append(bytes(row))
    raw = b"".join(b"\x00" + r for r in rows)

    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xffffffff)

    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    return png


def main():
    frames = [(s, render(s)) for s in SIZES]
    head = struct.pack("<HHH", 0, 1, len(frames))
    offset = 6 + 16 * len(frames)
    entries = b""
    data = b""
    for s, png in frames:
        entries += struct.pack("<BBBBHHII", 0 if s >= 256 else s, 0 if s >= 256 else s, 0, 0, 1, 32, len(png), offset)
        offset += len(png)
        data += png
    os.makedirs("launcher", exist_ok=True)
    with open("launcher/veyra.ico", "wb") as f:
        f.write(head + entries + data)
    print("wrote launcher/veyra.ico", os.path.getsize("launcher/veyra.ico"), "bytes")


if __name__ == "__main__":
    main()
