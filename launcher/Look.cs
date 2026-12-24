using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;

/// Colours of the whole launcher. A look has an accent for what matters, a tint for the greys and two colours for the vapor.
class Look {
	public string Name;
	public Color Accent, Tint, VaporA, VaporB;
	/// Where the bright gradient ends, if not in the second colour.
	public string End;

	Look(string name, string accent, string tint, string a, string b) {
		Name = name;
		Accent = C(accent);
		Tint = C(tint);
		VaporA = C(a);
		VaporB = C(b);
	}

	public static readonly Look[] All = {
		new Look("Glasune", "#FF7ACB", "#8E6FC4", "#C4157F", "#5B2BE0"),
		new Look("2027", "#FFD76A", "#8F86B8", "#3B1F9E", "#7A2BE0") { End = "#FF9AD5" },
		new Look("Christmas", "#FF6A5E", "#A5786C", "#C2121F", "#0A7A3C") { End = "#FFD27A" },
		new Look("Mono", "#F4F4F6", "#8C8C95", "#6F737C", "#7E7A78"),
		new Look("Ocean", "#A9D4FF", "#6D8FB5", "#1557C8", "#129FB8"),
		new Look("Mint", "#BFF3D6", "#6FA58C", "#0B8F62", "#3FA84E"),
		new Look("Forest", "#DDE8B4", "#8A9A72", "#4B7A3E", "#8A7B35"),
		new Look("Sunset", "#FFD3B8", "#B08876", "#D0432F", "#B0307A"),
		new Look("Ember", "#FFC79A", "#A87C66", "#B03A26", "#C9772B"),
		new Look("Rose", "#FFD0DC", "#B0848F", "#C22F66", "#B0503F"),
		new Look("Gold", "#FFE7B0", "#A8946C", "#9A6F22", "#B5963F"),
		new Look("Coffee", "#F0DEC8", "#A08C78", "#7A5638", "#9A7A54"),
		new Look("Ice", "#E2F1FF", "#8FA3B5", "#3F7FC0", "#7FA6C8"),
		new Look("Toxic", "#C8FF5A", "#8AA06A", "#4E9A12", "#0F8F7A"),
		// These come out of the Christmas chest.
		new Look("Candy Cane", "#FF8FA3", "#B08A90", "#D3122F", "#C9A9B4") { End = "#FFFFFF" },
		new Look("Aurora", "#7DF5D0", "#7A94B0", "#12A07C", "#5A32D8"),
		new Look("Gingerbread", "#FFC27A", "#A8866A", "#A34E1C", "#6E2F1A") { End = "#FFE6B8" },
		new Look("Midnight", "#9DB4FF", "#7480A8", "#1B2C8F", "#3A1470")
	};

	/// Whether it may be picked: the ones from the chest have to be found first.
	public bool Open {
		get { return !Gift.All.Any(g => g.Kind == "look" && g.Name == Name) || Gift.Has("look", Name); }
	}

	public static Look Now = All[0];
	/// Bright theme colours for text and light surfaces stay readable, so only these two greys take the accent.
	const string Strong = "#F4F4F6", StrongHot = "#FFFFFFFF";

	static Color C(string s) {
		return (Color) ColorConverter.ConvertFromString(s);
	}

	public static Color Far {
		get { return Now.End == null ? Mix(Now.VaporB, Colors.White, 0.5) : C(Now.End); }
	}

	public static Color Mix(Color a, Color b, double k) {
		return Color.FromArgb((byte) (a.A + (b.A - a.A) * k), (byte) (a.R + (b.R - a.R) * k), (byte) (a.G + (b.G - a.G) * k), (byte) (a.B + (b.B - a.B) * k));
	}

	public static void Pick(string name) {
		Now = All.FirstOrDefault(l => l.Name == name) ?? All[Prefs.Festive ? 1 : 0];
		Sound.Tune();
	}

	/// The code speaks in greys; this is where they take on the look.
	public static Color Of(string code) {
		if (code == Strong) return Now.Accent;
		if (code == StrongHot) return Mix(Now.Accent, Colors.White, 0.45);
		Color c = C(code);
		int high = Math.Max(c.R, Math.Max(c.G, c.B)), low = Math.Min(c.R, Math.Min(c.G, c.B));
		if (Now.Name == "Mono" || high - low > 24 || high > 235 || high == 0) return c;
		// Same brightness, a little of the tint; darker greys take more of it.
		double light = high / 255.0, k = light < 0.25 ? 0.42 : light < 0.7 ? 0.38 : 0.22;
		double top = Math.Max(Now.Tint.R, Math.Max(Now.Tint.G, Now.Tint.B));
		Color t = Color.FromArgb(c.A, (byte) (Now.Tint.R / top * high), (byte) (Now.Tint.G / top * high), (byte) (Now.Tint.B / top * high));
		return Mix(c, t, k);
	}
}

/// Short dry clicks, rushes of air and two impacts, and half a minute of slow chords for the background.
static class Sound {
	static readonly Dictionary<string, MediaPlayer[]> Clips = new Dictionary<string, MediaPlayer[]>();
	static readonly Dictionary<string, int> Turn = new Dictionary<string, int>();
	static MediaPlayer music;
	static double level;
	static DispatcherTimer fade;
	public static bool Enabled = true;

	public static void Init() {
		string dir = Path.Combine(Path.GetTempPath(), "glasune-launcher", "sounds-4");
		try {
			Directory.CreateDirectory(dir);
			foreach (string n in new[] { "click", "hover", "open", "success", "fail", "on", "off", "page", "intro", "launch", "tick", "lofi", "christmas" }) {
				string file = Path.Combine(dir, n + (n == "christmas" ? ".mp3" : ".wav"));
				if (!File.Exists(file)) {
					using (Stream from = Store.Resource(Path.GetFileName(file))) {
						if (from == null) continue;
						using (Stream to = File.Create(file)) from.CopyTo(to);
					}
				}
				if (n == "lofi" || n == "christmas") continue;
				// Three of each, so quick clicks overlap instead of cutting each other off.
				Clips[n] = Enumerable.Range(0, 3).Select(i => {
					var p = new MediaPlayer { Volume = 0.55 };
					p.Open(new Uri(file));
					return p;
				}).ToArray();
				Turn[n] = 0;
			}
			music = new MediaPlayer { Volume = 0 };
			music.MediaEnded += delegate { music.Position = TimeSpan.Zero; music.Play(); };
			Tune();
		} catch (Exception) {
			// Without a working audio device the launcher is simply silent.
		}
	}

	static string tuned = "";

	/// Carols or lofi, whichever goes with the look of the launcher.
	public static void Tune() {
		if (music == null) return;
		string file = Path.Combine(Path.GetTempPath(), "glasune-launcher", "sounds-4", Prefs.Festive && Look.Now.Name == "Christmas" ? "christmas.mp3" : "lofi.wav");
		if (!File.Exists(file) || file == tuned) return;
		tuned = file;
		music.Volume = 0;
		level = 0;
		music.Open(new Uri(file));
	}

	public static void Play(string name) {
		if (!Enabled) return;
		if (name == "error") name = "fail";
		if (name == "notify") return;
		MediaPlayer[] of;
		if (!Clips.TryGetValue(name, out of)) return;
		try {
			var p = of[Turn[name]++ % of.Length];
			p.Volume = 0.55 * Prefs.Volume / 100;
			p.Position = TimeSpan.Zero;
			p.Play();
		} catch (Exception) { }
	}

	public static void SetEnabled(bool on) {
		Enabled = on;
		if (on) Play("on");
	}

	/// Fades the background music in or out; it never starts or stops abruptly.
	public static void Music(bool on) {
		if (music == null) return;
		double goal = on ? 0.16 * Prefs.Volume / 100 : 0;
		if (goal == level) return;
		level = goal;
		if (on) music.Play();
		if (fade == null) {
			fade = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(40) };
			fade.Tick += delegate {
				double d = level - music.Volume;
				music.Volume += Math.Sign(d) * Math.Min(Math.Abs(d), 0.004);
				if (Math.Abs(level - music.Volume) > 0.001) return;
				fade.Stop();
				if (level == 0) music.Pause();
			};
		}
		fade.Start();
	}
}
