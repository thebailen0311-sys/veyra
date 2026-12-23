"""Builds the rigged character and all emotes in Blender, saves tools/emotes.blend, exports the bones for the game.
blender -b -P tools/emotes.py -- [preview <folder> [emote ...]]
One unit is one pixel of the player model. The character looks along -Y, its right hand is at -X, up is +Z."""
import bpy, json, math, os, sys
from mathutils import Matrix, Vector, Quaternion, Euler
FPS = 60
sin, cos, pi = math.sin, math.cos, math.pi
V = Vector

# ---- curves ----
def K(t, period, *keys):
    """Keys (time, value or tuple) around a loop; passes every key, stops at turning points, never overshoots."""
    t %= period
    n = len(keys)
    many = isinstance(keys[0][1], (tuple, list))
    get = (lambda i, c: keys[i % n][1][c]) if many else (lambda i, c: keys[i % n][1])
    at = lambda i: keys[i % n][0] + (i // n) * period
    i = max((j for j in range(-1, n) if at(j) <= t), key=at)
    h = at(i + 1) - at(i)
    u = (t - at(i)) / h
    out = []
    for c in range(len(keys[0][1]) if many else 1):
        def slope(j):
            a, b = (get(j, c) - get(j - 1, c)) / (at(j) - at(j - 1)), (get(j + 1, c) - get(j, c)) / (at(j + 1) - at(j))
            return 0 if a * b <= 0 else 2 * a * b / (a + b)
        p0, p1, m0, m1 = get(i, c), get(i + 1, c), slope(i) * h, slope(i + 1) * h
        out.append((2*u**3 - 3*u*u + 1) * p0 + (u**3 - 2*u*u + u) * m0 + (3*u*u - 2*u**3) * p1 + (u**3 - u*u) * m1)
    return tuple(out) if many else out[0]
def mir(p): return (-p[0],) + tuple(p[1:])
def wave(t, period, shift=0): return sin(2 * pi * (t / period + shift))

def ease(x): x = max(0, min(1, x)); return x * x * (3 - 2 * x)
def dip(t, beat, share=.55):
    """Weight on every beat: down fast, up slowly. 1 at the lowest point, 0 when standing tall."""
    u = t / beat % 1
    return ease(u / .22) if u < .22 else 1 - ease((u - .22) / share)
def spring(t, period, *keys):
    """Like K, but arrives with a little too much and settles."""
    n = len(keys)
    v = K(t, period, *keys)
    for i in range(n):
        d = (t - keys[i][0]) % period
        jump = keys[i][1] - keys[i - 1][1]
        if d < .4 and jump: v += jump * .10 * math.exp(-d * 11) * sin(d * 24)
    return v

# ---- the dances: t in seconds; hips and feet in the world, hands in the space of chest, head or world ----
# Every length is a whole number of frames and of beats, so neither the loop nor the music (tools/emote_music.py) slips.
def take_the_l(t):
    # Beat .4: a straight leg flicks out to the side and hangs there, then a light hop onto the other one.
    P = .8
    foot = lambda u: K(u, P, (0, (6.2, -.9, 4.2)), (.08, (12.6, -1.6, 9.8)), (.13, (13.6, -1.6, 11.0)), (.24, (13.2, -1.6, 10.3)), (.33, (6.6, -1, 4.6)), (.41, (2.1, -.4, 1.2)), (.47, (1.9, 0, 0)), (.69, (1.9, 0, 0)), (.75, (2.3, -.4, 1.3)))
    side = spring(t, P, (0, 0.), (.11, 1.), (.28, 1.), (.40, 0.), (.51, -1.), (.68, -1.))
    late = spring(t - .05, P, (0, 0.), (.11, 1.), (.28, 1.), (.40, 0.), (.51, -1.), (.68, -1.))
    air = max(0, cos(2 * pi * t / .4)) ** 1.6
    return dict(len=P * 4, hips=(-1.2 * side, 0, .1 + .45 * min(1, abs(side)) + 1.35 * air), hipr=(0, 0, -7 * side), chest=(-1.5 * air, 3 * late, 5 * late), head=(3 - 4 * air, 0, 2 * late),
        footL=foot(t), footR=mir(foot(t + P / 2)), kneeL=25, kneeR=25,
        handR=('head', (-3.3, -5.1, 30.4)), elbowR=(-1, -.2, .1), handL=('chest', (5.6, -2.9, 13.6 + .3 * air)), elbowL=(1, .5, -.1))

def griddy(t):
    # Beat .75: heels tap in turn while loose arms swing together, out and back, then across the belly. Every eighth beat the glasses.
    P, L = .75, 6.0
    foot = lambda u: K(u, P, (0, (1.9, -1.4, 1.5)), (.10, (2.1, -4.6, .5)), (.16, (2.1, -5.0, .1)), (.26, (2, -2.8, 1.1)), (.37, (1.9, 0, 0)), (.67, (1.9, .3, 0)))
    eyes = spring(t, L, (0, 0.), (4.95, 0.), (5.20, 1.), (5.68, 1.), (5.94, 0.))
    c = max(0, min(1, eyes))
    out = .5 - .5 * cos(2 * pi * t / P)
    lag = .5 - .5 * cos(2 * pi * (t - .05) / P)
    step, down = wave(t, P), dip(t, P / 2)
    def hand(s):
        a, m, b = V((s * 1.6, -6.7, 13.0)), V((s * 7.8, -3.4, 12.0)), V((s * 12.4, 2.6, 17.9))
        low = a * (1 - lag) ** 2 + m * (2 * lag * (1 - lag)) + b * lag ** 2
        return tuple(low.lerp(V((s * 2.9, -5.9, 28.0)), eyes) + V((s * 2, -2, 0)) * (4 * c * (1 - c)))
    e = lambda s: tuple(V((s * .6, 1, -.3)).lerp(V((s * 1, -.1, -.3)), c))
    return dict(len=L, hips=(.8 * step, 0, .45 - .35 * down), hipr=(0, 5 * step, 2.5 * step), chest=((6 - 9 * out) * (1 - c) - 5 * c, -6 * wave(t - .06, P), -3 * step),
        head=((-4 + 5 * lag) * (1 - c) - 4 * c, 2 * step, 2 * step * (1 - c) + 6 * c * wave(t, P / 2)), footL=foot(t), footR=mir(foot(t + P / 2)), kneeL=6, kneeR=6,
        handR=('chest', hand(-1)), handL=('chest', hand(1)), elbowR=e(-1), elbowL=e(1))

def twerk(t):
    # Beat .6: two pops to a beat, then slow heavy ones with a look over the shoulder.
    L, B = 4.8, .3
    slow = K(t, L, (0, 0.), (2.85, 0.), (3.1, 1.), (4.55, 1.))
    pop = (1 - dip(t, B, .7)) * (1 - slow) + (1 - dip(t, B * 2, .7)) * slow
    sway = wave(t, L / 2) * (1 - slow) + 2.0 * wave(t, B * 4) * slow
    look = spring(t, L, (0, 0.), (.6, 0.), (.95, 1.), (2.4, 1.), (2.9, 0.))
    return dict(len=L, waist=(1.6 * sway, -.8, 17.3 - .4 * pop), hipr=(42 - 44 * pop, 3 * sway, 5 * sway), chest_world=(28 + 3 * pop, 3 * sway, 2 * sway),
        head=(-22 + 3 * pop, 38 * look, 9 * look), footL=(3.6, .3, 0), footR=(-3.6, .3, 0), kneeL=12, kneeR=12,
        handL=('world', (5.8 + .4 * sway, -3.4, 12.6)), handR=('world', (-5.8 + .4 * sway, -3.4, 12.6)), elbowL=(1, .5, .3), elbowR=(-1, .5, .3))

def scuba(t):
    # Beat .375, it stinks: one hand on the nose, the other fans the air away. The hips lead, chest and head follow.
    B = .75
    w = lambda d: wave(t - d, B) + .18 * wave(t - d, B / 3)      # a flatter wave: it sits in each side for a moment
    s, mid, lag = w(0), w(.05), w(.10)
    fan = wave(t, B / 2)
    step = lambda u: max(0, wave(u, B)) ** 1.4
    return dict(len=B * 4, hips=(1.7 * s, 0, .35 - .3 * dip(t, B / 2)), hipr=(0, 8 * s, 5 * s), chest=(2, -10 * mid, -6 * mid), head=(-2 + 2 * dip(t, B / 2), 5 * lag, 5 * lag),
        footL=(2.6, -.2 - .8 * step(t + B / 2), 1.2 * step(t + B / 2)), footR=(-2.6, -.2 - .8 * step(t), 1.2 * step(t)), kneeL=12, kneeR=12,
        handL=('head', (1.0, -5.5, 26.4)), elbowL=(1, -.1, -.5), handR=('chest', (-8.4 + 1.5 * fan, -7.0 - .5 * abs(fan), 25.2 + .7 * fan)), elbowR=(-1, -.1, -.8))

def floss(t):
    # Two swings to a beat of .533: long straight arms, hips always the other way.
    B = 16 / 60
    L = B * 4
    def arm(side):
        # Both arms go to the same side together; the inner one crosses in front, then behind.
        keys = []
        way = [(1, -1), (-1, 1), (1, 1), (-1, -1)]
        for b, (s, y) in enumerate(way):
            outer = s == side
            keys.append((b * B, (s * 12.6, -.4, 15.7) if outer else (s * 5.6, 5.4 * y, 14.8)))
            cross = y if not outer else way[(b + 1) % 4][1]
            keys.append((b * B + B / 2, (side * 5.2, 4.9 * cross, 12.2)))
        return K(t, L, *keys)
    c = lambda d: cos(pi * (t - d) / B)
    s = c(0) - .12 * cos(3 * pi * t / B)
    return dict(len=L * 2, hips=(-2.3 * s, 0, .1), hipr=(0, 0, 11 * s), chest=(2, 5 * s, -15 * s), head=(0, 0, 4 * c(.03)),
        footL=(3.3, 0, 0), footR=(-3.3, 0, 0), kneeL=10, kneeR=10, handR=('chest', arm(-1)), handL=('chest', arm(1)), elbowR=(-.4, 1, 0), elbowL=(.4, 1, 0))

def dab(t):
    # Beat .75: wind up on the one, hit the dab on the two and hold it; then the other side.
    H, L = 1.5, 3.0
    side = 1 if t % L < H else -1            # which way the straight arm points
    u = t % H
    k = K(u, H, (0, 0.), (.40, -.02), (.58, -.20), (.75, 1.12), (.84, .96), (.93, 1.), (1.28, 1.), (1.46, 0.))
    c = max(0, min(1, k))
    beat = 1 - dip(t, .75)
    rest = lambda s: V((s * 7.8, -2.4, 14.2 + .9 * beat))
    fold, reach = -side, side
    hands = {fold: rest(fold).lerp(V((fold * -.6, -7.4, 27.4)), k), reach: rest(reach).lerp(V((reach * 13.6, 1.4, 27.8)), k)}
    poles = {fold: V((fold * .5, 1, -.3)).lerp(V((fold * 1, -1.0, .75)), c), reach: V((reach * .5, 1, -.3))}
    return dict(len=L, hips=(-1.6 * side * k, .2, -.02 + .3 * beat * (1 - c)), hipr=(0, 9 * side * k, 5 * side * k), chest=(2 + 2 * k, 8 * side * k, 12 * side * k),
        head=(24 * k + 4 * (1 - beat) * (1 - c), -30 * side * k, 14 * side * k), footL=(3.4 + .8 * c, 0, 0), footR=(-3.4 - .8 * c, 0, 0), kneeL=22, kneeR=22,
        handL=('chest', tuple(hands[1])), handR=('chest', tuple(hands[-1])), elbowL=tuple(poles[1]), elbowR=tuple(poles[-1]))

def hello(t):
    # Beat .6: the forearm swings and the hand trails behind it; the body answers softly.
    L = 4.8
    s, sway = wave(t, .6), wave(t, 2.4)
    lag = wave(t - .06, .6)
    tilt = spring(t, L, (0, -.4), (.2, 1.), (2.3, 1.), (2.6, -.4))
    return dict(len=L, hips=(.3 + .5 * sway, 0, .3 - .2 * dip(t, .6)), hipr=(0, -5, 4 + 2 * sway), chest=(-1, 6, -8 - 2 * s), head=(-3 + 2 * wave(t, 1.2), -5, 8 * tilt),
        footL=(2, 0, 0), footR=(-2.2, 0, 0), kneeL=8, kneeR=8, handR=('chest', (-10.4 + 3.6 * lag, -2.2, 28.9 - .7 * abs(lag))), elbowR=(-.75, .25, -1),
        handL=('chest', (6.4, -2.4, 13.9)), elbowL=(1, .55, .1))

def sit(t):
    # Beat .6: leaning back on both hands, one foot keeps time, the head looks around.
    L = 9.6
    a, tap = wave(t, 4.8), 1 - dip(t, .6, .5)
    turn = spring(t, L, (0, 0.), (2.2, 0.), (2.7, 1.), (4.6, 1.), (5.2, -.7), (7.4, -.7), (7.9, 0.))
    return dict(len=L, hips=(0, 0, -9.9), hipr=(-14, 0, 0), chest=(-9 + 1.8 * a, 0, 2 * turn), head=(14 + 3 * a + 3 * dip(t, .6), 32 * turn, -5 * turn),
        footL=(3.1, -9.2, 0), footR=(-3.4, -10.2, 1.7 * tap), kneeL=16, kneeR=18, handL=('world', (7.2, 7.2, 1.4)), handR=('world', (-7.2, 7.2, 1.4)), elbowL=(.4, 1, .2), elbowR=(-.4, 1, .2))

def six_seven(t):
    # One round of the sound, 14 s: nodding along, a palm for each of the two words, then the hands weigh on every beat.
    # The numbers over the palms (SixSeven.java) use the same times.
    L, B = 14.0, .4375
    w = K(t, L, (0, 0.), (8.75, 0.), (9.12, 1.), (9.52, -1.), *[(9.52 + .443 * (i + 1), 1. if i % 2 == 0 else -1.) for i in range(8)], (13.56, 0.))
    up = K(t, L, (0, 0.), (8.2, 0.), (9.0, 1.), (13.35, 1.), (13.95, 0.))
    d, sway = dip(t, B), wave(t, B * 4)
    def hand(s):
        low = V((s * 7.2, -2.6 - .6 * d, 14.4 + .8 * d))
        high = V((s * 5.9, -7.6, 19.4 - s * 2.9 * w))
        return tuple(low.lerp(high, up) + V((s * 1.2, 0, 0)) * (4 * up * (1 - up)))
    e = lambda s: tuple(V((s * .6, 1, -.2)).lerp(V((s * .5, .5, -1)), up))
    return dict(len=L, hips=(.7 * sway * (1 - up) - .5 * w, 0, .35 - .35 * d), hipr=(0, 0, 2.5 * sway * (1 - up)), chest=(3 * d * (1 - up) - 2 * up, 0, -3 * sway * (1 - up) + 3.5 * w),
        head=(7 * d * (1 - up * .5) - 2, 0, 4 * sway * (1 - up) - 5 * w), footL=(3.0, 0, 0), footR=(-3.0, 0, 0), kneeL=12, kneeR=12,
        handR=('chest', hand(-1)), handL=('chest', hand(1)), elbowR=e(-1), elbowL=e(1))

def bad_dog(t):
    # 12.4 s, after a clip of a talking dog: arms crossed, hands by the face, a dead pause from 2.8 to 4.2, a big swing at 6.5,
    # then turned to the side with pleading hands. The mouth (BadDog.java) and the music use the same times.
    # Hands are for their own side: outward, forward, up.
    L = 12.4
    hang, face, belly, plead = (7.0, -1.4, 12.2), (5.6, -7.6, 27.4), (2.0, -7.0, 13.6), (2.6, -8.2, 20.0)
    up = lambda p, x, y, z: (p[0] + x, p[1] + y, p[2] + z)
    R = K(t, L, (0, (-1.6, -6.4, 17.0)), (.25, (-1.0, -6.6, 15.4)), (.5, (-1.8, -6.6, 15.0)), (.75, (.4, -7.4, 20.4)), (1.0, face), (1.25, up(face, .6, 0, -1)), (1.5, belly), (1.75, up(belly, -.4, 0, .8)), (2.0, (1.6, -7.0, 19.0)), (2.25, (4.8, -7.4, 25.4)), (2.5, (.6, -7.4, 19.0)), (2.85, hang), (4.15, hang),
        (4.5, up(face, 1.6, .4, .4)), (4.75, (4.0, -7.4, 15.0)), (5.0, belly), (5.25, (1.8, -7.2, 20.4)), (5.5, (.6, -7.4, 16.8)), (5.75, (.4, -7.0, 15.4)), (6.0, (1.8, -6.6, 23.0)), (6.25, (3.2, -7.4, 21.0)), (6.5, (10.2, -5.0, 29.6)), (6.78, (.6, -7.8, 14.0)), (7.0, (8.4, -5.6, 23.4)), (7.28, (5.4, -5.6, 12.6)), (7.5, belly), (7.8, hang), (8.02, hang),
        (8.25, (1.2, -8.2, 21.6)), (8.5, plead), (8.75, up(plead, .4, -.4, -1.4)), (9.0, plead), (9.25, up(plead, .4, -.6, 2.4)), (9.5, plead), (9.8, (3.6, -8.2, 25.0)), (10.05, (3.6, -8.4, 27.2)), (10.25, (4.2, -8.0, 28.2)), (10.5, (6.0, -7.8, 25.2)), (10.75, (4.6, -9.6, 21.6)), (11.0, (6.4, -4.6, 29.8)), (11.25, (.2, -7.4, 13.8)), (11.5, (1.6, -8.8, 19.4)), (11.75, (1.0, -8.2, 15.8)), (12.0, (.4, -7.6, 19.0)), (12.2, (-1.0, -6.8, 16.0)))
    Q = K(t, L, (0, (-1.4, -7.8, 19.6)), (.25, (-1.8, -7.8, 17.8)), (.5, (-1.4, -7.8, 17.0)), (.75, (.2, -6.4, 18.0)), (1.0, face), (1.25, up(face, .6, 0, -1.4)), (1.5, belly), (1.75, up(belly, -.4, 0, .8)), (2.0, (5.6, -5.0, 13.4)), (2.25, (7.6, -4.6, 13.6)), (2.5, (4.8, -4.8, 13.4)), (2.85, hang), (4.15, hang),
        (4.5, up(face, 1.8, .4, -.4)), (4.75, (4.2, -7.2, 15.4)), (5.0, belly), (5.25, (7.4, -6.2, 16.4)), (5.6, (6.6, -4.0, 13.4)), (6.0, (7.8, -3.0, 12.8)), (6.5, (9.6, -2.6, 13.4)), (6.78, (7.0, -2.0, 12.4)), (7.25, hang), (7.5, belly), (7.8, hang), (8.02, hang),
        (8.25, (3.4, -8.2, 17.6)), (8.5, up(plead, 1.0, 0, .4)), (8.75, up(plead, 2.0, -.6, -1.0)), (9.0, up(plead, 1.0, 0, .2)), (9.25, up(plead, 2.0, -.6, 1.4)), (9.5, up(plead, 1.6, -.4, 0)), (9.8, (4.4, -8.4, 22.0)), (10.05, (6.0, -8.0, 26.4)), (10.25, (6.6, -7.6, 27.4)), (10.5, (9.4, -6.6, 24.4)), (10.75, (8.4, -8.6, 20.4)), (11.0, (6.6, -4.8, 28.8)), (11.25, (2.0, -7.2, 14.6)), (11.5, (4.4, -8.6, 18.6)), (11.75, (2.6, -8.0, 16.4)), (12.0, (.8, -7.6, 18.6)), (12.2, (-1.0, -7.6, 18.6)))
    # Positive: chest forward, face to its own left, head tilted.
    lean = K(t, L, (0, 2.), (1.0, -1.), (1.5, 5.), (2.0, 4.), (2.25, 9.), (2.85, -6.), (4.1, -7.), (4.5, -1.), (5.0, 5.), (5.75, 4.), (6.0, 1.), (6.5, -5.), (6.78, 13.), (7.05, -2.), (7.5, 5.), (8.0, -2.), (8.6, 4.), (9.5, 6.), (10.0, 2.), (10.5, 3.), (10.75, 9.), (11.0, -3.), (11.25, 11.), (11.8, 5.))
    turn = K(t, L, (0, 6.), (.6, -4.), (1.3, 3.), (2.25, -8.), (2.85, 14.), (4.1, 8.), (4.5, -3.), (5.4, 6.), (6.5, 8.), (7.3, 0.), (7.8, -2.), (8.25, 58.), (9.0, 54.), (9.5, 34.), (9.8, 6.), (10.5, 12.), (11.0, 14.), (11.25, 38.), (11.75, 34.), (12.15, 14.))
    look = K(t, L, (0, 0.), (.5, -9.), (.75, -12.), (1.2, 2.), (1.7, 3.), (2.25, 17.), (2.5, 2.), (2.9, -9.), (4.1, -11.), (4.6, 0.), (5.0, -12.), (5.6, 1.), (6.0, -10.), (6.5, -2.), (6.78, 10.), (7.25, -16.), (7.75, 0.), (8.25, -6.), (9.4, 4.), (10.0, 2.), (10.75, -8.), (11.25, 6.), (11.8, 0.))
    tilt = K(t, L, (0, 3.), (.75, -3.), (1.7, 2.), (2.5, 9.), (3.0, 3.), (4.4, -2.), (5.5, 5.), (6.5, 12.), (6.85, 14.), (7.25, 3.), (8.2, 0.), (10.5, -5.), (11.0, 5.), (11.8, 0.))
    alive = 1 - ease((t - 2.7) / .3) * .8 + ease((t - 4.0) / .4) * .8
    bob = wave(t, .775) * alive
    return dict(len=L, hips=(.5 * wave(t, 3.1) * alive, -max(0, lean) * .04, .1 - max(0, lean) * .03), hipr=(0, turn * .22, 0), chest=(2 + lean, turn * .22, .3 * tilt),
        head=(look - lean * .5 + 2 * bob, turn * .62, tilt), footL=(3.0, -.4, 0), footR=(-3.0, .4, 0), kneeL=14, kneeR=14,
        handR=('chest', (-R[0], R[1], R[2])), handL=('chest', Q), elbowR=(-1, .5, -.4), elbowL=(1, .5, -.4))

def toilet(t):
    # Once through, 28 s: sitting and pushing, a hop off at 17.6, the handle at 19.2 and 21.0, a look inside, and at 23.4 it all comes back.
    # Toilet.java uses the same times.
    L = 28.0
    sat = K(t, L, (0, 1.), (17.45, 1.), (17.95, 0.), (27.6, 0.), (27.99, 1.))
    push = max(0, wave(t, 2.9)) ** 2 * sat
    shake = push * sin(t * 47) * .22
    hop = max(0, 1 - ((t - 17.8) / .32) ** 2) * 5.5
    side = K(t, L, (0, 0.), (17.5, 0.), (18.2, 1.), (27.6, 1.), (27.99, 0.))
    yaw = 78 * side
    pull = max(K(t, L, (0, 0.), (18.7, 0.), (19.05, 1.), (19.3, 1.), (19.8, 0.)), K(t, L, (0, 0.), (20.4, 0.), (20.8, 1.), (21.15, 1.), (21.7, 0.)))
    down = max(K(t, L, (0, 0.), (19.05, 0.), (19.2, 1.), (19.5, 0.)), K(t, L, (0, 0.), (20.8, 0.), (21.0, 1.), (21.3, 0.)))
    peek = K(t, L, (0, 0.), (21.7, 0.), (22.3, 1.), (23.38, 1.1), (23.55, 0.))
    fright = K(t, L, (0, 0.), (23.38, 0.), (23.6, 1.), (25.1, .9), (25.8, 0.))
    shame = K(t, L, (0, 0.), (25.4, 0.), (26.1, 1.), (27.4, 1.), (27.8, 0.))
    back = 2.6 * fright + .8 * shame
    H = V((0, 1.2, -3.9 - .5 * push)).lerp(V((-10.5 - back, .2, -.05)), side) + V((shake, 0, hop))
    fl = V((4.0, -6.6, 0)).lerp(V((-10.3 - back, 2.3, 0)), side) + V((0, 0, hop * .8))
    fr = V((-4.0, -6.6, 0)).lerp(V((-10.3 - back, -2.1, 0)), side) + V((0, 0, hop * .8))
    kl, kr = V((4.1, -5.6, 9.2)), V((-4.1, -5.6, 9.2))
    handle = V((-4.6, 4.3, 12.2 - 1.3 * down))
    # The side they stand on is to the right of the toilet, facing it: their left hand is next to the tank.
    hangl, hangr = V((-9.6 - back, 6.4, 12.4)), V((-9.6 - back, -6.2, 12.4))
    handl = kl.lerp(hangl, side).lerp(handle, pull).lerp(V((-7.6 - back, 4.4, 29.5 + sin(t * 23) * .8)), fright).lerp(V((-7.2 - back, 1.6, 27.4)), shame)
    handr = kr.lerp(hangr, side).lerp(V((-6.4, -2.6, 12.8)), peek * .9).lerp(V((-7.6 - back, -4.6, 29.5 - sin(t * 23) * .8)), fright)
    return dict(len=L, hips=tuple(H), hipr=(0, yaw, 0), chest=(16 * sat + 15 * push + 24 * peek - 15 * fright + 9 * shame, shake * 4, shake * 5), head=(-6 * sat + 13 * push + 14 * peek - 12 * fright + 16 * shame, 12 * wave(t, 5.8) * sat * (1 - push) + 22 * wave(t, .8) * shame, shake * 9),
        footL=tuple(fl), footR=tuple(fr), kneeL=20 - 8 * side, kneeR=20 - 8 * side, handL=('world', tuple(handl)), handR=('world', tuple(handr)),
        elbowL=(1, .6, -.3), elbowR=(-1, .6, -.3))

def gg_ez(t):
    # 9 s, 19 beats: paws by the cheeks, a shy wiggle, cat swipes, then a pose for each letter (Kawaii.java) and a heart made with the hands.
    L, B = 9.0, 9 / 19
    d = dip(t, B)
    paw, cheek, low, high, wide, gather, love = (4.6, -6.6, 23.0), (4.7, -5.6, 25.6), (3.6, -7.8, 20.0), (5.6, -6.2, 27.5), (11.0, -3.6, 24.5), (2.4, -6.6, 19.5), (.9, -8.6, 19.6)
    b = lambda n: n * B
    same = [(0, paw), (b(3.6), paw), (b(4.2), cheek), (b(7.6), cheek)]
    R = K(t, L, *same, (b(8.2), low), (b(9), high), (b(10), low), (b(11), high), (b(12.2), low), (5.95, gather), (6.2, wide), (6.5, wide), (6.72, gather), (6.95, gather), (7.18, love), (8.5, love), (8.85, paw))
    Q = K(t, L, *same, (b(8.2), high), (b(9), low), (b(10), high), (b(11), low), (b(12.2), high), (5.95, gather), (6.2, gather), (6.48, wide), (6.72, gather), (6.95, gather), (7.18, love), (8.5, love), (8.85, paw))
    shy = K(t, L, (0, 0.), (b(3.6), 0.), (b(4.4), 1.), (b(7.4), 1.), (b(8.2), 0.))
    end = K(t, L, (0, 0.), (6.95, 0.), (7.2, 1.), (8.5, 1.), (8.9, 0.))
    hop = max(0, 1 - ((t - 7.08) / .17) ** 2) * 3.2
    # 19 beats are odd: it changes sides unseen while the heart is shown.
    sway = K(t if t < 7.8 else t - B, 2 * B, (0, -1.), (B, 1.))
    # One foot lifts behind while the heart is shown.
    return dict(len=L, hips=(.75 * sway * (1 - end), 0, -.15 - .75 * d + hop), hipr=(0, 11 * sin(2 * pi * t / B) * shy + 5 * sway * (1 - shy) * (1 - end), 0),
        chest=(3 + 3 * d + 3 * shy, -6 * sway * (1 - end), 4 * sway * (1 - end) + 5 * end), head=(3 * d + 7 * shy - 5 * end, 7 * shy * sway, 11 * sway * (1 - .4 * shy) * (1 - end) + 13 * end),
        footL=(2.1, -.4, hop), footR=(-2.1 + .5 * end, .3 + 4.6 * end, hop + 4.4 * end), kneeL=-4 + 6 * shy, kneeR=-4 + 6 * shy,
        handR=('chest', (-R[0], R[1], R[2])), handL=('chest', Q), elbowR=(-1, .3, -.8), elbowL=(1, .3, -.8))

EMOTES = [('take_the_l', take_the_l), ('griddy', griddy), ('twerk', twerk), ('scuba', scuba), ('floss', floss), ('dab', dab), ('wave', hello), ('sit', sit), ('six_seven', six_seven), ('bad_dog', bad_dog), ('toilet', toilet), ('gg_ez', gg_ez)]

# ---- from a pose to the eleven bones ----
def rot(d):
    """Pitch forward, yaw to the character's left, roll to its left; degrees."""
    x, z, y = (math.radians(a) for a in d)
    return Matrix.Rotation(z, 3, 'Z') @ Matrix.Rotation(y, 3, 'Y') @ Matrix.Rotation(x, 3, 'X')

def limb(root, goal, a, b, pole, back):
    """Two bones from root to goal, the joint pushed towards pole. Returns both turns, the joint and the end."""
    to = goal - root
    d = max(abs(a - b) + .05, min(a + b - .02, to.length))
    way = to.normalized()
    pole = (pole - way * pole.dot(way))
    pole = pole.normalized() if pole.length > 1e-4 else V((0, 1, 0))
    c = (a * a + d * d - b * b) / (2 * a * d)
    joint = root + way * (a * c) + pole * (a * math.sqrt(max(0, 1 - c * c)))
    end = root + way * d
    out = []
    side = None
    for u in ((joint - root).normalized(), (end - joint).normalized()):
        z = -u
        f = pole * (-1 if back else 1)       # where the front of the limb looks
        if side is None:
            y = -(f - u * f.dot(u)).normalized()
            side = y.cross(z).normalized()
        y = z.cross(side).normalized()
        out.append(Matrix((side, y, z)).transposed())
    return out[0], out[1], joint, end

def solve(p):
    r = {}
    Rh = rot(p['hipr'])
    H = V(p['waist']) - Rh @ V((0, 0, 6)) if 'waist' in p else V((0, 0, 12)) + V(p['hips'])
    Rc = rot(p['chest_world']) if 'chest_world' in p else Rh @ rot(p['chest'])
    W = H + Rh @ V((0, 0, 6))
    N = W + Rc @ V((0, 0, 6))
    Rk = Rc @ rot(p['head'])
    r['hips'], r['chest'], r['head'] = (Rh, H), (Rc, W), (Rk, N)
    for s, n in ((-1, 'R'), (1, 'L')):
        S = W + Rc @ V((s * 5, 0, 4))
        space, at = p['hand' + n]
        at = V(at)
        goal = at if space == 'world' else N + Rk @ (at - V((0, 0, 24))) if space == 'head' else W + Rc @ (at - V((0, 0, 18)))
        u, l, j, e = limb(S, goal, 4, 6, Rc @ V(p['elbow' + n]), True)
        r['arm' + n], r['fore' + n] = (u, S), (l, j)
        T = H + Rh @ V((s * 1.9, 0, 0))
        out = math.radians(p['knee' + n]) * s
        pole = rot((0, p['hipr'][1] * .5, 0)) @ V((sin(out), -cos(out), .12))
        foot = V(p['foot' + n])
        aim = foot.copy()
        for _ in range(4):                    # the lowest corner of the sole touches the ground, not its middle
            u, l, j, e = limb(T, aim, 6, 6, pole, False)
            low = min((e + l @ V((x, y, 0))).z for x in (-2, 2) for y in (-2, 2))
            aim.z += foot.z - low
        r['leg' + n], r['shin' + n] = (u, T), (l, j)
    return r

REST = dict(hips=(0, 0, 12), chest=(0, 0, 18), head=(0, 0, 24), armR=(-5, 0, 22), foreR=(-5, 0, 18), armL=(5, 0, 22), foreL=(5, 0, 18), legR=(-1.9, 0, 12), shinR=(-1.9, 0, 6), legL=(1.9, 0, 12), shinL=(1.9, 0, 6))
PARENT = dict(chest='hips', head='chest', armR='chest', armL='chest', foreR='armR', foreL='armL', legR='hips', legL='hips', shinR='legR', shinL='legL')
TIP = dict(hips=(0, 0, 18), chest=(0, 0, 24), head=(0, 0, 32), armR=(-5, 0, 18), foreR=(-5, 0, 12), armL=(5, 0, 18), foreL=(5, 0, 12), legR=(-1.9, 0, 6), shinR=(-1.9, 0, 0), legL=(1.9, 0, 6), shinL=(1.9, 0, 0))

# ---- game: x stays, y runs down from the neck, z runs to the back ----
C = Matrix(((1, 0, 0), (0, 0, -1), (0, 1, 0)))
def game(r):
    pos = lambda v: (v.x, 24 - v.z, v.y)
    q = lambda m: tuple((lambda k: (k.x, k.y, k.z, k.w))((C @ m @ C.transposed()).to_quaternion()))
    out = []
    parts = [('head', None, r['head'][1]), ('chest', 'hips', r['chest'][1] + r['chest'][0] @ V((0, 0, 6)))] + [(a + s, b + s, r[a + s][1]) for a, b in (('arm', 'fore'), ('leg', 'shin')) for s in 'RL']
    for up, low, at in parts:
        out += [*pos(at), *q(r[up][0]), *(q(r[up][0].transposed() @ r[low][0]) if low else (0, 0, 0, 1))]
    return out

def build():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene
    sc.render.fps = FPS
    arm = bpy.data.objects.new('Veyra rig', bpy.data.armatures.new('Veyra rig'))
    sc.collection.objects.link(arm)
    bpy.context.view_layer.objects.active = arm
    bpy.ops.object.mode_set(mode='EDIT')
    for n in REST:
        b = arm.data.edit_bones.new(n)
        b.head, b.tail = REST[n], TIP[n]
        b.roll = 0
        if n in PARENT: b.parent = arm.data.edit_bones[PARENT[n]]
    bpy.ops.object.mode_set(mode='OBJECT')
    arm.show_in_front = True
    colours = dict(skin=(.80, .56, .43), shirt=(.10, .62, .66), trousers=(.20, .20, .62), shoe=(.22, .22, .24), hair=(.16, .09, .05), white=(.95, .95, .95), eye=(.18, .16, .55))
    mats = {}
    for n, c in colours.items():
        mats[n] = m = bpy.data.materials.new(n)
        m.diffuse_color = (*c, 1)
    def box(name, x0, x1, y0, y1, z0, z1, bones, joint, paint):
        n, verts, faces, mat = 12 if joint else 1, [], [], []
        for i in range(n + 1):
            z = z0 + (z1 - z0) * i / n
            verts += [(x0, y0, z), (x1, y0, z), (x1, y1, z), (x0, y1, z)]
        faces.append((3, 2, 1, 0)); mat.append(paint(z0))
        for i in range(n):
            for k in range(4): faces.append((i*4+k, i*4+(k+1)%4, i*4+4+(k+1)%4, i*4+4+k)); mat.append(paint(z0 + (z1 - z0) * (i + .5) / n))
        faces.append((n*4, n*4+1, n*4+2, n*4+3)); mat.append(paint(z1))
        me = bpy.data.meshes.new(name); me.from_pydata(verts, [], faces)
        ob = bpy.data.objects.new(name, me); sc.collection.objects.link(ob)
        used = list(dict.fromkeys(mat))
        for u in used: me.materials.append(mats[u])
        for f, u in zip(me.polygons, mat): f.material_index = used.index(u)
        gs = [ob.vertex_groups.new(name=b) for b in bones]
        for i, v in enumerate(verts):
            k = 1 if not joint else max(0, min(1, (v[2] - joint + 2) / 4))
            gs[0].add([i], k, 'REPLACE')
            if joint: gs[1].add([i], 1 - k, 'REPLACE')
        mod = ob.modifiers.new('rig', 'ARMATURE'); mod.object = arm; mod.use_deform_preserve_volume = True
        ob.parent = arm
    box('body', -4, 4, -2, 2, 12, 24, ('chest', 'hips'), 18, lambda z: 'shirt')
    box('head', -4, 4, -4, 4, 24, 32, ('head',), 0, lambda z: 'skin')
    box('hair', -4.2, 4.2, -4.2, 4.2, 30, 32.3, ('head',), 0, lambda z: 'hair')
    box('hair back', -4.2, 4.2, 1, 4.2, 25, 30, ('head',), 0, lambda z: 'hair')
    for s in (-1, 1):
        box('eye', s*2-1, s*2+1, -4.1, -3.9, 27, 28, ('head',), 0, lambda z: 'white')
        box('pupil', s*1.5-.5, s*1.5+.5, -4.2, -4, 27, 28, ('head',), 0, lambda z: 'eye')
        n = 'L' if s > 0 else 'R'
        box('arm' + n, s*6-2, s*6+2, -2, 2, 12, 24, ('arm' + n, 'fore' + n), 18, lambda z: 'shirt' if z > 19.5 else 'skin')
        box('leg' + n, s*2-2, s*2+2, -2, 2, 0, 12, ('leg' + n, 'shin' + n), 6, lambda z: 'shoe' if z < 2 else 'trousers')
    return arm

def main():
    args = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    arm = build()
    arm.animation_data_create()
    folder = 'src/client/resources/assets/halcyon/emotes/'
    os.makedirs(folder, exist_ok=True)
    acts = {}
    for name, dance in EMOTES:
        frames = round(dance(0)['len'] * FPS)
        act = acts[name] = bpy.data.actions.new(name)
        act.use_fake_user = True
        arm.animation_data.action = act
        rows, last = [], {}
        for f in range(frames + 1):
            r = solve(dance((f % frames) / FPS))
            pose = {}
            for n, (R, at) in r.items():
                pose[n] = Matrix.Translation(at) @ R.to_4x4() @ Matrix.Translation(-V(REST[n])) @ arm.data.bones[n].matrix_local
            for n in REST:
                b, pb, up = arm.data.bones[n], arm.pose.bones[n], PARENT.get(n)
                m = b.convert_local_to_pose(pose[n], b.matrix_local, parent_matrix=pose[up] if up else Matrix(), parent_matrix_local=arm.data.bones[up].matrix_local if up else Matrix(), invert=True)
                loc, q, _ = m.decompose()
                if n in last and last[n].dot(q) < 0: q.negate()
                last[n] = q
                pb.rotation_mode = 'QUATERNION'
                pb.location, pb.rotation_quaternion = loc, q
                pb.keyframe_insert('location', frame=f + 1)
                pb.keyframe_insert('rotation_quaternion', frame=f + 1)
            if f < frames: rows.append([round(v * 1000) for v in game(r)])
        with open(folder + name + '.json', 'w', newline='\n') as o: json.dump({'fps': FPS, 'frames': rows}, o, separators=(',', ':'))
        worst = max(abs(rows[(i + 1) % frames][k] - 2 * rows[i][k] + rows[i - 1][k]) for i in range(frames) for k in range(0, 66, 11))
        seam = max(abs(rows[0][k] - rows[-1][k]) for k in range(66) if k % 11 < 3)
        print('EMOTE', name, frames, 'frames, exact' if abs(dance(0)['len'] * FPS - frames) < 1e-6 else 'frames, SLIPS', 'jerk', worst, 'seam', seam)
    arm.animation_data.action = acts['take_the_l']
    bpy.ops.wm.save_as_mainfile(filepath=os.path.abspath('tools/emotes.blend'), compress=True)
    if args[:1] == ['preview']:
        sc = bpy.context.scene
        cam = bpy.data.objects.new('cam', bpy.data.cameras.new('cam')); sc.collection.objects.link(cam); sc.camera = cam
        cam.data.type, cam.data.ortho_scale = 'ORTHO', 44
        cam.location = (-38, -90, 34)
        cam.rotation_euler = (V((0, 0, 16)) - cam.location).to_track_quat('-Z', 'Y').to_euler()
        me = bpy.data.meshes.new('floor'); me.from_pydata([(-20, -20, 0), (20, -20, 0), (20, 20, 0), (-20, 20, 0)], [], [(0, 1, 2, 3)]); fl = bpy.data.objects.new('floor', me); sc.collection.objects.link(fl)
        fm = bpy.data.materials.new('floor'); fm.diffuse_color = (.10, .10, .11, 1); me.materials.append(fm)
        sc.render.engine = 'BLENDER_WORKBENCH'
        sh = sc.display.shading; sh.light, sh.color_type, sh.show_shadows, sh.show_cavity = 'STUDIO', 'MATERIAL', True, True
        sc.render.resolution_x = sc.render.resolution_y = 230
        sc.render.image_settings.file_format = 'PNG'
        SHOW = dict(gg_ez=(.3, .95, 2.8, 4.3, 4.75, 6.2, 6.48, 7.08, 7.9), six_seven=(2, 8.6, 9.12, 9.32, 9.52, 9.74, 9.963, 11, 13.8), bad_dog=(.25, 1.1, 1.6, 3.5, 6.5, 6.78, 8.6, 10.2, 11.25), toilet=(1.5, 3.6, 17.8, 18.4, 19.2, 20.3, 22.8, 23.9, 26.6))
        for name, act in acts.items():
            if args[2:] and name not in args[2:]: continue
            arm.animation_data.action = act
            n = int(act.frame_range[1]) - 1
            span = min(n, dict(take_the_l=48, scuba=45, floss=64, twerk=200, griddy=348, dab=100, wave=72).get(name, n))
            for i in range(9):
                sc.frame_set(1 + round(span * i / 9) if name not in SHOW else 1 + round(60 * SHOW[name][i]))
                sc.render.filepath = os.path.abspath(f'{args[1]}/{name}_{i}.png')
                bpy.ops.render.render(write_still=True)
main()
