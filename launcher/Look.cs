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

	Look(string name, string accent, string tint, string a, string b) {
		Name = name;
		Accent = C(accent);
		Tint = C(tint);
		VaporA = C(a);
		VaporB = C(b);
	}

	public static readonly Look[] All = {
		new Look("Mono", "#F4F4F6", "#8C8C95", "#6F737C", "#7E7A78"),
		new Look("Ocean", "#A9D4FF", "#6D8FB5", "#2C6FB0", "#2FA0A8"),
		new Look("Mint", "#BFF3D6", "#6FA58C", "#1F8A66", "#5FA84E"),
		new Look("Forest", "#DDE8B4", "#8A9A72", "#4B7A3E", "#8A7B35"),
		new Look("Sunset", "#FFD3B8", "#B08876", "#C2553A", "#B8803A"),
		new Look("Ember", "#FFC79A", "#A87C66", "#B03A26", "#C9772B"),
		new Look("Rose", "#FFD0DC", "#B0848F", "#B2486A", "#B86A5A"),
		new Look("Gold", "#FFE7B0", "#A8946C", "#9A6F22", "#B5963F"),
		new Look("Coffee", "#F0DEC8", "#A08C78", "#7A5638", "#9A7A54"),
		new Look("Ice", "#E2F1FF", "#8FA3B5", "#5C8DB8", "#9DB6C8")
	};

	public static Look Now = All[0];
	/// Bright theme colours for text and light surfaces stay readable, so only these two greys take the accent.
	const string Strong = "#F4F4F6", StrongHot = "#FFFFFFFF";

	static Color C(string s) {
		return (Color) ColorConverter.ConvertFromString(s);
	}

	public static Color Mix(Color a, Color b, double k) {
		return Color.FromArgb((byte) (a.A + (b.A - a.A) * k), (byte) (a.R + (b.R - a.R) * k), (byte) (a.G + (b.G - a.G) * k), (byte) (a.B + (b.B - a.B) * k));
	}

	public static void Pick(string name) {
		Now = All.FirstOrDefault(l => l.Name == name) ?? All[0];
	}

	/// The code speaks in greys; this is where they take on the look.
	public static Color Of(string code) {
		if (code == Strong) return Now.Accent;
		if (code == StrongHot) return Mix(Now.Accent, Colors.White, 0.45);
		Color c = C(code);
		int high = Math.Max(c.R, Math.Max(c.G, c.B)), low = Math.Min(c.R, Math.Min(c.G, c.B));
		if (Now == All[0] || high - low > 24 || high > 235 || high == 0) return c;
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
		string dir = Path.Combine(Path.GetTempPath(), "veyra-launcher", "sounds-3");
		try {
			Directory.CreateDirectory(dir);
			foreach (string n in new[] { "click", "hover", "open", "success", "fail", "on", "off", "page", "intro", "launch", "tick", "lofi" }) {
				string file = Path.Combine(dir, n + ".wav");
				if (!File.Exists(file)) {
					using (Stream from = Store.Resource(n + ".wav")) {
						if (from == null) continue;
						using (Stream to = File.Create(file)) from.CopyTo(to);
					}
				}
				if (n == "lofi") continue;
				// Three of each, so quick clicks overlap instead of cutting each other off.
				Clips[n] = Enumerable.Range(0, 3).Select(i => {
					var p = new MediaPlayer { Volume = 0.55 };
					p.Open(new Uri(file));
					return p;
				}).ToArray();
				Turn[n] = 0;
			}
			string loop = Path.Combine(dir, "lofi.wav");
			if (!File.Exists(loop)) return;
			music = new MediaPlayer { Volume = 0 };
			music.Open(new Uri(loop));
			music.MediaEnded += delegate { music.Position = TimeSpan.Zero; music.Play(); };
		} catch (Exception) {
			// Without a working audio device the launcher is simply silent.
		}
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
