"""Builds the made-up characters of My Model as closed skins around distance fields, in the format of person.bin.
Run from the project root: python tools/characters.py [preview]. Centimetres, 170 tall, arms 35 degrees out."""
import os, struct, sys
import numpy as np
from PIL import Image
OUT = 'src/client/resources/assets/halcyon/person/'
A = np.deg2rad(35); D = np.array([np.sin(A), -np.cos(A), 0]); NX = np.array([np.cos(A), np.sin(A), 0])
ss = lambda a, b, x: (lambda t: t * t * (3 - 2 * t))(np.clip((x - a) / (b - a), 0, 1))
mixed = lambda k, a, b: b * (1 - k) + a * k
rgb = lambda h: np.array([h >> 16 & 255, h >> 8 & 255, h & 255]) / 255

def nets(f, ax):
    """Surface nets: one quad for each grid edge that crosses the skin."""
    X = np.stack(np.meshgrid(*ax, indexing='ij'), -1); v = f(X); s = v < 0; n = np.array(v.shape) - 1
    P, W = np.zeros((*n, 3)), np.zeros(n); sl = lambda o: tuple(slice(o[a], n[a] + o[a]) for a in range(3))
    for p in [(i, j, k) for i in (0, 1) for j in (0, 1) for k in (0, 1)]:
        for a in range(3):
            if p[a]: continue
            q = list(p); q[a] = 1; va, vb = v[sl(p)], v[sl(q)]; hit = (va < 0) != (vb < 0); t = np.where(hit, va / (va - vb + 1e-12), 0)[..., None]
            P += np.where(hit[..., None], X[sl(p)] * (1 - t) + X[sl(q)] * t, 0); W += hit
    on = W > 0; P = P[on] / W[on][:, None]; idx = np.full(n, -1); idx[on] = np.arange(on.sum()); Q = []
    for a in range(3):
        b, c = (a + 1) % 3, (a + 2) % 3; lo = [slice(1, -1)] * 3; lo[a] = slice(0, n[a]); hi = list(lo); hi[a] = slice(1, n[a] + 1)
        I = np.argwhere(s[tuple(lo)] != s[tuple(hi)]); off = np.array([1, 1, 1]); off[a] = 0; I = I + off; inside = s[tuple(I.T)]
        def at(db, dc): J = I.copy(); J[:, b] -= db; J[:, c] -= dc; return idx[tuple(J.T)]
        q = np.stack([at(1, 1), at(0, 1), at(0, 0), at(1, 0)], 1); q[~inside] = q[~inside][:, ::-1]; Q.append(q)
    return P, np.concatenate(Q)
def cap(p, a, b, ra, rb, flat=1.):
    s = np.array([1, 1, 1 / flat]); p, a, b = p * s, np.array(a, float) * s, np.array(b, float) * s; d = b - a
    t = np.clip(((p - a) @ d) / (d @ d), 0, 1); return np.linalg.norm(p - a - t[..., None] * d, axis=-1) - (ra + (rb - ra) * t)
def ell(p, c, r): r = np.array(r, float); q = (p - np.array(c, float)) / r; k = np.linalg.norm(q, axis=-1); return (k - 1) * r.min()
def sm(a, b, k): h = np.clip(.5 + .5 * (b - a) / k, 0, 1); return b * (1 - h) + a * h - k * h * (1 - h)
def chain(k, *all):
    o = all[0]
    for x in all[1:]: o = sm(o, x, k)
    return o
mir = lambda p: np.concatenate([np.abs(p[..., :1]), p[..., 1:]], -1)
R = lambda a, b, s: np.arange(a, b + s, s)

class Body:
    def __init__(s): s.V, s.Q, s.C, s.W, s.T, s.U, s.n = [], [], [], [], [], [], 0
    def add(s, P, Q, col, w, part, uv=None):
        P = np.asarray(P, float); Q = np.asarray(Q); W = np.zeros((len(P), 11))
        if isinstance(w, int): W[:, w] = 1
        else: W[:] = w
        if uv is None:
            q = P[Q]; n = np.abs(np.cross(q[:, 2] - q[:, 0], q[:, 3] - q[:, 1])); a = n.argmax(1)
            uv = np.where((a == 0)[:, None, None], q[..., [2, 1]], np.where((a == 1)[:, None, None], q[..., [0, 2]], q[..., [0, 1]])) / 24; uv = uv - np.floor(uv.min(1, keepdims=True)); uv = uv * [.22, .45] + [.52, .02]
        s.V.append(P); s.Q.append(Q + s.n); s.C.append(np.broadcast_to(col, (len(P), 3)).astype(float)); s.W.append(W); s.T.append(np.broadcast_to(part, len(P)).astype(np.uint8)); s.U.append(uv); s.n += len(P)
    def ball(s, c, r, col, w, part, n=10, m=16):
        a, b = np.meshgrid(np.linspace(.02, np.pi - .02, n + 1), np.linspace(0, 2 * np.pi, m + 1), indexing='ij')
        P = np.stack([np.sin(a) * np.cos(b), np.cos(a), np.sin(a) * np.sin(b)], -1) * r + c; I = np.arange((n + 1) * (m + 1)).reshape(n + 1, m + 1)
        s.add(P.reshape(-1, 3), np.stack([I[:-1, :-1], I[:-1, 1:], I[1:, 1:], I[1:, :-1]], -1).reshape(-1, 4), col, w, part)
    def write(s, name, J, palm):
        V, Q, C, W, T, U = (np.concatenate(x) for x in (s.V, s.Q, s.C, s.W, s.T, s.U)); q = V[Q]; f = np.cross(q[:, 2] - q[:, 0], q[:, 3] - q[:, 1]); N = np.zeros_like(V)
        for k in range(4): np.add.at(N, Q[:, k], f)
        N /= np.linalg.norm(N, axis=1, keepdims=True) + 1e-9
        top = np.argsort(-W, 1)[:, :4]; w4 = np.take_along_axis(W, top, 1); w4 /= w4.sum(1, keepdims=True); c = np.clip(C * 255 + .5, 0, 255).astype(np.uint32)
        with open(OUT + name + '.bin', 'wb') as o:
            o.write(struct.pack('<4sii', b'VPM1', len(V), len(Q))); o.write(np.asarray(J, '<f4').tobytes()); o.write(np.asarray(palm, '<f4').tobytes())
            for x in (V, N): o.write(x.astype('<f4').tobytes())
            o.write((0xFF000000 | c[:, 0] << 16 | c[:, 1] << 8 | c[:, 2]).astype('<u4').tobytes()); o.write(top.astype(np.uint8).tobytes()); o.write(w4.astype('<f4').tobytes()); o.write(T.tobytes()); o.write(Q.astype('<i4').tobytes()); o.write(U.astype('<f4').tobytes())
        print(name, len(V), 'vertices', len(Q), 'quads', V.min(0).round(), V.max(0).round()); return V, Q, C, N, W, U

def smooth(P, Q, W, n):
    e = np.concatenate([Q[:, [i, (i + 1) % 4]] for i in range(4)]); e = np.concatenate([e, e[:, ::-1]]); c = np.maximum(np.bincount(e[:, 0], minlength=len(P)), 1)[:, None]
    for _ in range(n): W = .4 * W + .6 * np.stack([np.bincount(e[:, 0], W[e[:, 1], k], len(P)) for k in range(W.shape[1])], 1) / c
    return W
def weights(P, d, SH, soft, Q, up=28.5, neck=None):
    """d: distances to torso, arm, leg; a vertex belongs to the nearest."""
    x, y = P[:, 0], P[:, 1]; w = np.zeros((len(P), 11)); own = np.argmin(d, 0); left = x > 0; m = mir(P); s = (m - SH) @ D
    c = ss(100, 122, y); w[:, 1] = c; w[:, 0] = 1 - c
    a = own == 1; k = ss(up - 5, up + 5, s); w[a] = 0
    for l, u in ((True, 5), (False, 3)): i = a & (left == l); w[i, u] = 1 - k[i]; w[i, u + 1] = k[i]
    a = own == 2; k = ss(53, 42, y); w[a] = 0
    for l, u in ((True, 9), (False, 7)): i = a & (left == l); w[i, u] = 1 - k[i]; w[i, u + 1] = k[i]
    w = smooth(P, Q, w, soft)
    if neck: t = ss(neck[0], neck[1], y) * (own == 0); w = w * (1 - t)[:, None]; w[:, 2] += t
    return w, own
def joints(SH, HIP, KN, neck=146.5, up=28.5):
    m = np.array([-1, 1, 1]); EL = SH + D * up; return np.array([[0, 88, -1.8], [0, 112, -1.6], [0, neck, -2.4], SH * m, EL * m, SH, EL, HIP * m, KN * m, HIP, KN], float)
def hand(p, WR, r=1.):
    """A simple closed fist with a thumb, or fingers together."""
    o = sm(cap(p, WR, WR + D * 5, 2.4 * r, 3.1 * r), cap(p, WR + D * 5, WR + D * 11, 3.0 * r, 2.2 * r), 1.5)
    return sm(o, cap(p, WR + D * 2 + [0, 0, 2.2], WR + D * 6.5 + [0, 0, 4.2 * r], 1.3 * r, 1.0 * r), .9)

def tung():
    """A log with a face, thin limbs and a bat."""
    b = Body(); SH = np.array([14.5, 116., 0]); HIP = np.array([7.5, 80., 0]); KN = np.array([7.8, 47.5, 0]); J = joints(SH, HIP, KN, 112); J[0, 1] = 84; WR = SH + D * 51
    WOOD, DARK = rgb(0xB9824C), rgb(0x8A5A30)
    f = lambda p: (np.maximum(np.hypot(p[..., 0], p[..., 2]) - (15.2 + .6 * np.sin(p[..., 1] * .05)), np.abs(p[..., 1] - 121.5) - 50.5) if True else 0)
    def log(p): h = np.maximum(np.hypot(p[..., 0], p[..., 2]) - 12.7 - .5 * np.sin(p[..., 1] * .055), 0); v = np.maximum(np.abs(p[..., 1] - 122) - 47.5, 0); return np.hypot(h, v) - 2.6
    P, Q = nets(log, [R(-18, 18, 1.5), R(70, 175, 1.7), R(-18, 18, 1.5)]); y = P[:, 1]; ang = np.arctan2(P[:, 0], P[:, 2]) / (2 * np.pi) + .5
    w = np.zeros((len(P), 11)); hd, ch = ss(104, 122, y), ss(84, 100, y); w[:, 2] = hd; w[:, 1] = ch * (1 - hd); w[:, 0] = (1 - ch)
    c = WOOD * (1 - .12 * ss(82, 72, y))[:, None]; top = y > 170.6; r = np.hypot(P[:, 0], P[:, 2]); c = np.where(top[:, None], rgb(0xE0B47C) * (1 - .16 * (np.sin(r * 1.9) > .3))[:, None], c)
    a = ang[Q]; a = np.where((a.max(1) - a.min(1) > .5)[:, None] & (a < .5), a + 1, a); uv = np.stack([.01 + a * .44, .02 + (172 - y[Q]) / 102 * .94], -1); flat = top[Q].any(1); uv[flat] = [.6, .5]; b.add(P, Q, c, w, 0, uv)
    # The face: heavy brows, round eyes that look a little past you, a nose like a branch, a closed grin.
    F = lambda x, y, o=0.: np.array([x, y, np.sqrt(max(0, 15.3 ** 2 - x * x)) + o])
    for s in (1, -1):
        b.ball(F(s * 5.6, 149, -1.6), [4.4, 5.0, 3.0], rgb(0xF6F1E6), 2, 0, 14, 20); b.ball(F(s * 5.2, 148.6, .75), [2.1, 2.4, 1.1], rgb(0x4A2A14), 2, 0); b.ball(F(s * 5.1, 148.6, 1.55), [1.15, 1.35, .6], rgb(0x0D0907), 2, 0); b.ball(F(s * 5.1 + .8, 149.6, 1.95), [.42, .42, .3], rgb(0xFFFFFF), 2, 0, 6, 8)
        P, Q = nets(lambda p: cap(p, F(s * 2.6, 155.2, .5), F(s * 10.2, 156.8, .1), 1.35, .95), [R(min(s * 1, s * 13), max(s * 1, s * 13), .7), R(152.5, 159.5, .7), R(8, 19, .7)]); b.add(P, Q, DARK * .75, 2, 0)
    P, Q = nets(lambda p: sm(sm(cap(p, F(0, 150, -.4), F(0, 141.5, 2.2), 1.5, 2.5), ell(p, F(2.4, 141, .4), [1.7, 1.5, 1.7]), .8), ell(p, F(-2.4, 141, .4), [1.7, 1.5, 1.7]), .8), [R(-5.5, 5.5, .7), R(137, 153, .7), R(11, 22, .7)]); b.add(P, Q, WOOD * .93, 2, 0)
    pts = [F(x, 133.4 + .075 * x * x, .25) for x in np.linspace(-7.6, 7.6, 9)]
    def lips(p, r, dy):
        o = None
        for i in range(8): c = cap(p, pts[i] + [0, dy, 0], pts[i + 1] + [0, dy, 0], r, r); o = c if o is None else np.minimum(o, c)
        return o
    G = [R(-10, 10, .55), R(129, 142, .55), R(9, 18, .55)]
    for r_, dy, col in ((.95, 0, rgb(0x2A130A)), (.8, 1.25, WOOD * .86), (1.0, -1.35, WOOD * .88)): P, Q = nets(lambda p: lips(p, r_, dy), G); b.add(P, Q, col, 2, 0)
    # Limbs of thin branches with big hands and feet.
    M = np.stack([NX, -D, [0, 0, 1]], 1); arm = lambda p: sm(chain(1.5, cap(p, SH - D * 3, SH + D * 27, 2.9, 2.3), cap(p, SH + D * 27, WR, 2.5, 2.1)), hand(p, WR, 1.15), 1.5)
    P, Q = nets(lambda q: arm(q @ M.T + SH), [R(-7, 7, 1.), R(-67, 5, 1.2), R(-6, 9, 1.)]); P = P @ M.T + SH; k = ss(23.5, 33.5, (P - SH) @ D)
    for s, u, part in ((1, 5, 1), (-1, 3, 2)):
        w = np.zeros((len(P), 11)); w[:, u] = 1 - k; w[:, u + 1] = k; b.add(P * [s, 1, 1], Q if s > 0 else Q[:, ::-1], WOOD * .9 * (1 + .05 * np.sin(P[:, 1:2] * 1.3)), w, part)
    leg = lambda p: chain(2, cap(p, HIP + [0, -4, 0], KN, 3.4, 2.7), cap(p, KN, [8, 9, -1], 2.8, 2.4), np.maximum(ell(p, [8.4, 2.5, 4.5], [5.4, 5.4, 11.5]), .1 - p[..., 1]))
    P, Q = nets(leg, [R(0, 17, 1.1), R(-2, 82, 1.4), R(-9, 18, 1.1)]); k = ss(53, 42, P[:, 1])
    for s, u in ((1, 9), (-1, 7)): w = np.zeros((len(P), 11)); w[:, u] = 1 - k; w[:, u + 1] = k; b.add(P * [s, 1, 1], Q if s > 0 else Q[:, ::-1], WOOD * .9 * (1 - .15 * ss(10, 3, P[:, 1:2])), w, 4)
    # The bat stands forward out of the right fist.
    h = (SH + D * 57) * [-1, 1, 1]; way = np.array([-.10, .12, 1.]); way /= np.linalg.norm(way); bat = lambda p: np.minimum(chain(3, cap(p, h - way * 11, h + way * 20, 1.35, 1.6), cap(p, h + way * 20, h + way * 66, 1.7, 4.2)), ell(p, h - way * 12, [2.3, 2.3, 1.4]))
    P, Q = nets(bat, [R(h[0] - 14, h[0] + 7, 1.), R(h[1] - 8, h[1] + 16, 1.), R(-18, 80, 1.6)]); t = (P - h) @ way; b.add(P, Q, np.where((t < 9)[:, None], rgb(0x3B2616), rgb(0xD9A765)) * (1 + .06 * np.sin(P[:, :1] * 2.2)), 4, 2)
    return b, J, SH + D * 57, 0

def man(kind):
    big = kind == 'titan'; b = Body(); SK = rgb(0x5B3822) if big else rgb(0xE6B391); HAIR = rgb(0x120E0C) if big else rgb(0x7A4A26)
    SH = np.array([21.5, 137., -2.5]) if big else np.array([19.5, 134., -2.]); HIP = np.array([10., 88., -1.8]) if big else np.array([11.5, 88., -1.5]); KN = np.array([11.5, 47.5, -1.4]) if big else np.array([12.5, 47.5, -1.2]); J = joints(SH, HIP, KN); EL, WR = SH + D * 28.5, SH + D * 53
    if big:
        def torso(p):
            m = mir(p); o = chain(6, cap(m, [0, 128, -2], [0, 100, -1], 17, 13.5, .72), cap(m, [0, 100, -1], [0, 88, -1], 13.5, 15, .8), cap(m, [4, 134, -3], [15, 135, -3], 11, 10, .85))
            o = sm(o, ell(m, [9.2, 129, 7.2], [10.2, 7.6, 6.0]), 2.2); o = sm(o, cap(m, [3, 148, -4.5], [15, 142, -4.5], 6, 5.5), 4); o = sm(o, ell(m, [16.5, 122, -5], [7, 13, 7]), 4)
            for y in (117.5, 111, 104.5): o = sm(o, ell(m, [3.7, y, 9.6], [3.6, 3.0, 2.4]), 1.0)
            return o
        def arm(p):
            f = lambda s, n, z: SH + D * s + NX * n + np.array([0, 0, z]); o = chain(3, ell(p, f(1, 1.5, 0), [10, 10.5, 10]), cap(p, f(6, 0, 0), f(26, 0, 0), 7, 5.6), cap(p, f(14, 0, 3.2), f(19, 0, 3.4), 6.2, 5.6), cap(p, f(11, 0, -3.8), f(18, 0, -3.6), 5.6, 4.8), cap(p, f(28, 0, 0), f(37, 0, .3), 5.2, 6.0), cap(p, f(37, 0, .3), f(53, 0, 0), 5.8, 3.6))
            return sm(o, hand(p, WR, 1.45), 2)
        leg = lambda m: chain(4, cap(m, HIP + [1.5, -3, 0], [12.5, 62, 0], 11.5, 9.5), cap(m, [13.8, 72, 2], [13, 58, 2.5], 8.5, 7), cap(m, [12, 60, -1], KN, 8.2, 6.2), cap(m, [12, 38, -4], [12.2, 28, -3.5], 6.8, 5.4), cap(m, KN, [12, 10, -3], 5.8, 3.9))
    else:
        def torso(p):
            m = mir(p); o = chain(8, cap(m, [0, 128, -2.5], [0, 112, 0], 18.5, 24, .82), ell(m, [0, 106, 6], [27.5, 22, 25]), cap(m, [0, 96, -2], [0, 88, -2], 22, 20, .85), cap(m, [4, 135, -3], [14, 134, -2.5], 10.5, 9.5), ell(m, [10, 125, 11], [9.5, 7.5, 7]))
            return sm(o, ell(m, [17, 104, -8], [12, 9, 10]), 6)
        def arm(p):
            f = lambda s, z=0: SH + D * s + np.array([0, 0, z]); return sm(chain(4, cap(p, f(0), f(24), 9.2, 7.6), cap(p, f(27), f(38), 7.0, 6.8), cap(p, f(38), f(53), 6.6, 4.0)), hand(p, WR, 1.35), 2)
        leg = lambda m: chain(5, cap(m, HIP + [2, -2, -1], [13.5, 60, -1], 14, 10.5), cap(m, [13.5, 60, -1], KN, 9.8, 7.8), cap(m, KN + [0, -8, -2], [13, 28, -3], 8.2, 7), cap(m, KN, [13, 10, -3], 7.4, 5))
    cx = 12.4 if big else 13.2; both = lambda p: (torso(p), arm(mir(p)), leg(mir(p)))
    def cloth(p):
        t, a, l = both(p); m = mir(p); s = (m - SH) @ D
        if big: top = np.maximum(t - .7, 100 - p[..., 1]); hole = ell(m, [28, 141, -2], [12.5, 17, 22]); top = np.maximum(top, -hole); top = np.maximum(top, -ell(p, [0, 155, 6], [10, 17, 17]))
        else: top = np.maximum(sm(t, np.maximum(a, s - 17), 3) - 1.1, 88 - p[..., 1])
        return top
    def pants(p):
        t, a, l = both(p); m = mir(p); low = 48 if big else 46; w = 102 if big else 96
        return np.maximum(np.maximum(sm(t, np.where(p[..., 1] < 96, l, 99.), 5) - (1.5 if big else 1.8), p[..., 1] - w), low - p[..., 1])
    def skin(p): t, a, l = both(p); m = mir(p); return np.minimum(chain(3, sm(t, a, 4.), l), 99.)
    wide = 62 if big else 64; dep = 22 if big else 34; step = 1.75
    P, Q = nets(skin, [R(-wide, wide, step), R(4, 154, step), R(-24, dep, step)]); d = np.stack(both(P)); d[2] += np.where(P[:, 1] > 86, 50, 0); w, own = weights(P, d, SH, 7, Q)
    hid = (cloth(P) < -.35) | (pants(P) < -.35); Q0 = Q[~hid[Q].all(1)]; part = np.where(own == 1, np.where(P[:, 0] > 0, 1, 2), np.where(own == 2, 4, 3)); s = (mir(P) - SH) @ D
    c = SK * (1 - .10 * ss(58, 66, s) * (own == 1))[:, None]; c = c * (1 + .05 * np.clip(P[:, 2:3] / 14, -1, 1)); use = np.unique(Q0); re = np.full(len(P), -1); re[use] = np.arange(len(use)); b.add(P[use], re[Q0], c[use], w[use], part[use])
    def dress(f, lo, hi, col, sp, trim=None):
        P, Q = nets(f, [R(-(46 if not big else 32), 46 if not big else 32, sp), R(lo, hi, sp), R(-26, 36, sp)]); d = np.stack(both(P)); d[2] += np.where(P[:, 1] > (84 if f is pants else 0), 50, 0); 
        if big: d[1] += 50 * (f is cloth)
        w, own = weights(P, d, SH, 8, Q); fold = 1 + .05 * np.sin(P[:, 1] * .5 + .25 * P[:, 0]) * ss(130, 100, P[:, 1]); b.add(P, Q, (col if trim is None else trim(P, col)) * fold[:, None], w, 3 if f is cloth else 4)
    if big:
        dress(cloth, 97, 156, rgb(0x1B1B20), 1.75); dress(pants, 45, 105, rgb(0xB3202A), 1.75, lambda P, c: mixed(ss(53.5, 51.5, P[:, 1:2]), rgb(0xF2F2F2), mixed(ss(96.6, 98.4, P[:, 1:2]), rgb(0x15151A), c)))
    else:
        dress(cloth, 85, 156, rgb(0x2F6FB5), 1.85, lambda P, c: mixed(ss(.05, .65, np.sin(P[:, 1:2] * .62)), rgb(0xF0F0EC), c)); dress(pants, 43, 99, rgb(0x9C8358), 1.85)
    # Shoes and socks.
    sole = lambda p: np.maximum(sm(ell(p, [cx, 4, 5], [6.6, 6.2, 14.5]), cap(p, [cx, 8, -3.5], [cx, 12, -3.5], 6.0, 5.6), 3), .1 - p[..., 1])
    P, Q = nets(sole, [R(cx - 9, cx + 9, 1.05), R(-2, 19, 1.05), R(-13, 22, 1.05)]); c = np.where(P[:, 1:2] < 2.6, rgb(0xF4F4F4), rgb(0xEDEDED) if big else rgb(0x33343A)); c = np.where((np.abs(P[:, :1] - cx) < 2) & (P[:, 2:] > 1) & (P[:, 2:] < 12) & (np.sin(P[:, 2:] * 1.7) > 0), rgb(0xB3202A) if big else rgb(0xE8E8E8), c)
    for s, u in ((1, 10), (-1, 8)): b.add(P * [s, 1, 1], Q if s > 0 else Q[:, ::-1], c, u, 4)
    # Head.
    z0 = 0. if big else 1.; fat = 0 if big else 1; H = np.array([0, 160.5, z0])
    def head(p):
        m = mir(p); o = chain(3, ell(m, H + [0, 1.5, -1], [8.8, 10.2, 10.2]), ell(m, H + [0, -5.5, 2.4], [7.6 + 1.6 * fat, 6.8, 7.4]), cap(m, H + [0, -4, -2.5], [0, 143, -3.5], 7.8 + 1.2 * fat, 9.0 + 2.5 * fat))
        if big: o = sm(o, cap(m, H + [2.5, -9.3, 6.0], H + [6.2, -6.8, 1.5], 2.6, 2.6), 2)
        else: o = sm(sm(o, ell(m, H + [5.2, -3.6, 6.2], [4.2, 4.0, 3.6]), 2), ell(m, H + [0, -12, 3.6], [9.2, 4.6, 7.2]), 1.6)
        o = sm(o, cap(m, H + [1.5, 3.4, 8.3], H + [5.6, 3.6, 6.9], 1.35, 1.15), 1.6); o = sm(o, chain(1.2, cap(m, H + [0, 2, 8.9], H + [0, -2.4, 11.0], .95, 1.7), ell(m, H + [2.0 + .3 * big, -2.9, 9.7], [1.7 + .3 * big, 1.35, 1.6])), 1.0)
        o = sm(o, ell(m, H + [9.2, .3, -.8], [1.2, 3.2, 2.1]), .8); return sm(o, ell(m, H + [0, -5.9, 9.0], [3.4, 1.5 + .25 * big, 1.35 + .25 * big]), .5)
    P, Q = nets(head, [R(-13, 13, .82), R(140, 174, .82), R(-14, 15, .82)]); r = P - H; ax = np.abs(r[:, 0]); mouth = (ax < 3.9) & (r[:, 2] > 7.8) & (np.abs(r[:, 1] + 5.9) < 1.65); seam = mouth & (np.abs(r[:, 1] + 5.9 - .03 * ax ** 2) < .42)
    line = 5.6 - 1.2 * (ax > 6.2) - 9 * ss(4.5, -1.5, r[:, 2]); cut = r[:, 1] > line; c = mixed(ss(-.6, .6, r[:, 1] - line)[:, None], HAIR, SK * (1 + .04 * np.clip(r[:, 2:] / 9, -1, 1)))
    if big: beard = (r[:, 2] > -1) & ((r[:, 1] < -8.0) & (r[:, 1] > -12.5) | (ax > 5.7) & (r[:, 1] < -1.5) & (r[:, 1] > -12.5) | (np.abs(r[:, 1] + 3.9) < .75) & (ax < 4.2) & (r[:, 2] > 7.4)); soft = beard[:, None].astype(float); soft = smooth(P, Q, soft, 2); c = mixed(ss(.2, .8, soft), HAIR * 1.25, c)
    else: c = np.where(((ax > 3.6) & (ax < 7.4) & (r[:, 2] > 5.5) & (np.abs(r[:, 1] + 3) < 2.4))[:, None], SK * [1.04, .86, .84], c)
    c = np.where(mouth[:, None], SK * ([1.0, .72, .72] if big else [.95, .66, .64]), c); c = np.where(seam[:, None], SK * .42, c)
    P = np.where((cut & ~(r[:, 1] < -6))[:, None], P + r / np.linalg.norm(r, axis=1, keepdims=True) * (.55 if big else 1.1), P); t = ss(143, 151, P[:, 1]); w = np.zeros((len(P), 11)); w[:, 2] = t; w[:, 1] = 1 - t; b.add(P, Q, c, w, 0)
    for s in (1, -1):
        e = H + [s * 3.55, 1.2, 7.35]; b.ball(e, [1.75, 1.18, 1.25], rgb(0xF4F0EA), 2, 0); b.ball(e + [-s * .05, 0, .92], [.76, .80, .42], rgb(0x2C170C) if big else rgb(0x3F6F9E), 2, 0, 8, 12); b.ball(e + [-s * .05, 0, 1.2], [.40, .42, .22], rgb(0x050505), 2, 0, 6, 10); b.ball(e + [.28, .32, 1.32], [.16, .16, .1], np.ones(3), 2, 0, 5, 6)
        P, Q = nets(lambda p: cap(p, H + [s * 1.7, 3.5 + .1 * fat, 9.6], H + [s * 5.9, 4.4 + .3 * fat, 7.7], .62, .42), [R(min(s * .8, s * 7.4), max(s * .8, s * 7.4), .42), R(162.5, 167.5, .42), R(5.5 + z0, 11.5 + z0, .42)]); b.add(P, Q, HAIR, 2, 0)
    if fat:
        P, Q = nets(lambda p: chain(.8, cap(mir(p), H + [.4, -3.9, 10.6], H + [3.4, -4.6, 9.9], 1.15, .95), cap(mir(p), H + [3.4, -4.6, 9.9], H + [5.4, -3.6, 8.6], .9, .4)), [R(-7, 7, .5), R(153.5, 159, .5), R(7, 14, .5)]); b.add(P, Q, HAIR * .85, 2, 0)
        cp = lambda p: np.minimum(np.maximum(ell(p, H + [0, 3.6, -1], [10.7, 9.6, 12.0]), 165.2 - p[..., 1]), np.maximum(ell(p, H + [0, 4.9, 10.5], [8.6, 1.2, 8.6]), 7 + z0 - p[..., 2]))
        P, Q = nets(cp, [R(-12, 12, .9), R(162, 176, .9), R(-15, 21, .9)]); b.add(P, Q, np.where((P[:, 2:] > 9.5) & (P[:, 1:2] < 168), rgb(0xA81B22), np.where((np.abs(P[:, :1]) < 4) & (P[:, 2:] > 5) & (P[:, 1:2] < 171.5) & (P[:, 1:2] > 167), rgb(0xFFFFFF), rgb(0xD32A32))), 2, 0)
    return b, J, SH + D * 60, 1

def picture(wood):
    g = np.random.default_rng(3); a = np.full((512, 512), 246.); a[:, 256:] += g.normal(0, 4, (512, 256)); y, x = np.mgrid[0:512, 0:256]
    if wood:
        per = 512 * .44; u = x * 2 * np.pi / per; k = sum(np.sin(u * n + 2.2 * np.sin(y * .011 * (1 + i % 3) + i) + i * 1.7) for i, n in enumerate((9, 14, 23, 31, 47))) / 5; a[:, :256] = 224 + 22 * k + g.normal(0, 3, (512, 256)); a[:, :256] -= 46 * (k < -.42)
        for cx, cy in ((40, 90), (190, 400), (70, 330)): d = np.hypot((x - cx) / 7, (y - cy) / 13); a[:, :256] -= np.where(d < 1.6, 45 * (.6 + .4 * np.cos(d * 9)), 0)
    return Image.fromarray(np.dstack([np.clip(a, 0, 255)] * 3 + [np.full((512, 512), 255)]).astype(np.uint8))

def preview(V, Q, C, N, W, U, pic, yaw, size=300):
    t = np.asarray(pic).astype(float)[..., 0] / 255; k = 9; g = (np.arange(k) + .5) / k; a, c = (x.ravel() for x in np.meshgrid(g, g)); B = np.stack([(1 - a) * (1 - c), a * (1 - c), a * c, (1 - a) * c], 1)
    mix = lambda X: np.einsum('pk,qkd->qpd', B, X[Q]).reshape(-1, X.shape[1]); P, n, col = mix(V), mix(N), mix(C); uv = np.einsum('pk,qkd->qpd', B, U).reshape(-1, 2); col = col * t[(uv[:, 1] % 1 * 511).astype(int), (uv[:, 0] % 1 * 511).astype(int)][:, None]
    c, s = np.cos(yaw), np.sin(yaw); r = lambda X: np.stack([X[:, 0] * c + X[:, 2] * s, X[:, 1], -X[:, 0] * s + X[:, 2] * c], 1); P, n = r(P), r(n); k = size / 190
    x, y = (size * .42 + P[:, 0] * k).astype(int), (size - 12 - P[:, 1] * k).astype(int); ok = (x >= 0) & (x < int(size * .84)) & (y >= 0) & (y < size); o = np.argsort(P[ok, 2]); l = np.clip(n @ np.array([-.4, .6, .7]), 0, 1) * .6 + .45; im = np.full((size, int(size * .84), 3), .62); im[y[ok][o], x[ok][o]] = np.clip(col * l[:, None], 0, 1)[ok][o]; return im

if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True); rows = []
    for name, make in (('tung', tung), ('titan', lambda: man('titan')), ('chef', lambda: man('chef'))):
        b, J, palm, _ = make(); mesh = b.write(name, J, palm); pic = picture(name == 'tung'); pic.quantize(64).convert('RGBA').save(OUT + name + '.png', optimize=True)
        if 'preview' in sys.argv: rows.append(np.concatenate([preview(*mesh, pic, a, 620) for a in (0, .7, 2.6)], 1))
    if rows: Image.fromarray((np.concatenate(rows, 0) * 255).astype(np.uint8)).save('build/characters.png')
