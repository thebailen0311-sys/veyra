using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net;
using System.Threading;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Media.Media3D;

/// The bright sky behind everything: the colours of the look, a square sun and clouds of blocks that drift by.
class Sky : FrameworkElement {
	readonly Stopwatch clock = Stopwatch.StartNew();
	readonly List<double[]> clouds = new List<double[]>();
	readonly List<Geometry> shapes = new List<Geometry>();
	double last, gone;
	/// Speeds the clouds up for a moment.
	public double Rush;
	/// The mouse, from -1 to 1.
	public Point Eye;
	/// Colours that are only being looked at.
	public Look Try;
	double ex, ey;
	public readonly Fireworks Show = new Fireworks();
	readonly double[][] stars = new double[90][];

	public Sky() {
		IsHitTestVisible = false;
		var r = new Random(11);
		for (int i = 0; i < stars.Length; i++) stars[i] = new[] { r.NextDouble(), Math.Pow(r.NextDouble(), 1.4) * 0.8, r.Next(3) == 0 ? 4.0 : 2.0, r.NextDouble() * 6.28 };
		for (int i = 0; i < 13; i++) {
			double deep = 0.25 + 0.75 * i / 12.0, cell = Math.Round(9 + 15 * deep);
			var g = new StreamGeometry();
			using (var c = g.Open()) {
				int wide = 6 + r.Next(7), from = 0;
				for (int row = 0; row < 3; row++) {
					int a = Math.Max(0, from + r.Next(0, 3)), b = Math.Max(a + 2, wide - r.Next(0, 3) - (row == 1 ? -1 : 1));
					c.BeginFigure(new Point(a * cell, row * cell), true, true);
					c.LineTo(new Point(b * cell, row * cell), false, false);
					c.LineTo(new Point(b * cell, (row + 1) * cell), false, false);
					c.LineTo(new Point(a * cell, (row + 1) * cell), false, false);
				}
			}
			g.Freeze();
			shapes.Add(g);
			clouds.Add(new[] { r.NextDouble() * 1.4, 0.08 + 0.84 * r.NextDouble(), deep });
		}
	}

	public void Step() {
		double d = Math.Min(0.1, clock.Elapsed.TotalSeconds - last);
		last = clock.Elapsed.TotalSeconds;
		Rush *= Math.Exp(-d * 1.6);
		gone += d * (Ui.Calm ? 0.002 : 0.007 + Rush * 0.02);
		ex += (Eye.X - ex) * Math.Min(1, d * 3);
		ey += (Eye.Y - ey) * Math.Min(1, d * 3);
		Show.Step(d, ActualWidth, ActualHeight);
		InvalidateVisual();
	}

	public static Color Top {
		get { return Look.Mix(Look.Now.VaporA, Colors.Black, 0.18); }
	}

	protected override void OnRender(DrawingContext dc) {
		Paint(dc);
	}

	/// Also drawn a second time, very small, for the glass.
	public void Paint(DrawingContext dc) {
		double w = ActualWidth, h = ActualHeight;
		var air = new LinearGradientBrush(new GradientStopCollection { new GradientStop(Top, 0), new GradientStop(Look.Mix(Look.Now.VaporA, Look.Now.Accent, 0.55), 0.5), new GradientStop(Look.Mix(Look.Now.Accent, Look.Far, 0.6), 1) }, new Point(0, 0), new Point(0, 1));
		Shown = Try;
		if (NewYear.On) air = Night;
		dc.DrawRectangle(air, null, new Rect(0, 0, w, h));
		if (NewYear.On) foreach (double[] p in stars) dc.DrawRectangle(Twinkle[Ui.Calm ? 2 : (int) (2.5 + 2.4 * Math.Sin(last * 1.7 + p[3]))], null, new Rect(Math.Round(p[0] * w - ex * 6), Math.Round(p[1] * h - ey * 4), p[2], p[2]));
		// The sun of the game: squares in squares.
		double sx = w * 0.17 - ex * 10, sy = h * 0.42 - ey * 6;
		for (int i = 0; i < 4; i++) {
			double s = 250 - i * 52;
			dc.DrawRectangle(new SolidColorBrush(Color.FromArgb((byte) (i == 3 ? 235 : 26 + i * 14), 255, 246, 214)), null, new Rect(sx - s / 2, sy - s / 2, s, s));
		}
		for (int i = 0; i < clouds.Count; i++) {
			double[] c = clouds[i];
			double x = (c[0] + gone * (0.4 + c[2])) % 1.4 - 0.25;
			dc.PushTransform(new TranslateTransform(x * w - ex * 34 * c[2], c[1] * h - ey * 14 * c[2]));
			dc.DrawGeometry(new SolidColorBrush(Color.FromArgb((byte) ((40 + 90 * c[2]) * (NewYear.On ? 0.42 : 1)), 255, 255, 255)), null, shapes[i]);
			dc.Pop();
		}
		Show.Draw(dc);
	}

	static readonly Brush[] Twinkle = Enumerable.Range(1, 5).Select(i => { var b = new SolidColorBrush(Color.FromArgb((byte) (i * 48), 255, 250, 230)); b.Freeze(); return (Brush) b; }).ToArray();
	static Look Shown;
	static LinearGradientBrush night;
	static string nightOf;

	/// Midnight above, the last light of the look below.
	static LinearGradientBrush Night {
		get {
			Look l = Shown ?? Look.Now;
			if (nightOf == l.Name) return night;
			bool own = l.Name == "2027";
			Color a = l.VaporA, dark = Color.FromRgb(9, 8, 32);
			nightOf = l.Name;
			night = new LinearGradientBrush(new GradientStopCollection { new GradientStop(own ? dark : Look.Mix(a, dark, 0.86), 0), new GradientStop(own ? Color.FromRgb(46, 22, 116) : Look.Mix(a, dark, 0.5), 0.45), new GradientStop(own ? Color.FromRgb(178, 52, 150) : Look.Mix(a, l.Accent, 0.2), 0.8), new GradientStop(own ? Color.FromRgb(255, 146, 92) : Look.Mix(a, l.Accent, 0.6), 1) }, new Point(0, 0), new Point(0, 1));
			night.Freeze();
			return night;
		}
	}
}

/// Who is playing, as a figure of six boxes with their own skin. Looks at the mouse, waves, hops and runs.
class Figure {
	const double S = 0.056;
	static readonly Dictionary<string, BitmapSource> Skins = new Dictionary<string, BitmapSource>();
	public readonly ModelVisual3D Body = new ModelVisual3D();
	readonly AxisAngleRotation3D headX = Way(1, 0, 0), headY = Way(0, 1, 0), armR = Way(1, 0, 0), armL = Way(1, 0, 0), waveR = Way(0, 0, 1), legR = Way(1, 0, 0), legL = Way(1, 0, 0), whole = Way(0, 1, 0);
	readonly ScaleTransform3D squash = new ScaleTransform3D(1, 1, 1);
	readonly TranslateTransform3D up = new TranslateTransform3D();
	double high, fall, wave, press, flip, swing;
	/// Where they stand, and where the keys want them to go.
	public double X, Z, GoX, GoZ;
	public Action Fell;
	public bool Dance;
	bool air;
	double side;
	public Action Landed;

	static AxisAngleRotation3D Way(double x, double y, double z) {
		return new AxisAngleRotation3D(new Vector3D(x, y, z), 0);
	}

	public Figure() {
		Body.Transform = new Transform3DGroup { Children = { new ScaleTransform3D(S, S, S), squash, new RotateTransform3D(whole), up } };
		Dress(null);
	}

	/// The skin of a Microsoft account; everybody else wears the game's own.
	public void Wear(Account acc) {
		if (acc == null || acc.Offline || string.IsNullOrEmpty(acc.Uuid)) {
			Dress(null);
			return;
		}
		BitmapSource had;
		string id = acc.Uuid;
		if (Skins.TryGetValue(id, out had)) {
			Dress(had);
			return;
		}
		var ui = System.Windows.Threading.Dispatcher.CurrentDispatcher;
		ThreadPool.QueueUserWorkItem(delegate {
			try {
				byte[] data;
				using (var web = new WebClient()) data = web.DownloadData("https://mc-heads.net/skin/" + id);
				BitmapSource b = new FormatConvertedBitmap(BitmapDecoder.Create(new MemoryStream(data), BitmapCreateOptions.PreservePixelFormat, BitmapCacheOption.OnLoad).Frames[0], PixelFormats.Bgra32, null, 0);
				b.Freeze();
				if (b.PixelWidth != 64 || b.PixelHeight != 64) return;
				ui.BeginInvoke(new Action(delegate {
					Skins[id] = b;
					Dress(b);
				}));
			} catch (Exception) {
				// Without a connection the plain figure stays.
			}
		});
	}

	static BitmapSource Large(BitmapSource s) {
		const int K = 8;
		int w = s.PixelWidth, h = s.PixelHeight;
		int[] from = Tex.Pixels(s), to = new int[w * h * K * K];
		for (int y = 0; y < h * K; y++) for (int x = 0; x < w * K; x++) to[y * w * K + x] = from[y / K * w + x / K];
		var b = BitmapSource.Create(w * K, h * K, 96, 96, PixelFormats.Bgra32, null, to, w * K * 4);
		b.Freeze();
		return b;
	}

	void Dress(BitmapSource skin) {
		Body.Children.Clear();
		if (skin == null) skin = Tex.Get(Tex.Steve);
		Material m;
		bool slim = false, full = skin != null;
		if (full) {
			slim = (Tex.Pixels(skin)[20 * 64 + 54] >> 24 & 255) == 0;
			var paint = new ImageBrush(Large(skin)) { ViewportUnits = BrushMappingMode.Absolute, Viewport = new Rect(0, 0, 1, 1) };
			paint.Freeze();
			var shine = paint.Clone();
			shine.Opacity = 0.16;
			m = new MaterialGroup { Children = { new DiffuseMaterial(paint), new EmissiveMaterial(shine) } };
		} else m = new DiffuseMaterial(new SolidColorBrush(Look.Mix(Look.Now.Accent, Colors.White, 0.3)));
		double a = slim ? 3 : 4;
		Transform3D head = new Transform3DGroup { Children = { new RotateTransform3D(headX, new Point3D(0, 24, 0)), new RotateTransform3D(headY) } };
		Transform3D right = new Transform3DGroup { Children = { new RotateTransform3D(armR, new Point3D(0, 22, 0)), new RotateTransform3D(waveR, new Point3D(-5, 22, 0)) } }, left = new RotateTransform3D(armL, new Point3D(0, 22, 0));
		Transform3D lr = new RotateTransform3D(legR, new Point3D(0, 12, 0)), ll = new RotateTransform3D(legL, new Point3D(0, 12, 0));
		Part(m, -2 - 2, 0, -2, 4, 12, 4, 0, 16, lr, 0);
		Part(m, 0, 0, -2, 4, 12, 4, 16, 48, ll, 0);
		Part(m, -4, 12, -2, 8, 12, 4, 16, 16, null, 0);
		Part(m, -4 - a, 12, -2, a, 12, 4, 40, 16, right, 0);
		Part(m, 4, 12, -2, a, 12, 4, 32, 48, left, 0);
		Part(m, -4, 24, -4, 8, 8, 8, 0, 0, head, 0);
		if (full) {
			// The second layer of the skin, a little larger; what is clear in it stays clear.
			Part(m, -4, 0, -2, 4, 12, 4, 0, 32, lr, 0.25);
			Part(m, 0, 0, -2, 4, 12, 4, 0, 48, ll, 0.25);
			Part(m, -4, 12, -2, 8, 12, 4, 16, 32, null, 0.28);
			Part(m, -4 - a, 12, -2, a, 12, 4, 40, 32, right, 0.25);
			Part(m, 4, 12, -2, a, 12, 4, 48, 48, left, 0.25);
			Part(m, -4, 24, -4, 8, 8, 8, 32, 0, head, 0.5);
		}
		if (!Prefs.Festive) return;
		if (NewYear.On) {
			// A pointed hat in steps, with stripes and a ball.
			var gold = new MaterialGroup { Children = { new DiffuseMaterial(new SolidColorBrush(Color.FromRgb(255, 206, 74))), new EmissiveMaterial(new SolidColorBrush(Color.FromArgb(60, 255, 206, 74))) } };
			var pink = new DiffuseMaterial(new SolidColorBrush(Color.FromRgb(255, 84, 160)));
			for (int i = 0; i < 5; i++) {
				double w = 7.6 - i * 1.5;
				Body.Children.Add(new ModelVisual3D { Content = new GeometryModel3D(Blocks.Box(-w / 2, 32.3 + i * 1.9, -w / 2, w, 1.9, w), i % 2 == 0 ? (Material) gold : pink), Transform = head });
			}
			Body.Children.Add(new ModelVisual3D { Content = new GeometryModel3D(Blocks.Box(-1.2, 41.6, -1.2, 2.4, 2.4, 2.4), new DiffuseMaterial(Brushes.White)), Transform = head });
			return;
		}
		var red = new DiffuseMaterial(new SolidColorBrush(Color.FromRgb(226, 34, 40)));
		var wool = new DiffuseMaterial(Brushes.White);
		foreach (var h in new[] { new[] { -4.9, 30.6, -4.9, 9.8, 2.2, 9.8, 1 }, new[] { -4.1, 32.8, -4.1, 8.2, 2.6, 8.2, 0 }, new[] { -2.4, 35.4, -3, 6, 2.2, 6, 0 }, new[] { 0.4, 37.6, -2, 4, 1.6, 4, 0 }, new[] { 3.6, 36, -1.6, 3, 3, 3, 1 } })
			Body.Children.Add(new ModelVisual3D { Content = new GeometryModel3D(Blocks.Box(h[0], h[1], h[2], h[3], h[4], h[5]), h[6] == 1 ? wool : red), Transform = head });
	}

	void Part(Material m, double x, double y, double z, double w, double h, double d, double u, double v, Transform3D move, double more) {
		var mesh = Blocks.Box(x, y, z, w, h, d, u, v, 64, 64);
		if (more > 0) {
			mesh = mesh.Clone();
			for (int i = 0; i < mesh.Positions.Count; i++) {
				Point3D p = mesh.Positions[i];
				mesh.Positions[i] = new Point3D(p.X + (p.X > x + w / 2 ? more : -more), p.Y + (p.Y > y + h / 2 ? more : -more), p.Z + (p.Z > z + d / 2 ? more : -more));
			}
			mesh.Freeze();
		}
		var part = new ModelVisual3D { Content = new GeometryModel3D(mesh, m) };
		if (move != null) part.Transform = move;
		Body.Children.Add(part);
	}

	public void Hop(double speed = 5.2) {
		if (Ui.Calm || air) return;
		air = true;
		fall = speed;
	}

	int moves;

	/// The next one of three.
	public void Move() {
		int now = moves++ % 3;
		if (now == 0) {
			Wave();
			Hop(3.6);
		} else if (now == 1) Twist();
		else Swing();
	}

	/// Once around in the air.
	public void Twist() {
		Hop(5.6);
		flip = 360;
	}

	/// Both arms up and down in turn.
	public void Swing() {
		swing = 2.4;
	}

	/// From high above.
	public void Arrive() {
		if (Ui.Calm) return;
		high = 5;
		fall = 0;
		air = true;
	}

	public void Home() {
		X = Z = high = fall = 0;
		air = false;
	}

	public void Wave() {
		wave = 1.9;
	}

	/// Turned by hand, for a figure that is shown on its own.
	public double Turned;

	public void Step(double t, double d, Point eye, bool run) {
		bool walk = GoX != 0 || GoZ != 0;
		if (walk) {
			double len = Math.Sqrt(GoX * GoX + GoZ * GoZ);
			X += GoX / len * d * 2.4;
			Z += GoZ / len * d * 2.4;
		}
		bool ground = X * X + Z * Z < 4.4;
		if (!ground && !air && high <= 0) {
			air = true;
			fall = 0;
		}
		if (high < -7) {
			// Over the edge: back in from above.
			X = Z = 0;
			high = 4.6;
			fall = -1;
			if (Fell != null) Fell();
		}
		if (air) {
			fall -= d * 15;
			high += fall * d;
			if (high <= 0 && high > -0.5 && ground) {
				high = 0;
				air = false;
				press = 1;
				if (Landed != null) Landed();
			}
		}
		press *= Math.Exp(-d * 9);
		up.OffsetY = high;
		up.OffsetX = X;
		up.OffsetZ = Z;
		squash.ScaleY = 1 - press * 0.22 - (Dance && !run ? Math.Abs(Math.Sin(t * 5.2)) * 0.07 : 0) + (air ? 0.05 : 0) + (Ui.Calm ? 0 : Math.Sin(t * 2) * 0.006);
		squash.ScaleX = squash.ScaleZ = 1 + press * 0.13;
		double k = Math.Min(1, d * 7), want = run ? 0 : eye.X * 22;
		if (walk) {
			run = true;
			double face = Math.Atan2(GoX, GoZ) * 180 / Math.PI, by = ((face - side) % 360 + 540) % 360 - 180;
			side += by * Math.Min(1, d * 12);
		} else side += ((((want * 0.55 - side) % 360) + 540) % 360 - 180) * k;
		flip *= Math.Exp(-d * 5);
		if (flip < 1) flip = 0;
		whole.Angle = side + flip + Turned;
		headY.Angle += (want * 1.5 - headY.Angle) * k;
		headX.Angle += (eye.Y * 24 - headX.Angle) * k;
		wave = Math.Max(0, wave - d);
		swing = Math.Max(0, swing - d);
		double step = run ? Math.Sin(t * 13) * 52 : air ? 28 : Ui.Calm ? 0 : Math.Sin(t * 1.5) * 3, fast = Math.Min(1, d * (run ? 20 : 8));
		legR.Angle += (step - legR.Angle) * fast;
		legL.Angle += (-step - legL.Angle) * fast;
		double beat = Math.Sin(t * (Dance ? 8 : 11)) * 38 - 72;
		bool up2 = swing > 0 || Dance && !run && !air;
		armL.Angle += ((up2 ? beat : air ? -150 : step) - armL.Angle) * fast;
		armR.Angle += ((wave > 0 ? 0 : up2 ? -144 - beat : air ? -150 : -step) - armR.Angle) * fast;
		waveR.Angle += ((wave > 0 ? -150 + Math.Sin(t * 14) * 18 : -2) - waveR.Angle) * Math.Min(1, d * 12);
	}
}

/// Every instance is an island of its own in the sky. They pass by like cards; you stand on the chosen one.
class Isles : Grid {
	/// Top, side of the top, below, deep down, trunk, crown.
	static readonly string[][] Lands = {
		new[] { "snow", "snow", "dirt", "stone", "spruce_log", "moss_block" },
		new[] { "crimson_nylium", "crimson_nylium_side", "netherrack", "netherrack", "crimson_stem", "nether_wart_block" },
		new[] { "moss_block", "moss_block", "dirt", "stone", "cherry_log", "cherry_leaves" },
		new[] { "end_stone", "end_stone", "end_stone", "end_stone", "purpur_block", "purpur_block" },
		new[] { "warped_nylium", "warped_nylium_side", "netherrack", "netherrack", "warped_stem", "warped_wart_block" },
		new[] { "sculk", "sculk", "deepslate", "deepslate", "amethyst_block", "amethyst_block" },
		new[] { "moss_block", "moss_block", "dirt", "stone", "oak_log", "azalea_leaves" }
	};
	static readonly Dictionary<string, Color> Plain = new Dictionary<string, Color> { { "snow", Colors.White }, { "dirt", Color.FromRgb(134, 96, 67) }, { "stone", Color.FromRgb(126, 126, 126) }, { "moss_block", Color.FromRgb(89, 110, 45) }, { "netherrack", Color.FromRgb(98, 38, 38) }, { "end_stone", Color.FromRgb(220, 223, 158) }, { "cherry_leaves", Color.FromRgb(229, 173, 194) }, { "sculk", Color.FromRgb(13, 30, 36) }, { "warped_nylium", Color.FromRgb(43, 114, 101) }, { "crimson_nylium", Color.FromRgb(131, 31, 31) } };
	static readonly Dictionary<string, Model3D> Built = new Dictionary<string, Model3D>();
	const double Fov = 48, High = 2.35, Away = 11.6, Tip = 0.12, Block = 0.5;

	class Isle {
		public ModelVisual3D Body;
		public TranslateTransform3D At = new TranslateTransform3D();
		public AxisAngleRotation3D Turn = new AxisAngleRotation3D(new Vector3D(0, 1, 0), 0);
		public Border Tag, Hit;
		public double Seed;
		public bool Shown;
	}

	readonly List<Isle> isles = new List<Isle>();
	readonly Viewport3D view = new Viewport3D { ClipToBounds = false, IsHitTestVisible = false };
	readonly Canvas over = new Canvas();
	readonly PerspectiveCamera eye;
	readonly DirectionalLight flash = new DirectionalLight(Colors.Black, new Vector3D(0.2, -0.5, 1)), front = new DirectionalLight(Colors.Black, new Vector3D(-0.2, -0.6, -1));
	double side;
	readonly Stopwatch clock = Stopwatch.StartNew();
	readonly Spring slide;
	readonly Action<int> pick;
	public readonly Figure Who = new Figure();
	readonly Border whoTag;
	double at, last, turned;
	public double At { get { return at; } }
	/// Whether nothing slides or fades in any more.
	public bool Rests { get { return Math.Abs(at - chosen) < 0.01 && Opacity > 0.99 && clock.Elapsed.TotalSeconds > 1; } }
	int chosen;
	public Point Eye;
	public bool Run;
	/// A click on nothing, and a figure of the year that was hit.
	public Action<Point> Sky;
	public Action<int, Point> Struck;
	public Action Tunes;
	public readonly Toy Tnt = new Toy("tnt_side", "tnt_top", 1.32, 0.75), Box = new Toy("jukebox_side", "jukebox_top", -1.32, 0.75);
	readonly List<Digit> year = new List<Digit>();
	readonly List<Border> yearHit = new List<Border>();
	readonly Border tntHit = Spot("Light it"), boxHit = Spot("Music");

	static Border Spot(string tip) {
		return new Border { Background = Brushes.Transparent, Cursor = Cursors.Hand, ToolTip = tip };
	}

	/// Clicks belong to the thing itself, not to the island behind it.
	static void Click(Border b, Action act) {
		b.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { e.Handled = true; };
		b.MouseLeftButtonUp += delegate(object s, MouseButtonEventArgs e) { e.Handled = true; act(); };
		b.MouseEnter += delegate { Sound.Play("hover"); };
	}

	/// The colour of a burst falls on everything that stands here.
	public void Shine(Color c, double k) {
		if (k < 0.01) k = 0;
		Color a = Color.FromRgb((byte) (c.R * k), (byte) (c.G * k), (byte) (c.B * k));
		if (flash.Color == a) return;
		flash.Color = a;
		front.Color = Color.FromRgb((byte) (a.R * 0.55), (byte) (a.G * 0.55), (byte) (a.B * 0.55));
	}

	public void Light() {
		if (Tnt.Fuse > 0 || Tnt.Gone > 0) return;
		Tnt.Fuse = 1.5;
		Sound.Play("tick");
	}

	public void Spin(int n) {
		if (n < year.Count) year[n].Spin();
	}

	void Lay(Border b, double x, double y, double z, double w, double h) {
		double unit;
		Point p = Flat(x, y, z, out unit);
		b.Width = w * unit;
		b.Height = h * unit;
		Canvas.SetLeft(b, p.X - b.Width / 2);
		Canvas.SetTop(b, p.Y - b.Height / 2);
	}

	public static Material Skin(string block) {
		if (Tex.Get("block/" + block) != null) return Blocks.Skin("block/" + block);
		Color c;
		return new DiffuseMaterial(new SolidColorBrush(Plain.TryGetValue(block, out c) ? c : Look.Mix(Look.Now.Accent, Colors.Black, 0.35)));
	}

	/// The blocks of one island. Only faces that can be seen are made.
	static Model3D Land(int kind, int seed) {
		Model3D had;
		string key = kind + " " + seed + " " + Tex.Ready;
		if (Built.TryGetValue(key, out had)) return had;
		string[] look = Lands[kind];
		var r = new Random(seed * 31 + kind);
		var all = new Dictionary<int, int>();
		Func<int, int, int, int> id = (x, y, z) => (x + 16) * 4096 + (y + 32) * 64 + z + 16;
		for (int x = -4; x <= 4; x++)
			for (int z = -4; z <= 4; z++) {
				double far = Math.Sqrt(x * x + z * z) + r.NextDouble() * 0.7 - 0.2;
				if (far > 4.35) continue;
				int deep = (int) Math.Round((1 - far / 4.6) * 6 + r.NextDouble() * 1.6) + 1;
				for (int y = 0; y < deep; y++) all[id(x, -1 - y, z)] = y == 0 ? 0 : y < 2 + r.Next(2) ? 2 : 3;
			}
		Action<int, int, int> tree = (x, z, tall) => {
			for (int y = 0; y < tall; y++) all[id(x, y, z)] = 4;
			if (look[5] == look[4]) return;
			for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy < 2; dy++) if (Math.Abs(dx) + Math.Abs(dz) + dy < 3 && !all.ContainsKey(id(x + dx, tall - 1 + dy, z + dz))) all[id(x + dx, tall - 1 + dy, z + dz)] = 5;
			all[id(x, tall + 1, z)] = look[0] == "snow" ? 0 : 5;
		};
		tree(-3, -1, 2 + r.Next(2));
		if (look[5] == look[4]) tree(3, -1, 1);
		else all[id(3, 0, -1)] = 4;
		if (look[5] == look[4]) tree(-2, -3, 1);
		var parts = new Dictionary<string, MeshGeometry3D>();
		foreach (var p in all) {
			int x = p.Key / 4096 - 16, y = p.Key / 64 % 64 - 32, z = p.Key % 64 - 16;
			for (int side = 0; side < 6; side++) {
				int nx = side == 0 ? 1 : side == 1 ? -1 : 0, ny = side == 2 ? 1 : side == 3 ? -1 : 0, nz = side == 4 ? 1 : side == 5 ? -1 : 0;
				if (all.ContainsKey(id(x + nx, y + ny, z + nz))) continue;
				string name = look[p.Value == 0 && side < 2 | p.Value == 0 && side > 3 ? 1 : p.Value == 0 && side == 3 ? 2 : p.Value];
				MeshGeometry3D m;
				if (!parts.TryGetValue(name, out m)) parts[name] = m = new MeshGeometry3D();
				Vector3D n = new Vector3D(nx, ny, nz), u = ny != 0 ? new Vector3D(1, 0, 0) : new Vector3D(nz, 0, -nx), v = Vector3D.CrossProduct(n, u);
				int from = m.Positions.Count;
				var mid = new Point3D(x, y + 0.5, z) + n * 0.5;
				foreach (var c in new[] { new[] { -1, -1 }, new[] { 1, -1 }, new[] { 1, 1 }, new[] { -1, 1 } }) {
					Point3D q = mid + u * (c[0] * 0.5) + v * (c[1] * 0.5);
					m.Positions.Add(new Point3D(q.X * Block, q.Y * Block, q.Z * Block));
					m.Normals.Add(n);
					m.TextureCoordinates.Add(new Point((c[0] + 1) * 0.5, (1 - c[1]) * 0.5));
				}
				foreach (int i in new[] { 0, 1, 2, 0, 2, 3 }) m.TriangleIndices.Add(from + i);
			}
		}
		var g = new Model3DGroup();
		foreach (var p in parts.OrderBy(p => p.Key.EndsWith("leaves") ? 1 : 0)) {
			p.Value.Freeze();
			g.Children.Add(new GeometryModel3D(p.Value, Skin(p.Key)));
		}
		g.Freeze();
		return Built[key] = g;
	}

	public Isles(string[] names, int chosen, Account acc, Action<int> pick) {
		this.pick = pick;
		this.chosen = chosen;
		at = chosen;
		slide = new Spring(chosen, 70, 13, v => at = v);
		view.Camera = eye = new PerspectiveCamera(new Point3D(0, High, Away), new Vector3D(0, -Tip, -1), new Vector3D(0, 1, 0), Fov);
		var lights = new Model3DGroup();
		lights.Children.Add(new AmbientLight(Look.Mix(Color.FromRgb(150, 148, 158), Look.Now.Accent, 0.10)));
		lights.Children.Add(new DirectionalLight(Color.FromRgb(158, 150, 136), new Vector3D(-0.55, -1, -0.75)));
		lights.Children.Add(flash);
		lights.Children.Add(front);
		view.Children.Add(new ModelVisual3D { Content = lights });
		for (int i = 0; i < Math.Max(1, names.Length); i++) {
			int n = i;
			var it = new Isle { Seed = i * 1.7 };
			it.Body = new ModelVisual3D { Content = Land(i % Lands.Length, i), Transform = new Transform3DGroup { Children = { new RotateTransform3D(it.Turn), it.At } } };
			isles.Add(it);
			if (names.Length == 0) continue;
			it.Hit = new Border { Background = Brushes.Transparent, Cursor = Cursors.Hand };
			it.Hit.MouseLeftButtonUp += delegate { if (dragged < 8 && n != this.chosen) pick(n); };
			it.Hit.MouseEnter += delegate { it.Tag.Background = new SolidColorBrush(Color.FromArgb(235, 14, 14, 18)); Sound.Play("hover"); };
			it.Hit.MouseLeave += delegate { it.Tag.Background = new SolidColorBrush(Color.FromArgb(150, 14, 14, 18)); };
			it.Tag = Label(names[i]);
			it.Tag.Cursor = Cursors.Hand;
			it.Tag.MouseLeftButtonUp += delegate(object s, MouseButtonEventArgs e) { e.Handled = true; if (n != this.chosen) pick(n); };
			over.Children.Add(it.Hit);
			over.Children.Add(it.Tag);
		}
		if (NewYear.On) for (int i = 0; i < 4; i++) {
			int n = i;
			var figure = new Digit(i);
			year.Add(figure);
			view.Children.Add(figure.Body);
			var hit = Spot("Hit me");
			hit.MouseEnter += delegate { figure.Hover(true); };
			hit.MouseLeave += delegate { figure.Hover(false); };
			Click(hit, delegate {
				figure.Spin();
				if (Struck != null) Struck(n, hit.TranslatePoint(new Point(hit.ActualWidth / 2, hit.ActualHeight / 2), Fx.Layer));
			});
			yearHit.Add(hit);
			over.Children.Insert(0, hit);
		}
		view.Children.Add(Tnt.Body);
		view.Children.Add(Box.Body);
		view.Children.Add(Who.Body);
		Who.Wear(acc);
		whoTag = Label(acc == null ? "You" : acc.Name);
		whoTag.IsHitTestVisible = false;
		over.Children.Add(whoTag);
		over.Children.Add(tntHit);
		over.Children.Add(boxHit);
		Click(tntHit, Light);
		Click(boxHit, delegate { if (Tunes != null) Tunes(); });
		Children.Add(view);
		Children.Add(over);
		Background = Brushes.Transparent;
		// Pull the islands along by hand; a click on yourself gets a wave.
		MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) {
			grip = e.GetPosition(this).X;
			dragged = 0;
			held = true;
			e.Handled = true;
		};
		MouseMove += delegate(object s, MouseEventArgs e) {
			if (!held) return;
			if (e.LeftButton != MouseButtonState.Pressed) {
				Release();
				return;
			}
			double x = e.GetPosition(this).X;
			dragged += Math.Abs(x - grip);
			if (dragged > 8 && isles.Count > 1) slide.Put(Math.Max(-0.4, Math.Min(isles.Count - 0.6, at - (x - grip) / 330)));
			grip = x;
		};
		MouseLeftButtonUp += delegate(object s, MouseButtonEventArgs e) {
			if (!held) return;
			bool still = dragged < 8;
			Release();
			Point p = e.GetPosition(this);
			if (!still) return;
			double unit;
			Point me = Flat(Who.X, 1, Who.Z, out unit);
			if (Math.Abs(p.X - me.X) < unit * 0.6 && Math.Abs(p.Y - me.Y) < unit * 1.3) Greet();
			else if (Sky != null) Sky(TranslatePoint(p, Fx.Layer));
		};
		MouseLeave += delegate { if (held) Release(); };
		MouseWheel += delegate(object s, MouseWheelEventArgs e) {
			int to = this.chosen + (e.Delta < 0 ? 1 : -1);
			if (to >= 0 && to < names.Length && Math.Abs(at - this.chosen) < 0.6) pick(to);
		};
		Loaded += delegate { CompositionTarget.Rendering += Tick; };
		Unloaded += delegate { CompositionTarget.Rendering -= Tick; };
	}

	double grip, dragged;
	bool held;

	void Release() {
		held = false;
		int to = (int) Math.Max(0, Math.Min(isles.Count - 1, Math.Round(at)));
		if (dragged > 8 && to != chosen) pick(to);
		else slide.To(chosen);
	}

	public void Greet() {
		Who.Move();
		Sound.Play("open");
	}

	static Border Label(string name) {
		var t = Ui.Text(name, 14, "#FFFFFF", true);
		t.HorizontalAlignment = HorizontalAlignment.Center;
		return new Border { CornerRadius = new CornerRadius(13), BorderBrush = new SolidColorBrush(Color.FromArgb(70, 255, 255, 255)), BorderThickness = new Thickness(1), Background = new SolidColorBrush(Color.FromArgb(130, 20, 18, 34)), Padding = new Thickness(11, 3, 11, 4), Child = t };
	}

	public void To(int n) {
		chosen = n;
		slide.To(n);
		Who.X = Who.Z = 0;
		Who.Hop();
	}

	/// Where a point of the scene is on the screen, and how large one unit is there.
	Point Flat(double x, double y, double z, out double unit) {
		double len = Math.Sqrt(1 + Tip * Tip), dy = y - High, dz = z - Away, deep = (-dy * Tip - dz) / len, up = (dy - dz * Tip) / len;
		unit = ActualWidth / 2 / Math.Tan(Fov * Math.PI / 360) / Math.Max(0.1, deep);
		return new Point(ActualWidth / 2 + (x - side) * unit, ActualHeight / 2 - up * unit);
	}

	static void Put(FrameworkElement e, Point at) {
		Canvas.SetLeft(e, at.X - e.ActualWidth / 2);
		Canvas.SetTop(e, at.Y);
	}

	void Tick(object s, EventArgs e) {
		double t = clock.Elapsed.TotalSeconds, d = t - last;
		var w = Window.GetWindow(this);
		if (w != null && (w.WindowState == WindowState.Minimized || !w.IsActive && d < 0.05)) return;
		if (d < 0.012) return;
		last = t;
		d = Math.Min(d, 0.1);
		side += (Eye.X * 0.75 - side) * Math.Min(1, d * 2.6);
		eye.Position = new Point3D(side, High, Away);
		turned += (Eye.X * 16 - turned) * Math.Min(1, d * 3);
		double unit;
		for (int i = 0; i < isles.Count; i++) {
			Isle it = isles[i];
			double k = i - at, far = Math.Abs(k);
			bool show = far < 2.7;
			if (show != it.Shown) {
				it.Shown = show;
				// Clear leaves and the figure come after everything solid.
				if (show) view.Children.Insert(1, it.Body);
				else view.Children.Remove(it.Body);
			}
			double x = k * 5.9, z = -5.4 * Math.Min(far, 1) - 2.6 * Math.Max(0, far - 1), y = (Ui.Calm ? 0 : Math.Sin(t * 0.8 + it.Seed) * 0.09 * Math.Min(1, far)) + Math.Min(far, 1) * 0.55;
			it.At.OffsetX = x;
			it.At.OffsetY = y;
			it.At.OffsetZ = z;
			it.Turn.Angle = 18 + k * 40 + turned * Math.Max(0, 1 - far);
			if (it.Tag == null) continue;
			Point p = Flat(x, y + 2.75, z, out unit);
			Put(it.Tag, Flat(x, y - 0.8, z + 2, out unit));
			Flat(x, y, z, out unit);
			it.Tag.Opacity = show ? Math.Max(0, Math.Min(1, far * 2 - 0.8)) : 0;
			it.Tag.IsHitTestVisible = it.Tag.Opacity > 0.3;
			it.Hit.Visibility = show && far > 0.5 ? Visibility.Visible : Visibility.Collapsed;
			it.Hit.Width = unit * 4;
			it.Hit.Height = unit * 4;
			Canvas.SetLeft(it.Hit, p.X - unit * 2);
			Canvas.SetTop(it.Hit, p.Y + 20);
		}
		Who.Step(t, d, Eye, Run);
		Put(whoTag, Flat(Who.X, 2.45 + (NewYear.On ? 0.25 : 0), Who.Z, out unit));
		// The toys ride on whichever island is below.
		Tnt.Step(t, d);
		Box.Step(t, d);
		Lay(tntHit, Tnt.X, 0.3, Tnt.Z, 0.95, 0.95);
		Lay(boxHit, Box.X, 0.3, Box.Z, 0.95, 0.95);
		for (int i = 0; i < year.Count; i++) {
			year[i].Step(t, Eye);
			Lay(yearHit[i], year[i].X, Digit.Y, Digit.Z, Digit.Cell * 5, Digit.Cell * 7);
		}
	}
}

/// One figure on its own, to turn around and to look at.
class Mirror : Grid {
	public readonly Figure Who = new Figure();
	readonly Stopwatch clock = Stopwatch.StartNew();
	double last, grip, moved, spin;
	Point eye;

	public Mirror(double w, double h, Account acc) {
		Width = w;
		Height = h;
		Background = Brushes.Transparent;
		Cursor = Cursors.Hand;
		ToolTip = "Drag to turn, click for a move";
		var view = new Viewport3D { IsHitTestVisible = false, Camera = new PerspectiveCamera(new Point3D(0, 1.35, 6.2), new Vector3D(0, -0.03, -1), new Vector3D(0, 1, 0), 27) };
		var lights = new Model3DGroup();
		lights.Children.Add(new AmbientLight(Color.FromRgb(140, 138, 150)));
		lights.Children.Add(new DirectionalLight(Color.FromRgb(150, 144, 132), new Vector3D(-0.5, -0.8, -0.9)));
		view.Children.Add(new ModelVisual3D { Content = lights });
		view.Children.Add(new ModelVisual3D { Content = new GeometryModel3D(Blocks.Box(-0.8, -0.8, -0.8, 1.6, 0.8, 1.6), Isles.Skin("gold_block")) });
		view.Children.Add(Who.Body);
		Who.Wear(acc);
		Children.Add(view);
		MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { grip = e.GetPosition(this).X; moved = 0; CaptureMouse(); e.Handled = true; };
		MouseMove += delegate(object s, MouseEventArgs e) {
			Point p = e.GetPosition(this);
			eye = new Point(p.X / w * 2 - 1, p.Y / h * 2 - 0.7);
			if (!IsMouseCaptured) return;
			spin = (p.X - grip) * 0.9;
			Who.Turned += spin;
			moved += Math.Abs(p.X - grip);
			grip = p.X;
		};
		MouseLeftButtonUp += delegate(object s, MouseButtonEventArgs e) {
			ReleaseMouseCapture();
			if (moved < 5) Who.Move();
		};
		MouseLeave += delegate { eye = new Point(); };
		Loaded += delegate { CompositionTarget.Rendering += Tick; };
		Unloaded += delegate { CompositionTarget.Rendering -= Tick; };
	}

	void Tick(object s, EventArgs e) {
		double t = clock.Elapsed.TotalSeconds, d = t - last;
		if (d < 0.012) return;
		last = t;
		d = Math.Min(0.1, d);
		if (!IsMouseCaptured) {
			Who.Turned += spin;
			spin *= Math.Exp(-d * 3);
		}
		Who.Step(t, d, eye, false);
	}
}
