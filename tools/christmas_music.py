"""Christmas music for the launcher, played by a music box. All four tunes are old enough to be in the public domain; the arrangement is made here.
python tools/christmas_music.py"""
import shutil, subprocess, numpy as np
R = 44100; rng = np.random.default_rng(24)
hz = lambda m: 440 * 2 ** ((m - 69) / 12)
N = dict(C=0, D=2, E=4, F=5, G=7, A=9, B=11)
def pitch(s): return 12 * (int(s[-1]) + 1) + N[s[0]] + (1 if "#" in s else 0)
def tune(s): return [(None if p.split(":")[0] == "R" else pitch(p.split(":")[0]), float(p.split(":")[1])) for p in s.split()]
CH = dict(C=(48, 55, 60, 64), F=(41, 57, 60, 65), G=(43, 55, 59, 62), D=(38, 57, 60, 66), A=(45, 57, 60, 64), E=(40, 56, 59, 64))
J1 = "E5:1 E5:1 E5:2 E5:1 E5:1 E5:2 E5:1 G5:1 C5:1.5 D5:.5 E5:4 F5:1 F5:1 F5:1.5 F5:.5 F5:1 E5:1 E5:1 E5:.5 E5:.5 "
D1 = "G5:1.5 F5:.5 E5:1 D5:1 C5:1 D5:1 E5:1 C5:1 D5:.5 E5:.5 F5:.5 D5:.5 E5:1.5 D5:.5 C5:1 B4:1 C5:2 "
W1 = "C5:1 C5:.5 D5:.5 C5:.5 B4:.5 A4:1 A4:1 A4:1 D5:1 D5:.5 E5:.5 D5:.5 C5:.5 B4:1 G4:1 G4:1 E5:1 E5:.5 F5:.5 E5:.5 D5:.5 C5:1 A4:1 G4:.5 G4:.5 A4:1 D5:1 B4:1 "
S1 = "G4:1.5 A4:.5 G4:1 E4:3 "; S2 = "A4:2 A4:1 C5:1.5 B4:.5 A4:1 "
SONGS = [  # melody, chords per bar, beats per bar, seconds per beat
    (J1 + "E5:1 D5:1 D5:1 E5:1 D5:2 G5:2 " + J1 + "G5:1 G5:1 F5:1 D5:1 C5:4", "CCCCFCDGCCCCFCGC", 4, .47),
    (D1 * 2 + "D5:1.5 E5:.5 F5:1 D5:1 E5:1.5 F5:.5 G5:1 D5:1 E5:.5 F#5:.5 G5:1 A5:.5 B5:.5 C6:1 B5:1 A5:1 G5:2 G5:1.5 F5:.5 E5:1 D5:1 C5:1 D5:1 E5:1 C5:1 A5:.5 A5:.5 A5:.5 A5:.5 G5:1.5 F5:.5 E5:1 D5:1 C5:2", "CCGCCCGCGCCGCCFC", 4, .47),
    (W1 + "C5:2 G4:1 " + W1 + "C5:3", "CFDGEAFC" * 2, 3, .46),
    (S1 * 2 + "D5:2 D5:1 B4:3 C5:2 C5:1 G4:3 " + (S2 + S1) * 2 + "D5:2 D5:1 F5:1.5 D5:.5 B4:1 C5:3 E5:3 C5:1 G4:1 E4:1 G4:1.5 F4:.5 D4:1 C4:3 R:3", "CCCCGGCC" "FFCC" "FFCC" "GGCC" "CGCC", 3, .62)]
total = sum(len(c) * b * s for _, c, b, s in SONGS) + .6 * len(SONGS)
out = np.zeros((int(total * R), 2))
def put(at, s, gain, pan=.5):
    i = (int(at * R) + np.arange(len(s))) % len(out)
    out[i, 0] += s * gain * np.cos(pan * np.pi / 2); out[i, 1] += s * gain * np.sin(pan * np.pi / 2)
def box(f, d=2.4):
    t = np.arange(int(d * R)) / R
    s = sum(a * np.sin(2 * np.pi * f * k * t) * np.exp(-t * q) for k, a, q in ((1, 1, 2.2), (2, .28, 3.4), (3.01, .16, 6), (5.4, .09, 14), (8.9, .05, 28)))
    return s * np.minimum(1, t / .002) * np.minimum(1, (d - t) / .1)
def pad(f, d):
    t = np.arange(int(d * R)) / R
    s = np.sin(2 * np.pi * f * t) + .35 * np.sin(4 * np.pi * f * t + .4 * np.sin(2 * np.pi * 4.6 * t)) + .5 * np.sin(2 * np.pi * f * 1.003 * t)
    return s * np.minimum(1, t / .09) * np.exp(-t * .9) * np.minimum(1, (d - t) / .2)
def bells():
    n = int(.16 * R); t = np.arange(n) / R; f = np.fft.rfftfreq(n, 1 / R); s = np.fft.irfft(np.fft.rfft(rng.standard_normal(n)) * np.exp(-((f - 7800) / 1500) ** 2), n)
    s = s / np.abs(s).max() + .35 * sum(np.sin(2 * np.pi * k * t + k) for k in (5210, 6330, 7480)) / 3
    return s * np.exp(-t * 30) * np.minimum(1, t / .004)
at = 0
for melody, chords, per, beat in SONGS:
    slow = beat > .5
    t = at
    for m, d in tune(melody):
        if m:
            put(t + rng.uniform(0, .008), box(hz(m + 12)), .30, .58); put(t + .004, box(hz(m)), .15, .42)
            if d >= 2 and not slow: put(t + beat, box(hz(m + 24), 1.2), .05, .75)
        t += d * beat
    for b, c in enumerate(chords):
        n = CH[c]; s = at + b * per * beat
        put(s, pad(hz(n[0] if n[0] > 40 else n[0] + 12), per * beat + .3), .16)
        for k, v in enumerate(n[1:]):
            put(s + .02 * k, pad(hz(v), per * beat + .3), .055, .3 + .2 * k)
            if slow or per == 3: put(s + (k + (0 if slow else .02)) * beat, box(hz(v), 1.4), .05, .25 + .25 * k)
        if not slow:
            for q in range(per * 2): put(s + q * beat / 2, bells(), (.075 if q % 2 == 0 else .035), .7)
    at += len(chords) * per * beat + .6
n = int(1.8 * R); t = np.arange(n) / R
for ch in range(2):
    ir = rng.standard_normal(n) * np.exp(-t * 3.4); f = np.fft.rfftfreq(len(out), 1 / R)
    wet = np.fft.irfft(np.fft.rfft(out[:, ch]) * np.fft.rfft(ir, len(out)) / (1 + (f / 4200) ** 2), len(out))
    out[:, ch] += wet * .22 * out[:, ch].std() / wet.std() * 2
out = np.tanh(out / np.abs(out).max() * 1.5) * .8
exe = shutil.which("ffmpeg")
subprocess.run([exe, "-y", "-v", "error", "-f", "s16le", "-ar", str(R), "-ac", "2", "-i", "-", "-c:a", "libmp3lame", "-b:a", "128k", "launcher/sounds/christmas.mp3"], input=(out * 32767).astype("<i2").tobytes(), check=True)
print("seconds", round(total, 1), "bars ok", [(sum(d for _, d in tune(m)), len(c) * b) for m, c, b, _ in SONGS])
