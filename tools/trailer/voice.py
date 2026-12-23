"""Speaks the script into build/film/voice. Fish Audio when FISH_API_KEY is set, otherwise Windows' own voice as a stand-in for timing."""
import json, os, pathlib, re, subprocess, sys, urllib.error, urllib.request
sys.path.insert(0, str(pathlib.Path(__file__).parent))
from script import SHOTS
out = pathlib.Path("build/film/voice"); out.mkdir(parents=True, exist_ok=True)
key = os.environ.get("FISH_API_KEY")
if not key and os.name == "nt":
    import winreg
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, "Environment") as k: key = winreg.QueryValueEx(k, "FISH_API_KEY")[0]
    except OSError: pass
# Marlow, chosen for this trailer.
voice = os.environ.get("FISH_VOICE", "49d900979191475ca6439ef1621e5f63")
for name, *_, line, _bars in SHOTS:
    if not line: continue
    raw = out / (name + ".raw.wav")
    if key:
        body = {"text": line, "format": "wav", "sample_rate": 44100, "normalize": True}
        if voice: body["reference_id"] = voice
        ask = urllib.request.Request("https://api.fish.audio/v1/tts", json.dumps(body).encode(), {"Authorization": "Bearer " + key.strip(), "Content-Type": "application/json", "model": os.environ.get("FISH_MODEL", "s3-pro-free")})
        try: raw.write_bytes(urllib.request.urlopen(ask, timeout=120).read())
        except urllib.error.HTTPError as e: sys.exit(f"Fish Audio said {e.code}: {e.read()[:300]!r}")
    else:
        say = "Add-Type -AssemblyName System.Speech; $s=New-Object System.Speech.Synthesis.SpeechSynthesizer; $s.SelectVoiceByHints('Female'); $s.Rate=1; $s.SetOutputToWaveFile($env:OUT); $s.Speak($env:LINE); $s.Dispose()"
        subprocess.run(["powershell", "-NoProfile", "-Command", say], env={**os.environ, "OUT": str(raw.resolve()), "LINE": re.sub(r"\[[^]]*\] ?", "", line)}, check=True)
    trim = "silenceremove=start_periods=1:start_threshold=-45dB"
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", raw, "-af", f"{trim},areverse,{trim},areverse,highpass=f=75,acompressor=threshold=-20dB:ratio=3:attack=5:release=80,loudnorm=I=-15:TP=-1.5,aresample=48000", "-ac", "1", out / (name + ".wav")], check=True)
print("fish audio" if key else "stand-in voice (no key set)")
