# Cuts the advert from the scenes of the film test (build/film) and the frames of tools/mark.py (build/film/mark).
import os, subprocess
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__))).replace("\\", "/")
os.chdir(R + "/build/film")
FONT = "../../src/client/resources/assets/halcyon/font/inter-medium.ttf"
# file, start, length, caption
CUTS = [
    ("mark:0", 0, 3.0, ""),
    ("wear0.mp4", 0.6, 2.4, "Capes, halos and auras"), ("wear1.mp4", 0.6, 2.2, "Capes, halos and auras"), ("wear2.mp4", 0.6, 2.4, "Wings"),
    ("u_menu.mp4", 0.6, 6.4, "One menu, twelve themes"),
    ("sky0.mp4", 0.5, 2.6, "Living skies"), ("sky1.mp4", 0.5, 2.0, "Living skies"), ("sky2.mp4", 0.5, 2.4, "Living skies"),
    ("hand0.mp4", 0.3, 1.9, "Liquid metal"), ("hand1.mp4", 0, 0.7, "Plasma"), ("hand2.mp4", 0.1, 1.8, "Crystal"),
    ("u_duel.mp4", 0.0, 12.2, "Practice bots that fight back"),
    ("mark:100", 0, 4.0, "Minecraft 1.21.11 to 26.3"),
]
sh = lambda *a: subprocess.run(["ffmpeg", "-y", "-loglevel", "error", *a], check=True)
if os.path.exists("menu.mp4"): sh("-i", "menu.mp4", "-vf", "mpdecimate=hi=64:lo=32:frac=0.01,setpts=N/30/TB", "-r", "30", "-c:v", "libx264", "-crf", "12", "u_menu.mp4")
names, total = [], 0
last = ""
for n, (f, start, length, text) in enumerate(CUTS):
    src = ["-framerate", "30", "-start_number_range", "1", "-start_number", f[5:], "-i", "mark/m%04d.png"] if f.startswith("mark") else ["-i", f]
    frames = round(length * 30)
    v = "trim=start=%s,setpts=PTS-STARTPTS,fps=30,scale=1920:1080,format=yuv420p" % start
    if text:
        end = f.startswith("mark")
        fade = "1" if text == last else "min(1,max(0,(t-%s)/0.35))" % (1.5 if end else 0.1)
        v += ",drawtext=fontfile=%s:text='%s':fontsize=%d:fontcolor=white:alpha='%s':x=%s:y=%s:shadowcolor=black@0.6:shadowx=0:shadowy=2" % (FONT, text, 30 if end else 40, fade, "w-tw-80" if end else "90", "h-84" if end else "h-190" if f[:3] in ("wea", "sky") else "150")
    last = text
    if n == 0: v += ",fade=in:0:12"
    if n == len(CUTS) - 1: v += ",fade=out:%d:18" % (frames - 18)
    sh(*src, "-vf", v, "-frames:v", str(frames), "-an", "-c:v", "libx264", "-crf", "14", "-preset", "medium", "-r", "30", "c%02d.mp4" % n)
    got = float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", "c%02d.mp4" % n], capture_output=True, text=True).stdout)
    names.append("file 'c%02d.mp4'" % n)
    total += got
open("list.txt", "w").write("\n".join(names))
sh("-f", "concat", "-safe", "0", "-i", "list.txt", "-stream_loop", "3", "-i", "../../launcher/sounds/lofi.wav", "-i", "../../launcher/sounds/success.wav",
   "-filter_complex", "[1:a]volume=2.2,atrim=0:%.2f,afade=in:0:d=0.8,afade=out:st=%.2f:d=2[m];[2:a]adelay=1300:all=1,volume=0.8[s];[m][s]amix=2:duration=first:normalize=0,alimiter=limit=0.9,loudnorm=I=-16:TP=-1.5[a]" % (total, total - 2),
   "-map", "0:v", "-map", "[a]", "-c:v", "libx264", "-crf", "17", "-preset", "slow", "-pix_fmt", "yuv420p", "-c:a", "aac", "-ar", "48000", "-b:a", "192k", "-movflags", "+faststart", "-t", "%.2f" % total, "../../dist/veyra-advert.mp4")
print("%.1f seconds" % total)
