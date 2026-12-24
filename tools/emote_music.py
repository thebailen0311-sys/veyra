"""Original music for the emotes, on the same beats as tools/emotes.py. Every loop is a whole number of dances long and
is written on a ring, so it repeats without a seam. Run from the project root: python tools/emote_music.py"""
import os
import numpy as np
import soundfile
RATE = 44100
OUT = "src/client/resources/assets/halcyon/sounds/emote/"
rng = np.random.default_rng(7)
T = lambda s: np.arange(int(RATE * s)) / RATE
hz = lambda n: 440 * 2 ** ((n - 69) / 12)


def band(x, low, high):
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    return np.fft.irfft(np.fft.rfft(x) / (1 + (low / np.maximum(f, 1)) ** 4) / (1 + (f / high) ** 4), len(x))


def noise(s): return rng.standard_normal(len(T(s)))
def fade(x, s=.004):
    n = int(s * RATE)
    x[:n] *= np.linspace(0, 1, n); x[-n:] *= np.linspace(1, 0, n)
    return x


# ---- drums ----
def kick(s=.32, f=50, punch=5.0):
    t = T(s)
    return fade(np.tanh(2.2 * np.sin(2 * np.pi * (f * t + f * punch * .022 * (1 - np.exp(-t / .022)))) * np.exp(-t / .11)) + .25 * band(noise(s), 1500, 7000) * np.exp(-t / .003), .001)
def bass808(n, s, glide=0):
    t = T(s)
    f = hz(n) * 2 ** (glide / 12 * np.clip((t - s * .5) / .12, 0, 1))
    ph = 2 * np.pi * (np.cumsum(f) / RATE + hz(n) * .06 * (1 - np.exp(-t / .02)))
    return fade(np.tanh(1.9 * np.sin(ph)) * np.exp(-t / (s * .75)), .006)
def clap(s=.22):
    t = T(s)
    env = sum(np.where(t >= d, np.exp(-(t - d) / .006), 0) for d in (0, .010, .021)) + 1.0 * np.where(t >= .03, np.exp(-(t - .03) / .055), 0)
    return fade(band(noise(s), 900, 5200) * env, .001)
def snare(s=.2):
    t = T(s)
    return fade(.8 * band(noise(s), 1200, 8500) * np.exp(-t / .055) + .7 * np.sin(2 * np.pi * (185 * t + 1.6 * (1 - np.exp(-t / .015)))) * np.exp(-t / .05), .001)
def hat(s=.05, d=.014): return fade(band(noise(s), 6500, 15000) * np.exp(-T(s) / d), .0006)
def rim(s=.05): return fade(np.sin(2 * np.pi * 1650 * T(s)) * np.exp(-T(s) / .008) + .4 * band(noise(s), 2000, 8000) * np.exp(-T(s) / .004), .0006)
def bell(s=.25): t = T(s); return fade((np.sign(np.sin(2 * np.pi * 562 * t)) + np.sign(np.sin(2 * np.pi * 845 * t))) * .4 * np.exp(-t / .06), .001)
def crash(s=1.3): return fade(band(noise(s), 3500, 13000) * np.exp(-T(s) / .35), .002)
def shaker(s=.07): t = T(s); return fade(band(noise(s), 4500, 11000) * np.sin(np.pi * t / s) ** 2, .002)


# ---- instruments ----
def saw(ph): return 2 * (ph % 1) - 1
def brass(n, s, bright=1.0, bend=0):
    t = T(s)
    f = hz(n) * 2 ** (bend / 12 * np.exp(-t / .035)) * (1 + .004 * np.sin(2 * np.pi * 5.3 * t) * np.clip(t / .25, 0, 1))
    x = sum(saw(np.cumsum(f * d) / RATE + k) for k, d in enumerate((1, 1.004, .996))) / 3
    lo, hi = band(x, 60, 900), band(x, 60, 4200 * bright)
    m = np.exp(-t / .16) * .7 + .3
    return fade((lo * (1 - m) + hi * m) * np.clip(t / .015, 0, 1), .02)
def pluck(n, s, bright=.5):
    """A string: noise going round in a delay as long as the note."""
    size = int(round(RATE / hz(n)))
    line = band(noise(max(.05, size / RATE + .01)), 80, 9000 * bright + 1200)[:size]
    out = np.empty(int(RATE * s) // size * size + size)
    for i in range(0, len(out), size):
        out[i:i + size] = line
        line = .4985 * (line + np.roll(line, 1))
    x = out[:int(RATE * s)]
    return fade(x / (np.max(np.abs(x)) + 1e-9), .004)
def keys(n, s, decay=2.2):
    t = T(s); a = 2 * np.pi * hz(n) * t + .012 * np.sin(2 * np.pi * 4.1 * t)
    return fade((np.sin(a + 1.0 * np.exp(-t * decay * 2) * np.sin(a)) + .08 * np.exp(-t * 14) * np.sin(7 * a)) * np.exp(-t * decay), .005)
def flute(n, s):
    t = T(s); v = 1 + .005 * np.sin(2 * np.pi * 5.5 * t) * np.clip(t / .2, 0, 1); a = 2 * np.pi * np.cumsum(hz(n) * v) / RATE
    return fade((np.sin(a) + .22 * np.sin(2 * a) + .07 * np.sin(3 * a) + .10 * band(noise(s), 1500, 5000)) * np.clip(t / .03, 0, 1), .03)
def whistle(n, s, up=0):
    t = T(s); f = hz(n) * 2 ** (-up / 12 * np.exp(-t / .04)) * (1 + .006 * np.sin(2 * np.pi * 6 * t))
    return fade(np.sin(2 * np.pi * np.cumsum(f) / RATE) + .04 * band(noise(s), 1500, 6000), .015)
def funk(n, s, wah=1.0):
    """A bass with a filter that opens on every note."""
    t = T(s); f = hz(n); out = np.zeros(len(t))
    for h in range(1, 24):
        if f * h > 5000: break
        out += np.sin(2 * np.pi * f * h * t) / h * np.exp(-np.maximum(0, h * f / (260 + 1700 * wah * np.exp(-t / .07)) - 1) * 1.6)
    return fade(np.tanh(1.4 * out) * np.exp(-t / (s * .8)), .006)
def stab(ns, s): return sum(brass(n, s, .8) for n in ns) / len(ns)


class Song:
    def __init__(self, beat, beats, swing=0):
        self.beat, self.size, self.swing = beat, int(round(RATE * beat * beats)), swing
        self.beats, self.dry, self.wet = beats, np.zeros(int(round(RATE * beat * beats))), np.zeros(int(round(RATE * beat * beats)))

    def put(self, b, gain, x, room=0.0):
        """b in beats; every second sixteenth or eighth comes a little late when it swings."""
        b += self.swing * (abs(b * 2 % 1) > 1e-6 and self.swing > 0) * .5
        i = (np.arange(len(x)) + int(round(b * self.beat * RATE))) % self.size
        np.add.at(self.dry, i, x * gain)
        if room: np.add.at(self.wet, i, x * gain * room)

    def save(self, name, loud=.17):
        # The room is made on the ring too, so its tail runs into the start.
        n = min(self.size, int(RATE * .9))
        ir = np.zeros(self.size); ir[:n] = rng.standard_normal(n) * np.exp(-np.arange(n) / RATE / .16)
        ir[:int(.012 * RATE)] = 0
        ir = np.fft.rfft(ir / np.sqrt(np.sum(ir ** 2)))
        x = self.dry + np.fft.irfft(np.fft.rfft(self.wet) * ir, self.size)
        x = band(x, 32, 15000)
        x *= loud / np.sqrt(np.mean(x ** 2))
        x = np.tanh(x * 1.25) / 1.25
        x *= min(1, .89 / np.max(np.abs(x)))
        os.makedirs(OUT, exist_ok=True)
        # In small pieces: the encoder runs out of stack on a whole song.
        with soundfile.SoundFile(OUT + name + ".ogg", "w", RATE, 1, format="OGG", subtype="VORBIS") as o:
            for i in range(0, len(x), 4096): o.write(x[i:i + 4096])
        print(f"{name:11} {self.size / RATE:6.3f} s  {60 / self.beat:5.1f} bpm  peak {np.max(np.abs(x)):.2f}  rms {np.sqrt(np.mean(x ** 2)):.2f}  seam {abs(x[0] - x[-1]):.3f}  {os.path.getsize(OUT + name + '.ogg') // 1024} KB")


def take_the_l():
    """A clown's march: tuba, claps and a trombone that laughs at you."""
    s = Song(.4, 32)
    for bar, root in enumerate((43, 43, 48, 43, 43, 45, 38, 43)):
        b = bar * 4
        for k in range(4):
            s.put(b + k, .55, brass(root - (0, 5, 0, 5)[k], .22, .35), .1)
            s.put(b + k + .5, .16, stab({43: (59, 62, 67), 48: (60, 64, 67), 45: (60, 64, 69), 38: (57, 60, 66)}[root], .11), .2)
            s.put(b + k, .55 if k % 2 == 0 else .3, kick(.25))
            s.put(b + k + .5, .10, hat())
        s.put(b + 1, .42, clap(), .2); s.put(b + 3, .42, clap(), .2)
    tune = [(0, .45, 74), (.5, .45, 71), (1, .45, 74), (1.5, .45, 71), (2, .9, 67), (4, .3, 74), (4.5, .3, 76), (5, .3, 74), (5.5, .3, 71), (6, 1.3, 67),
            (8, .45, 76), (8.5, .45, 72), (9, .45, 76), (9.5, .45, 72), (10, .9, 67), (12, .3, 71), (12.5, .3, 72), (13, .3, 73), (13.5, .3, 74), (14, .9, 79)]
    for b, d, n in tune:
        s.put(b, .38, brass(n - 12, d * .4 + .06, .7, -2), .25); s.put(b, .13, flute(n, d * .4), .3)
    for k, n in enumerate((62, 61, 60)): s.put(16 + k, .42, brass(n, .34, .6, 1.5), .3)     # wah, wah, wah
    s.put(19, .46, brass(59, .75, .6, 1.5), .35)
    for b, d, n in tune[:10]:
        if b < 7: s.put(20 + b, .36, brass(n - 12 + (2 if b < 4 else 0), d * .4 + .06, .7, -2), .25)
    for k, n in enumerate((66, 69, 72, 74)): s.put(28 + k * .5, .34, brass(n - 12, .16, .8), .25)
    s.put(30, .40, stab((59, 62, 67, 71), .4), .3); s.put(0, .10, crash())
    s.save("take_the_l")


def griddy():
    """Slow, heavy hip hop with brass; the last two beats of eight clear out for the glasses."""
    s = Song(.75, 16)
    for half in (0, 8):
        for b, d, n, g in ((0, .9, 29, 0), (1.5, .4, 29, 0), (2.5, 1.2, 32, 0), (4, .9, 27, 0), (5.5, .5, 27, 5), (6, 1.2, 24, 0)):
            s.put(half + b, .62, bass808(n + 12, d * .75 + .1, g))
            s.put(half + b, .55, kick())
        for b in (1, 3, 5, 7): s.put(half + b, .55, clap(), .2); s.put(half + b, .22, snare(), .2)
        for k in range(28):
            if half + k / 4 < 14 or k % 2 == 0: s.put(half + k / 4, .15 if k % 4 == 2 else .09, hat())
        for k in range(6): s.put(half + 3.5 + k / 12, .06 + .012 * k, hat(.03, .008))
        for b, ns, d in ((0, (65, 68, 72), .3), (.75, (65, 68, 72), .12), (2.5, (63, 68, 72), .35), (4, (63, 67, 70), .3), (4.75, (63, 67, 70), .12)):
            s.put(half + b, .42, stab(ns, d), .3); s.put(half + b, .22, stab([n - 12 for n in ns], d), .2)
        for b, n, d in ((1.25, 84, .16), (1.5, 82, .16), (1.75, 80, .3), (5.25, 82, .16), (5.5, 80, .16), (5.75, 79, .3)): s.put(half + b, .11, flute(n, d), .5)
        # glasses on: a run up and a shine
        for k, n in enumerate((72, 75, 80, 84, 87, 92)): s.put(half + 6.5 + k / 12, .13, keys(n, .9, 3), .7)
        s.put(half + 7, .10, keys(96, 1.2, 2.5), .8)
    s.put(0, .11, crash(), .2)
    s.save("griddy")


def twerk():
    """Bounce: 808, claps that answer each other, one cheeky bell line. From beat five of every eight it gets heavy."""
    s = Song(.6, 16)
    for h in (0, 8):
        for b in (0, .75, 1.5, 2, 2.75, 3.5, 4, 5, 6, 7): s.put(h + b, .60, kick())
        for b, n in ((0, 33), (.75, 33), (1.5, 36), (2, 33), (2.75, 33), (3.5, 31)): s.put(h + b, .50, bass808(n + 12, .36))
        for b, n in ((4, 29), (5, 29), (6, 31), (7, 32)): s.put(h + b, .68, bass808(n + 12, .62))
        for b in (1, 2.25, 3, 3.75, 5, 5.5, 7, 7.25, 7.5): s.put(h + b, .46, clap(), .15)
        for k in range(32): s.put(h + k / 4, .13 if k % 4 == 2 else .07, hat())
        for b, n in ((0, 81), (.5, 84), (1, 81), (1.25, 79), (1.75, 76), (2, 81), (2.5, 84), (3, 88), (3.5, 86)): s.put(h + b, .20, keys(n, .4, 7), .35)
        for b in (4.5, 5.5, 6.5, 7.5): s.put(h + b, .09, bell(), .2)
        for b, n in ((4, 57), (6, 59)): s.put(h + b, .22, stab((n, n + 3, n + 7), .22), .3)
    s.save("twerk")


def scuba():
    """Rubber bass, wood blocks and a plucked line; a wet wobble on every fourth beat."""
    s = Song(.375, 32)
    line = [(0, 45), (.5, 45), (1.5, 48), (2, 50), (3, 45), (3.5, 43)]
    for bar in range(8):
        b, up = bar * 4, (0, 0, 5, 0, 0, 0, 7, 3)[bar]
        for x, n in line: s.put(b + x, .50, funk(n + up - 12, .24, 1.2), .05); s.put(b + x, .16, funk(n + up, .2, 1.6), .1)
        for x in (0, 1.5, 2.5): s.put(b + x, .55, kick(.25))
        s.put(b + 1, .40, snare(), .15); s.put(b + 3, .40, snare(), .15)
        for k in range(8): s.put(b + k / 2, .10, shaker())
        for x in (.75, 1.25, 2.75, 3.25): s.put(b + x, .13, rim(), .3)
        t = T(.34); f = 300 + 900 * (.5 + .5 * np.sin(2 * np.pi * 5 * t)) * np.exp(-t / .3)
        s.put(b + 3.5, .11, fade(np.sin(2 * np.pi * np.cumsum(f) / RATE) * np.exp(-t / .16)), .5)
        if bar % 2 == 0:
            for x, n in ((0, 69), (.5, 72), (1, 74), (1.75, 72), (2.5, 69), (4, 67), (4.5, 69), (5.5, 64)): s.put(b + x, .24, pluck(n + up, .3, .7), .35)
    s.save("scuba")


def floss():
    """Bright funk: clap on two and four, guitar scratches, a whistled hook."""
    s = Song(8 / 15, 32)
    for bar in range(8):
        b, root = bar * 4, (40, 40, 45, 40, 40, 40, 47, 45)[bar]
        for x, n in ((0, 0), (.75, 0), (1, 12), (1.5, 10), (2, 0), (2.5, 7), (3, 10), (3.5, 12)): s.put(b + x, .46, funk(root + n - 12, .22, 1.4), .04)
        for x in (0, 1, 2, 3): s.put(b + x, .55, kick(.25))
        s.put(b + 1, .46, clap(), .2); s.put(b + 3, .46, clap(), .2)
        for k in range(4): s.put(b + k + .5, .16, hat(.09, .03)); s.put(b + k + .25, .07, hat()); s.put(b + k + .75, .07, hat())
        for x in (.5, .75, 1.5, 2.5, 2.75, 3.5):
            for n in (62, 66, 69): s.put(b + x, .10, pluck(root - 40 + n, .09, 1.0), .15)
    for h in (0, 16):
        for x, d, n in ((0, .3, 88), (.5, .3, 91), (1, .6, 93), (2.5, .3, 91), (3, .6, 88), (4.5, .3, 86), (5, .3, 88), (5.5, 1.1, 83), (8, .3, 93), (8.5, .3, 95), (9, .6, 98), (10.5, .3, 95), (11, .6, 93), (12.5, .3, 91), (13, .3, 88), (13.5, 1.1, 91 if h == 0 else 88)):
            s.put(h + x, .16, whistle(n - 12, d * .53, 2), .4)
    s.save("floss")


def dab():
    """Trap. The dab lands on every second beat, and so does everything loud."""
    s = Song(.75, 16)
    for bar in range(4):
        b, root = bar * 4, (26, 26, 29, 24)[bar]
        for h in (0, 2):
            t = T(.55)                                                       # breath in ...
            s.put(b + h + 1 - .55 / .75, .16, fade(band(noise(.55), 1200, 9000) * (t / .55) ** 3, .002))
            s.put(b + h + 1, .75, kick(.4, 46, 7)); s.put(b + h + 1, .70, bass808(root + 12, .9, 0))
            s.put(b + h + 1, .50, clap(), .3); s.put(b + h + 1, .38, stab((root + 36, root + 43, root + 48, root + 51), .32), .45); s.put(b + h + 1, .09, crash(), .2)
            s.put(b + h, .40, kick()); s.put(b + h + 1.75, .32, kick())
        for k in range(16):
            s.put(b + k / 4, .13 if k % 4 == 2 else .08, hat())
            if k in (6, 14): s.put(b + k / 4 + .125, .07, hat())
        for k in range(6): s.put(b + 3.5 + k / 12, .05 + .012 * k, hat(.03, .008))
        for x, n in ((0, 62), (.5, 65), (1.75, 64), (2, 62), (2.5, 57), (3.25, 60), (3.5, 61)): s.put(b + x, .19, keys(n + 12 + (0, 0, 3, -2)[bar], .8, 3.2), .55)
    s.save("dab")


def hello():
    """Ukulele, finger snaps and a whistle: good morning."""
    s = Song(.6, 32)
    chords = [(60, 64, 67, 72), (59, 62, 67, 74), (57, 60, 64, 72), (57, 60, 65, 69)] * 2
    for bar, c in enumerate(chords):
        b = bar * 4
        for x, g, up in ((0, 1, 0), (1, .8, 0), (1.5, .55, 1), (2.5, .6, 1), (3, .8, 0), (3.5, .55, 1)):
            for k, n in enumerate(c[::-1] if up else c): s.put(b + x + k * .018, .22 * g, pluck(n, .55, .55), .2)
        s.put(b, .38, funk(c[0] - 24 if c[0] > 58 else c[0] - 12, .5, .3)); s.put(b + 2, .32, funk(c[0] - 12, .4, .3))
        s.put(b + 1, .22, rim(), .5); s.put(b + 3, .22, rim(), .5); s.put(b + 1, .10, clap(), .5); s.put(b + 3, .10, clap(), .5)
        s.put(b, .30, kick(.2, 55, 3)); s.put(b + 2, .26, kick(.2, 55, 3))
        for k in range(8): s.put(b + k / 2, .06, shaker())
    for x, d, n in ((0, .8, 79), (1, .4, 76), (1.5, .4, 79), (2, 1.6, 84), (4, .8, 83), (5, .4, 79), (5.5, .4, 74), (6, 1.6, 79), (8, .8, 76), (9, .4, 72), (9.5, .4, 76), (10, 1.6, 81), (12, .8, 81), (13, .4, 79), (13.5, .4, 77), (14, 1.6, 74),
                    (16, .8, 79), (17, .4, 76), (17.5, .4, 79), (18, 1.6, 84), (20, .8, 86), (21, .4, 83), (21.5, .4, 79), (22, 1.6, 83), (24, .8, 84), (25, .4, 83), (25.5, .4, 81), (26, 1.6, 76), (28, .8, 77), (29, .4, 79), (29.5, .4, 81), (30, 1.4, 79)):
        s.put(x, .15, whistle(n, d * .56, 1), .4)
    s.save("wave")


def sit():
    """Lo-fi: soft keys, a lazy drum, dust."""
    s = Song(.6, 32, .12)
    chords = [(41, 57, 60, 64, 67), (43, 59, 62, 64, 69), (40, 55, 59, 62, 66), (45, 55, 60, 64, 71)]
    for bar in range(8):
        b, c = bar * 4, chords[bar % 4]
        s.put(b, .34, bass808(c[0], 1.1)); s.put(b + 2.5, .24, bass808(c[0], .6))
        for k, n in enumerate(c[1:]): s.put(b + .03 * k, .20, keys(n, 2.3, 1.1), .5); s.put(b + 2.5 + .02 * k, .11, keys(n, 1.2, 2.0), .5)
        s.put(b, .38, kick(.25, 48, 3)); s.put(b + 2.5, .30, kick(.25, 48, 3))
        s.put(b + 1, .22, band(snare(), 200, 4200), .3); s.put(b + 3, .22, band(snare(), 200, 4200), .3)
        for k in range(8): s.put(b + k / 2, .045 if k % 2 else .065, hat())
    for x, n in ((1.5, 76), (2, 79), (3, 76), (5.5, 74), (6, 76), (7, 71), (9.5, 74), (10, 78), (11.5, 74), (13, 72), (14, 71), (17.5, 76), (18, 81), (19, 79), (21, 76), (22, 74), (23, 71), (25.5, 69), (26, 71), (27, 74), (29, 76), (30, 72)):
        s.put(x, .16, keys(n, 1.3, 1.9), .6)
    dust = np.zeros(s.size)
    for _ in range(60):
        i = rng.integers(0, s.size - 100); dust[i:i + 60] += rng.uniform(-.05, .05) * np.exp(-np.arange(60) / 12)
    s.dry = band(s.dry, 30, 3800) + dust + band(rng.standard_normal(s.size), 300, 3000) * .004
    s.save("sit", .13)


def six_seven():
    """Fourteen seconds: a sparse groove, two bells where the numbers pop up, then a heavy half. No voice."""
    s = Song(.4375, 32)
    at = lambda x: x / .4375
    for b in range(20):
        s.put(b, .30, kick(.25, 48, 3) if b % 4 == 0 else hat(), .1)
        if b % 4 == 2: s.put(b, .24, clap(), .4)
        s.put(b + .5, .06, hat())
        if b % 2 == 0: s.put(b, .16, pluck((50, 50, 53, 48)[b // 2 % 4], .8, .4), .5)
    s.put(at(8.93), .34, keys(74, .5, 5), .5); s.put(at(9.36), .34, keys(81, .5, 5), .5)
    s.put(at(9.57), .62, bass808(26, 1.5, -2)); s.put(at(9.57), .30, crash(), .3)
    for i in range(9):
        x = at(9.52 + .443 * i)
        s.put(x, .34, kick(.25, 48, 4)); s.put(x + .5, .08, hat()); s.put(x, .16, keys((74, 81)[i % 2], .35, 6), .5)
        if i % 2: s.put(x, .26, clap(), .4)
        if i in (3, 5, 7): s.put(x, .42, bass808((26, 29, 24)[i // 2 - 1], .8))
    s.save("six_seven")


def bark(s=.26, f=300):
    """A made-up dog: a rough throat that falls in pitch."""
    t = T(s); p = np.cumsum(f * (.75 + .6 * np.exp(-t / .05))) / RATE
    return fade(np.tanh(2.5 * band(saw(p) + .5 * noise(s), 350, 2600)) * np.sin(np.pi * np.clip(t / s, 0, 1)) ** .6, .004)


def bad_dog():
    """A sly bass and drums under the dog's speech (emotes.py); all is still while it stares."""
    s = Song(.3875, 32)
    for b in range(0, 32, 2):
        if b in (8, 10): continue
        s.put(b, .34, funk((38, 38, 41, 36)[b // 4 % 4], .5, .8)); s.put(b + 1.5, .2, funk(45, .2, .6))
        s.put(b, .3, kick(.22, 50, 3)); s.put(b + 1, .2, clap(), .3); s.put(b + .5, .06, hat()); s.put(b + 1.5, .06, hat())
    talk = ((.05, 300), (.28, 340), (.45, 310), (1.05, 280), (1.45, 350), (1.65, 310), (1.85, 300), (2.22, 290), (2.38, 360), (4.2, 260), (4.5, 330), (4.8, 360), (5.55, 380), (6.08, 290), (6.28, 350), (6.78, 370), (7.0, 300), (7.48, 310), (7.65, 330),
        (8.42, 280), (8.73, 320), (8.95, 300), (9.82, 350), (10.05, 300), (10.55, 280), (10.92, 310), (11.2, 270), (11.76, 320), (12.02, 280))
    for at, f in talk: s.put(at / .3875, .3, bark(.2, f), .3)
    s.save("bad_dog")


def gg_ez():
    """Nine seconds of toy piano and bells; four notes at the end for the four letters."""
    s = Song(9 / 19, 19)
    at = lambda x: x * 19 / 9
    tune = (76, 79, 84, 83, 79, 76, 74, 79, 81, 84, 88, 86)
    for b in range(12):
        s.put(b, .30, keys(tune[b], .5, 5), .5); s.put(b + .5, .14, keys(tune[b] + 12, .25, 9), .5)
        s.put(b, .26, pluck((48, 53, 45, 55)[b // 3 % 4], .6, .4), .3)
        if b % 2 == 0: s.put(b, .26, kick(.2, 55, 3))
        else: s.put(b, .2, clap(), .3)
        s.put(b + .5, .05, shaker())
    for x, n in ((6.18, 79), (6.45, 79), (6.66, 84), (7.13, 88)):
        s.put(at(x), .36, keys(n, .8, 3.5), .6); s.put(at(x), .16, keys(n + 12, .5, 6), .6); s.put(at(x), .2, clap(), .3)
    s.put(at(7.13), .3, stab((60, 64, 67), .7), .4); s.put(at(7.13), .3, kick(.25, 55, 3))
    for i in range(6): s.put(at(7.6 + i * .07), .08, keys(88 + i * 2, .3, 9), .8)
    s.save("gg_ez")


def swoosh(s, low, high): return band(noise(s), low, high)
def toilet_after():
    """From the moment they get up (17.45 s): hop, handle, a flush that chokes, again, a rumble, and back it comes. 28 s in all, silent before."""
    out = np.zeros(int(RATE * 28))
    def put(at, gain, x):
        i = int(at * RATE); n = min(len(x), len(out) - i); out[i:i + n] += gain * x[:n]
    def drop(f=300, s=.12): t = T(s); return fade(np.sin(2 * np.pi * np.cumsum(f * (1 + 1.6 * t / s)) / RATE) * np.exp(-t / (s * .4)), .003)
    put(17.6, .35, whistle(72, .28, 14)); put(17.98, .4, kick(.2, 60, 3))
    for at, long in ((19.2, 1.6), (21.0, 1.2)):
        put(at, .5, rim()); put(at + .05, .35, snare(.12))
        t = T(long); put(at + .1, .55, fade(swoosh(long, 250, 3800) * np.clip(t / .15, 0, 1) * (1 - t / long) ** .6 * (.75 + .25 * np.sin(2 * np.pi * (9 - 3 * t / long) * t)), .02))
        for i in range(7): put(at + long * .75 + i * .13 + rng.uniform(0, .05), .5, drop(rng.uniform(110, 260), rng.uniform(.09, .17)))
    t = T(1.4); put(22.1, .8, fade(band(noise(1.4), 30, 160) * (t / 1.4) ** 2 * 3 + .5 * np.sin(2 * np.pi * (38 + 16 * t) * t) * (t / 1.4), .02))
    put(23.4, 1.0, kick(.5, 42, 6)); put(23.4, .5, crash(1.2))
    t = T(1.9); put(23.4, .95, fade(swoosh(1.9, 90, 2200) * np.exp(-t / 1.1) * (.7 + .3 * np.sin(2 * np.pi * 17 * t)) * 1.3, .01))
    for i in range(46):
        x = rng.uniform(.03, .09)
        put(23.8 + 2.6 * rng.beta(2, 3), rng.uniform(.15, .5), fade(swoosh(x, 200, rng.uniform(900, 2600)) * np.exp(-T(x) / (x * .35)), .001))
    for i, n in enumerate((60, 59, 58, 53)): put(25.9 + i * .38, .22, brass(n, .75 if i == 3 else .34, .5))
    return np.tanh(out * 1.1) / 1.1


def toilet():
    """The jar's own: grumbles, squeaks and plops of a made-up belly until they get up."""
    out = toilet_after()
    def put(at, gain, x):
        i = int(at * RATE); n = min(len(x), len(out) - i); out[i:i + n] += gain * x[:n]
    at = .8
    while at < 16.6:
        s = rng.uniform(.25, 1.1); t = T(s); f = rng.uniform(55, 130)
        ph = np.cumsum(f * (1 + .5 * np.sin(2 * np.pi * rng.uniform(1, 3) * t) * rng.uniform(.2, 1))) / RATE
        put(at, .5, fade(band(np.sign(np.sin(2 * np.pi * ph)) * (.6 + .4 * np.sin(2 * np.pi * 23 * t)) + .3 * noise(s), 70, 1100) * np.sin(np.pi * t / s) ** .5, .01))
        if rng.uniform() < .6: put(at + s + .1, .5, fade(np.sin(2 * np.pi * 420 * T(.1) * (1 + 4 * T(.1))) * np.exp(-T(.1) / .03), .003))
        at += s + rng.uniform(.35, 1.0)
    write("toilet", out)


def write(name, x, where=OUT):
    x = x * min(1, .89 / np.max(np.abs(x)))
    with soundfile.SoundFile(where + name + ".ogg", "w", RATE, 1, format="OGG", subtype="VORBIS") as o:
        for i in range(0, len(x), 4096): o.write(x[i:i + 4096])


for song in (take_the_l, griddy, twerk, scuba, floss, dab, hello, sit, six_seven, bad_dog, toilet, gg_ez): song()
