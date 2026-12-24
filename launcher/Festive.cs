using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Imaging;
using System.Windows.Media.Media3D;

/// The game's own pictures, read from the Minecraft on this computer. Nothing of them is shipped with the launcher;
/// without an installed game everything falls back to plain shapes.
static class Tex {
	static readonly Dictionary<string, BitmapSource> Raw = new Dictionary<string, BitmapSource>(), Large = new Dictionary<string, BitmapSource>();
	public const string Gem = "entity/end_crystal/end_crystal", Chest = "entity/chest/christmas", Steve = "entity/player/wide/steve";
	public static readonly string[] Orbit = { "item/totem_of_undying", "item/golden_apple", "item/netherite_sword", "item/snowball", "item/diamond", "item/cookie", "item/ender_pearl", "item/mace" };
	public static readonly string[] Covers = { "block/obsidian", "block/spruce_planks", "block/blue_ice", "block/red_wool", "block/crying_obsidian", "block/snow", "block/emerald_block", "block/packed_ice" };
	static readonly string[] Others = { "block/snow", "block/bedrock", "item/emerald", "item/end_crystal", "item/gold_nugget", "item/sugar", "item/firework_star", "item/bread", "item/gold_ingot", "item/clock", "block/diamond_block", "block/gold_block", "font/ascii", Steve,
		"block/tnt_side", "block/tnt_top", "block/jukebox_side", "block/jukebox_top", "block/crimson_nylium", "block/crimson_nylium_side", "block/warped_nylium", "block/warped_nylium_side", "block/netherrack", "block/crimson_stem", "block/nether_wart_block", "block/warped_stem", "block/warped_wart_block", "block/end_stone", "block/purpur_block", "block/moss_block", "block/dirt", "block/stone", "block/deepslate", "block/sculk", "block/amethyst_block", "block/azalea_leaves", "block/cherry_leaves", "block/cherry_log", "block/oak_log", "block/spruce_log",
		"item/compass_00", "item/bundle", "item/spyglass", "item/brush", "item/writable_book" };

	public static bool Ready {
		get { lock (Raw) return Raw.ContainsKey(Gem); }
	}

	/// Called once, away from the window's thread.
	public static void Load() {
		if (Ready) return;
		var places = new[] { Store.Minecraft, Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".minecraft") };
		foreach (string place in places.Distinct()) {
			try {
				string dir = Path.Combine(place, "versions");
				if (!Directory.Exists(dir)) continue;
				foreach (string jar in Directory.GetDirectories(dir).Select(d => Path.Combine(d, Path.GetFileName(d) + ".jar")).Where(f => File.Exists(f) && new FileInfo(f).Length > 5000000).OrderByDescending(File.GetLastWriteTimeUtc)) if (Read(jar)) return;
			} catch (Exception) {
				// A folder that cannot be read is the same as no game.
			}
		}
	}

	static bool Read(string jar) {
		var got = new Dictionary<string, BitmapSource>();
		try {
			using (var z = ZipFile.OpenRead(jar)) {
				if (z.GetEntry("assets/minecraft/textures/" + Gem + ".png") == null) return false;
				foreach (string n in new[] { Gem, Chest }.Concat(Orbit).Concat(Covers).Concat(Others).Distinct()) {
					var e = z.GetEntry("assets/minecraft/textures/" + n + ".png");
					if (e == null) continue;
					var copy = new MemoryStream();
					using (Stream s = e.Open()) s.CopyTo(copy);
					copy.Position = 0;
					BitmapSource b = new FormatConvertedBitmap(BitmapDecoder.Create(copy, BitmapCreateOptions.PreservePixelFormat, BitmapCacheOption.OnLoad).Frames[0], PixelFormats.Bgra32, null, 0);
					// Animated blocks stack their pictures; the first one will do.
					if (n.StartsWith("block/") && b.PixelHeight > b.PixelWidth) b = new CroppedBitmap(b, new Int32Rect(0, 0, b.PixelWidth, b.PixelWidth));
					b.Freeze();
					got[n] = b;
				}
			}
		} catch (Exception) {
			return false;
		}
		lock (Raw) foreach (var p in got) if (p.Key != Gem) Raw[p.Key] = p.Value;
		lock (Raw) Raw[Gem] = got[Gem];
		return true;
	}

	public static BitmapSource Get(string name) {
		BitmapSource b;
		lock (Raw) return Raw.TryGetValue(name, out b) ? b : null;
	}

	public static int[] Pixels(BitmapSource b) {
		var p = new int[b.PixelWidth * b.PixelHeight];
		b.CopyPixels(p, b.PixelWidth * 4, 0);
		return p;
	}

	/// Every pixel made many, so nothing on the way to the screen can blur it.
	public static BitmapSource Big(string name) {
		BitmapSource b;
		if (Large.TryGetValue(name, out b)) return b;
		var small = Get(name);
		if (small == null) return null;
		int w = small.PixelWidth, h = small.PixelHeight, k = Math.Max(1, (name.StartsWith("block/") ? 256 : 512) / Math.Max(w, h));
		int[] from = Pixels(small), to = new int[w * k * h * k];
		for (int y = 0; y < h * k; y++) for (int x = 0; x < w * k; x++) to[y * w * k + x] = from[y / k * w + x / k];
		b = BitmapSource.Create(w * k, h * k, 96, 96, PixelFormats.Bgra32, null, to, w * k * 4);
		b.Freeze();
		return Large[name] = b;
	}

	/// Words in the game's own letters, or null without the game.
	public static Image Words(string text, double size, Color colour, bool soft = false) {
		var font = Get("font/ascii");
		if (font == null) return null;
		int cell = font.PixelWidth / 16;
		int[] p = Pixels(font);
		var at = new List<int[]>();
		int wide = 0;
		foreach (char c in text) {
			int i = c < 256 ? c : '?', cx = i % 16 * cell, cy = i / 16 * cell, last = -1;
			for (int x = 0; x < cell; x++) for (int y = 0; y < cell; y++) if (cy + y < font.PixelHeight && (p[(cy + y) * font.PixelWidth + cx + x] >> 24 & 255) > 90) last = Math.Max(last, x);
			int w = c == ' ' ? cell / 2 : last + 2;
			at.Add(new[] { cx, cy, w, wide });
			wide += w;
		}
		int W = wide + 1, H = cell + 1;
		var to = new int[W * H];
		int light = 255 << 24 | colour.R << 16 | colour.G << 8 | colour.B, dark = 255 << 24 | colour.R / 4 << 16 | colour.G / 4 << 8 | colour.B / 4;
		if (soft) dark = 62 << 24;
		for (int pass = 0; pass < 2; pass++)
			foreach (int[] g in at)
				for (int x = 0; x < Math.Min(g[2], cell); x++)
					for (int y = 0; y < cell; y++)
						if ((p[(g[1] + y) * font.PixelWidth + g[0] + x] >> 24 & 255) > 90) to[(y + 1 - pass) * W + g[3] + x + 1 - pass] = pass == 0 ? dark : light;
		var b = BitmapSource.Create(W, H, 96, 96, PixelFormats.Bgra32, null, to, W * 4);
		b.Freeze();
		var img = new Image { Source = b, Width = W * size, Height = H * size, Stretch = Stretch.Fill };
		RenderOptions.SetBitmapScalingMode(img, BitmapScalingMode.NearestNeighbor);
		return img;
	}
}

/// Minecraft's boxes and items as three-dimensional shapes.
static class Blocks {
	static readonly Dictionary<string, Material> Skins = new Dictionary<string, Material>();

	/// Made once and shared: every new one would hold its own copy of the picture on the graphics card.
	public static Material Skin(string name, double glow = 0) {
		Material had;
		string key = name + " " + glow;
		if (Skins.TryGetValue(key, out had)) return had;
		var b = new ImageBrush(Tex.Big(name)) { ViewportUnits = BrushMappingMode.Absolute, Viewport = new Rect(0, 0, 1, 1) };
		RenderOptions.SetBitmapScalingMode(b, BitmapScalingMode.HighQuality);
		b.Freeze();
		var all = new MaterialGroup();
		all.Children.Add(new DiffuseMaterial(b));
		if (glow > 0) {
			var light = b.Clone();
			light.Opacity = glow;
			light.Freeze();
			all.Children.Add(new EmissiveMaterial(light));
		}
		all.Freeze();
		return Skins[key] = all;
	}

	static void Face(MeshGeometry3D m, Point3D a, Point3D b, Point3D c, Point3D d, double u0, double v0, double u1, double v1) {
		int at = m.Positions.Count;
		Vector3D n = Vector3D.CrossProduct(b - a, d - a);
		n.Normalize();
		foreach (Point3D p in new[] { a, b, c, d }) {
			m.Positions.Add(p);
			m.Normals.Add(n);
		}
		// From the lower left corner around, seen from outside.
		m.TextureCoordinates.Add(new Point(u0, v1));
		m.TextureCoordinates.Add(new Point(u1, v1));
		m.TextureCoordinates.Add(new Point(u1, v0));
		m.TextureCoordinates.Add(new Point(u0, v0));
		foreach (int i in new[] { 0, 1, 2, 0, 2, 3 }) m.TriangleIndices.Add(at + i);
	}

	/// A box from the corner x, y, z. With a sheet its skin is cut out at u, v the way the game unfolds it; turned over for chests.
	public static MeshGeometry3D Box(double x, double y, double z, double w, double h, double d, double u = -1, double v = 0, double sw = 64, double sh = 64, bool over = false) {
		var m = new MeshGeometry3D();
		double X = x + w, Y = y + h, Z = z + d;
		Func<double, double, double, double, bool, double[]> cut = (cu, cv, cw, ch, side) => {
			if (u < 0) return new[] { 0.0, 0, 1, 1 };
			double e = 0.02, t = (v + cv + e) / sh, b = (v + cv + ch - e) / sh;
			return new[] { (u + cu + e) / sw, over && side ? b : t, (u + cu + cw - e) / sw, over && side ? t : b };
		};
		double[] f = cut(d, d, w, h, true), r = cut(d + w, d, d, h, true), k = cut(d + w + d, d, w, h, true), l = cut(0, d, d, h, true), top = cut(over ? d + w : d, 0, w, d, false), low = cut(over ? d : d + w, 0, w, d, false);
		Face(m, new Point3D(x, y, Z), new Point3D(X, y, Z), new Point3D(X, Y, Z), new Point3D(x, Y, Z), f[0], f[1], f[2], f[3]);
		Face(m, new Point3D(X, y, Z), new Point3D(X, y, z), new Point3D(X, Y, z), new Point3D(X, Y, Z), r[0], r[1], r[2], r[3]);
		Face(m, new Point3D(X, y, z), new Point3D(x, y, z), new Point3D(x, Y, z), new Point3D(X, Y, z), k[0], k[1], k[2], k[3]);
		Face(m, new Point3D(x, y, z), new Point3D(x, y, Z), new Point3D(x, Y, Z), new Point3D(x, Y, z), l[0], l[1], l[2], l[3]);
		Face(m, new Point3D(x, Y, Z), new Point3D(X, Y, Z), new Point3D(X, Y, z), new Point3D(x, Y, z), top[0], top[1], top[2], top[3]);
		Face(m, new Point3D(x, y, z), new Point3D(X, y, z), new Point3D(X, y, Z), new Point3D(x, y, Z), low[0], low[1], low[2], low[3]);
		m.Freeze();
		return m;
	}

	/// An item the way it lies in a hand: its picture, one pixel thick.
	public static GeometryModel3D Item(string name, double glow = 0.12) {
		var pic = Tex.Get(name);
		if (pic == null) return null;
		int w = pic.PixelWidth, h = pic.PixelHeight;
		int[] p = Tex.Pixels(pic);
		Func<int, int, bool> full = (x, y) => x >= 0 && y >= 0 && x < w && y < h && (p[y * w + x] >> 24 & 255) > 128;
		var m = new MeshGeometry3D();
		double s = 1.0 / w, t = s / 2;
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++) {
				if (!full(x, y)) continue;
				double x0 = x * s - 0.5, x1 = x0 + s, y1 = 0.5 - y * s, y0 = y1 - s, u0 = (x + 0.1) / w, u1 = (x + 0.9) / w, v0 = (y + 0.1) / h, v1 = (y + 0.9) / h;
				Face(m, new Point3D(x0, y0, t), new Point3D(x1, y0, t), new Point3D(x1, y1, t), new Point3D(x0, y1, t), u0, v0, u1, v1);
				Face(m, new Point3D(x1, y0, -t), new Point3D(x0, y0, -t), new Point3D(x0, y1, -t), new Point3D(x1, y1, -t), u1, v0, u0, v1);
				if (!full(x + 1, y)) Face(m, new Point3D(x1, y0, t), new Point3D(x1, y0, -t), new Point3D(x1, y1, -t), new Point3D(x1, y1, t), u0, v0, u1, v1);
				if (!full(x - 1, y)) Face(m, new Point3D(x0, y0, -t), new Point3D(x0, y0, t), new Point3D(x0, y1, t), new Point3D(x0, y1, -t), u0, v0, u1, v1);
				if (!full(x, y - 1)) Face(m, new Point3D(x0, y1, t), new Point3D(x1, y1, t), new Point3D(x1, y1, -t), new Point3D(x0, y1, -t), u0, v0, u1, v1);
				if (!full(x, y + 1)) Face(m, new Point3D(x0, y0, -t), new Point3D(x1, y0, -t), new Point3D(x1, y0, t), new Point3D(x0, y0, t), u0, v0, u1, v1);
			}
		m.Freeze();
		return new GeometryModel3D(m, Skin(name, glow));
	}
}

/// Snow in square flakes and a string of lights along the top edge.
class Snow : FrameworkElement {
	readonly double[][] flakes;
	readonly Stopwatch clock = Stopwatch.StartNew();
	double last, storm;
	/// Where the mouse is; flakes blow away from it.
	public Point Wind = new Point(-999, -999);
	static readonly Brush[] Gold = { Solid(Color.FromArgb(120, 255, 190, 60)), Solid(Color.FromArgb(180, 255, 205, 80)), Solid(Color.FromArgb(235, 255, 225, 130)) };
	static readonly Color[] Confetti = { Color.FromRgb(255, 214, 92), Color.FromRgb(255, 92, 168), Color.FromRgb(96, 214, 255), Color.FromRgb(196, 150, 255) };
	readonly Brush[] paper = Confetti.Select(c => Solid(Color.FromArgb(210, c.R, c.G, c.B))).ToArray();
	static readonly Color[] Bulbs = { Color.FromRgb(255, 72, 64), Color.FromRgb(255, 205, 70), Color.FromRgb(80, 220, 110), Color.FromRgb(90, 170, 255) };
	readonly Brush[] on = Bulbs.Select(c => Solid(c)).ToArray(), off = Bulbs.Select(c => Solid(Look.Mix(c, Colors.Black, 0.6))).ToArray(), glow = Bulbs.Select(c => Halo(c)).ToArray();
	readonly Brush[] white = { Solid(Color.FromArgb(90, 255, 255, 255)), Solid(Color.FromArgb(140, 255, 255, 255)), Solid(Color.FromArgb(200, 255, 255, 255)) };
	readonly Pen wire = new Pen(Solid(Color.FromRgb(28, 60, 38)), 2);

	static Brush Solid(Color c) {
		var b = new SolidColorBrush(c);
		b.Freeze();
		return b;
	}

	static Brush Halo(Color c) {
		var b = new RadialGradientBrush(Color.FromArgb(120, c.R, c.G, c.B), Color.FromArgb(0, c.R, c.G, c.B));
		b.Freeze();
		return b;
	}

	public Snow() {
		IsHitTestVisible = false;
		var r = new Random(4);
		flakes = Enumerable.Range(0, 170).Select(i => new[] { r.NextDouble(), r.NextDouble(), 0.25 + r.NextDouble() * 0.75, r.NextDouble() * 6.28 }).ToArray();
		wire.Freeze();
	}

	public void Storm() {
		storm = 7;
	}

	public void Step() {
		double d = Math.Min(0.1, clock.Elapsed.TotalSeconds - last);
		last = clock.Elapsed.TotalSeconds;
		storm = Math.Max(0, storm - d);
		if (Visibility != Visibility.Visible) return;
		double fast = Ui.Calm ? 0.3 : 1 + Math.Min(1, storm) * 5;
		foreach (double[] f in flakes) {
			f[1] += d * (0.025 + 0.055 * f[2]) * fast;
			f[0] += d * (0.008 * Math.Sin(last * 0.8 + f[3]) + (storm > 0 ? 0.12 * f[2] : 0));
			double dx = f[0] * ActualWidth - Wind.X, dy = f[1] * ActualHeight - Wind.Y, near = Math.Sqrt(dx * dx + dy * dy);
			if (near < 110 && near > 1 && ActualWidth > 0) {
				double push = (1 - near / 110) * 260 * d / near;
				f[0] += dx * push / ActualWidth;
				f[1] += dy * push / ActualHeight;
			}
			if (f[1] > 1.02) f[1] = -0.02;
			if (f[0] > 1.02) f[0] = -0.02;
			if (f[0] < -0.02) f[0] = 1.02;
		}
		InvalidateVisual();
	}

	protected override void OnRender(DrawingContext dc) {
		double w = ActualWidth, h = ActualHeight;
		int many = storm > 0 ? flakes.Length : 75;
		for (int i = 0; i < many; i++) {
			double[] f = flakes[i];
			double s = 2 + Math.Round(f[2] * 4);
			int deep = Math.Min(2, (int) (f[2] * 3));
			if (NewYear.On && Gift.Snow == "") {
				// Paper that turns over while it falls.
				if (i % 2 == 1 && storm <= 0) continue;
				double turn = Math.Abs(Math.Sin(last * 3 + f[3] * 4));
				dc.DrawRectangle(paper[i % 4], null, new Rect(Math.Round(f[0] * w), Math.Round(f[1] * h), s + 2, 2 + s * turn));
				continue;
			}
			dc.DrawRectangle(Gift.Snow == "Golden snow" ? Gold[deep] : Gift.Snow == "Rainbow snow" ? on[i % 4] : white[deep], null, new Rect(Math.Round(f[0] * w), Math.Round(f[1] * h), s, s));
		}
		if (NewYear.On) return;
		// The wire hangs between hooks on the upper edge.
		const int Arcs = 7;
		double span = (w - 40) / Arcs;
		int n = 0, beat = (int) (last * 1.4);
		for (int a = 0; a < Arcs; a++) {
			Point was = new Point(20 + a * span, 3);
			for (int k = 1; k <= 12; k++) {
				double q = k / 12.0;
				var p = new Point(20 + (a + q) * span, 3 + 4 * q * (1 - q) * 15);
				dc.DrawLine(wire, was, p);
				was = p;
				if (k % 3 != 2) continue;
				int c = n++ % 4;
				bool lit = Ui.Calm || (n + beat) % 3 != 0;
				if (lit) dc.DrawEllipse(glow[c], null, new Point(p.X, p.Y + 6), 17, 17);
				dc.DrawRectangle(off[2], null, new Rect(p.X - 2, p.Y, 4, 3));
				dc.DrawRectangle(lit ? on[c] : off[c], null, new Rect(p.X - 3.5, p.Y + 3, 7, 8));
			}
		}
	}
}

static class Festive {
	static readonly Random Dice = new Random();
	static readonly string[] Lines = { "Merry X-mas!", "Ho ho ho!", "Now with snow!", "Let it snow!", "Also try presents!", "Creeper? Aw, snow.", "Santa uses elytra!", "100% more jingle!", "Try typing santa!", "Dinnerbone was here!" };

	/// December and the first days of January.
	public static bool Season {
		get { return DateTime.Now.Month == 12 || DateTime.Now.Month == 1 && DateTime.Now.Day <= 6; }
	}

	/// The yellow line that bounces next to the title in the game.
	public static FrameworkElement Splash() {
		string text = Lines[Dice.Next(Lines.Length)];
		FrameworkElement e = Tex.Words(text, 2.4, Color.FromRgb(255, 255, 0));
		if (e == null) e = new TextBlock { Text = text, FontFamily = Ui.Display, FontWeight = FontWeights.Bold, FontSize = 20, Foreground = Brushes.Yellow };
		var size = new ScaleTransform(1, 1);
		e.RenderTransformOrigin = new Point(0.5, 0.5);
		e.RenderTransform = new TransformGroup { Children = { size, new RotateTransform(-12) } };
		e.HorizontalAlignment = HorizontalAlignment.Left;
		e.VerticalAlignment = VerticalAlignment.Top;
		e.IsHitTestVisible = false;
		if (!Ui.Calm) {
			var beat = new DoubleAnimation(1, 1.07, TimeSpan.FromMilliseconds(260)) { AutoReverse = true, RepeatBehavior = RepeatBehavior.Forever, EasingFunction = new SineEase() };
			size.BeginAnimation(ScaleTransform.ScaleXProperty, beat);
			size.BeginAnimation(ScaleTransform.ScaleYProperty, beat);
		}
		return e;
	}

	/// Snow that settled on an upper edge, in steps like the snow layers of the game.
	public static UIElement Drift(double width, int seed) {
		var r = new Random(seed);
		var g = new StreamGeometry();
		using (var c = g.Open()) {
			c.BeginFigure(new Point(0, 0), true, true);
			c.LineTo(new Point(width, 0), false, false);
			double x = width, y = 6;
			while (x > 0) {
				c.LineTo(new Point(x, y), false, false);
				x = Math.Max(0, x - 6 * (1 + r.Next(3)));
				c.LineTo(new Point(x, y), false, false);
				y = Math.Max(3, Math.Min(15, y + 3 * r.Next(-1, 2)));
			}
		}
		g.Freeze();
		return new System.Windows.Shapes.Path { Data = g, Fill = Brushes.White, Opacity = 0.94, IsHitTestVisible = false, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Top };
	}

	/// A snowball flies in from below and bursts where you clicked.
	public static void Throw(Point to) {
		var pic = Tex.Get("item/snowball");
		if (Fx.Layer == null || Ui.Calm) return;
		var ball = new Image { Source = pic, Width = 34, Height = 34 };
		RenderOptions.SetBitmapScalingMode(ball, BitmapScalingMode.NearestNeighbor);
		Canvas.SetLeft(ball, 0);
		Canvas.SetTop(ball, 0);
		var move = new TranslateTransform();
		var size = new ScaleTransform(2.4, 2.4, 17, 17);
		ball.RenderTransform = new TransformGroup { Children = { size, move } };
		Fx.Layer.Children.Add(ball);
		var time = TimeSpan.FromMilliseconds(330);
		size.BeginAnimation(ScaleTransform.ScaleXProperty, new DoubleAnimation(0.8, time));
		size.BeginAnimation(ScaleTransform.ScaleYProperty, new DoubleAnimation(0.8, time));
		move.BeginAnimation(TranslateTransform.XProperty, new DoubleAnimation(Fx.Layer.ActualWidth / 2, to.X - 17, time));
		var up = new DoubleAnimation(Fx.Layer.ActualHeight, to.Y - 17, time) { EasingFunction = new QuadraticEase { EasingMode = EasingMode.EaseOut } };
		up.Completed += delegate {
			Fx.Layer.Children.Remove(ball);
			Splat(to);
			Sound.Play("click");
		};
		move.BeginAnimation(TranslateTransform.YProperty, up);
	}

	static void Splat(Point at) {
		for (int i = 0; i < 26; i++) {
			double a = Dice.NextDouble() * 6.28, far = 8 + Math.Pow(Dice.NextDouble(), 1.6) * 62, s = 4 + Dice.Next(4) * 3 - far * 0.05;
			var bit = new Border { Width = Math.Max(3, s), Height = Math.Max(3, s), Background = Brushes.White };
			var move = new TranslateTransform(at.X, at.Y);
			bit.RenderTransform = move;
			Fx.Layer.Children.Add(bit);
			move.BeginAnimation(TranslateTransform.XProperty, Ui.Ease(at.X + Math.Cos(a) * far, 260));
			var down = new DoubleAnimationUsingKeyFrames();
			double y = at.Y + Math.Sin(a) * far * 0.8;
			down.KeyFrames.Add(new EasingDoubleKeyFrame(y, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(240)), new CubicEase { EasingMode = EasingMode.EaseOut }));
			down.KeyFrames.Add(new EasingDoubleKeyFrame(y + 26 + Dice.Next(40), KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(1700)), new QuadraticEase { EasingMode = EasingMode.EaseIn }));
			move.BeginAnimation(TranslateTransform.YProperty, down);
			var fade = new DoubleAnimation(0.95, 0, TimeSpan.FromMilliseconds(700)) { BeginTime = TimeSpan.FromMilliseconds(1000) };
			Border gone = bit;
			fade.Completed += delegate { Fx.Layer.Children.Remove(gone); };
			bit.BeginAnimation(UIElement.OpacityProperty, fade);
		}
	}

	/// A few small things from the game jump out of a click.
	public static void Crumbs(Point at, string name) {
		var pic = Tex.Get(name);
		if (pic == null || Ui.Calm) return;
		for (int i = 0; i < 6; i++) {
			var img = new Image { Source = pic, Width = 18, Height = 18 };
			RenderOptions.SetBitmapScalingMode(img, BitmapScalingMode.NearestNeighbor);
			var move = new TranslateTransform(at.X - 9, at.Y - 9);
			img.RenderTransform = move;
			Fx.Layer.Children.Add(img);
			move.BeginAnimation(TranslateTransform.XProperty, Ui.Ease(at.X - 9 + Dice.Next(-60, 61), 650));
			var arc = new DoubleAnimationUsingKeyFrames();
			double top = at.Y - 25 - Dice.Next(50);
			arc.KeyFrames.Add(new EasingDoubleKeyFrame(top, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(240)), new QuadraticEase { EasingMode = EasingMode.EaseOut }));
			arc.KeyFrames.Add(new EasingDoubleKeyFrame(at.Y + 60, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(650)), new QuadraticEase { EasingMode = EasingMode.EaseIn }));
			Image gone = img;
			arc.Completed += delegate { Fx.Layer.Children.Remove(gone); };
			move.BeginAnimation(TranslateTransform.YProperty, arc);
			img.BeginAnimation(UIElement.OpacityProperty, new DoubleAnimation(1, 0, TimeSpan.FromMilliseconds(260)) { BeginTime = TimeSpan.FromMilliseconds(390) });
		}
	}

	/// Things from the game fall through the whole window.
	public static void Rain(int n, params string[] names) {
		var have = names.Where(x => Tex.Get(x) != null).ToArray();
		if (Fx.Layer == null || have.Length == 0) return;
		double w = Fx.Layer.ActualWidth, h = Fx.Layer.ActualHeight;
		for (int i = 0; i < n; i++) {
			double size = 28 + Dice.Next(4) * 12;
			var img = new Image { Source = Tex.Get(have[Dice.Next(have.Length)]), Width = size, Height = size, RenderTransformOrigin = new Point(0.5, 0.5) };
			RenderOptions.SetBitmapScalingMode(img, BitmapScalingMode.NearestNeighbor);
			var spin = new RotateTransform(Dice.Next(360));
			img.RenderTransform = spin;
			Canvas.SetLeft(img, 30 + Dice.NextDouble() * (w - 90));
			Canvas.SetTop(img, 24);
			img.Opacity = 0;
			Fx.Layer.Children.Add(img);
			var wait = TimeSpan.FromMilliseconds(Dice.Next(1700));
			var time = TimeSpan.FromMilliseconds(1300 + Dice.Next(900));
			var fall = new DoubleAnimation(24, h - 20 - size, time) { BeginTime = wait, EasingFunction = new QuadraticEase { EasingMode = EasingMode.EaseIn } };
			Image gone = img;
			fall.Completed += delegate { Fx.Layer.Children.Remove(gone); };
			img.BeginAnimation(Canvas.TopProperty, fall);
			img.BeginAnimation(UIElement.OpacityProperty, new DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(180)) { BeginTime = wait });
			spin.BeginAnimation(RotateTransform.AngleProperty, new DoubleAnimation(spin.Angle, spin.Angle + Dice.Next(-400, 400), time) { BeginTime = wait });
		}
	}
}
