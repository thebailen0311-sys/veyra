using System;
using System.Collections.Generic;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Media3D;

/// The turn of the year: how long it still takes, and what the figures look like.
static class NewYear {
	public static Func<DateTime> Clock = () => DateTime.Now;
	public static readonly DateTime Zero = new DateTime(2027, 1, 1);
	static readonly string[][] Shapes = {
		new[] { "01110", "10001", "00001", "00110", "01000", "10001", "11111" },
		new[] { "01110", "10001", "10011", "10101", "11001", "10001", "01110" },
		new[] { "01110", "10001", "00001", "00110", "01000", "10001", "11111" },
		new[] { "11111", "10001", "00001", "00010", "00100", "00100", "00100" }
	};
	static readonly string[] Creeper = { "11111111", "11111111", "10011001", "10011001", "11100111", "11000011", "11000011", "11011011" };

	/// Shown while the season lasts, unless somebody wants Christmas.
	public static bool On {
		get { return Prefs.Festive && Look.Now.Name != "Christmas"; }
	}

	public static bool Here {
		get { return Clock() >= Zero; }
	}

	public static string Left {
		get {
			TimeSpan t = Zero - Clock();
			if (t <= TimeSpan.Zero) return "Happy New Year!";
			return (t.Days > 0 ? t.Days + "d " : "") + t.Hours.ToString("00") + "h " + t.Minutes.ToString("00") + "m " + t.Seconds.ToString("00") + "s";
		}
	}

	/// The dots of a figure, from its middle, one unit apart.
	public static List<Point> Dots(int figure) {
		var rows = figure < 0 ? Creeper : Shapes[figure];
		var list = new List<Point>();
		for (int y = 0; y < rows.Length; y++) for (int x = 0; x < rows[y].Length; x++) if (rows[y][x] == '1') list.Add(new Point(x - (rows[y].Length - 1) / 2.0, y - (rows.Length - 1) / 2.0));
		return list;
	}

	/// All four figures in one row.
	public static List<Point> Year() {
		var list = new List<Point>();
		for (int i = 0; i < 4; i++) foreach (Point p in Dots(i)) list.Add(new Point(p.X + (i - 1.5) * 6.4, p.Y));
		return list;
	}
}

/// Rockets of square sparks: they climb, burst into balls, rings, creepers or the year, and fall.
class Fireworks {
	class Spark {
		public double X, Y, U, V, Age, Life, Size, Drag, Fall;
		public int Hue;
		public bool Trail;
	}

	class Rocket {
		public double X, Y, U, V, Goal, Wait, Size;
		public int Hue, Kind;
		public bool Loud;
	}

	static readonly Color[] Hues = { Color.FromRgb(255, 214, 92), Color.FromRgb(255, 92, 168), Color.FromRgb(96, 214, 255), Color.FromRgb(176, 116, 255), Color.FromRgb(130, 255, 158), Color.FromRgb(255, 255, 255), Color.FromRgb(255, 128, 74) };
	const int Steps = 10;
	static readonly Brush[] Paints = Make();
	readonly List<Spark> sparks = new List<Spark>();
	readonly List<Rocket> rockets = new List<Rocket>();
	readonly Random dice = new Random();
	double next = 1.2, lamps = 1;
	/// How bright the last burst still is, and in which colour.
	public double Glow;
	public Color Tone = Colors.White;
	/// Lanterns that rise through the sky and want to be hit.
	readonly List<double[]> lanterns = new List<double[]>();
	/// Where one was hit.
	public Action<Point> Popped;
	/// Whether rockets go up by themselves.
	public bool Auto;

	public int Count {
		get { return sparks.Count + rockets.Count; }
	}

	static Brush[] Make() {
		var all = new Brush[Hues.Length * Steps];
		for (int h = 0; h < Hues.Length; h++) for (int a = 0; a < Steps; a++) {
			Color c = Hues[h];
			var b = new SolidColorBrush(Color.FromArgb((byte) (255 * (a + 1) / Steps), c.R, c.G, c.B));
			b.Freeze();
			all[h * Steps + a] = b;
		}
		return all;
	}

	/// One rocket to this place. Kind: 0 ball, 1 ring, 2 double, 3 creeper, 4 the year.
	public void Send(double x, double y, double floor, int kind = -1, double wait = 0, bool loud = false, double size = 1) {
		if (rockets.Count > 30) return;
		double far = Math.Max(60, floor - y), speed = Math.Sqrt(2 * 520 * far);
		rockets.Add(new Rocket { X = x + (dice.NextDouble() - 0.5) * 60, Y = floor, U = 0, V = -speed, Goal = x, Wait = wait, Hue = dice.Next(Hues.Length), Kind = kind < 0 ? new[] { 0, 0, 0, 1, 1, 2, 2, 3 }[dice.Next(8)] : kind, Loud = loud, Size = size });
	}

	public void Finale(double w, double h) {
		for (int i = 0; i < 16; i++) Send(w * (0.08 + 0.84 * dice.NextDouble()), h * (0.12 + 0.4 * dice.NextDouble()), h, -1, i * 0.09, i % 4 == 0);
		Send(w * 0.5, h * 0.3, h, 4, 2.3, true, 1.4);
	}

	void Add(double x, double y, double u, double v, double life, double size, int hue, double drag, double fall, bool trail) {
		if (sparks.Count < 2200) sparks.Add(new Spark { X = x, Y = y, U = u, V = v, Life = life, Size = size, Hue = hue, Drag = drag, Fall = fall, Trail = trail });
	}

	void Burst(Rocket r) {
		if (r.Loud) Sound.Play("open");
		Glow = 1;
		Tone = Hues[r.Hue];
		// A burst takes the lanterns around it along.
		foreach (double[] l in lanterns.Where(l => Math.Abs(l[0] - r.X) < 95 && Math.Abs(l[1] - r.Y) < 95).ToList()) Pop(l);
		if (r.Kind >= 3) {
			// Drawn in the air: every spark flies to its place in the picture and hangs there for a while.
			var dots = r.Kind == 3 ? NewYear.Dots(-1) : NewYear.Year();
			double cell = (r.Kind == 3 ? 20 : 17) * r.Size;
			foreach (Point p in dots) Add(r.X, r.Y, p.X * cell * 3.2, p.Y * cell * 3.2, 1.9 + dice.NextDouble() * 0.7, r.Kind == 3 ? 9 : 10, r.Kind == 3 ? 4 : 0, 3.2, 16, false);
			return;
		}
		int n = r.Kind == 1 ? 60 : 130;
		double fast = (430 + dice.NextDouble() * 190) * r.Size, lean = dice.NextDouble() * 0.7 + 0.3;
		for (int i = 0; i < n; i++) {
			double a = Math.PI * 2 * i / n, k = r.Kind == 1 ? 1 : Math.Sqrt(dice.NextDouble());
			Add(r.X, r.Y, Math.Cos(a) * fast * k, Math.Sin(a) * fast * k * (r.Kind == 1 ? lean : 1), 1.4 + dice.NextDouble() * 1.1, 5 + dice.Next(3) * 2, r.Kind == 2 && k < 0.6 ? (r.Hue + 2) % Hues.Length : r.Hue, 2.1, 110, i % 3 == 0);
		}
		for (int i = 0; i < 10; i++) Add(r.X, r.Y, (dice.NextDouble() - 0.5) * 80, (dice.NextDouble() - 0.5) * 80, 0.35, 14, 5, 2, 0, false);
	}

	void Pop(double[] l) {
		lanterns.Remove(l);
		int hue = (int) l[3];
		for (int i = 0; i < 34; i++) {
			double a = dice.NextDouble() * Math.PI * 2, v = 60 + dice.NextDouble() * 240;
			Add(l[0], l[1], Math.Cos(a) * v, Math.Sin(a) * v, 0.7 + dice.NextDouble() * 0.6, 5 + dice.Next(3) * 2, i % 3 == 0 ? 5 : hue, 2, 240, false);
		}
		if (Popped != null) Popped(new Point(l[0], l[1]));
	}

	/// A click in the sky: true when it met a lantern.
	public bool Shot(Point p) {
		double[] hit = lanterns.FirstOrDefault(l => Math.Abs(l[0] - p.X) < 30 && Math.Abs(l[1] - p.Y) < 36);
		if (hit == null) return false;
		Pop(hit);
		return true;
	}

	public void Lantern(double x, double y) {
		lanterns.Add(new[] { x, y, dice.NextDouble() * 6.28, new[] { 0.0, 6, 1, 3 }[dice.Next(4)], 26 + dice.NextDouble() * 34 });
	}

	/// Gold dust behind the mouse.
	public void Dust(Point p) {
		if (!Ui.Calm) Add(p.X + dice.Next(-4, 5), p.Y + dice.Next(-4, 5), (dice.NextDouble() - 0.5) * 40, 10, 0.55 + dice.NextDouble() * 0.4, 3 + dice.Next(2) * 2, dice.Next(3) == 0 ? 1 : 0, 1.5, 90, false);
	}

	public void Step(double d, double w, double h) {
		Glow *= Math.Exp(-d * 3.2);
		if (Auto && (lamps -= d) < 0 && lanterns.Count < 7) {
			lamps = 1.1 + dice.NextDouble() * 1.6;
			Lantern(w * (0.04 + 0.92 * dice.NextDouble()), h + 40);
		}
		foreach (double[] l in lanterns) {
			l[2] += d;
			l[1] -= l[4] * d;
			l[0] += Math.Sin(l[2] * 0.9) * 14 * d;
		}
		lanterns.RemoveAll(l => l[1] < -50);
		if (Auto && !Ui.Calm && (next -= d) < 0) {
			next = 0.9 + dice.NextDouble() * 2.4;
			Send(w * (0.05 + 0.9 * dice.NextDouble()), h * (0.1 + 0.35 * dice.NextDouble()), h);
		}
		for (int i = rockets.Count - 1; i >= 0; i--) {
			Rocket r = rockets[i];
			if ((r.Wait -= d) > 0) continue;
			r.V += 520 * d;
			r.Y += r.V * d;
			r.X += (r.Goal - r.X) * Math.Min(1, d * 2.5);
			Add(r.X, r.Y, (dice.NextDouble() - 0.5) * 34, 60, 0.45, 4, dice.Next(2) == 0 ? 0 : 5, 1, 60, false);
			if (r.V < -40) continue;
			rockets.RemoveAt(i);
			Burst(r);
		}
		for (int i = sparks.Count - 1; i >= 0; i--) {
			Spark s = sparks[i];
			if ((s.Age += d) > s.Life) {
				sparks[i] = sparks[sparks.Count - 1];
				sparks.RemoveAt(sparks.Count - 1);
				continue;
			}
			double slow = Math.Exp(-s.Drag * d);
			s.U *= slow;
			s.V = s.V * slow + s.Fall * d;
			s.X += s.U * d;
			s.Y += s.V * d;
		}
	}

	public void Draw(DrawingContext dc) {
		foreach (double[] l in lanterns) {
			// A paper lantern: a glow, the shade in three widths, the flame.
			int hue = (int) l[3] * Steps;
			double x = Math.Round(l[0]), y = Math.Round(l[1]);
			dc.DrawRectangle(Paints[hue + 1], null, new Rect(x - 34, y - 34, 68, 68));
			dc.DrawRectangle(Paints[hue + 1], null, new Rect(x - 26, y - 26, 52, 52));
			dc.DrawRectangle(Paints[hue + 7], null, new Rect(x - 12, y - 22, 24, 4));
			dc.DrawRectangle(Paints[hue + 9], null, new Rect(x - 16, y - 18, 32, 28));
			dc.DrawRectangle(Paints[hue + 7], null, new Rect(x - 12, y + 10, 24, 4));
			dc.DrawRectangle(Paints[5 * Steps + 8], null, new Rect(x - 6, y - 6 + Math.Sin(l[2] * 9) * 1.5, 12, 14));
		}
		foreach (Spark s in sparks) {
			double left = 1 - s.Age / s.Life;
			int a = Math.Max(0, Math.Min(Steps - 1, (int) (Math.Min(1, left * 2.2) * Steps)));
			double size = s.Size * (0.5 + 0.5 * left);
			dc.DrawRectangle(Paints[s.Hue * Steps + a], null, new Rect(Math.Round(s.X - size / 2), Math.Round(s.Y - size / 2), size, size));
			if (!s.Trail) continue;
			for (int k = 1; k < 4; k++) dc.DrawRectangle(Paints[s.Hue * Steps + Math.Max(0, a - k * 2)], null, new Rect(s.X - s.U * k * 0.03 - size / 2, s.Y - s.V * k * 0.03 - size / 2, size * (1 - k * 0.2), size * (1 - k * 0.2)));
		}
	}
}

/// One figure of the year, built from blocks of gold. It leans to the mouse and spins when it is hit.
class Digit {
	public readonly ModelVisual3D Body = new ModelVisual3D();
	readonly AxisAngleRotation3D turn = new AxisAngleRotation3D(new Vector3D(0, 1, 0), 0);
	readonly TranslateTransform3D at = new TranslateTransform3D();
	readonly Spring lift, spin;
	readonly double seed;
	public readonly double X;
	public const double Y = 2.5, Z = -4.2, Cell = 0.31;

	public Digit(int n) {
		seed = n;
		X = new[] { -3.85, -1.85, 1.85, 3.85 }[n];
		var g = new Model3DGroup();
		Material gold = Isles.Skin("gold_block");
		foreach (Point p in NewYear.Dots(n)) g.Children.Add(new GeometryModel3D(Blocks.Box((p.X - 0.5) * Cell, (-p.Y - 0.5) * Cell, -Cell * 0.7, Cell, Cell, Cell * 1.4), gold));
		g.Freeze();
		Body.Content = g;
		Body.Transform = new Transform3DGroup { Children = { new RotateTransform3D(turn), at } };
		lift = new Spring(0, 160, 9, v => { });
		spin = new Spring(0, 26, 5.2, v => { });
	}

	public void Hover(bool on) {
		lift.To(on ? 0.34 : 0);
	}

	public void Spin() {
		spin.To(spin.Goal + 360);
		lift.Kick(6);
	}

	public void Step(double t, Point eye) {
		at.OffsetX = X;
		at.OffsetY = Y + lift.At + (Ui.Calm ? 0 : Math.Sin(t * 1.1 + seed * 0.9) * 0.10);
		at.OffsetZ = Z;
		turn.Angle = spin.At + eye.X * 24 + (Ui.Calm ? 0 : Math.Sin(t * 0.7 + seed) * 6);
	}
}

/// Things on the island to play with: a block of TNT and a jukebox.
class Toy {
	public readonly ModelVisual3D Body = new ModelVisual3D();
	readonly ScaleTransform3D size = new ScaleTransform3D(1, 1, 1);
	readonly TranslateTransform3D move = new TranslateTransform3D();
	readonly GeometryModel3D white;
	readonly ModelVisual3D glare = new ModelVisual3D();
	public readonly double X, Z;
	public const double Wide = 0.62;
	public double Fuse, Gone;
	public bool Bounce;
	public Action Bang;

	public Toy(string sides, string top, double x, double z) {
		X = x;
		Z = z;
		var g = new Model3DGroup();
		g.Children.Add(new GeometryModel3D(Blocks.Box(-Wide / 2, 0, -Wide / 2, Wide, Wide, Wide), Isles.Skin(sides)));
		g.Children.Add(new GeometryModel3D(Blocks.Box(-Wide / 2, Wide - 0.01, -Wide / 2, Wide, 0.015, Wide), Isles.Skin(top)));
		Body.Content = g;
		white = new GeometryModel3D(Blocks.Box(-Wide / 2 - 0.01, 0, -Wide / 2 - 0.01, Wide + 0.02, Wide + 0.02, Wide + 0.02), new EmissiveMaterial(Brushes.White));
		glare.Content = null;
		Body.Children.Add(glare);
		Body.Transform = new Transform3DGroup { Children = { new RotateTransform3D(new AxisAngleRotation3D(new Vector3D(0, 1, 0), x < 0 ? 22 : -18)), size, move } };
	}

	public void Step(double t, double d) {
		double s = 1, y = 0;
		bool lit = false;
		if (Fuse > 0) {
			lit = Fuse % 0.36 > 0.18;
			s = 1 + Math.Max(0, 0.3 - Fuse) * 1.2;
			if ((Fuse -= d) <= 0) {
				Gone = 2.4;
				if (Bang != null) Bang();
			}
		}
		if (Gone > 0) {
			Gone -= d;
			s = Gone > 0.4 ? 0.0001 : 1 - Math.Max(0, Gone) / 0.4;
		}
		if (Bounce && !Ui.Calm) {
			double k = Math.Abs(Math.Sin(t * 5.2));
			y = k * 0.09;
			s *= 1 + (1 - k) * 0.05;
		}
		if ((glare.Content != null) != lit) glare.Content = lit ? white : null;
		size.ScaleX = size.ScaleY = size.ScaleZ = s;
		move.OffsetX = X;
		move.OffsetY = y;
		move.OffsetZ = Z;
	}
}
