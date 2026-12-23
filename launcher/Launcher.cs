using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Net;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Effects;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using Shape = System.Windows.Shapes.Path;
using IOPath = System.IO.Path;

[assembly: AssemblyTitle("Veyra Launcher")]
[assembly: AssemblyVersion("1.4.0.0")]

/// Look and movement shared by everything on screen.
static class Ui {
	public static readonly FontFamily Font = new FontFamily("Segoe UI Variable Display, Segoe UI");
	public static FontFamily Display = Font;
	public const string Logo = "M1.2 4 L7.6 4 L12.9 16.6 L11.6 22.2 Z M22.8 4 L17.4 4 L13.9 12.4 L15.3 15.8 Z M12.5 1.6 C12.8 4.7 13.7 5.6 16.4 6 C13.7 6.4 12.8 7.3 12.5 10.4 C12.2 7.3 11.3 6.4 8.6 6 C11.3 5.6 12.2 4.7 12.5 1.6 Z";

	static readonly Dictionary<string, BitmapImage> Pictures = new Dictionary<string, BitmapImage>();
	static readonly Dictionary<string, List<Border>> Waiting = new Dictionary<string, List<Border>>();

	public static Brush Paint(string c) {
		return new SolidColorBrush(Look.Of(c));
	}

	public static TextBlock Text(string s, double size, string color, bool strong = false) {
		return new TextBlock { Text = s, FontSize = size, Foreground = Paint(color), FontFamily = Font, FontWeight = strong ? FontWeights.SemiBold : FontWeights.Normal, TextTrimming = TextTrimming.CharacterEllipsis };
	}

	public static Shape Mark(double size, string color) {
		return new Shape { Data = Geometry.Parse(Logo), Fill = Paint(color), Width = size, Height = size, Stretch = Stretch.Uniform };
	}

	public static Shape Line(string data, double size, string color) {
		return new Shape { Data = Geometry.Parse(data), Stroke = Paint(color), StrokeThickness = 1.8, StrokeStartLineCap = PenLineCap.Round, StrokeEndLineCap = PenLineCap.Round, StrokeLineJoin = PenLineJoin.Round, Width = 24, Height = 24, LayoutTransform = new ScaleTransform(size / 24, size / 24) };
	}

	public static DoubleAnimation Ease(double to, int ms, int wait = 0) {
		return new DoubleAnimation(to, TimeSpan.FromMilliseconds(ms)) { BeginTime = TimeSpan.FromMilliseconds(wait), EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } };
	}

	/// Fades and glides in from below; a wait per item makes lists arrive one after another.
	/// Asked for here, or in Windows under "Animation effects".
	public static bool Calm {
		get { return Prefs.Calm || !SystemParameters.ClientAreaAnimation; }
	}

	public static T Rise<T>(T e, int wait, double from = 14) where T : FrameworkElement {
		if (Calm) {
			from = 0;
			wait = 0;
		}
		var move = new TranslateTransform(0, from);
		e.RenderTransform = move;
		e.Opacity = 0;
		e.BeginAnimation(UIElement.OpacityProperty, Ease(1, 340, wait));
		move.BeginAnimation(TranslateTransform.YProperty, Ease(0, 460, wait));
		return e;
	}

	public static void Tint(Border b, string to, int ms = 140) {
		var now = b.Background as SolidColorBrush;
		var brush = new SolidColorBrush(now == null ? Colors.Transparent : now.Color);
		b.Background = brush;
		brush.BeginAnimation(SolidColorBrush.ColorProperty, new ColorAnimation(Look.Of(to), TimeSpan.FromMilliseconds(ms)));
	}

	/// Anything clickable: colour on hover, a small lift, a press, a tick of sound, and the click itself.
	public static Border Press(Border b, string idle, string hot, Action act) {
		var scale = new ScaleTransform(1, 1);
		b.RenderTransformOrigin = new Point(0.5, 0.5);
		b.RenderTransform = scale;
		b.Background = Paint(idle);
		b.Cursor = Cursors.Hand;
		Action<double> to = k => {
			scale.BeginAnimation(ScaleTransform.ScaleXProperty, Ease(k, 130));
			scale.BeginAnimation(ScaleTransform.ScaleYProperty, Ease(k, 130));
		};
		b.MouseEnter += delegate { Tint(b, hot); to(1.02); Sound.Play("hover"); };
		b.MouseLeave += delegate { Tint(b, idle); to(1); };
		b.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { to(0.965); e.Handled = true; };
		b.MouseLeftButtonUp += delegate(object s, MouseButtonEventArgs e) { to(1.02); Sound.Play("click"); Fx.Click(e); e.Handled = true; act(); };
		return b;
	}

	/// A soft light under the mouse that follows it across the surface, and a surface that leans toward it.
	public static T Follow<T>(T b, double lean = 4) where T : Border {
		if (Calm) lean = 0;
		var glow = new RadialGradientBrush { RadiusX = 0.55, RadiusY = 1.1, MappingMode = BrushMappingMode.RelativeToBoundingBox, Opacity = 0 };
		glow.GradientStops.Add(new GradientStop(Color.FromArgb(46, 255, 255, 255), 0));
		glow.GradientStops.Add(new GradientStop(Color.FromArgb(0, 255, 255, 255), 1));
		var light = new Border { CornerRadius = b.CornerRadius, Background = glow, IsHitTestVisible = false, Margin = new Thickness(-b.Padding.Left, -b.Padding.Top, -b.Padding.Right, -b.Padding.Bottom) };
		var g = new Grid();
		var was = b.Child;
		b.Child = null;
		g.Children.Add(light);
		if (was != null) g.Children.Add(was);
		b.Child = g;
		var tilt = new SkewTransform();
		var move = new TranslateTransform();
		var all = new TransformGroup();
		if (b.RenderTransform != null && !(b.RenderTransform is MatrixTransform)) all.Children.Add(b.RenderTransform);
		all.Children.Add(tilt);
		all.Children.Add(move);
		b.RenderTransformOrigin = new Point(0.5, 0.5);
		b.RenderTransform = all;
		b.MouseMove += delegate(object s, MouseEventArgs e) {
			Point p = e.GetPosition(b);
			double x = p.X / Math.Max(1, b.ActualWidth), y = p.Y / Math.Max(1, b.ActualHeight);
			glow.Center = glow.GradientOrigin = new Point(x, y);
			move.BeginAnimation(TranslateTransform.XProperty, Ease((x - 0.5) * lean, 160));
			move.BeginAnimation(TranslateTransform.YProperty, Ease((y - 0.5) * lean * 0.6, 160));
			tilt.BeginAnimation(SkewTransform.AngleYProperty, Ease((x - 0.5) * lean * 0.12, 200));
		};
		b.MouseEnter += delegate { glow.BeginAnimation(Brush.OpacityProperty, Ease(1, 160)); };
		b.MouseLeave += delegate {
			glow.BeginAnimation(Brush.OpacityProperty, Ease(0, 260));
			move.BeginAnimation(TranslateTransform.XProperty, Ease(0, 320));
			move.BeginAnimation(TranslateTransform.YProperty, Ease(0, 320));
			tilt.BeginAnimation(SkewTransform.AngleYProperty, Ease(0, 320));
		};
		return b;
	}

	public static Border Button(string label, bool strong, Action act, double height = 34) {
		var t = Text(label, height > 40 ? 14 : 12.5, strong ? "#0C0C0D" : "#D6D6DC", true);
		t.HorizontalAlignment = HorizontalAlignment.Center;
		t.VerticalAlignment = VerticalAlignment.Center;
		var b = new Border { Height = height, CornerRadius = new CornerRadius(height / 3.4), Padding = new Thickness(16, 0, 16, 0), Child = t };
		return Press(b, strong ? "#F4F4F6" : "#1C1C1F", strong ? "#FFFFFFFF" : "#2A2A2E", act);
	}

	public static Border Switch(bool on, Action<bool> changed) {
		var knob = new Border { Width = 14, Height = 14, CornerRadius = new CornerRadius(7), HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(3, 0, 0, 0), Background = Paint(on ? "#0C0C0D" : "#77777F") };
		var move = new TranslateTransform(on ? 16 : 0, 0);
		knob.RenderTransform = move;
		var b = new Border { Width = 36, Height = 20, CornerRadius = new CornerRadius(10), Child = knob, Background = Paint(on ? "#F4F4F6" : "#2A2A2F"), Cursor = Cursors.Hand, VerticalAlignment = VerticalAlignment.Center };
		b.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { e.Handled = true; };
		b.MouseLeftButtonUp += delegate {
			on = !on;
			Sound.Play("click");
			move.BeginAnimation(TranslateTransform.XProperty, Ease(on ? 16 : 0, 200));
			Tint(b, on ? "#F4F4F6" : "#2A2A2F");
			knob.Background = Paint(on ? "#0C0C0D" : "#77777F");
			changed(on);
		};
		return b;
	}

	public static TextBox Input(string hint, out Border frame) {
		var box = new TextBox { Background = Brushes.Transparent, BorderThickness = new Thickness(0), Foreground = Brushes.White, CaretBrush = Brushes.White, FontFamily = Font, FontSize = 13, VerticalContentAlignment = VerticalAlignment.Center, SelectionBrush = Paint("#66FFFFFF") };
		var tip = Text(hint, 13, "#66666E");
		tip.IsHitTestVisible = false;
		tip.VerticalAlignment = VerticalAlignment.Center;
		tip.Margin = new Thickness(3, 0, 0, 0);
		box.TextChanged += delegate { tip.Visibility = box.Text == "" ? Visibility.Visible : Visibility.Hidden; };
		var g = new Grid();
		g.Children.Add(box);
		g.Children.Add(tip);
		var f = new Border { Height = 36, CornerRadius = new CornerRadius(11), Background = Paint("#151517"), BorderBrush = Paint("#1F1F23"), BorderThickness = new Thickness(1), Padding = new Thickness(11, 0, 11, 0), Child = g };
		box.GotFocus += delegate { f.BorderBrush = Paint("#5A5A62"); };
		box.LostFocus += delegate { f.BorderBrush = Paint("#1F1F23"); };
		f.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { box.Focus(); e.Handled = true; };
		frame = f;
		return box;
	}

	/// A picture from the web (PNG or WebP), or the first letter until (or unless) it arrives.
	public static Border Picture(string url, string title, double size) {
		var b = new Border { Width = size, Height = size, CornerRadius = new CornerRadius(size * 0.24), Background = Paint("#222226") };
		SetPicture(b, url, title, size);
		return b;
	}

	public static void SetPicture(Border b, string url, string title, double size) {
		if (string.IsNullOrEmpty(url) || !url.StartsWith("https://")) {
			var letter = Text(title.Length > 0 ? title.Substring(0, 1).ToUpperInvariant() : "?", size * 0.42, "#8C8C95", true);
			letter.HorizontalAlignment = HorizontalAlignment.Center;
			letter.VerticalAlignment = VerticalAlignment.Center;
			b.Child = letter;
			b.Background = Paint("#222226");
			return;
		}
		BitmapImage img;
		lock (Pictures) {
			if (Pictures.TryGetValue(url, out img) && img != null) { Show(b, img); return; }
		}
		List<Border> list;
		bool first = false;
		lock (Waiting) {
			if (!Waiting.TryGetValue(url, out list)) { list = new List<Border>(); Waiting[url] = list; first = true; }
			list.Add(b);
		}
		if (!first) return;
		ThreadPool.QueueUserWorkItem(delegate {
			BitmapImage got = null;
			try {
				byte[] data;
				using (var w = new WebClient()) {
					w.Headers[HttpRequestHeader.UserAgent] = "veyra-launcher/1.3";
					data = w.DownloadData(url);
				}
				got = new BitmapImage();
				using (var ms = new MemoryStream(data)) {
					got.BeginInit();
					got.CacheOption = BitmapCacheOption.OnLoad;
					got.DecodePixelWidth = 160;
					got.StreamSource = ms;
					got.EndInit();
					got.Freeze();
				}
			} catch (Exception) {
				// Some pictures use formats Windows cannot read; the letter stays.
			}
			List<Border> targets = null;
			lock (Waiting) { Waiting.TryGetValue(url, out targets); Waiting.Remove(url); }
			lock (Pictures) Pictures[url] = got;
			if (got == null || targets == null) return;
			try {
				Application.Current.Dispatcher.BeginInvoke(new Action(delegate { foreach (Border t in targets) Show(t, got); }));
			} catch (Exception) { }
		});
	}

	static void Show(Border b, BitmapImage img) {
		b.Child = null;
		b.Background = new ImageBrush(img) { Stretch = Stretch.UniformToFill };
	}

	/// Smooth mouse-wheel scrolling: small eased steps instead of the default jumps.
	public static void Glide(ScrollViewer sv) {
		double goal = -1;
		DispatcherTimer tick = null;
		sv.PreviewMouseWheel += delegate(object s, MouseWheelEventArgs e) {
			e.Handled = true;
			double from = goal < 0 ? sv.VerticalOffset : goal;
			goal = Math.Max(0, Math.Min(sv.ScrollableHeight, from - e.Delta * 0.62));
			if (tick == null) {
				tick = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(15) };
				tick.Tick += delegate {
					double diff = goal - sv.VerticalOffset;
					if (Math.Abs(diff) < 0.5) { sv.ScrollToVerticalOffset(goal); goal = -1; tick.Stop(); return; }
					sv.ScrollToVerticalOffset(sv.VerticalOffset + diff * 0.2);
				};
			}
			if (!tick.IsEnabled) tick.Start();
		};
	}
}

/// Vapor behind everything: layers of noise that drift apart and bend each other, so wisps curl, thin out and form again.
/// Worked out on a small picture and stretched, which keeps it soft and cheap.
class Flow {
	const int W = 168, H = 111;
	public readonly WriteableBitmap Picture = new WriteableBitmap(W, H, 96, 96, PixelFormats.Bgr32, null);
	readonly int[] pixels = new int[W * H];
	static readonly float[] Grid = Lattice();
	readonly Stopwatch clock = Stopwatch.StartNew();

	public Flow() {
		Draw();
	}

	static float[] Lattice() {
		var r = new Random(41);
		var g = new float[65536];
		for (int i = 0; i < g.Length; i++) g[i] = (float) r.NextDouble();
		return g;
	}

	/// Smooth random hills, 0 to 1.
	static float Hills(float x, float y) {
		int xi = (int) Math.Floor(x), yi = (int) Math.Floor(y);
		float u = x - xi, v = y - yi;
		u = u * u * (3 - 2 * u);
		v = v * v * (3 - 2 * v);
		int x0 = xi & 255, x1 = xi + 1 & 255, y0 = (yi & 255) << 8, y1 = (yi + 1 & 255) << 8;
		float a = Grid[y0 | x0], b = Grid[y0 | x1], c = Grid[y1 | x0], d = Grid[y1 | x1];
		a += (b - a) * u;
		c += (d - c) * u;
		return a + (c - a) * v;
	}

	Color a = Look.Now.VaporA, b = Look.Now.VaporB;

	static Color Step(Color from, Color to) {
		Func<byte, byte, byte> k = (x, y) => (byte) (Math.Abs(y - x) < 2 ? y : x + (y - x) * 0.09 + Math.Sign(y - x));
		return Color.FromRgb(k(from.R, to.R), k(from.G, to.G), k(from.B, to.B));
	}

	public void Draw() {
		// A new look flows in over about a second.
		a = Step(a, Look.Now.VaporA);
		b = Step(b, Look.Now.VaporB);
		float t = (float) clock.Elapsed.TotalSeconds + 40;
		for (int j = 0; j < H; j++) {
			float ny = (float) j / H, y = ny * 2.1F;
			for (int i = 0; i < W; i++) {
				float nx = (float) i / W, x = nx * 3.2F;
				// Two slow currents push the vapor around; everything rises a little.
				float p1 = Hills(x * 0.9F + t * 0.05F, y * 0.9F + t * 0.07F) + 0.5F * Hills(x * 2 - t * 0.08F, y * 2 + t * 0.09F) - 0.75F;
				float p2 = Hills(x * 0.9F + 31 - t * 0.06F, y * 0.9F + 17 + t * 0.05F) + 0.5F * Hills(x * 2 + 9 + t * 0.07F, y * 2 + 5 + t * 0.1F) - 0.75F;
				float px = x * 0.8F + p1 * 1.05F, py = y + p2 * 1.05F + t * 0.1F;
				float v = 0.5F * Hills(px * 1.1F, py * 1.1F) + 0.27F * Hills(px * 2.3F + t * 0.05F, py * 2.3F + 7) + 0.15F * Hills(px * 4.7F - t * 0.07F, py * 4.7F + 3) + 0.08F * Hills(px * 9.5F + 5, py * 9.5F + t * 0.12F);
				// Clear air between the wisps, thicker cloud where they fold over.
				float thick = Math.Max(0, Math.Min(1, (v - 0.33F) / 0.46F));
				thick = thick * thick * (3 - 2 * thick);
				float dx = nx - 0.54F, dy = ny - 0.5F, edge = Math.Min(1, 0.42F + (dx * dx + dy * dy) * 1.9F);
				float l = thick * edge * (0.72F + 0.5F * p1 + 0.28F);
				l = Math.Max(0, Math.Min(1, l));
				float c = Math.Max(0, Math.Min(1, nx * 0.7F + ny * 0.3F + p2 * 0.6F));
				pixels[j * W + i] = (int) (11 + (a.R + (b.R - a.R) * c) * 0.86F * l) << 16 | (int) (11 + (a.G + (b.G - a.G) * c) * 0.86F * l) << 8 | (int) (13 + (a.B + (b.B - a.B) * c) * 0.86F * l);
			}
		}
		Picture.WritePixels(new Int32Rect(0, 0, W, H), pixels, W * 4, 0);
	}

	/// Fine noise over the top; dark gradients show steps without it.
	public static Brush Grain() {
		var r = new Random(7);
		var dots = new int[128 * 128];
		for (int i = 0; i < dots.Length; i++) {
			int a = r.Next(0, 11);
			dots[i] = r.Next(2) == 0 ? a << 24 : a << 24 | a << 16 | a << 8 | a;
		}
		var b = new WriteableBitmap(128, 128, 96, 96, PixelFormats.Pbgra32, null);
		b.WritePixels(new Int32Rect(0, 0, 128, 128), dots, 512, 0);
		return new ImageBrush(b) { TileMode = TileMode.Tile, Viewport = new Rect(0, 0, 128, 128), ViewportUnits = BrushMappingMode.Absolute };
	}
}

/// Short-lived shapes above everything: rings, splinters and the big moments.
static class Fx {
	public static Canvas Layer;
	/// The three pieces of the mark.
	static readonly string[] Pieces = { "M1.2 4 L7.6 4 L12.9 16.6 L11.6 22.2 Z", "M22.8 4 L17.4 4 L13.9 12.4 L15.3 15.8 Z", "M12.5 1.6 C12.8 4.7 13.7 5.6 16.4 6 C13.7 6.4 12.8 7.3 12.5 10.4 C12.2 7.3 11.3 6.4 8.6 6 C11.3 5.6 12.2 4.7 12.5 1.6 Z" };
	static readonly Random Dice = new Random();

	static DoubleAnimation Move(double from, double to, int ms, int wait, IEasingFunction ease) {
		return new DoubleAnimation(from, to, TimeSpan.FromMilliseconds(ms)) { BeginTime = TimeSpan.FromMilliseconds(wait), EasingFunction = ease, FillBehavior = FillBehavior.HoldEnd };
	}

	static void Gone(UIElement e, AnimationTimeline last, DependencyProperty on) {
		last.Completed += delegate { if (Layer != null) Layer.Children.Remove(e); };
		e.BeginAnimation(on, last);
	}

	public static void Ring(Point at, double from, double to, double thick, int ms, int wait = 0) {
		if (Layer == null || Ui.Calm) return;
		var ring = new System.Windows.Shapes.Ellipse { Width = 2, Height = 2, Stroke = new SolidColorBrush(Look.Now.Accent), StrokeThickness = thick / to * 2, IsHitTestVisible = false, Opacity = 0, RenderTransformOrigin = new Point(0.5, 0.5) };
		var size = new ScaleTransform(from, from);
		ring.RenderTransform = size;
		Canvas.SetLeft(ring, at.X - 1);
		Canvas.SetTop(ring, at.Y - 1);
		Layer.Children.Add(ring);
		var ease = new QuarticEase { EasingMode = EasingMode.EaseOut };
		size.BeginAnimation(ScaleTransform.ScaleXProperty, Move(from, to, ms, wait, ease));
		size.BeginAnimation(ScaleTransform.ScaleYProperty, Move(from, to, ms, wait, ease));
		Gone(ring, Move(0.9, 0, ms, wait, new CubicEase { EasingMode = EasingMode.EaseIn }), UIElement.OpacityProperty);
	}

	/// Slivers shaped like the strokes of the mark, flying outward.
	public static void Splinters(Point at, int n, double far, int ms, int wait = 0) {
		if (Layer == null || Ui.Calm) return;
		for (int i = 0; i < n; i++) {
			double a = Math.PI * 2 * (i + Dice.NextDouble() * 0.7) / n, reach = far * (0.5 + Dice.NextDouble() * 0.7), size = 5 + Dice.NextDouble() * 7;
			var p = new System.Windows.Shapes.Path { Data = Geometry.Parse("M0 0 L3 0 L5 9 L4 12 Z"), Fill = new SolidColorBrush(Dice.Next(3) == 0 ? Look.Now.Accent : Colors.White), Stretch = Stretch.Uniform, Width = size, Height = size * 1.6, IsHitTestVisible = false, Opacity = 0, RenderTransformOrigin = new Point(0.5, 0.5) };
			var spin = new RotateTransform(a * 180 / Math.PI + 90);
			var move = new TranslateTransform();
			p.RenderTransform = new TransformGroup { Children = { spin, move } };
			Canvas.SetLeft(p, at.X - size / 2);
			Canvas.SetTop(p, at.Y - size);
			Layer.Children.Add(p);
			var ease = new QuinticEase { EasingMode = EasingMode.EaseOut };
			move.BeginAnimation(TranslateTransform.XProperty, Move(0, Math.Cos(a) * reach, ms, wait, ease));
			move.BeginAnimation(TranslateTransform.YProperty, Move(0, Math.Sin(a) * reach, ms, wait, ease));
			spin.BeginAnimation(RotateTransform.AngleProperty, Move(spin.Angle, spin.Angle + (Dice.NextDouble() - 0.5) * 220, ms, wait, ease));
			Gone(p, Move(1, 0, ms, wait, new QuadraticEase { EasingMode = EasingMode.EaseIn }), UIElement.OpacityProperty);
		}
	}

	public static void Click(MouseButtonEventArgs e) {
		if (Layer == null) return;
		Point at = e.GetPosition(Layer);
		Ring(at, 3, 17, 2, 420);
		Splinters(at, 5, 24, 380);
	}

	/// The mark comes together out of its three pieces. Impact is where they meet, in milliseconds.
	public static Grid Assemble(double size, int impact) {
		var g = new Grid { Width = size, Height = size };
		double[][] away = { new[] { -2.6, -0.9, -75.0 }, new[] { 2.8, -1.1, 85.0 }, new[] { 0.1, 2.9, 200.0 } };
		for (int i = 0; i < 3; i++) {
			// Every piece keeps the whole 24 by 24 field, so they line up without any measuring.
			var piece = new System.Windows.Shapes.Path { Data = Geometry.Parse("M0 0 M24 24 " + Pieces[i]), Fill = new SolidColorBrush(i == 2 ? Look.Now.Accent : Color.FromRgb(244, 244, 246)), Width = 24, Height = 24, RenderTransformOrigin = new Point(0.5, 0.5), Opacity = 0 };
			var spin = new RotateTransform(away[i][2]);
			var move = new TranslateTransform(away[i][0] * 60, away[i][1] * 60);
			piece.RenderTransform = new TransformGroup { Children = { spin, move } };
			var box = new Viewbox { Child = new Canvas { Width = 24, Height = 24, Children = { piece } }, Width = size, Height = size };
			g.Children.Add(box);
			int start = i * 60, length = impact - start;
			var fly = new QuinticEase { EasingMode = EasingMode.EaseIn };
			piece.BeginAnimation(UIElement.OpacityProperty, Move(0, 1, 160, start, null));
			spin.BeginAnimation(RotateTransform.AngleProperty, Move(away[i][2], 0, length, start, fly));
			move.BeginAnimation(TranslateTransform.XProperty, Move(away[i][0] * 14, 0, length, start, fly));
			move.BeginAnimation(TranslateTransform.YProperty, Move(away[i][1] * 14, 0, length, start, fly));
		}
		var knock = new ScaleTransform(1, 1);
		g.RenderTransformOrigin = new Point(0.5, 0.5);
		g.RenderTransform = knock;
		var hit = new DoubleAnimationUsingKeyFrames { BeginTime = TimeSpan.FromMilliseconds(impact) };
		hit.KeyFrames.Add(new EasingDoubleKeyFrame(1.16, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(60)), new QuadraticEase { EasingMode = EasingMode.EaseOut }));
		hit.KeyFrames.Add(new EasingDoubleKeyFrame(1, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(520)), new ElasticEase { Oscillations = 2, Springiness = 5, EasingMode = EasingMode.EaseOut }));
		knock.BeginAnimation(ScaleTransform.ScaleXProperty, hit);
		knock.BeginAnimation(ScaleTransform.ScaleYProperty, hit);
		return g;
	}

	/// The window itself takes the blow.
	public static void Shake(FrameworkElement e, double by, int wait) {
		if (Ui.Calm) return;
		var move = new TranslateTransform();
		e.RenderTransform = move;
		var x = new DoubleAnimationUsingKeyFrames { BeginTime = TimeSpan.FromMilliseconds(wait) };
		var y = new DoubleAnimationUsingKeyFrames { BeginTime = TimeSpan.FromMilliseconds(wait) };
		for (int i = 1; i <= 8; i++) {
			double k = by * Math.Pow(0.66, i);
			x.KeyFrames.Add(new LinearDoubleKeyFrame(i == 8 ? 0 : (i % 2 == 0 ? k : -k), KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(i * 34))));
			y.KeyFrames.Add(new LinearDoubleKeyFrame(i == 8 ? 0 : (i % 3 == 0 ? k : -k) * 0.7, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(i * 34))));
		}
		move.BeginAnimation(TranslateTransform.XProperty, x);
		move.BeginAnimation(TranslateTransform.YProperty, y);
	}
}

class Launcher : Window {
	const string HomeIcon = "M4 11 L12 4 L20 11 M6 9.5 L6 20 L18 20 L18 9.5", ModsIcon = "M4 4 L10 4 L10 10 L4 10 Z M14 4 L20 4 L20 10 L14 10 Z M4 14 L10 14 L10 20 L4 20 Z M14 14 L20 14 L20 20 L14 20 Z",
		BrowseIcon = "M10.5 4 C14.1 4 17 6.9 17 10.5 C17 14.1 14.1 17 10.5 17 C6.9 17 4 14.1 4 10.5 C4 6.9 6.9 4 10.5 4 Z M15.4 15.4 L20.5 20.5", CloseIcon = "M6 6 L18 18 M18 6 L6 18", SmallIcon = "M6 12 L18 12", DownIcon = "M6 9 L12 15 L18 9",
		HelpIcon = "M9 9.2 C9 7.3 10.3 6 12 6 C13.8 6 15 7.2 15 8.8 C15 11 12 11.2 12 13.6 M12 17.6 L12 17.7", PlayIcon = "M8 5 L19 12 L8 19 Z", PlusIcon = "M12 5 L12 19 M5 12 L19 12",
		AccountIcon = "M12 4 C14.2 4 16 5.8 16 8 C16 10.2 14.2 12 12 12 C9.8 12 8 10.2 8 8 C8 5.8 9.8 4 12 4 Z M4.5 20 C4.5 16.5 7.8 14.5 12 14.5 C16.2 14.5 19.5 16.5 19.5 20",
		SpeakerIcon = "M4 9.5 L8 9.5 L13 5.5 L13 18.5 L8 14.5 L4 14.5 Z M16.2 9 C17.7 10.6 17.7 13.4 16.2 15 M18.6 6.6 C21.4 9.4 21.4 14.6 18.6 17.4",
		LookIcon = "M12 4 C16.4 4 20 7.4 20 11.6 C20 14.2 18 15.6 16 15.6 L14.2 15.6 C12.6 15.6 12.2 17 13 18 C13.6 18.8 13.2 20 12 20 C7.6 20 4 16.4 4 12 C4 7.6 7.6 4 12 4 Z M8.2 11.6 L8.2 11.7 M11 8.2 L11 8.3 M15 8.6 L15 8.7",
		CopyIcon = "M9 9 L19 9 L19 19 L9 19 Z M5 15 L5 5 L15 5";
	static readonly string[][] Categories = { new[] { "All", "" }, new[] { "Performance", "optimization" }, new[] { "Utility", "utility" }, new[] { "Decoration", "decoration" }, new[] { "Equipment", "equipment" }, new[] { "Adventure", "adventure" }, new[] { "Libraries", "library" } };

	readonly Grid page = new Grid();
	readonly StackPanel rail = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
	readonly Grid shell = new Grid();
	readonly TextBlock note = Ui.Text("", 12.5, "#8C8C95");
	readonly Border toast, card;
	readonly Flow flow = new Flow();
	readonly DispatcherTimer hush = new DispatcherTimer { Interval = TimeSpan.FromSeconds(4) };
	Border soundButton;
	List<Instance> all;
	Instance now;
	List<string> games = new List<string>(Store.Builds);
	string where = "home", words = "", kind = "", shelf = "mod", browseType = "mod";
	bool busy;
	static bool testing;
	Process running;
	DeviceLogin device;
	volatile bool cancelLogin;
	bool loginBusy;

	Launcher() {
		Title = "Veyra Launcher";
		Width = 1040;
		Height = 680;
		WindowStyle = WindowStyle.None;
		AllowsTransparency = true;
		Background = Brushes.Transparent;
		WindowStartupLocation = WindowStartupLocation.CenterScreen;
		Prefs.Load();
		Look.Pick(Prefs.Theme);
		if (!testing) Sound.Init();
		Sound.Enabled = Prefs.Sound;
		LoadFont();
		try {
			using (Stream ico = Store.Resource("veyra.ico")) {
				if (ico != null) Icon = BitmapDecoder.Create(ico, BitmapCreateOptions.None, BitmapCacheOption.OnLoad).Frames[0];
			}
		} catch (Exception) {
			// The default window icon is fine if the picture cannot be read.
		}
		all = Store.All();
		now = all.FirstOrDefault();

		shell.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(88) });
		shell.ColumnDefinitions.Add(new ColumnDefinition());
		shell.Children.Add(rail);
		page.Margin = new Thickness(6, 56, 34, 30);
		page.ClipToBounds = false;
		Grid.SetColumn(page, 1);
		shell.Children.Add(page);

		var bar = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 16, 16, 0) };
		soundButton = Round(SpeakerIcon, ToggleSound);
		soundButton.ToolTip = Prefs.Sound ? "Sound on" : "Sound off";
		soundButton.Opacity = Prefs.Sound ? 1 : 0.45;
		bar.Children.Add(soundButton);
		bar.Children.Add(Round(SmallIcon, delegate { WindowState = WindowState.Minimized; }));
		bar.Children.Add(Round(CloseIcon, Leave));
		Grid.SetColumnSpan(bar, 2);
		Panel.SetZIndex(bar, 6);
		shell.Children.Add(bar);

		note.TextWrapping = TextWrapping.Wrap;
		toast = new Border { CornerRadius = new CornerRadius(12), Background = Ui.Paint("#1C1C1F"), Padding = new Thickness(18, 11, 18, 11), Child = note, MaxWidth = 520, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 18, 0, 0), Opacity = 0, IsHitTestVisible = false, RenderTransform = new TranslateTransform(0, -16) };
		Grid.SetColumnSpan(toast, 2);
		Panel.SetZIndex(toast, 5);
		shell.Children.Add(toast);
		hush.Tick += delegate {
			hush.Stop();
			toast.BeginAnimation(OpacityProperty, Ui.Ease(0, 250));
		};

		card = new Border { Margin = new Thickness(20), CornerRadius = new CornerRadius(20), Background = new ImageBrush(flow.Picture) { Stretch = Stretch.Fill }, BorderBrush = new SolidColorBrush(Color.FromArgb(26, 255, 255, 255)), BorderThickness = new Thickness(1), Child = shell };
		var grain = new Border { Background = Flow.Grain(), IsHitTestVisible = false, CornerRadius = new CornerRadius(19) };
		Grid.SetColumnSpan(grain, 2);
		shell.Children.Insert(0, grain);
		Fx.Layer = new Canvas { IsHitTestVisible = false };
		card.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) {
			Keyboard.ClearFocus();
			if (e.GetPosition(card).Y < 60 && e.ButtonState == MouseButtonState.Pressed) DragMove();
		};
		// The shadow has a shape of its own, so the moving background never makes it redraw.
		var whole = new Grid();
		whole.Children.Add(new Border { Margin = new Thickness(21), CornerRadius = new CornerRadius(20), Background = Ui.Paint("#0C0C0D"), Effect = new DropShadowEffect { BlurRadius = 24, ShadowDepth = 4, Opacity = 0.5 } });
		whole.Children.Add(card);
		whole.Children.Add(Fx.Layer);
		Content = whole;

		AllowDrop = true;
		Drop += delegate(object s, DragEventArgs e) {
			if (e.Data.GetDataPresent(DataFormats.FileDrop)) {
				string[] files = e.Data.GetData(DataFormats.FileDrop) as string[];
				if (files != null && files.Length > 0) AddFiles(files);
			}
			e.Handled = true;
		};

		var beat = new DispatcherTimer(DispatcherPriority.Render) { Interval = TimeSpan.FromMilliseconds(33) };
		beat.Tick += delegate {
			if (WindowState != WindowState.Minimized) flow.Draw();
			// The music rests while you play or have the launcher out of sight.
			Sound.Music(Prefs.Sound && Prefs.Ambience && greeted && !testing && WindowState != WindowState.Minimized && running == null);
		};
		beat.Start();
	}

	static void LoadFont() {
		string dir = IOPath.Combine(IOPath.GetTempPath(), "veyra-launcher-inter");
		try {
			Directory.CreateDirectory(dir);
			string file = IOPath.Combine(dir, "inter-bold.ttf");
			if (!File.Exists(file)) using (Stream from = Store.Resource("inter-bold.ttf")) using (Stream to = File.Create(file)) from.CopyTo(to);
			foreach (FontFamily f in Fonts.GetFontFamilies(new Uri(dir + "\\"))) Ui.Display = f;
		} catch (Exception) {
			// The system font does the job too.
		}
	}

	static Border Round(string icon, Action act) {
		return Ui.Press(new Border { Width = 30, Height = 30, CornerRadius = new CornerRadius(9), Margin = new Thickness(3, 0, 0, 0), Child = Ui.Line(icon, 17, "#8C8C95") }, "#000C0C0D", "#1F1F23", act);
	}

	void ToggleSound() {
		Prefs.Sound = !Prefs.Sound;
		Sound.SetEnabled(Prefs.Sound);
		Prefs.Save();
		soundButton.Opacity = Prefs.Sound ? 1 : 0.45;
		soundButton.ToolTip = Prefs.Sound ? "Sound on" : "Sound off";

	}

	void Leave() {
		var end = Ui.Ease(0, 170);
		end.Completed += delegate { Close(); };
		BeginAnimation(OpacityProperty, end);
	}

	void Say(string text, bool bad = false) {
		note.Text = text;
		note.Foreground = Ui.Paint(bad ? "#F0807B" : "#E6E6EA");
		toast.BeginAnimation(OpacityProperty, Ui.Ease(1, 200));
		toast.RenderTransform.BeginAnimation(TranslateTransform.YProperty, new DoubleAnimation(-16, 0, TimeSpan.FromMilliseconds(320)) { EasingFunction = new BackEase { Amplitude = 0.4, EasingMode = EasingMode.EaseOut } });
		Sound.Play(bad ? "error" : "notify");
		hush.Stop();
		hush.Interval = TimeSpan.FromSeconds(bad ? 8 : 4);
		hush.Start();
	}

	// ---- opening: the name rises in, one word after the other ----

	bool greeted;

	async Task Intro() {
		// Windows can report the first frame twice.
		if (greeted) return;
		greeted = true;
		shell.Opacity = 0;
		if (Ui.Calm) shell.BeginAnimation(OpacityProperty, Ui.Ease(1, 220));
		else await Opening();
		Rail();
		Go("home");
		if (!File.Exists(Seen)) Tour(0);
		if (testing) return;
		await Task.Run(delegate {
			Update.Tidy();
			try { fresh = Update.Look(); } catch (Exception) { }
		});
		if (fresh && where == "home" && tour == null && !busy) Go("home");
		if (fresh && !testing && tour == null) { AutoUpdate(); return; }
		ShowUpdated();
	}

	async Task Opening() {
		// Three pieces fly in and strike together at half a second; the name shoots out of the blow.
		const int Impact = 500;
		var words = new Grid { HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
		var line = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center };
		line.Children.Add(Fx.Assemble(92, Impact));
		var name = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 0, 0) };
		int at = 0;
		foreach (char ch in "Veyra") {
			var letter = new TextBlock { Text = ch.ToString(), FontFamily = Ui.Display, FontWeight = FontWeights.Bold, FontSize = 64, Foreground = Brushes.White, Opacity = 0 };
			var slide = new TranslateTransform(-46 - at * 16, 0);
			letter.RenderTransform = slide;
			letter.BeginAnimation(OpacityProperty, Ui.Ease(1, 220, Impact + 20 + at * 34));
			slide.BeginAnimation(TranslateTransform.XProperty, new DoubleAnimation(0, TimeSpan.FromMilliseconds(620)) { BeginTime = TimeSpan.FromMilliseconds(Impact + 20 + at * 34), EasingFunction = new BackEase { Amplitude = 0.55, EasingMode = EasingMode.EaseOut } });
			name.Children.Add(letter);
			at++;
		}
		var room = new Border { Child = name, Width = 0, ClipToBounds = false };
		room.BeginAnimation(WidthProperty, Ui.Ease(214, 460, Impact));
		line.Children.Add(room);
		words.Children.Add(line);
		Sound.Play("intro");
		Fx.Shake(card, 11, Impact);
		var middle = new Point(ActualWidth / 2, ActualHeight / 2);
		Fx.Ring(middle, 20, 330, 5, 900, Impact);
		Fx.Ring(middle, 10, 210, 2, 700, Impact + 90);
		Fx.Splinters(middle, 26, 330, 900, Impact);
		card.Child = null;
		var stack = new Grid();
		stack.Children.Add(shell);
		stack.Children.Add(words);
		card.Child = stack;
		await Task.Delay(1750);
		var leave = new ScaleTransform(1, 1);
		words.RenderTransformOrigin = new Point(0.5, 0.5);
		words.RenderTransform = leave;
		leave.BeginAnimation(ScaleTransform.ScaleXProperty, Ui.Ease(1.5, 300));
		leave.BeginAnimation(ScaleTransform.ScaleYProperty, Ui.Ease(1.5, 300));
		words.BeginAnimation(OpacityProperty, Ui.Ease(0, 260));
		await Task.Delay(230);
		stack.Children.Remove(words);
		shell.Opacity = 1;
	}

	/// A newer launcher is waiting on GitHub.
	bool fresh;
	string next = "";
	string updateNotes = "";
	string updateTag = "";
	bool updateRunning;

	async void GetUpdate(Border b) {
		if (busy) return;
		busy = true;
		((TextBlock) b.Child).Text = "Downloading " + Update.Tag;
		bool ok = await Work(delegate { next = Update.Get(); });
		busy = false;
		if (!ok) {
			((TextBlock) b.Child).Text = "Update to " + Update.Tag;
			return;
		}
		Remember();
		Process.Start(next);
		Leave();
	}

	/// Leaves a note for the new launcher: its version and what changed.
	void Remember() {
		try {
			Directory.CreateDirectory(Store.Root);
			File.WriteAllText(IOPath.Combine(Store.Root, "updated"), Update.Tag + "\n" + (Update.Notes ?? ""));
		} catch (Exception) { }
	}

	/// A new release is out: say so, show its notes, download it and start the new launcher.
	async void AutoUpdate() {
		if (busy || updateRunning || string.IsNullOrEmpty(Update.Tag)) return;
		updateRunning = true;
		updateNotes = Update.Notes ?? "";
		updateTag = Update.Tag;
		busy = true;
		Say("New update released: v" + Update.Tag);
		if (where == "home" && tour == null) Go("home");
		bool ok = await Work(delegate { next = Update.Get(); });
		busy = false;
		updateRunning = false;
		if (!ok) { if (where == "home" && tour == null) Go("home"); return; }
		Remember();
		Process.Start(next);
		Leave();
	}

	/// After the restart into the new version: show what changed, once.
	void ShowUpdated() {
		try {
			string f = IOPath.Combine(Store.Root, "updated");
			if (!File.Exists(f)) return;
			string all = File.ReadAllText(f);
			int split = all.IndexOf('\n');
			updateTag = (split < 0 ? all : all.Substring(0, split)).Trim();
			updateNotes = (split < 0 ? "" : all.Substring(split + 1)).Trim();
			try { File.Delete(f); } catch (Exception) { }
			if (updateNotes == "") { updateTag = ""; return; }
			Say("Updated to v" + updateTag);
			if (where == "home" && tour == null) Go("home");
		} catch (Exception) { }
	}

	void DismissNotes() {
		updateNotes = "";
		updateTag = "";
		try { File.Delete(IOPath.Combine(Store.Root, "updated")); } catch (Exception) { }
		if (where == "home" && tour == null) Go("home");
	}

	// ---- tutorial: five short cards, once on the first start and again from the question mark ----

	Grid tour;

	static string Seen {
		get { return IOPath.Combine(Store.Root, "tutorial-seen"); }
	}

	void EndTour() {
		var gone = tour;
		tour = null;
		try {
			Directory.CreateDirectory(Store.Root);
			File.WriteAllText(Seen, "");
		} catch (Exception) {
			// It will simply show once more next time.
		}
		if (gone == null) return;
		Aside(false);
		gone.IsHitTestVisible = false;
		var end = Ui.Ease(0, 200);
		end.Completed += delegate { shell.Children.Remove(gone); };
		gone.BeginAnimation(OpacityProperty, end);
	}

	/// Makes room: everything else fades away while the tutorial is up.
	void Aside(bool away) {
		page.IsHitTestVisible = rail.IsHitTestVisible = !away;
		page.BeginAnimation(OpacityProperty, Ui.Ease(away ? 0 : 1, 240));
		rail.BeginAnimation(OpacityProperty, Ui.Ease(away ? 0 : 1, 240));
	}

	void Tour(int step) {
		string[][] cards = {
			new[] { "", "Welcome to Veyra", "This launcher sets up Minecraft with Veyra for you. Here is how it works, in under a minute." },
			new[] { PlusIcon, "Make an instance", "An instance is its own copy of Minecraft with its own version, mods, settings and worlds. Press Create instance, pick a version marked Veyra and give it a name." },
			new[] { BrowseIcon, "Add mods and packs", "The search finds mods, texture packs and shaders for your version. Installed lists everything: switch items off, or press Add files to drop in a mod or pack from your PC." },
			new[] { PlayIcon, "Pick an account and play", "Add an offline name or sign in with Microsoft on the Accounts page. Then press Play: Minecraft starts right from here with Veyra." },
			new[] { "key", "In the game", "Press Right Shift to open the Veyra menu. Click a module to switch it on, or its gear for settings. Keybinds and the HUD editor are at the top of that menu." }
		};
		if (tour == null) {
			tour = new Grid { Opacity = 0 };
			tour.Children.Add(new Border { Background = Ui.Paint("#01000000"), CornerRadius = new CornerRadius(19) });
			Aside(true);
			Grid.SetColumnSpan(tour, 2);
			Panel.SetZIndex(tour, 4);
			shell.Children.Add(tour);
			tour.BeginAnimation(OpacityProperty, Ui.Ease(1, 240));
		}
		while (tour.Children.Count > 1) tour.Children.RemoveAt(1);
		string[] c = cards[step];
		bool last = step == cards.Length - 1;
		var col = new StackPanel { Width = 380, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
		FrameworkElement sign = c[0] == "" ? Ui.Mark(42, "#F4F4F6") : c[0] == "key" ? (FrameworkElement) Ui.Text("Right Shift", 14, "#F4F4F6", true) : Ui.Line(c[0], 34, "#F4F4F6");
		sign.HorizontalAlignment = HorizontalAlignment.Center;
		sign.VerticalAlignment = VerticalAlignment.Center;
		bool key = c[0] == "key";
		col.Children.Add(Ui.Rise(new Border { Width = key ? 132 : 82, Height = key ? 54 : 82, Margin = new Thickness(0, key ? 14 : 0, 0, key ? 14 : 0), CornerRadius = new CornerRadius(key ? 13 : 26), Background = Ui.Paint("#1A1A1D"), BorderBrush = Ui.Paint("#2A2A2F"), BorderThickness = new Thickness(key ? 1 : 0, key ? 1 : 0, key ? 1 : 0, key ? 4 : 0), Child = sign, HorizontalAlignment = HorizontalAlignment.Center }, 0, 22));
		var head = Ui.Text(c[1], 25, "#FFFFFF", true);
		head.HorizontalAlignment = HorizontalAlignment.Center;
		head.Margin = new Thickness(0, 18, 0, 8);
		col.Children.Add(Ui.Rise(head, 60));
		var text = Ui.Text(c[2], 14, "#A4A4AD");
		text.TextWrapping = TextWrapping.Wrap;
		text.TextAlignment = TextAlignment.Center;
		text.LineHeight = 21;
		text.Height = 84;
		col.Children.Add(Ui.Rise(text, 100));
		var dots = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 12, 0, 18) };
		for (int i = 0; i < cards.Length; i++) dots.Children.Add(new Border { Width = i == step ? 18 : 6, Height = 6, CornerRadius = new CornerRadius(3), Margin = new Thickness(3, 0, 3, 0), Background = Ui.Paint(i == step ? "#F4F4F6" : "#34343A") });
		col.Children.Add(dots);
		col.Children.Add(Ui.Rise(Ui.Button(last ? now == null ? "Make my first instance" : "Done" : "Next", true, delegate {
			if (!last) {
				Tour(step + 1);
				return;
			}
			EndTour();
			if (now == null) New();
		}, 46), 140));
		var other = Ui.Button(step == 0 ? "Skip" : "Back", false, delegate {
			if (step == 0) EndTour();
			else Tour(step - 1);
		});
		other.Margin = new Thickness(0, 8, 0, 0);
		col.Children.Add(Ui.Rise(other, 170));
		tour.Children.Add(col);
	}

	static readonly string[][] Pages = { new[] { "home", HomeIcon, "Play" }, new[] { "mods", ModsIcon, "Installed" }, new[] { "browse", BrowseIcon, "Find content" }, new[] { "accounts", AccountIcon, "Accounts" }, new[] { "look", LookIcon, "Look and sound" } };
	readonly TranslateTransform mark = new TranslateTransform(0, 0);
	const double Step = 50;

	void Rail() {
		rail.Children.Clear();
		var icons = new StackPanel();
		int at = Math.Max(0, Array.FindIndex(Pages, p => p[0] == where));
		foreach (string[] r in Pages) {
			string to = r[0];
			bool on = where == to;
			var b = new Border { Width = 42, Height = 42, CornerRadius = new CornerRadius(13), Margin = new Thickness(0, 4, 0, 4), Child = Ui.Line(r[1], 19, on ? "#0C0C0D" : "#8C8C95"), ToolTip = r[2] };
			icons.Children.Add(Ui.Press(b, "#000C0C0D", on ? "#000C0C0D" : "#1C1C1F", delegate { Go(to); }));
		}
		icons.Children.Add(Ui.Press(new Border { Width = 42, Height = 42, CornerRadius = new CornerRadius(13), Margin = new Thickness(0, 4, 0, 4), Child = Ui.Line(HelpIcon, 19, "#8C8C95"), ToolTip = "Tutorial" }, "#000C0C0D", "#1C1C1F", delegate { Tour(0); }));
		var pill = new Border { Width = 42, Height = 42, CornerRadius = new CornerRadius(13), Background = Ui.Paint("#F4F4F6"), VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 4, 0, 0), RenderTransform = mark };
		mark.BeginAnimation(TranslateTransform.YProperty, new DoubleAnimation(at * Step, TimeSpan.FromMilliseconds(360)) { EasingFunction = new BackEase { Amplitude = 0.35, EasingMode = EasingMode.EaseOut } });
		var g = new Grid();
		g.Children.Add(pill);
		g.Children.Add(icons);
		rail.Children.Add(new Border { Background = Ui.Paint("#B8101012"), CornerRadius = new CornerRadius(19), Padding = new Thickness(6, 4, 6, 4), Margin = new Thickness(14, 0, 0, 0), HorizontalAlignment = HorizontalAlignment.Center, Child = g });
	}

	void Go(string to) {
		if (to != "home" && to != "accounts" && to != "look" && now == null) {
			Say("Make an instance first.");
			to = "home";
		}
		int from = Array.FindIndex(Pages, p => p[0] == where), next = Array.FindIndex(Pages, p => p[0] == to);
		if (next != from && page.ActualWidth > 0 && page.Children.Count > 0) {
			Ghost(next > from ? -1 : 1);
			Sound.Play("page");
		}
		where = to;
		Rail();
		page.Children.Clear();
		if (to == "home") Home();
		else if (to == "mods") Mods();
		else if (to == "accounts") AccountPage();
		else if (to == "look") LookPage();
		else if (to == "instance") InstancePage();
		else Browse();
		Swell(next == from ? 8 : next > from ? 90 : -90);
	}

	/// A picture of the page you leave, pushed out while the next one follows.
	void Ghost(int way) {
		if (Ui.Calm) return;
		try {
			var dpi = PresentationSource.FromVisual(this).CompositionTarget.TransformToDevice.M11;
			var bmp = new RenderTargetBitmap((int) (page.ActualWidth * dpi), (int) (page.ActualHeight * dpi), 96 * dpi, 96 * dpi, PixelFormats.Pbgra32);
			var draw = new DrawingVisual();
			using (var dc = draw.RenderOpen()) dc.DrawRectangle(new VisualBrush(page) { Stretch = Stretch.None, AlignmentX = AlignmentX.Left, AlignmentY = AlignmentY.Top }, null, new Rect(0, 0, page.ActualWidth, page.ActualHeight));
			bmp.Render(draw);
			var old = new Image { Source = bmp, Width = page.ActualWidth, Height = page.ActualHeight, Margin = page.Margin, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Top, IsHitTestVisible = false, RenderTransformOrigin = new Point(0.5, 0.5) };
			var size = new ScaleTransform(1, 1);
			var move = new TranslateTransform();
			old.RenderTransform = new TransformGroup { Children = { size, move } };
			Grid.SetColumn(old, 1);
			shell.Children.Add(old);
			size.BeginAnimation(ScaleTransform.ScaleXProperty, Ui.Ease(0.93, 340));
			size.BeginAnimation(ScaleTransform.ScaleYProperty, Ui.Ease(0.93, 340));
			move.BeginAnimation(TranslateTransform.YProperty, Ui.Ease(way * 150, 340));
			var fade = Ui.Ease(0, 260);
			fade.Completed += delegate { shell.Children.Remove(old); };
			old.BeginAnimation(OpacityProperty, fade);
		} catch (Exception) {
			// The next page simply appears without its companion.
		}
	}

	/// Page change: the new page fades and glides in.
	void Swell(double from = 10) {
		if (Ui.Calm) from = 0;
		var move = new TranslateTransform(0, from);
		page.RenderTransform = move;
		page.Opacity = 0;
		page.BeginAnimation(OpacityProperty, Ui.Ease(1, 280));
		move.BeginAnimation(TranslateTransform.YProperty, Ui.Ease(0, 520));
	}

	async Task<bool> Work(Action job) {
		string wrong = null;
		await Task.Run(delegate {
			try {
				job();
			} catch (Exception e) {
				wrong = e.Message;
			}
		});
		if (wrong != null) Say(wrong, true);
		return wrong == null;
	}

	// ---- play ----

	Border Avatar(string name, double size) {
		var letter = Ui.Text(name.Length > 0 ? name.Substring(0, 1).ToUpperInvariant() : "?", size * 0.42, "#C8C8D0", true);
		letter.HorizontalAlignment = HorizontalAlignment.Center;
		letter.VerticalAlignment = VerticalAlignment.Center;
		return new Border { Width = size, Height = size, CornerRadius = new CornerRadius(size * 0.28), Background = Ui.Paint("#222226"), Child = letter };
	}

	Border LogoPic(double size) {
		var mark = Ui.Mark(size * 0.55, "#F4F4F6");
		mark.HorizontalAlignment = HorizontalAlignment.Center;
		mark.VerticalAlignment = VerticalAlignment.Center;
		return new Border { Width = size, Height = size, CornerRadius = new CornerRadius(size * 0.24), Background = Ui.Paint("#222226"), Child = mark };
	}

	Border AccountChip() {
		Account acc = Accounts.Current;
		var d = new DockPanel { LastChildFill = true };
		Border pic = acc == null ? Avatar("+", 28) : acc.Offline ? Avatar(acc.Name, 28) : Ui.Picture("https://mc-heads.net/avatar/" + acc.Uuid + "/64", acc.Name, 28);
		pic.Margin = new Thickness(0, 0, 10, 0);
		DockPanel.SetDock(pic, Dock.Left);
		d.Children.Add(pic);
		var tag = Ui.Text(acc == null ? "Add an account" : "Change", 12, "#77777F");
		tag.VerticalAlignment = VerticalAlignment.Center;
		DockPanel.SetDock(tag, Dock.Right);
		d.Children.Add(tag);
		var col = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
		col.Children.Add(Ui.Text(acc == null ? "No account yet" : acc.Name, 13, acc == null ? "#D6D6DC" : "#FFFFFF", true));
		col.Children.Add(Ui.Text(acc == null ? "Offline name or Microsoft" : acc.Offline ? "Offline account" : "Microsoft account", 11.5, "#8C8C95"));
		d.Children.Add(col);
		return Ui.Press(new Border { Height = 46, CornerRadius = new CornerRadius(12), Padding = new Thickness(10, 0, 13, 0), Margin = new Thickness(0, 14, 0, 2), Child = d }, "#00151517", "#1C1C1F", delegate { Go("accounts"); });
	}

	/// The mark, huge and faint, leaning a little toward the pointer.
	FrameworkElement Shadow() {
		var big = Ui.Mark(520, "#F4F4F6");
		big.Opacity = 0;
		big.IsHitTestVisible = false;
		big.HorizontalAlignment = HorizontalAlignment.Left;
		big.VerticalAlignment = VerticalAlignment.Center;
		big.Margin = new Thickness(-62, 30, 0, -30);
		var lean = new TranslateTransform();
		big.RenderTransform = lean;
		big.BeginAnimation(OpacityProperty, Ui.Ease(0.035, 1400, 100));
		MouseEventHandler follow = delegate(object s, MouseEventArgs e) {
			Point p = e.GetPosition(card);
			lean.BeginAnimation(TranslateTransform.XProperty, Ui.Ease((p.X / Math.Max(1, card.ActualWidth) - 0.5) * 26, 900));
			lean.BeginAnimation(TranslateTransform.YProperty, Ui.Ease((p.Y / Math.Max(1, card.ActualHeight) - 0.5) * 18, 900));
		};
		big.Loaded += delegate { card.MouseMove += follow; };
		big.Unloaded += delegate { card.MouseMove -= follow; };
		return big;
	}

	Border InstanceCard(Instance it) {
		bool on = it == now;
		var row = new DockPanel { LastChildFill = true };
		var tile = new Border { Width = 34, Height = 34, CornerRadius = new CornerRadius(10), Background = Ui.Paint(on ? "#F4F4F6" : "#242428"), Margin = new Thickness(0, 0, 12, 0) };
		if (it.Veyra) {
			tile.Child = Ui.Mark(18, on ? "#0C0C0D" : "#B4B4BC");
		} else {
			var letter = Ui.Text(it.Name.Length > 0 ? it.Name.Substring(0, 1).ToUpperInvariant() : "?", 14, on ? "#0C0C0D" : "#B4B4BC", true);
			letter.HorizontalAlignment = HorizontalAlignment.Center;
			letter.VerticalAlignment = VerticalAlignment.Center;
			tile.Child = letter;
		}
		row.Children.Add(tile);
		var words = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
		words.Children.Add(Ui.Text(it.Name, 13.5, on ? "#FFFFFF" : "#C4C4CC", true));
		int n = it.Mods.Count(m => m.On);
		words.Children.Add(Ui.Text(it.Game + (it.Veyra ? it.Legit ? " Legit" : " PvP" : "") + ", " + n + (n == 1 ? " item" : " items"), 11.5, "#8C8C95"));
		row.Children.Add(words);
		return Ui.Follow(Ui.Press(new Border { Height = 56, Margin = new Thickness(0, 0, 0, 5), CornerRadius = new CornerRadius(14), Padding = new Thickness(11, 0, 12, 0), Child = row }, on ? "#2A2A2E" : "#00222226", on ? "#303034" : "#1E1E21", delegate {
			now = it;
			Go("home");
		}), 5);
	}

	void Home() {
		page.Children.Add(Shadow());
		var g = new Grid();
		g.ColumnDefinitions.Add(new ColumnDefinition());
		if (now != null) g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(296) });
		page.Children.Add(g);

		var col = new StackPanel { Width = now == null ? 380 : 390, HorizontalAlignment = now == null ? HorizontalAlignment.Center : HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(now == null ? 0 : 26, -16, 0, 0) };
		var head = Ui.Text(now == null ? "Welcome" : now.Name, 42, "#FFFFFF", true);
		head.TextWrapping = TextWrapping.Wrap;
		head.MaxHeight = 112;
		head.LineHeight = 50;
		head.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
		col.Children.Add(Ui.Rise(head, 40, 26));
		var sub = Ui.Text(now == null ? "Make your first instance to start playing." : "Minecraft " + now.Game + (now.Veyra ? now.Legit ? " with Veyra Legit" : " with Veyra PvP" : ""), 15, "#A4A4AD");
		sub.Margin = new Thickness(1, 6, 0, 0);
		col.Children.Add(Ui.Rise(sub, 100, 20));
		if (updateNotes != "") {
			var notesBox = new Border { CornerRadius = new CornerRadius(14), Background = Ui.Paint("#D0151517"), Padding = new Thickness(14), Margin = new Thickness(0, 16, 0, 0) };
			var notesStack = new StackPanel();
			notesStack.Children.Add(Ui.Text((updateRunning ? "New update released: v" : "Updated to v") + updateTag + (updateRunning ? " - downloading..." : ""), 13, "#7DEBFF", true));
			var notesText = Ui.Text(updateNotes.Length > 700 ? updateNotes.Substring(0, 700) + "..." : updateNotes, 12.5, "#C8C8D0");
			notesText.TextWrapping = TextWrapping.Wrap;
			notesText.MaxHeight = 150;
			notesText.Margin = new Thickness(0, 6, 0, 0);
			notesStack.Children.Add(notesText);
			if (!updateRunning) {
				Border ok = Ui.Button("Got it", false, delegate { DismissNotes(); }, 30);
				ok.HorizontalAlignment = HorizontalAlignment.Left;
				ok.Margin = new Thickness(0, 10, 0, 0);
				notesStack.Children.Add(ok);
			}
			notesBox.Child = notesStack;
			col.Children.Add(Ui.Rise(notesBox, 200));
		}
		if (now != null) {
			var chip = AccountChip();
			chip.Margin = new Thickness(0);
			col.Children.Add(Ui.Rise(new Border { CornerRadius = new CornerRadius(14), Background = Ui.Paint("#D0151517"), Margin = new Thickness(0, 26, 0, 12), Child = chip }, 160));
		}

		// The action belongs inside the button: a handler added afterwards never hears a click the button has dealt with.
		Border play = null;
		TextBlock label = Ui.Text(now == null ? "Create instance" : "Play", 16, "#0C0C0D", true);
		label.VerticalAlignment = VerticalAlignment.Center;
		var inner = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center };
		if (now != null) inner.Children.Add(new Shape { Data = Geometry.Parse(PlayIcon), Fill = Ui.Paint("#0C0C0D"), Width = 13, Height = 15, Stretch = Stretch.Uniform, Margin = new Thickness(0, 0, 11, 0), VerticalAlignment = VerticalAlignment.Center });
		inner.Children.Add(label);
		play = Ui.Press(new Border { Height = 56, CornerRadius = new CornerRadius(17), Child = inner }, "#F4F4F6", "#FFFFFFFF", delegate {
			if (now == null) New();
			else Play(label);
		});
		if (now == null) play.Margin = new Thickness(0, 28, 0, 0);
		Ui.Follow(play, 7);
		col.Children.Add(Ui.Rise(new Grid { Children = { play } }, 220));
		// Fills up while the game gets ready.
		load = new Border { Height = 3, CornerRadius = new CornerRadius(1.5), Background = new SolidColorBrush(Look.Now.Accent), HorizontalAlignment = HorizontalAlignment.Left, Width = 0, Margin = new Thickness(14, 7, 0, 0), Opacity = 0 };
		if (now != null) col.Children.Add(load);
		g.Children.Add(col);
		if (now == null) return;

		var tools = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 12, 0, 0) };
		tools.Children.Add(Ui.Button("Settings", false, delegate { Go("instance"); }, 34));
		if (fresh) {
			Border get = null;
			get = Ui.Button("Update to " + Update.Tag, false, delegate { GetUpdate(get); }, 34);
			get.Margin = new Thickness(8, 0, 0, 0);
			tools.Children.Add(get);
		}
		col.Children.Add(Ui.Rise(tools, 280));

		// Every instance in reach, no menu to open first.
		var side = new Grid { Margin = new Thickness(10, 12, 10, 10) };
		side.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
		side.RowDefinitions.Add(new RowDefinition());
		side.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
		var top = Ui.Text("Instances", 15, "#FFFFFF", true);
		top.Margin = new Thickness(8, 4, 0, 10);
		side.Children.Add(top);
		var list = new StackPanel();
		int k = 0;
		foreach (Instance i in all) list.Children.Add(new Grid { Children = { InstanceCard(i) } });
		foreach (FrameworkElement e in list.Children) Ui.Rise(e, 140 + 45 * Math.Min(k++, 8));
		var scroll = new ScrollViewer { Content = list, VerticalScrollBarVisibility = ScrollBarVisibility.Hidden };
		Ui.Glide(scroll);
		Grid.SetRow(scroll, 1);
		side.Children.Add(scroll);
		var more = Ui.Button("New instance", false, New, 40);
		more.Margin = new Thickness(0, 8, 0, 0);
		Grid.SetRow(more, 2);
		side.Children.Add(more);
		var panel = new Border { CornerRadius = new CornerRadius(20), Background = Ui.Paint("#D0131315"), Child = side };
		Grid.SetColumn(panel, 1);
		g.Children.Add(Ui.Rise(panel, 90, 30));
	}

	// ---- settings of one instance ----

	/// A row of choices, one of them on.
	static Border Pick(string[] names, int on, Action<int> set) {
		var g = new System.Windows.Controls.Primitives.UniformGrid { Rows = 1 };
		int at = on;
		Action fill = null;
		fill = delegate {
			g.Children.Clear();
			for (int i = 0; i < names.Length; i++) {
				int n = i;
				var t = Ui.Text(names[i], 13, n == at ? "#0C0C0D" : "#B4B4BC", n == at);
				t.HorizontalAlignment = HorizontalAlignment.Center;
				t.VerticalAlignment = VerticalAlignment.Center;
				g.Children.Add(Ui.Press(new Border { Height = 32, CornerRadius = new CornerRadius(9), Child = t }, n == at ? "#F4F4F6" : "#00222226", n == at ? "#FFFFFF" : "#26262A", delegate {
					at = n;
					fill();
					set(n);
				}));
			}
		};
		fill();
		return new Border { CornerRadius = new CornerRadius(12), Background = Ui.Paint("#D0131315"), Padding = new Thickness(4), Child = g };
	}

	static Border Titled(string title, string about, FrameworkElement below) {
		var c = new StackPanel();
		c.Children.Add(Ui.Text(title, 14, "#FFFFFF", true));
		var t = Ui.Text(about, 12.5, "#8C8C95");
		t.Margin = new Thickness(0, 2, 0, 10);
		c.Children.Add(t);
		c.Children.Add(below);
		return new Border { CornerRadius = new CornerRadius(14), Background = Ui.Paint("#D0131315"), Padding = new Thickness(16, 12, 16, 14), Margin = new Thickness(0, 0, 0, 7), Child = c };
	}

	void InstancePage() {
		StackPanel list;
		ScrollViewer scroll;
		Instance i = now;
		var g = Listing(i.Name, "Minecraft " + i.Game, null, out list, out scroll);
		var parts = new List<FrameworkElement>();
		if (i.Veyra) parts.Add(Titled("Client", "PvP has everything. Legit leaves out combat help, ESP and sparring", Pick(new[] { "PvP client", "Legit client" }, i.Legit ? 1 : 0, n => { i.Legit = n == 1; i.Save(); })));
		int[] sizes = new[] { 2048, 3072, 4096, 6144, 8192 }.Where(m => m <= 2048 || m <= Hardware.Total() * 0.7).ToArray();
		int near = Enumerable.Range(0, sizes.Length).OrderBy(n => Math.Abs(sizes[n] - i.Memory)).First();
		parts.Add(Titled("Memory", "4 GB is plenty; this computer has " + Math.Round(Hardware.Total() / 1024.0) + " GB", Pick(sizes.Select(m => m / 1024 + " GB").ToArray(), near, n => { i.Memory = sizes[n]; i.Save(); })));
		if (i.Game == "26.2" || i.Game == "26.3") parts.Add(Choice("Vulkan", "The newer graphics engine; turn it off if the picture misbehaves", i.Vulkan, on => { i.Vulkan = on; i.Save(); }));
		parts.Add(Choice("Speed mods", "Adds Sodium, Lithium, ImmediatelyFast and FerriteCore on the next start", i.Boost || i.Mods.Any(m => m.Project == "AANobbMI" && m.On), on => {
			i.Boost = on;
			i.Save();
			if (!on && i.Mods.Any(m => m.Project == "AANobbMI")) Say("Remove the ones you do not want under Mods.");
		}));
		var tools = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 6, 0, 0) };
		tools.Children.Add(Ui.Button("Open folder", false, delegate { Process.Start("explorer.exe", "\"" + now.Folder + "\""); }, 34));
		if (Store.Builds.Contains(i.Game)) {
			Border share = null;
			share = Ui.Button("Install to\u2026", false, delegate { InstallTo(share, i); }, 34);
			share.ToolTip = "Puts Veyra into a Fabric game of another launcher";
			share.Margin = new Thickness(8, 0, 0, 0);
			tools.Children.Add(share);
		}
		Border delete = null;
		bool sure = false;
		delete = Ui.Button("Delete", false, async delegate {
			if (!sure) {
				sure = true;
				((TextBlock) delete.Child).Text = "Delete worlds too?";
				return;
			}
			Instance gone = now;
			if (!await Work(delegate { Store.Delete(gone); })) return;
			all = Store.All();
			now = all.FirstOrDefault();
			Go("home");
			Say(gone.Name + " is in the recycle bin.");
		}, 34);
		delete.Margin = new Thickness(8, 0, 0, 0);
		tools.Children.Add(delete);
		parts.Add(tools);
		int k = 0;
		foreach (FrameworkElement e in parts) list.Children.Add(Ui.Rise(e, 40 * k++));
		page.Children.Add(g);
	}

	/// A list of the games other launchers have; a click puts Veyra into one.
	void InstallTo(Border under, Instance i) {
		var menu = new ContextMenu { Background = Ui.Paint("#1A1A1D"), Foreground = Brushes.White, BorderBrush = Ui.Paint("#2E2E33"), PlacementTarget = under, Placement = System.Windows.Controls.Primitives.PlacementMode.Bottom, MaxHeight = 380 };
		foreach (Others.Place p in Others.Find(i.Game)) {
			Others.Place to = p;
			var line = new MenuItem { Header = new TextBlock { Text = p.App + "  \u00B7  " + p.Name }, Background = Ui.Paint("#1A1A1D"), Foreground = Ui.Paint("#D0D0D6") };
			line.Click += async delegate {
				if (!await Work(delegate { Others.Install(to, i); })) return;
				Say("Veyra is in " + to.Name + ". " + (to.Game == "" ? "Start it with Fabric for Minecraft " + i.Game + "." : "Start it from " + to.App + "."));
			};
			menu.Items.Add(line);
		}
		if (menu.Items.Count == 0) {
			Say("No other launcher with a Fabric game for " + i.Game + " found.", true);
			return;
		}
		menu.IsOpen = true;
	}

	// ---- look and sound ----

	/// A bar to drag, 0 to 100.
	static Grid Slide(int value, Action<int> set, Action done) {
		const double Wide = 170;
		var full = new Border { Height = 4, CornerRadius = new CornerRadius(2), Background = Ui.Paint("#2E2E33"), VerticalAlignment = VerticalAlignment.Center };
		var part = new Border { Height = 4, CornerRadius = new CornerRadius(2), Background = Ui.Paint("#F4F4F6"), VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Left, Width = Wide * value / 100 };
		var knob = new Border { Width = 14, Height = 14, CornerRadius = new CornerRadius(7), Background = Brushes.White, VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(Wide * value / 100 - 7, 0, 0, 0) };
		var g = new Grid { Width = Wide, Height = 30, Background = Brushes.Transparent, Cursor = Cursors.Hand, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 7, 0), Children = { full, part, knob } };
		Action<MouseEventArgs> pull = delegate(MouseEventArgs e) {
			int v = (int) Math.Round(Math.Max(0, Math.Min(1, e.GetPosition(g).X / Wide)) * 100);
			part.Width = Wide * v / 100;
			knob.Margin = new Thickness(Wide * v / 100 - 7, 0, 0, 0);
			set(v);
		};
		g.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) {
			e.Handled = true;
			g.CaptureMouse();
			pull(e);
		};
		g.MouseMove += delegate(object s, MouseEventArgs e) { if (g.IsMouseCaptured) pull(e); };
		g.MouseLeftButtonUp += delegate {
			if (!g.IsMouseCaptured) return;
			g.ReleaseMouseCapture();
			done();
		};
		return g;
	}

	Border Choice(string title, string about, bool on, Action<bool> set) {
		return Choice(title, about, Ui.Switch(on, set));
	}

	Border Choice(string title, string about, FrameworkElement right) {
		var d = new DockPanel();
		DockPanel.SetDock(right, Dock.Right);
		d.Children.Add(right);
		var t = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
		t.Children.Add(Ui.Text(title, 14, "#FFFFFF", true));
		t.Children.Add(Ui.Text(about, 12.5, "#8C8C95"));
		d.Children.Add(t);
		return new Border { CornerRadius = new CornerRadius(14), Background = Ui.Paint("#D0131315"), Padding = new Thickness(16, 12, 16, 12), Margin = new Thickness(0, 0, 0, 7), Child = d };
	}

	void LookPage() {
		StackPanel list;
		ScrollViewer scroll;
		var g = Listing("Look and sound", "", null, out list, out scroll);
		var tiles = new System.Windows.Controls.Primitives.UniformGrid { Columns = 5, Margin = new Thickness(-4, 0, -4, 14) };
		int n = 0;
		foreach (Look l in Look.All) {
			Look it = l;
			bool on = l == Look.Now;
			var swatch = new Border { Height = 62, CornerRadius = new CornerRadius(12), Background = new LinearGradientBrush(new GradientStopCollection { new GradientStop(Look.Mix(l.VaporA, Colors.Black, 0.45), 0), new GradientStop(l.VaporB, 0.55), new GradientStop(l.Accent, 1) }, new Point(0, 1), new Point(1, 0)) };
			var name = Ui.Text(l.Name, 13, on ? "#0C0C0D" : "#D6D6DC", on);
			name.HorizontalAlignment = HorizontalAlignment.Center;
			name.Margin = new Thickness(0, 7, 0, 1);
			var c = new StackPanel();
			c.Children.Add(swatch);
			c.Children.Add(name);
			var tile = Ui.Press(new Border { CornerRadius = new CornerRadius(17), Padding = new Thickness(6), Child = c }, on ? "#F4F4F6" : "#131315", on ? "#F4F4F6" : "#222226", delegate {
				Look.Now = it;
				Prefs.Theme = it.Name;
				Prefs.Save();
				toast.Background = Ui.Paint("#1C1C1F");
				Go("look");
			});
			tiles.Children.Add(Ui.Rise(new Grid { Margin = new Thickness(4), Children = { tile } }, 30 * n++));
		}
		list.Children.Add(tiles);
		list.Children.Add(Ui.Rise(Choice("Sounds", "Soft notes on clicks and when something is done", Prefs.Sound, on => ToggleSound()), 260));
		list.Children.Add(Ui.Rise(Choice("Lofi in the background", "Quiet chords while the launcher is open; they rest while you play", Prefs.Ambience, on => {
			Prefs.Ambience = on;
			Prefs.Save();
		}), 300));
		list.Children.Add(Ui.Rise(Choice("Volume", "For the sounds and the music", Slide(Prefs.Volume, v => Prefs.Volume = v, delegate {
			Prefs.Save();
			Sound.Play("click");
		})), 340));
		list.Children.Add(Ui.Rise(Choice("Less motion", "Pages fade instead of flying, and the opening is short", Prefs.Calm, on => {
			Prefs.Calm = on;
			Prefs.Save();
		}), 380));
		page.Children.Add(g);
	}

	Border load;

	void Progress(double part) {
		if (load == null) return;
		load.BeginAnimation(OpacityProperty, Ui.Ease(part > 0 && part < 1 ? 1 : 0, 200));
		load.BeginAnimation(WidthProperty, Ui.Ease(Math.Max(0, Math.Min(1, part)) * 362, 300));
	}

	/// The game is on its way: everything goes dark, the mark strikes together and the window folds away.
	async Task Launch(string name) {
		var dark = new Border { CornerRadius = new CornerRadius(19), Background = new SolidColorBrush(Color.FromArgb(236, 8, 8, 9)), Opacity = 0 };
		var col = new StackPanel { VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Center };
		col.Children.Add(Fx.Assemble(150, 950));
		var t = Ui.Text(name, 22, "#FFFFFF", true);
		t.HorizontalAlignment = HorizontalAlignment.Center;
		t.Margin = new Thickness(0, 22, 0, 0);
		col.Children.Add(Ui.Rise(t, 1000, 26));
		var sub = Ui.Text("Minecraft is starting", 13, "#8C8C95");
		sub.HorizontalAlignment = HorizontalAlignment.Center;
		sub.Margin = new Thickness(0, 4, 0, 0);
		col.Children.Add(Ui.Rise(sub, 1090, 20));
		dark.Child = col;
		Grid.SetColumnSpan(dark, 2);
		Panel.SetZIndex(dark, 20);
		shell.Children.Add(dark);
		dark.BeginAnimation(OpacityProperty, Ui.Ease(1, 420));
		Sound.Play("launch");
		var middle = new Point(ActualWidth / 2, ActualHeight / 2 - 34);
		Fx.Shake(card, 18, 950);
		Fx.Ring(middle, 30, 520, 7, 1200, 950);
		Fx.Ring(middle, 20, 330, 3, 900, 1040);
		Fx.Ring(middle, 10, 190, 2, 700, 1130);
		Fx.Splinters(middle, 40, 520, 1200, 950);
		await Task.Delay(2700);
		if (!testing) WindowState = WindowState.Minimized;
		await Task.Delay(300);
		shell.Children.Remove(dark);
	}

	async void Play(TextBlock label) {
		if (busy) return;
		if (Accounts.Current == null) {
			Say("Add an account first. An offline name takes a moment.", true);
			Go("accounts");
			return;
		}
		if (running != null) {
			bool alive = false;
			try { alive = !running.HasExited; } catch (Exception) { }
			if (alive) { Say("Minecraft is already running."); return; }
		}
		if (label.Parent != null) retries = 0;
		busy = true;
		Instance i = now;
		bool ok = false;
		label.Text = "Preparing";
		Action<string, double> tell = delegate(string text, double part) {
			Dispatcher.BeginInvoke(new Action(delegate {
				if (!busy) return;
				if (label.Text != text) Sound.Play("tick");
				label.Text = text;
				Progress(part);
			}));
		};
		ok = await Work(delegate {
			Accounts.EnsureUsable();
			if (testing) {
				Store.Prepare(i, tell);
			} else {
				running = Game.Start(i, Accounts.Current, tell);
			}
		});
		busy = false;
		label.Text = "Play";
		Progress(0);
		if (!ok) return;
		var show = Launch(i.Name);
		if (testing) {
			Say("Ready. " + i.Name + " is prepared.");
			return;
		}
		Say("Minecraft is starting with " + Accounts.Current.Name + ".");
		Watch(running, i);
	}

	int retries;

	/// Two mods that refuse to run together stop the game before it starts. Turns one of them off and tries again.
	bool Untangle(Instance i, string[] log) {
		var clash = Clashes.Find(log);
		var off = new List<string>();
		foreach (string id in clash.Keys) {
			Mod m = Clashes.Owner(i, id);
			if (m == null || !m.On || m.Project == Modrinth.FabricApi) continue;
			Store.Toggle(i, m);
			off.Add(m.Title + (clash[id] == "" ? "" : " (it does not run with " + clash[id] + ")"));
		}
		if (off.Count == 0) return false;
		string what = "Turned off " + string.Join(", ", off.ToArray()) + ".";
		if (retries++ < 3 && now == i) {
			Say(what + " Starting again.");
			Go("home");
			Play(new TextBlock());
		} else Say(what + " Press Play again.", true);
		return true;
	}

	void Watch(Process p, Instance i) {
		if (p == null) return;
		Task.Run(delegate {
			int code = 0; string text = "";
			string[] lines = new string[0];
			try { p.WaitForExit(); code = p.ExitCode; } catch (Exception) { }
			try {
				string log = IOPath.Combine(Store.Root, "launch.log");
				lines = File.Exists(log) ? File.ReadAllLines(log) : new string[0];
				text = Clashes.Why(lines);
			} catch (Exception) { }
			Dispatcher.BeginInvoke(new Action(delegate {
				if (running == p) running = null;
				if (code != 0 && Untangle(i, lines)) return;
				if (code != 0) Say(text != "" ? text : "Minecraft closed with an error. See launch.log in the Veyra folder.", true);
				else Say(i.Name + " closed.");
			}));
		});
	}

	async void New() {
		page.Children.Clear();
		var col = new StackPanel { Width = 360, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
		col.Children.Add(Ui.Rise(Ui.Text("New instance", 25, "#FFFFFF", true), 0));
		Border frame;
		TextBox name = Ui.Input("Name", out frame);
		frame.Margin = new Thickness(0, 18, 0, 10);
		col.Children.Add(Ui.Rise(frame, 60));
		var list = new StackPanel { Margin = new Thickness(4) };
		string chosen = games[0];
		Action fill = null;
		fill = delegate {
			list.Children.Clear();
			foreach (string g in games) {
				string game = g;
				var row = new DockPanel { LastChildFill = false };
				var t = Ui.Text("Minecraft " + game, 13, game == chosen ? "#FFFFFF" : "#B4B4BC", game == chosen);
				t.VerticalAlignment = VerticalAlignment.Center;
				row.Children.Add(t);
				if (Store.Builds.Contains(game)) {
					var v = Ui.Text(game == "26.3" || game == "26.2" ? "Veyra, Vulkan" : "Veyra", 12, "#8C8C95");
					v.VerticalAlignment = VerticalAlignment.Center;
					DockPanel.SetDock(v, Dock.Right);
					row.Children.Add(v);
				}
				list.Children.Add(Ui.Press(new Border { Height = 34, CornerRadius = new CornerRadius(9), Padding = new Thickness(11, 0, 11, 0), Margin = new Thickness(0, 0, 0, 3), Child = row }, game == chosen ? "#26262A" : "#00222226", "#26262A", delegate {
					chosen = game;
					fill();
				}));
			}
		};
		fill();
		var pickScroll = new ScrollViewer { MaxHeight = 172, Content = list, VerticalScrollBarVisibility = ScrollBarVisibility.Hidden };
		Ui.Glide(pickScroll);
		col.Children.Add(Ui.Rise(new Border { CornerRadius = new CornerRadius(13), Background = Ui.Paint("#151517"), Child = pickScroll }, 110));
		bool legit = false, boost = true;
		col.Children.Add(Ui.Rise(new Border { Margin = new Thickness(0, 10, 0, 0), Child = Pick(new[] { "PvP client", "Legit client" }, 0, n => legit = n == 1) }, 135));
		var speed = Choice("Speed mods", "Sodium, Lithium, ImmediatelyFast, FerriteCore", true, on => boost = on);
		speed.Margin = new Thickness(0, 10, 0, 0);
		col.Children.Add(Ui.Rise(speed, 150));
		var go = Ui.Button("Create", true, delegate {
			try {
				now = Store.Create(name.Text.Trim() == "" ? "Minecraft " + chosen + (legit && Store.Builds.Contains(chosen) ? " Legit" : "") : name.Text.Trim(), chosen, legit, boost);
				all = Store.All();
				now = all.First(i => i.Id == now.Id);
				Go("home");
				Say(now.Name + " is ready.");
			} catch (Exception e) {
				Say(e.Message, true);
			}
		}, 44);
		go.Margin = new Thickness(0, 14, 0, 0);
		col.Children.Add(Ui.Rise(go, 160));
		var back = Ui.Button("Back", false, delegate { Go("home"); });
		back.Margin = new Thickness(0, 8, 0, 0);
		col.Children.Add(Ui.Rise(back, 200));
		page.Children.Add(col);
		Swell();
		List<string> found = null;
		if (games.Count <= Store.Builds.Length && await Work(delegate { found = Store.Games(); })) {
			// Versions Veyra runs on come first, then everything else Fabric supports.
			games = Store.Builds.Concat(found.Where(g => !Store.Builds.Contains(g))).ToList();
			fill();
		}
	}

	// ---- installed content ----

	Grid Listing(string title, string about, UIElement extra, out StackPanel list, out ScrollViewer scroll) {
		var g = new Grid();
		g.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
		g.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
		g.RowDefinitions.Add(new RowDefinition());
		var head = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(2, 0, 0, 14) };
		head.Children.Add(Ui.Text(title, 23, "#FFFFFF", true));
		var t = Ui.Text(about, 13, "#77777F");
		t.Margin = new Thickness(12, 9, 0, 0);
		head.Children.Add(t);
		g.Children.Add(Ui.Rise(head, 0));
		if (extra != null) {
			Grid.SetRow(extra, 1);
			g.Children.Add(extra);
		}
		list = new StackPanel();
		scroll = new ScrollViewer { Content = list, VerticalScrollBarVisibility = ScrollBarVisibility.Hidden, Margin = new Thickness(0, 4, 0, 0) };
		Ui.Glide(scroll);
		Grid.SetRow(scroll, 2);
		g.Children.Add(scroll);
		return g;
	}

	static Border Row(Border pic, string title, string about, FrameworkElement right) {
		var d = new DockPanel();
		pic.Margin = new Thickness(0, 0, 14, 0);
		DockPanel.SetDock(right, Dock.Right);
		right.VerticalAlignment = VerticalAlignment.Center;
		d.Children.Add(pic);
		d.Children.Add(right);
		var t = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 14, 0) };
		t.Children.Add(Ui.Text(title, 14, "#FFFFFF", true));
		var a = Ui.Text(about, 12.5, "#8C8C95");
		a.Margin = new Thickness(0, 2, 0, 0);
		t.Children.Add(a);
		d.Children.Add(t);
		var slide = new TranslateTransform(0, 0);
		d.RenderTransform = slide;
		var b = new Border { CornerRadius = new CornerRadius(14), Background = Ui.Paint("#131315"), Padding = new Thickness(12, 11, 14, 11), Margin = new Thickness(0, 0, 0, 7), Child = d };
		b.MouseEnter += delegate { Ui.Tint(b, "#1A1A1D"); slide.BeginAnimation(TranslateTransform.XProperty, Ui.Ease(3, 160)); };
		b.MouseLeave += delegate { Ui.Tint(b, "#131315"); slide.BeginAnimation(TranslateTransform.XProperty, Ui.Ease(0, 160)); };
		return b;
	}

	static Border Row(string icon, string title, string about, FrameworkElement right) {
		return Row(Ui.Picture(icon, title, 44), title, about, right);
	}

	Border IconFor(Mod m) {
		string url = m.Icon;
		Border pic = Ui.Picture(url, m.Title, 44);
		if (string.IsNullOrEmpty(url) && !string.IsNullOrEmpty(m.Project)) {
			Mod mm = m;
			Task.Run(delegate {
				string icon = Modrinth.Icon(mm.Project);
				if (icon == "") return;
				mm.Icon = icon;
				Dispatcher.BeginInvoke(new Action(delegate { Ui.SetPicture(pic, icon, mm.Title, 44); }));
			});
		}
		return pic;
	}

	static string ClassifyZip(string path) {
		try {
			using (var z = ZipFile.OpenRead(path)) {
				foreach (var en in z.Entries) {
					string full = en.FullName.Replace('\\', '/');
					if (full.StartsWith("shaders/") || full == "shaders") return Kinds.Shader;
				}
			}
		} catch (Exception) {
			// Not a readable zip: treat it as a texture pack so files still land in a real folder.
		}
		return Kinds.Pack;
	}

	void PickFiles() {
		if (now == null) { Say("Make an instance first.", true); return; }
		var dlg = new Microsoft.Win32.OpenFileDialog { Title = "Add mods, texture packs or shaders", Multiselect = true, Filter = "Mods and packs (*.jar;*.zip)|*.jar;*.zip|All files (*.*)|*.*" };
		if (dlg.ShowDialog() == true) AddFiles(dlg.FileNames);
	}

	void AddFiles(IEnumerable<string> paths) {
		if (now == null) { Say("Make an instance first.", true); return; }
		int added = 0;
		string skipped = null;
		string firstKind = null;
		foreach (string path in paths) {
			try {
				string ext = IOPath.GetExtension(path).ToLowerInvariant();
				string kind;
				if (ext == ".jar") kind = Kinds.Mod;
				else if (ext == ".zip" || ext == ".mcpack") kind = ClassifyZip(path);
				else { skipped = IOPath.GetFileName(path); continue; }
				string folder = Kinds.Folder(now, kind);
				Directory.CreateDirectory(folder);
				string file = IOPath.GetFileName(path);
				string dest = IOPath.Combine(folder, file);
				bool same = string.Equals(IOPath.GetFullPath(path), IOPath.GetFullPath(dest), StringComparison.OrdinalIgnoreCase);
				if (!same) File.Copy(path, dest, true);
				if (!now.Mods.Any(m => m.Kind == kind && m.File == file)) now.Mods.Add(new Mod { File = file, Title = IOPath.GetFileNameWithoutExtension(file), Kind = kind, On = true });
				if (firstKind == null) firstKind = kind;
				added++;
			} catch (Exception e) {
				Say("Could not add " + IOPath.GetFileName(path) + ": " + e.Message, true);
			}
		}
		if (added > 0) {
			now.Save();
			shelf = firstKind;
			Say(added + (added == 1 ? " file added to " : " files added to ") + now.Name + ".");
			Sound.Play("success");
			Go("mods");
		} else if (skipped != null) {
			Say(skipped + " is not a mod or pack. Use .jar for mods and .zip for texture packs or shaders.", true);
		}
	}

	void Mods() {
		StackPanel list;
		ScrollViewer scroll;
		var bar = new DockPanel { Margin = new Thickness(0, 0, 0, 10) };
		var add = Ui.Button("Add files", false, PickFiles, 32);
		add.ToolTip = "Add mods (.jar), texture packs or shaders (.zip)";
		DockPanel.SetDock(add, Dock.Right);
		bar.Children.Add(add);
		var tabs = new StackPanel { Orientation = Orientation.Horizontal };
		bar.Children.Add(tabs);
		var choices = new[] { new[] { Kinds.Mod, "Mods" }, new[] { Kinds.Pack, "Texture packs" }, new[] { Kinds.Shader, "Shaders" } };
		foreach (string[] k in choices) {
			string id = k[0];
			int count = now.Mods.Count(m => m.Kind == id);
			bool on = shelf == id;
			var t = Ui.Text(k[1] + "  " + count, 12.5, on ? "#0C0C0D" : "#B4B4BC", on);
			t.VerticalAlignment = VerticalAlignment.Center;
			tabs.Children.Add(Ui.Press(new Border { Height = 30, CornerRadius = new CornerRadius(15), Padding = new Thickness(14, 0, 14, 0), Margin = new Thickness(0, 0, 6, 0), Child = t }, on ? "#F4F4F6" : "#18181B", on ? "#FFFFFFFF" : "#26262A", delegate { shelf = id; Go("mods"); }));
		}
		var g = Listing("Installed", now.Name + ", Minecraft " + now.Game, bar, out list, out scroll);
		int n = 0;
		bool veyraRow = shelf == Kinds.Mod && Store.Builds.Contains(now.Game);
		if (veyraRow) {
			list.Children.Add(Ui.Rise(Row(LogoPic(44), "Veyra", "The client itself, kept up to date by the launcher", Ui.Switch(now.Veyra, on => {
				now.Veyra = on;
				now.Save();
			})), 40 * n++));
		}
		foreach (Mod m in now.Mods.Where(x => x.Kind == shelf).ToList()) {
			Mod mod = m;
			var right = new StackPanel { Orientation = Orientation.Horizontal };
			right.Children.Add(Ui.Switch(mod.On, on => {
				try {
					Store.Toggle(now, mod);
				} catch (Exception e) {
					Say(e.Message, true);
				}
			}));
			Border row = null;
			var gone = Ui.Button("Remove", false, delegate {
				try {
					Store.Remove(now, mod);
					list.Children.Remove(row);
					Say(mod.Title + " removed.");
				} catch (Exception e) {
					Say("Could not remove it. Close the game first. (" + e.Message + ")", true);
				}
			}, 30);
			gone.Margin = new Thickness(12, 0, 0, 0);
			right.Children.Add(gone);
			row = Row(IconFor(mod), mod.Title, mod.File, right);
			list.Children.Add(Ui.Rise(row, 40 * Math.Min(n++, 9)));
		}
		if (n == 0 && !veyraRow) {
			string empty = shelf == Kinds.Mod ? "Nothing here yet. Find mods with the search button on the left, or add a file." : "Nothing here yet. Browse " + (shelf == Kinds.Shader ? "shaders" : "texture packs") + ", or add a file.";
			list.Children.Add(Ui.Rise(Ui.Text(empty, 13, "#77777F"), 120));
		}
		page.Children.Add(g);
	}

	// ---- modrinth ----

	int asked;

	void Browse() {
		var tools = new StackPanel { Margin = new Thickness(0, 0, 0, 8) };
		Border frame;
		TextBox box = Ui.Input("Search Modrinth", out frame);
		box.Text = words;
		tools.Children.Add(Ui.Rise(frame, 50));
		var types = new WrapPanel { Margin = new Thickness(0, 9, 0, 0) };
		tools.Children.Add(Ui.Rise(types, 80));
		var chips = new WrapPanel { Margin = new Thickness(0, 8, 0, 0) };
		tools.Children.Add(Ui.Rise(chips, 90));
		StackPanel list;
		ScrollViewer scroll;
		string heading = browseType == Kinds.Pack ? "Browse texture packs" : browseType == Kinds.Shader ? "Browse shaders" : "Browse mods";
		page.Children.Add(Listing(heading, "for " + now.Name + ", Minecraft " + now.Game, tools, out list, out scroll));
		bool loading = false, end = false;
		int offset = 0;
		Func<bool, Task> load = null;
		load = async fresh => {
			if (loading && !fresh || end && !fresh) return;
			int mine = ++asked;
			loading = true;
			if (fresh) {
				offset = 0;
				end = false;
				list.Children.Clear();
				list.Children.Add(Ui.Rise(Ui.Text("Searching", 13, "#77777F"), 120));
			}
			List<Hit> hits = null;
			string q = words, k = kind, game = now.Game, type = browseType;
			int from = offset;
			bool ok = await Work(delegate { hits = Modrinth.Search(q, k, game, type, from); });
			// A newer search has started meanwhile, or the page is gone.
			if (mine != asked || where != "browse") return;
			loading = false;
			if (fresh) list.Children.Clear();
			if (!ok) return;
			end = hits.Count < 20;
			offset += hits.Count;
			if (fresh) scroll.ScrollToTop();
			string what = type == Kinds.Pack ? "texture packs" : type == Kinds.Shader ? "shaders" : "mods";
			if (offset == 0) list.Children.Add(Ui.Text("No " + what + " found for Minecraft " + game + ".", 13, "#77777F"));
			int n = 0;
			foreach (Hit h in hits) list.Children.Add(Ui.Rise(Found(h), 35 * Math.Min(n++, 10)));
		};
		Action paint = null;
		paint = delegate {
			types.Children.Clear();
			var group = new[] { new[] { Kinds.Mod, "Mods" }, new[] { Kinds.Pack, "Texture packs" }, new[] { Kinds.Shader, "Shaders" } };
			foreach (string[] t in group) {
				string id = t[0];
				bool on = browseType == id;
				var label = Ui.Text(t[1], 13, on ? "#FFFFFF" : "#8C8C95", on);
				label.VerticalAlignment = VerticalAlignment.Center;
				types.Children.Add(Ui.Press(new Border { Height = 32, CornerRadius = new CornerRadius(10), Padding = new Thickness(14, 0, 14, 0), Margin = new Thickness(0, 0, 6, 0), Child = label }, on ? "#222226" : "#0018181B", "#26262A", async delegate {
					if (browseType == id) return;
					browseType = id;
					kind = "";
					words = box.Text.Trim();
					paint();
					await load(true);
				}));
			}
			chips.Children.Clear();
			chips.Visibility = browseType == Kinds.Mod ? Visibility.Visible : Visibility.Collapsed;
			if (browseType != Kinds.Mod) return;
			foreach (string[] c in Categories) {
				string id = c[1];
				bool on = kind == id;
				var t = Ui.Text(c[0], 12.5, on ? "#0C0C0D" : "#B4B4BC", on);
				t.VerticalAlignment = VerticalAlignment.Center;
				chips.Children.Add(Ui.Press(new Border { Height = 28, CornerRadius = new CornerRadius(14), Padding = new Thickness(13, 0, 13, 0), Margin = new Thickness(0, 0, 6, 0), Child = t }, on ? "#F4F4F6" : "#18181B", on ? "#FFFFFFFF" : "#26262A", async delegate {
					kind = id;
					paint();
					await load(true);
				}));
			}
		};
		paint();
		var pause = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(350) };
		pause.Tick += async delegate {
			pause.Stop();
			if (words == box.Text.Trim()) return;
			words = box.Text.Trim();
			await load(true);
		};
		box.TextChanged += delegate {
			pause.Stop();
			pause.Start();
		};
		scroll.ScrollChanged += async delegate(object s, ScrollChangedEventArgs e) {
			if (e.VerticalChange > 0 && scroll.VerticalOffset > scroll.ScrollableHeight - 300) await load(false);
		};
		var first = load(true);
	}

	Border Found(Hit h) {
		bool has = now.Mods.Any(m => m.Project == h.Project);
		Border get = null;
		get = Ui.Button(has ? "Installed" : "Install", !has, async delegate {
			var label = (TextBlock) get.Child;
			if (label.Text != "Install") return;
			label.Text = "Installing";
			Instance i = now;
			bool ok = await Work(delegate {
				// One at a time, so two installs never fetch the same library twice.
				lock (i) Modrinth.Install(i, h.Project, h.Title, h.Icon, new HashSet<string>());
			});
			label.Text = ok ? "Installed" : "Install";
			if (ok) {
				get.Opacity = 0.55;
				Say(h.Title + " added to " + i.Name + ".");
				Sound.Play("success");
			}
		}, 32);
		if (has) get.Opacity = 0.55;
		get.MinWidth = 92;
		string many = h.Downloads >= 1000000 ? (h.Downloads / 1000000.0).ToString("0.#") + "M" : h.Downloads >= 1000 ? h.Downloads / 1000 + "k" : h.Downloads.ToString();
		var pic = Ui.Picture(h.Icon, h.Title, 44);
		return Row(pic, h.Title, many + " downloads, by " + h.Author + ".  " + h.About, get);
	}

	// ---- accounts ----

	void AccountPage() {
		page.Children.Clear();
		var col = new StackPanel { Width = 520, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 8, 0, 0) };
		var head = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(2, 0, 0, 16) };
		head.Children.Add(Ui.Text("Accounts", 23, "#FFFFFF", true));
		var sub = Ui.Text("Microsoft or offline names for starting the game", 13, "#77777F");
		sub.Margin = new Thickness(12, 9, 0, 0);
		head.Children.Add(sub);
		col.Children.Add(Ui.Rise(head, 0));

		if (Accounts.All.Count == 0) col.Children.Add(Ui.Rise(Ui.Text("No accounts yet. Add an offline name below, or sign in with Microsoft.", 13, "#8C8C95"), 50));
		foreach (Account a in Accounts.All.ToList()) {
			Account acc = a;
			var right = new StackPanel { Orientation = Orientation.Horizontal };
			if (acc == Accounts.Current) {
				var on = Ui.Text("Active", 12, "#8C8C95", true);
				on.VerticalAlignment = VerticalAlignment.Center;
				on.Margin = new Thickness(0, 0, 10, 0);
				right.Children.Add(on);
			} else {
				var use = Ui.Button("Use", true, delegate { Accounts.Select(acc); AccountPage(); Say("Now playing as " + acc.Name + "."); }, 30);
				use.Margin = new Thickness(0, 0, 8, 0);
				right.Children.Add(use);
			}
			var del = Ui.Button("Remove", false, delegate { Accounts.Remove(acc); AccountPage(); Say(acc.Name + " removed."); }, 30);
			right.Children.Add(del);
			Border pic = acc.Offline ? Avatar(acc.Name, 40) : Ui.Picture("https://mc-heads.net/avatar/" + acc.Uuid + "/64", acc.Name, 40);
			var row = Row(pic, acc.Name, acc.Offline ? "Offline account" : "Microsoft account", right);
			col.Children.Add(Ui.Rise(row, 40 * Math.Min(col.Children.Count, 8)));
		}

		// Microsoft: sign in with a code, no Azure setup.
		var msCol = new StackPanel();
		msCol.Children.Add(Ui.Text("Microsoft account", 14, "#FFFFFF", true));
		var msAbout = Ui.Text("Sign in with a short code in your browser.", 12.5, "#8C8C95");
		msAbout.Margin = new Thickness(0, 3, 0, 12);
		msCol.Children.Add(msAbout);
		var msHolder = new StackPanel();
		msCol.Children.Add(msHolder);
		if (loginBusy) {
			if (device != null) ShowDevice(msHolder, device);
			else msHolder.Children.Add(Ui.Text("Starting sign-in...", 13, "#B4B4BC"));
		} else {
			var signIn = Ui.Button("Sign in with Microsoft", true, delegate { SignInMicrosoft(msHolder); }, 36);
			signIn.HorizontalAlignment = HorizontalAlignment.Left;
			msHolder.Children.Add(signIn);
		}
		col.Children.Add(Ui.Rise(new Border { CornerRadius = new CornerRadius(14), Background = Ui.Paint("#131315"), Padding = new Thickness(16, 14, 16, 16), Margin = new Thickness(0, 10, 0, 0), Child = msCol }, 150));

		// Offline: just a name.
		Border offFrame;
		TextBox offName = Ui.Input("Name, 1 to 16 letters", out offFrame);
		offFrame.Width = 250;
		offFrame.HorizontalAlignment = HorizontalAlignment.Left;
		var offRow = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 12, 0, 0) };
		var addOff = Ui.Button("Add offline", true, delegate {
			try {
				Account acc = Accounts.AddOffline(offName.Text);
				AccountPage();
				Say(acc.Name + " is ready to play.");
				Sound.Play("success");
			} catch (Exception e) {
				Say(e.Message, true);
			}
		}, 36);
		addOff.Margin = new Thickness(10, 0, 0, 0);
		offRow.Children.Add(offFrame);
		offRow.Children.Add(addOff);
		var offCol = new StackPanel();
		offCol.Children.Add(Ui.Text("Offline account", 14, "#FFFFFF", true));
		var offAbout = Ui.Text("No sign-in needed. Works for single player and offline servers.", 12.5, "#8C8C95");
		offAbout.Margin = new Thickness(0, 3, 0, 0);
		offCol.Children.Add(offAbout);
		offCol.Children.Add(offRow);
		col.Children.Add(Ui.Rise(new Border { CornerRadius = new CornerRadius(14), Background = Ui.Paint("#131315"), Padding = new Thickness(16, 14, 16, 16), Margin = new Thickness(0, 16, 0, 0), Child = offCol }, 120));

		var scroll = new ScrollViewer { Content = col, VerticalScrollBarVisibility = ScrollBarVisibility.Hidden, Padding = new Thickness(0, 0, 6, 0) };
		Ui.Glide(scroll);
		page.Children.Add(scroll);
	}

	void ShowDevice(StackPanel holder, DeviceLogin d) {
		holder.Children.Clear();
		holder.Children.Add(Ui.Text("Open this page and enter the code:", 13, "#B4B4BC"));
		var code = new TextBlock { Text = d.UserCode, FontFamily = Ui.Font, FontSize = 28, FontWeight = FontWeights.SemiBold, Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 8, 0, 9) };
		var codeBox = new Border { CornerRadius = new CornerRadius(12), Background = Ui.Paint("#1A1A1D"), BorderBrush = Ui.Paint("#2A2A2F"), BorderThickness = new Thickness(1), Padding = new Thickness(18, 8, 18, 10), Child = code, HorizontalAlignment = HorizontalAlignment.Left };
		holder.Children.Add(codeBox);
		var row = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 0, 0, 10) };
		var open = Ui.Button("Open browser", true, delegate { OpenUrl(d.Url); }, 34);
		open.Margin = new Thickness(0, 0, 8, 0);
		var copy = Ui.Button("Copy code", false, delegate {
			try { Clipboard.SetText(d.UserCode); Say("Code copied."); } catch (Exception) { Say("Could not copy. Select the code and copy it.", true); }
		}, 34);
		copy.Margin = new Thickness(0, 0, 8, 0);
		var stop = Ui.Button("Cancel", false, delegate { cancelLogin = true; }, 34);
		row.Children.Add(open);
		row.Children.Add(copy);
		row.Children.Add(stop);
		holder.Children.Add(row);
		holder.Children.Add(Ui.Text("Waiting for you to sign in...", 12.5, "#8C8C95"));
	}

	void OpenUrl(string url) {
		try { Process.Start(url); } catch (Exception e) { Say("Could not open the browser. Go to microsoft.com/link and type the code. (" + e.Message + ")", true); }
	}

	async void SignInMicrosoft(StackPanel holder) {
		if (loginBusy) return;
		loginBusy = true;
		cancelLogin = false;
		holder.Children.Clear();
		holder.Children.Add(Ui.Text("Starting sign-in...", 13, "#B4B4BC"));
		DeviceLogin d = null;
		string err = null;
		await Task.Run(delegate {
			try { d = Auth.Start(); } catch (Exception e) { err = e.Message; }
		});
		if (where != "accounts") { loginBusy = false; return; }
		if (err != null || d == null) {
			loginBusy = false;
			AccountPage();
			Say(err ?? "Sign-in could not start.", true);
			return;
		}
		device = d;
		ShowDevice(holder, d);
		// Open the Microsoft page right away, so the code can be typed without another click.
		OpenUrl(d.Url);
		Account acc = null;
		string fail = null;
		await Task.Run(delegate {
			try { acc = Auth.SignIn(d, delegate { return cancelLogin; }); } catch (Exception e) { fail = e.Message; }
		});
		loginBusy = false;
		device = null;
		if (acc != null) Accounts.AddMicrosoft(acc);
		if (where == "accounts") AccountPage();
		if (acc != null) {
			Say("Signed in as " + acc.Name + ".");
			Sound.Play("success");
		} else if (fail != "Sign-in cancelled.") {
			Say(fail ?? "Sign-in failed.", true);
		}
	}

	// ---- start ----

	/// Finds a label on screen and sends the same events a mouse does, so a dead button fails the test.
	static bool Click(DependencyObject root, string label) {
		for (int i = VisualTreeHelper.GetChildrenCount(root) - 1; i >= 0; i--) {
			var child = VisualTreeHelper.GetChild(root, i);
			var t = child as TextBlock;
			if (t != null && t.Text == label && t.IsVisible) {
				foreach (var kind in new[] { Mouse.MouseDownEvent, Mouse.MouseUpEvent }) t.RaiseEvent(new MouseButtonEventArgs(Mouse.PrimaryDevice, Environment.TickCount, MouseButton.Left) { RoutedEvent = kind });
				return true;
			}
			if (Click(child, label)) return true;
		}
		return false;
	}

	static bool Boosted() {
		var i = Store.Create("Boost", "1.21.11", true, true);
		Store.Prepare(i, (t, p) => { });
		return !i.Boost && i.Mods.Count(m => m.Project == "AANobbMI" || m.Project == "gvQqBUqZ" || m.Project == "5ZwdcRci" || m.Project == "uXXizFIs") == 4;
	}

	static void Shoot(Launcher w, string file) {
		w.UpdateLayout();
		var bmp = new RenderTargetBitmap(2080, 1360, 192, 192, PixelFormats.Pbgra32);
		bmp.Render(w);
		var png = new PngBitmapEncoder();
		png.Frames.Add(BitmapFrame.Create(bmp));
		using (Stream s = File.Create(file)) png.Save(s);
	}

	[STAThread]
	static int Main(string[] args) {
		// --smoke <folder> [version] [vulkan] [clash]: starts one real game, watches until it is up, then stops it.
		if (args.Length >= 2 && args[0] == "--smoke") {
			string game = args.Length > 2 ? args[2] : "26.3";
			string sm = IOPath.GetFullPath(args[1]);
			Store.Root = IOPath.Combine(sm, "launcher");
			Accounts.Load();
			var acc = Accounts.AddOffline("SmokeTest");
			Instance inst = Store.Create("Smoke " + game, game, false, true);
			string copy = args.FirstOrDefault(x => x.StartsWith("mods="));
			if (copy != null) {
				foreach (string f in Directory.GetFiles(copy.Substring(5), "*.jar")) if (!IOPath.GetFileName(f).StartsWith("veyra-client")) File.Copy(f, IOPath.Combine(inst.ModFolder, IOPath.GetFileName(f)));
				inst = Store.All().First(x => x.Id == inst.Id);
				inst.Boost = false;
			}
			inst.Vulkan = args.Contains("vulkan");
			inst.Save();
			var lines = new List<string>();
			string result = "";
			try {
				if (args.Contains("clash")) foreach (string id in new[] { "chloride", "sodium-extra" }) Modrinth.Install(inst, id, "", "", new HashSet<string>());
				for (int turn = 0; turn < 4; turn++) {
					Process p = Game.Start(inst, acc, (t, part) => { lock (lines) lines.Add(t); });
					string log = IOPath.Combine(Store.Root, "launch.log");
					bool up = false;
					for (int n = 0; n < 150 && !p.HasExited && !up; n++) {
						Thread.Sleep(500);
						using (var f = new FileStream(log, FileMode.Open, FileAccess.Read, FileShare.ReadWrite)) using (var rd = new StreamReader(f)) up = rd.ReadToEnd().Contains("Sound engine started");
					}
					if (up) Thread.Sleep(4000);
					if (!p.HasExited) {
						result += up ? "OK the title screen is up" : "FAIL still loading after 75 s";
						p.Kill();
						break;
					}
					var clash = Clashes.Find(File.ReadAllLines(log));
					string off = "";
					foreach (string id in clash.Keys) {
						Mod m = Clashes.Owner(inst, id);
						if (m == null || !m.On) continue;
						Store.Toggle(inst, m);
						off += m.Title + " ";
					}
					result += "exit " + p.ExitCode + ", turned off: " + off + "; ";
					if (off == "") { result = "FAIL " + result; break; }
				}
			} catch (Exception e) {
				result = "FAIL " + e;
			}
			try {
				string log = IOPath.Combine(Store.Root, "launch.log");
				string tail = File.Exists(log) ? string.Join("\n", File.ReadAllLines(log).Reverse().Take(25).Reverse()) : "(no launch.log)";
				File.WriteAllText(IOPath.Combine(sm, "smoke.txt"), result + "\n" + string.Join("\n", lines) + "\n--- log tail ---\n" + tail + "\n");
			} catch (Exception) { }
			return 0;
		}
		// --test <folder>: runs everything against that folder instead of the real game and saves pictures there.
		if (args.Length == 2 && args[0] == "--test") {
			string dir = IOPath.GetFullPath(args[1]);
			testing = true;
			Store.Root = IOPath.Combine(dir, "launcher");
			Store.Minecraft = IOPath.Combine(dir, "minecraft");
			Directory.CreateDirectory(Store.Root);
			var log = new StringWriter();
			var a = new Application();
			try {
				Accounts.Load();
				var off = Accounts.AddOffline("TestPlayer");
				log.WriteLine("OK offline account: " + off.Name + " " + off.Uuid);
				foreach (string game in Store.Builds) {
					Instance i = Store.Create("Test " + game, game);
					Modrinth.Install(i, "AANobbMI", "Sodium", "", new HashSet<string>());
					string id = Store.Prepare(i, (t, p) => { });
					Store.Toggle(i, i.Mods[0]);
					log.WriteLine("OK " + game + " " + id + ": " + string.Join(", ", Directory.GetFiles(i.ModFolder).Select(IOPath.GetFileName)));
				}
				log.WriteLine("OK search mods: " + string.Join(", ", Modrinth.Search("shader", "", "26.3", Kinds.Mod, 0).Take(3).Select(h => h.Title + " " + h.Icon.Substring(0, Math.Min(28, h.Icon.Length)))));
				var packs = Modrinth.Search("", "", "26.3", Kinds.Pack, 0);
				var shaders = Modrinth.Search("", "", "26.3", Kinds.Shader, 0);
				log.WriteLine("OK search packs: " + string.Join(", ", packs.Take(3).Select(h => h.Title)));
				log.WriteLine("OK search shaders: " + string.Join(", ", shaders.Take(3).Select(h => h.Title)));
				Instance first = Store.All().First();
				Modrinth.Install(first, packs.First().Project, packs.First().Title, packs.First().Icon, new HashSet<string>());
				log.WriteLine("OK install pack: " + string.Join(", ", Directory.GetFiles(Kinds.Folder(first, Kinds.Pack)).Select(IOPath.GetFileName)) + " kind=" + first.Mods.Last().Kind);
				log.WriteLine("OK java: " + Game.FindJava(21) + " | " + Game.FindJava(25));
				string[,] whys = {
					{ "- Mod 'Sodium Extra' (sodium-extra) 0.8.0 requires version 0.8.0 or later of sodium, which is missing!", "Sodium Extra needs sodium. " },
					{ "- Mod 'Iris' (iris) 1.9 requires version 0.8.x of mod 'Sodium' (sodium), but only the wrong version is present: 0.7!", "Iris needs another version of Sodium. " },
					{ "org.spongepowered.asm.mixin.injection.throwables.InjectionError: Critical injection failure in a.mixins.json:B from mod badmod\nCaused by: x", "The mod \"badmod\" stopped" },
					{ "java.lang.OutOfMemoryError: Java heap space", "Minecraft ran out of memory" },
					{ "[12:00:00] [main/ERROR]: hm\nCaused by: java.io.IOException: disk full", "java.io.IOException: disk full" },
					{ "[12:00:00] [main/INFO]: Stopping!", "" } };
				for (int n = 0; n < whys.GetLength(0); n++) {
					string why = Clashes.Why(("--- start\n" + whys[n, 0]).Split('\n'));
					log.WriteLine((whys[n, 1] == "" ? why == "" : why.StartsWith(whys[n, 1])) ? "OK reason: " + why : "FAIL reason: " + why);
				}
				log.WriteLine("OK versions: " + Store.Games().Count + ", instances " + Store.All().Count);
			} catch (Exception e) {
				log.WriteLine("FAIL " + e);
			}
			File.WriteAllText(IOPath.Combine(dir, "log.txt"), log.ToString());
			var w = new Launcher { WindowStartupLocation = WindowStartupLocation.Manual, Left = -4000, Top = 0, ShowActivated = false, ShowInTaskbar = false };
			bool started = false;
			w.ContentRendered += async delegate {
				if (started) return;
				started = true;
				Action<string, bool> check = (what, ok) => File.AppendAllText(IOPath.Combine(dir, "log.txt"), (ok ? "OK " : "FAIL ") + what + "\r\n");
				w.all = new List<Instance>();
				w.now = null;
				var intro = w.Intro();
				foreach (int ms in new[] { 330, 230, 200, 440 }) {
					await Task.Delay(ms);
					Shoot(w, IOPath.Combine(dir, "intro" + ms + ".png"));
				}
				await intro;
				await Task.Delay(1000);
				check("tutorial opens on the first start", w.tour != null);
				for (int i = 0; i < 5; i++) {
					Shoot(w, IOPath.Combine(dir, "tour" + i + ".png"));
					if (i < 4) check("tutorial next " + i, Click(w, "Next"));
					await Task.Delay(700);
				}
				check("tutorial back", Click(w, "Back"));
				await Task.Delay(300);
				Click(w, "Next");
				await Task.Delay(300);
				check("tutorial ends", Click(w, "Make my first instance") && w.tour == null && File.Exists(Seen));
				await Task.Delay(2500);
				Shoot(w, IOPath.Combine(dir, "new.png"));
				check("back leaves the form", Click(w, "Back"));
				await Task.Delay(700);
				Shoot(w, IOPath.Combine(dir, "empty.png"));
				check("create instance button opens the form", Click(w, "Create instance"));
				await Task.Delay(600);
				check("a version can be picked", Click(w, "Minecraft 26.2"));
				await Task.Delay(500);
				int before = Store.All().Count;
				check("create makes an instance", Click(w, "Create") && Store.All().Count == before + 1 && w.now != null && w.now.Game == "26.2");
				await Task.Delay(1000);
				Shoot(w, IOPath.Combine(dir, "home.png"));
				check("another instance can be chosen", Click(w, "Test 1.21.11") && w.now.Game == "1.21.11");
				await Task.Delay(600);
				foreach (string look in new[] { "Ocean", "Sunset", "Mint" }) {
					w.Go("look");
					await Task.Delay(700);
					check("look " + look, Click(w, look) && Look.Now.Name == look);
					await Task.Delay(1500);
					Shoot(w, IOPath.Combine(dir, "look-" + look + ".png"));
					w.Go("home");
					await Task.Delay(1100);
					Shoot(w, IOPath.Combine(dir, "home-" + look + ".png"));
				}
				check("settings open", Click(w, "Settings"));
				await Task.Delay(900);
				check("legit can be chosen", Click(w, "Legit client") && w.now.Legit && Store.All().First(x => x.Id == w.now.Id).Legit);
				check("memory can be chosen", Click(w, "2 GB") && Store.All().First(x => x.Id == w.now.Id).Memory == 2048);
				await Task.Delay(300);
				Shoot(w, IOPath.Combine(dir, "settings.png"));
				check("checksum list is read", Update.Expected("ab\n" + new string('a', 64) + "  VeyraLauncher.exe\n", "VeyraLauncher.exe") == new string('a', 64) && Update.Expected("x", "VeyraLauncher.exe") == "");
				w.Go("look");
				await Task.Delay(700);
				Prefs.Calm = true;
				Prefs.Volume = 40;
				Prefs.Save();
				Prefs.Calm = false;
				Prefs.Volume = 100;
				Prefs.Load();
				check("volume and less motion are kept", Prefs.Calm && Prefs.Volume == 40);
				w.Go("look");
				await Task.Delay(500);
				Shoot(w, IOPath.Combine(dir, "calm.png"));
				Prefs.Calm = false;
				Prefs.Volume = 100;
				Prefs.Save();
				Click(w, "Mono");
				await Task.Delay(1200);
				w.Go("accounts");
				await Task.Delay(800);
				Shoot(w, IOPath.Combine(dir, "accounts.png"));
				check("account page shows the offline account", w.note != null);
				w.Go("browse");
				await Task.Delay(5000);
				Shoot(w, IOPath.Combine(dir, "browse.png"));
				check("texture pack tab opens", Click(w, "Texture packs"));
				await Task.Delay(5000);
				Shoot(w, IOPath.Combine(dir, "packs.png"));
				check("shader tab opens", Click(w, "Shaders"));
				await Task.Delay(5000);
				Shoot(w, IOPath.Combine(dir, "shaders.png"));
				w.Go("mods");
				await Task.Delay(1500);
				Shoot(w, IOPath.Combine(dir, "mods.png"));
				w.shelf = Kinds.Pack;
				w.Go("mods");
				await Task.Delay(1500);
				Shoot(w, IOPath.Combine(dir, "installed_packs.png"));
				w.Go("home");
				await Task.Delay(900);
				check("play button starts working", !w.busy && Click(w, "Play") && w.busy);
				for (int i = 0; i < 150 && w.busy; i++) await Task.Delay(200);
				check("play finished: " + w.note.Text, !w.busy && w.note.Text.StartsWith("Ready"));
				w.Go("home");
				await Task.Delay(700);
				var show = w.Launch("Test");
				foreach (int ms in new[] { 700, 330, 260, 700 }) {
					await Task.Delay(ms);
					Shoot(w, IOPath.Combine(dir, "launch" + ms + ".png"));
				}
				await show;
				check("speed mods came with a new instance", Boosted());
				a.Shutdown();
			};
			return a.Run(w);
		}
		var app = new Application();
		app.DispatcherUnhandledException += delegate(object s, DispatcherUnhandledExceptionEventArgs e) {
			e.Handled = true;
			var l = app.MainWindow as Launcher;
			if (l != null) l.Say(e.Exception.Message, true);
		};
		var win = new Launcher();
		win.ContentRendered += async delegate { await win.Intro(); };
		return app.Run(win);
	}
}
