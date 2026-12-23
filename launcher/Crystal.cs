using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Media3D;

/// The living crystal: two frames of glass turning against each other around a glowing core, with splinters in orbit.
/// It leans toward the mouse, spins up when something important is under the pointer and jumps when it is hit.
class Crystal : Grid {
	/// 1 is calm; the Play button raises it.
	public static double Drive = 1;

	readonly AxisAngleRotation3D outer = Turn(0.3, 1, 0.1), inner = Turn(1, 0.45, -0.3), core = Turn(-0.4, 1, 0.5), leanX = Turn(1, 0, 0), leanY = Turn(0, 1, 0);
	readonly AxisAngleRotation3D[] rings = { Turn(0.25, 1, 0.1), Turn(-0.35, 1, 0.3), Turn(0.1, 1, -0.45) };
	readonly ScaleTransform3D pulse = new ScaleTransform3D(1, 1, 1), beatScale = new ScaleTransform3D(1, 1, 1);
	readonly TranslateTransform hover = new TranslateTransform();
	/// One clock for all of them, so the crystal goes on turning from page to page.
	static readonly Stopwatch clock = Stopwatch.StartNew();
	static double turned = 40;
	readonly AxisAngleRotation3D spin = Turn(0, 1, 0), lid = new AxisAngleRotation3D(new Vector3D(1, 0, 0), 0);
	readonly TranslateTransform3D bob = new TranslateTransform3D();
	readonly List<AxisAngleRotation3D> own = new List<AxisAngleRotation3D>();
	readonly ModelVisual3D gem = new ModelVisual3D();
	readonly double size;
	readonly bool real;
	double open, away;
	double last = clock.Elapsed.TotalSeconds - 0.02, speed = 1, kick, wantX, wantY;
	FrameworkElement watched;

	static AxisAngleRotation3D Turn(double x, double y, double z) {
		return new AxisAngleRotation3D(new Vector3D(x, y, z), 0);
	}

	static void Box(MeshGeometry3D m, double x, double y, double z, double w, double h, double d, Matrix3D at) {
		Vector3D[] ways = { new Vector3D(1, 0, 0), new Vector3D(-1, 0, 0), new Vector3D(0, 1, 0), new Vector3D(0, -1, 0), new Vector3D(0, 0, 1), new Vector3D(0, 0, -1) };
		foreach (Vector3D n in ways) {
			Vector3D u = Math.Abs(n.Y) > 0.5 ? new Vector3D(0, 0, 1) : new Vector3D(0, 1, 0), v = Vector3D.CrossProduct(n, u);
			int b = m.Positions.Count;
			for (int i = 0; i < 4; i++) {
				Vector3D c = n + u * (i == 1 || i == 2 ? 1 : -1) + v * (i > 1 ? 1 : -1);
				m.Positions.Add(at.Transform(new Point3D(x + c.X * w / 2, y + c.Y * h / 2, z + c.Z * d / 2)));
				m.Normals.Add(at.Transform(n));
			}
			foreach (int i in new[] { 0, 2, 1, 0, 3, 2 }) m.TriangleIndices.Add(b + i);
		}
	}

	static MeshGeometry3D Frame(double size, double bar) {
		var m = new MeshGeometry3D();
		double h = size / 2;
		for (int i = -1; i <= 1; i += 2)
			for (int j = -1; j <= 1; j += 2) {
				Box(m, 0, i * h, j * h, size + bar, bar, bar, Matrix3D.Identity);
				Box(m, i * h, 0, j * h, bar, size - bar, bar, Matrix3D.Identity);
				Box(m, i * h, j * h, 0, bar, bar, size - bar, Matrix3D.Identity);
			}
		return m;
	}

	/// The bright lines along the bars of a frame, inside and outside.
	static GeometryModel3D Edges(double size, double bar, Color c) {
		var m = Frame(size + bar, 0.02);
		var n = Frame(size - bar, 0.014);
		int b = m.Positions.Count;
		foreach (Point3D p in n.Positions) m.Positions.Add(p);
		foreach (Vector3D v in n.Normals) m.Normals.Add(v);
		foreach (int i in n.TriangleIndices) m.TriangleIndices.Add(b + i);
		return Model(m, c, Colors.White, 0.8, 20);
	}

	static GeometryModel3D Model(MeshGeometry3D mesh, Color body, Color shine, double glow, double gloss) {
		mesh.Freeze();
		var all = new MaterialGroup();
		all.Children.Add(new DiffuseMaterial(new SolidColorBrush(body)));
		all.Children.Add(new SpecularMaterial(new SolidColorBrush(shine), gloss));
		if (glow > 0) all.Children.Add(new EmissiveMaterial(new SolidColorBrush(Color.FromArgb((byte) (glow * 255), body.R, body.G, body.B))));
		return new GeometryModel3D(mesh, all) { BackMaterial = all };
	}

	static ModelVisual3D Put(Model3D m, params Transform3D[] moves) {
		var t = new Transform3DGroup();
		foreach (Transform3D x in moves) t.Children.Add(x);
		return new ModelVisual3D { Content = m, Transform = t };
	}

	/// One glass cube is drawn in two goes: what faces away first, what faces us after everything inside.
	static ModelVisual3D Side(MeshGeometry3D mesh, Material skin, bool near, Transform3D[] moves) {
		return Put(near ? new GeometryModel3D(mesh, skin) : new GeometryModel3D { Geometry = mesh, BackMaterial = skin }, moves);
	}

	/// The end crystal of the game over snowy obsidian, with the Christmas chest and things worth having around it.
	void Scene(ModelVisual3D body) {
		const double S = 1.5;
		RotateTransform3D y = new RotateTransform3D(spin), tip = new RotateTransform3D(new AxisAngleRotation3D(new Vector3D(1, 0, 1), 60));
		var small = new ScaleTransform3D(0.875, 0.875, 0.875);
		MeshGeometry3D shell = Cut(S, 0), core = Cut(S, 32);
		Material pane = Blocks.Skin(Tex.Gem, 0.04), heart = Blocks.Skin(Tex.Gem, 0.22);
		// The same nesting as in the game: every layer turns and tips inside the one before.
		Transform3D[] one = { tip, y }, two = { y, tip, small, tip, y }, three = { y, tip, small, y, tip, small, tip, y };

		var ground = new Model3DGroup();
		ground.Children.Add(Part(Blocks.Box(-0.62, -2.25, -0.62, 1.24, 1.24, 1.24), Gift.Block == "" ? "block/obsidian" : "block/" + Gift.Block.ToLowerInvariant() + "_block", 0.10));
		ground.Children.Add(Part(Blocks.Box(-0.64, -1.02, -0.64, 1.28, 0.16, 1.28), "block/snow", 0));
		body.Children.Add(new ModelVisual3D { Content = ground });
		var ice = new Model3DGroup();
		ice.Children.Add(Part(Blocks.Box(-0.42, 0, -0.42, 0.84, 0.84, 0.84), "block/spruce_planks", 0.06));
		ice.Children.Add(Part(Blocks.Box(-0.44, 0.83, -0.44, 0.88, 0.11, 0.88), "block/snow", 0));
		body.Children.Add(Put(ice, new RotateTransform3D(new AxisAngleRotation3D(new Vector3D(0, 1, 0), 24)), new TranslateTransform3D(1.32, -2.25, 0.35)));
		if (Tex.Get(Tex.Chest) != null) {
			Material wrap = Blocks.Skin(Tex.Chest, 0.10);
			Transform3D shrink = new ScaleTransform3D(0.064, 0.064, 0.064), turn = new RotateTransform3D(new AxisAngleRotation3D(new Vector3D(0, 1, 0), 28)), put = new TranslateTransform3D(-1.36, -2.25, 0.45);
			body.Children.Add(Put(new GeometryModel3D(Blocks.Box(-7, 0, -7, 14, 10, 14, 0, 19, 64, 64, true), wrap), shrink, turn, put));
			var top = new Model3DGroup();
			top.Children.Add(new GeometryModel3D(Blocks.Box(-7, 9, -7, 14, 5, 14, 0, 0, 64, 64, true), wrap));
			top.Children.Add(new GeometryModel3D(Blocks.Box(-1, 7, 7, 2, 4, 1, 0, 0, 64, 64, true), wrap));
			body.Children.Add(Put(top, new RotateTransform3D(lid, new Point3D(0, 9, -7)), shrink, turn, put));
		}
		string[] things = Tex.Orbit.Where(n => Tex.Get(n) != null).ToArray();
		for (int i = 0; i < things.Length; i++) {
			var self = Turn(0, 1, 0);
			own.Add(self);
			double a = Math.PI * 2 * i / things.Length;
			body.Children.Add(Put(Blocks.Item(things[i]), new ScaleTransform3D(0.5, 0.5, 0.5), new RotateTransform3D(self), new TranslateTransform3D(Math.Cos(a) * 2.05, 0.35 + (i % 2 == 0 ? 0.42 : -0.3), Math.Sin(a) * 2.05), new RotateTransform3D(rings[0])));
		}
		// Glass last, from the back to the front.
		gem.Transform = new Transform3DGroup { Children = { beatScale, bob } };
		gem.Children.Add(Side(shell, pane, false, one));
		gem.Children.Add(Side(shell, pane, false, two));
		gem.Children.Add(Side(core, heart, true, three));
		gem.Children.Add(Side(shell, pane, true, two));
		gem.Children.Add(Side(shell, pane, true, one));
		body.Children.Add(gem);
	}

	static MeshGeometry3D Cut(double s, double u) {
		// Eight units of the sheet along every edge; the shape itself is made in the size it is shown.
		var m = Blocks.Box(-4, -4, -4, 8, 8, 8, u, 0, 64, 32).Clone();
		for (int i = 0; i < m.Positions.Count; i++) m.Positions[i] = new Point3D(m.Positions[i].X * s / 8, m.Positions[i].Y * s / 8, m.Positions[i].Z * s / 8);
		m.Freeze();
		return m;
	}

	static GeometryModel3D Part(MeshGeometry3D mesh, string skin, double glow) {
		return new GeometryModel3D(mesh, Tex.Get(skin) == null ? new DiffuseMaterial(Brushes.White) : Blocks.Skin(skin, glow));
	}

	/// What was hit, from 0 to 1 across this square: the chest down on the left, or the crystal.
	public bool IsChest(Point p) {
		return real && p.X < Width * 0.40 && p.Y > Height * 0.66;
	}

	/// Turned by hand.
	public void Push(double by) {
		turned += by * 0.035;
	}

	/// An unopened present makes the lid rattle now and then.
	public bool Rattle;

	public void OpenChest() {
		open = 3;
	}

	/// Gone for a moment, then it grows back.
	public void Break() {
		away = 1.7;
	}

	public bool Broken {
		get { return away > 0; }
	}

	public Crystal(double size) {
		this.size = size;
		real = Tex.Ready;
		Width = Height = size;
		Color accent = Look.Now.Accent, deep = Look.Now.VaporB, white = Colors.White;
		Children.Add(Light(size * 1.0, accent, 0.50));
		Children.Add(Light(size * 0.55, Look.Mix(accent, white, 0.4), 0.55));

		var view = new Viewport3D { Camera = new PerspectiveCamera(new Point3D(0, real ? 0.55 : 0, real ? 7.0 : 7.2), new Vector3D(0, real ? -0.115 : 0, -1), new Vector3D(0, 1, 0), 42), ClipToBounds = false, IsHitTestVisible = false };
		var lights = new Model3DGroup();
		lights.Children.Add(new AmbientLight(real ? Look.Mix(Color.FromRgb(112, 112, 126), deep, 0.12) : Look.Mix(deep, Colors.Black, 0.62)));
		lights.Children.Add(new DirectionalLight(real ? Color.FromRgb(150, 146, 140) : Color.FromRgb(235, 228, 245), new Vector3D(0.6, -1, -0.9)));
		lights.Children.Add(new DirectionalLight(real ? Look.Mix(accent, Colors.Black, 0.45) : accent, new Vector3D(-1, 0.5, -0.4)));
		lights.Children.Add(new PointLight(Look.Mix(accent, white, 0.3), new Point3D(0, 0, 0)) { Range = 6, LinearAttenuation = real ? 1.6 : 0.5 });
		view.Children.Add(new ModelVisual3D { Content = lights });

		var body = new ModelVisual3D();
		var whole = new Transform3DGroup();
		whole.Children.Add(pulse);
		whole.Children.Add(new RotateTransform3D(leanX));
		whole.Children.Add(new RotateTransform3D(leanY));
		body.Transform = whole;
		if (real) Scene(body);
		else Shapes(body, accent, deep, white);
		view.Children.Add(body);
		Children.Add(view);
		if (!real) Children.Add(Light(size * 0.42, Look.Mix(accent, white, 0.3), 0.34));
		RenderTransform = hover;
		Background = Brushes.Transparent;
		Loaded += delegate {
			watched = Window.GetWindow(this);
			if (watched != null) watched.MouseMove += Lean;
			CompositionTarget.Rendering += Tick;
		};
		Unloaded += delegate {
			CompositionTarget.Rendering -= Tick;
			if (watched != null) watched.MouseMove -= Lean;
			watched = null;
		};
		Tick(null, null);
	}

	/// Without the game: a crystal of our own.
	void Shapes(ModelVisual3D body, Color accent, Color deep, Color white) {
		Transform3D corner = new RotateTransform3D(new AxisAngleRotation3D(new Vector3D(1, 0, 1), 54.7)), other = new RotateTransform3D(new AxisAngleRotation3D(new Vector3D(1, 0.4, 0), 40));

		var middle = new MeshGeometry3D();
		Box(middle, 0, 0, 0, 0.78, 0.78, 0.78, Matrix3D.Identity);
		body.Children.Add(Put(Model(middle, accent, white, 0.30, 24), beatScale, corner, new RotateTransform3D(core)));
		body.Children.Add(Put(Model(Frame(0.79, 0.035), white, white, 0.9, 30), beatScale, corner, new RotateTransform3D(core)));

		var dice = new Random(12);
		for (int r = 0; r < rings.Length; r++) {
			MeshGeometry3D light = new MeshGeometry3D(), dark = new MeshGeometry3D();
			for (int i = 0; i < 13; i++) {
				double a = Math.PI * 2 * (i + dice.NextDouble() * 0.7) / 13, far = 2.05 + r * 0.16 + dice.NextDouble() * 0.45, s = 0.05 + Math.Pow(dice.NextDouble(), 2) * 0.17;
				var at = Matrix3D.Identity;
				at.Rotate(new Quaternion(new Vector3D(dice.NextDouble(), dice.NextDouble(), 1), dice.Next(360)));
				at.Translate(new Vector3D(Math.Cos(a) * far, (dice.NextDouble() - 0.5) * 0.9, Math.Sin(a) * far));
				Box(i % 3 == 0 ? light : dark, 0, 0, 0, s, s, s, at);
			}
			body.Children.Add(Put(Model(light, accent, white, 0.7, 20), new RotateTransform3D(rings[r])));
			body.Children.Add(Put(Model(dark, Look.Mix(deep, white, 0.25), white, 0.1, 40), new RotateTransform3D(rings[r])));
		}
		body.Children.Add(Put(Model(Frame(1.5, 0.15), Look.Mix(deep, white, 0.12), white, 0.12, 45), other, new RotateTransform3D(inner)));
		body.Children.Add(Put(Edges(1.5, 0.15, Look.Mix(accent, white, 0.25)), other, new RotateTransform3D(inner)));
		// What can be seen through comes last.
		Color glass = Look.Mix(accent, white, 0.72);
		body.Children.Add(Put(Model(Frame(2.25, 0.19), Color.FromArgb(120, glass.R, glass.G, glass.B), white, 0.05, 90), corner, new RotateTransform3D(outer)));
		body.Children.Add(Put(Edges(2.25, 0.19, Look.Mix(accent, white, 0.75)), corner, new RotateTransform3D(outer)));
	}

	static UIElement Light(double size, Color c, double strength) {
		var b = new RadialGradientBrush();
		for (int i = 0; i <= 8; i++) {
			double k = i / 8.0, a = Math.Pow(1 - k, 2.2) * strength;
			b.GradientStops.Add(new GradientStop(Color.FromArgb((byte) (a * 255), c.R, c.G, c.B), k));
		}
		b.Freeze();
		return new System.Windows.Shapes.Ellipse { Width = size, Height = size, Fill = b, IsHitTestVisible = false, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
	}

	void Lean(object s, MouseEventArgs e) {
		Point p = e.GetPosition(this);
		wantY = Math.Max(-26, Math.Min(26, (p.X - ActualWidth / 2) / Math.Max(1, ActualWidth) * 30));
		wantX = Math.Max(-22, Math.Min(22, (p.Y - ActualHeight / 2) / Math.Max(1, ActualHeight) * 26));
	}

	public void Hit() {
		kick = 1;
	}

	void Tick(object s, EventArgs e) {
		double t = clock.Elapsed.TotalSeconds, d = t - last;
		// Behind another window it only needs to look alive.
		var w = watched as Window;
		if (w != null && (w.WindowState == WindowState.Minimized || !w.IsActive && d < 0.05)) return;
		if (d < 0.012) return;
		last = t;
		d = Math.Min(d, 0.1);
		double want = Ui.Calm ? 0.25 : Drive;
		speed += (want - speed) * Math.Min(1, d * 3.5);
		kick *= Math.Exp(-d * 2.6);
		double go = d * (speed + kick * 14);
		turned += go;
		outer.Angle = turned * 17 % 360;
		inner.Angle = -turned * 27 % 360;
		core.Angle = turned * 38 % 360;
		for (int i = 0; i < rings.Length; i++) rings[i].Angle = turned * (9 + i * 5) * (i == 1 ? -1 : 1) % 360;
		leanX.Angle += (wantX - leanX.Angle) * Math.Min(1, d * 4);
		leanY.Angle += (wantY - leanY.Angle) * Math.Min(1, d * 4);
		double grow = 1 + kick * 0.16 * Math.Cos(kick * 9), b = 1 + 0.05 * Math.Sin(t * 2.4) + (speed - 1) * 0.05;
		pulse.ScaleX = pulse.ScaleY = pulse.ScaleZ = grow;
		beatScale.ScaleX = beatScale.ScaleY = beatScale.ScaleZ = b;
		if (!real) {
			hover.Y = Ui.Calm ? 0 : Math.Sin(t * 0.9) * 7;
			return;
		}
		// The scene keeps still while the crystal bobs above it, as it does in the game.
		pulse.ScaleX = pulse.ScaleY = pulse.ScaleZ = 1;
		spin.Angle = turned * 46 % 360;
		for (int i = 0; i < own.Count; i++) own[i].Angle = (turned * 40 + i * 47) % 360;
		bob.OffsetY = 0.70 + (Ui.Calm ? 0 : Math.Sin(t * 1.8) * 0.13);
		open = Math.Max(0, open - d);
		if (Rattle && open <= 0 && !Ui.Calm && t % 3.2 < 0.55) lid.Angle = -9 * Math.Abs(Math.Sin(t * 26));
		else lid.Angle += ((open > 0 ? -82 : 0) - lid.Angle) * Math.Min(1, d * 9);
		away = Math.Max(0, away - d);
		double here = away > 0.5 ? 0.0001 : away > 0 ? 1 - away * 2 : 1;
		beatScale.ScaleX = beatScale.ScaleY = beatScale.ScaleZ = here * (1 + kick * 0.18 * Math.Cos(kick * 9));
	}
}
