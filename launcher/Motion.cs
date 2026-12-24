using System;
using System.Collections.Generic;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Effects;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using Path = System.Windows.Shapes.Path;

/// A value on a spring: it keeps its speed when the goal changes, so nothing ever jumps or starts over.
class Spring {
	static readonly List<Spring> Live = new List<Spring>();
	static bool hooked;
	static TimeSpan last;
	public double At, Speed, Goal;
	readonly double stiff, damp;
	readonly Action<double> set;

	public Spring(double at, double stiff, double damp, Action<double> set) {
		At = Goal = at;
		this.stiff = stiff;
		this.damp = damp;
		this.set = set;
	}

	public void To(double goal) {
		Goal = goal;
		if (Ui.Calm) {
			At = goal;
			Speed = 0;
			set(At);
			return;
		}
		if (!Live.Contains(this)) Live.Add(this);
		if (hooked) return;
		hooked = true;
		last = TimeSpan.Zero;
		CompositionTarget.Rendering += Tick;
	}

	/// A push without a new goal.
	public void Kick(double speed) {
		if (Ui.Calm) return;
		Speed += speed;
		To(Goal);
	}

	public void Put(double at) {
		At = Goal = at;
		Speed = 0;
		set(at);
	}

	/// Costs nothing while everything rests.
	static void Tick(object s, EventArgs e) {
		TimeSpan now = ((RenderingEventArgs) e).RenderingTime;
		if (now == last) return;
		double dt = last == TimeSpan.Zero ? 0.016 : Math.Min(0.05, (now - last).TotalSeconds);
		last = now;
		foreach (Spring p in Live.ToArray()) {
			// Small steps stay steady on a slow computer too.
			int steps = (int) Math.Ceiling(dt / 0.006);
			for (int i = 0; i < steps; i++) {
				p.Speed += (p.stiff * (p.Goal - p.At) - p.damp * p.Speed) * dt / steps;
				p.At += p.Speed * dt / steps;
			}
			if (Math.Abs(p.Goal - p.At) < 0.0005 * Math.Max(1, Math.Abs(p.Goal)) && Math.Abs(p.Speed) < 0.01) {
				p.At = p.Goal;
				p.Speed = 0;
				Live.Remove(p);
			}
			p.set(p.At);
		}
		if (Live.Count > 0) return;
		CompositionTarget.Rendering -= Tick;
		hooked = false;
	}
}

/// Things that answer the mouse.
static class Motion {
	static readonly Random Dice = new Random();

	class Layer {
		public Spring X, Y;
		public double Far;
	}

	static readonly List<Layer> Depths = new List<Layer>();

	/// Puts something nearer (positive) or further away; it shifts with the mouse.
	public static Grid Depth(UIElement e, double far) {
		var move = new TranslateTransform();
		var g = new Grid { Children = { e }, RenderTransform = move };
		Depths.Add(new Layer { Far = far, X = new Spring(0, 60, 14, v => move.X = v), Y = new Spring(0, 60, 14, v => move.Y = v) });
		return g;
	}

	public static void Forget() {
		Depths.Clear();
	}

	/// The mouse, from -1 to 1 across the window.
	public static void Eye(Point at) {
		if (Ui.Calm) return;
		foreach (Layer l in Depths) {
			l.X.To(-at.X * l.Far);
			l.Y.To(-at.Y * l.Far * 0.6);
		}
	}

	/// Light that runs out from the finger inside the thing that was pressed.
	public static void Ripple(Border b, MouseButtonEventArgs e) {
		if (Fx.Layer == null || Ui.Calm || b.ActualWidth < 8) return;
		Point from;
		try { from = b.TranslatePoint(new Point(), Fx.Layer); } catch (Exception) { return; }
		Point p = e.GetPosition(b);
		double w = b.ActualWidth, h = b.ActualHeight, reach = Math.Sqrt(w * w + h * h) * 2;
		var hole = new Canvas { Width = w, Height = h, IsHitTestVisible = false, Clip = new RectangleGeometry(new Rect(0, 0, w, h), b.CornerRadius.TopLeft, b.CornerRadius.TopLeft) };
		Canvas.SetLeft(hole, from.X);
		Canvas.SetTop(hole, from.Y);
		var light = new System.Windows.Shapes.Ellipse { Width = reach, Height = reach, Fill = new RadialGradientBrush(Color.FromArgb(20, 255, 255, 255), Color.FromArgb(120, 255, 255, 255)), RenderTransformOrigin = new Point(0.5, 0.5) };
		var size = new ScaleTransform(0.02, 0.02);
		light.RenderTransform = size;
		Canvas.SetLeft(light, p.X - reach / 2);
		Canvas.SetTop(light, p.Y - reach / 2);
		hole.Children.Add(light);
		Fx.Layer.Children.Add(hole);
		size.BeginAnimation(ScaleTransform.ScaleXProperty, Ui.Ease(1, 460));
		size.BeginAnimation(ScaleTransform.ScaleYProperty, Ui.Ease(1, 460));
		var fade = Ui.Ease(0, 460);
		fade.Completed += delegate { if (Fx.Layer != null) Fx.Layer.Children.Remove(hole); };
		light.BeginAnimation(UIElement.OpacityProperty, fade);
	}

	/// A new look pours over the window from where it was picked.
	public static void Wave(Point at, Color a, Color b) {
		if (Fx.Layer == null || Ui.Calm) return;
		double w = Fx.Layer.ActualWidth, h = Fx.Layer.ActualHeight;
		var hole = new Canvas { Width = w, Height = h, IsHitTestVisible = false, Clip = new RectangleGeometry(new Rect(20, 20, Math.Max(1, w - 40), Math.Max(1, h - 40)), 26, 26) };
		Fx.Layer.Children.Add(hole);
		for (int i = 0; i < 2; i++) {
			var c = i == 0 ? a : b;
			var fill = new RadialGradientBrush();
			fill.GradientStops.Add(new GradientStop(Color.FromArgb(0, c.R, c.G, c.B), 0.35));
			fill.GradientStops.Add(new GradientStop(Color.FromArgb(200, c.R, c.G, c.B), 0.93));
			fill.GradientStops.Add(new GradientStop(Color.FromArgb(0, c.R, c.G, c.B), 1));
			var ring = new System.Windows.Shapes.Ellipse { Width = 2800, Height = 2800, Fill = fill, RenderTransformOrigin = new Point(0.5, 0.5) };
			var size = new ScaleTransform(0, 0);
			ring.RenderTransform = size;
			Canvas.SetLeft(ring, at.X - 1400);
			Canvas.SetTop(ring, at.Y - 1400);
			hole.Children.Add(ring);
			size.BeginAnimation(ScaleTransform.ScaleXProperty, Ui.Ease(1, 1000, i * 110));
			size.BeginAnimation(ScaleTransform.ScaleYProperty, Ui.Ease(1, 1000, i * 110));
			var fade = Ui.Ease(0, 900, 160 + i * 110);
			if (i == 1) fade.Completed += delegate { if (Fx.Layer != null) Fx.Layer.Children.Remove(hole); };
			ring.BeginAnimation(UIElement.OpacityProperty, fade);
		}
	}

	/// Small blocks that are drawn into a button while the mouse is on it.
	public static void Gather(Border b) {
		DispatcherTimer beat = null;
		Action stop = delegate {
			if (beat != null) beat.Stop();
			beat = null;
		};
		b.MouseEnter += delegate {
			stop();
			if (Ui.Calm) return;
			beat = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(55) };
			beat.Tick += delegate { Pull(b); };
			beat.Start();
		};
		b.MouseLeave += delegate { stop(); };
		b.Unloaded += delegate { stop(); };
	}

	static void Pull(Border b) {
		if (Fx.Layer == null) return;
		Point middle;
		try { middle = b.TranslatePoint(new Point(b.ActualWidth / 2, b.ActualHeight / 2), Fx.Layer); } catch (Exception) { return; }
		double a = Dice.NextDouble() * Math.PI * 2, x = Math.Cos(a), y = Math.Sin(a), size = 3 + Dice.Next(3) * 2, w = b.ActualWidth / 2, h = b.ActualHeight / 2;
		var p = new Border { Width = size, Height = size, Background = new SolidColorBrush(Dice.Next(3) == 0 ? Colors.White : Dice.Next(2) == 0 ? Look.Now.Accent : Look.Far), IsHitTestVisible = false, Opacity = 0 };
		var move = new TranslateTransform();
		p.RenderTransform = move;
		Canvas.SetLeft(p, middle.X - size / 2);
		Canvas.SetTop(p, middle.Y - size / 2);
		Fx.Layer.Children.Add(p);
		var time = TimeSpan.FromMilliseconds(620 + Dice.Next(260));
		var ease = new CubicEase { EasingMode = EasingMode.EaseIn };
		move.BeginAnimation(TranslateTransform.XProperty, new DoubleAnimation(x * (w + 70), x * w * 0.96, time) { EasingFunction = ease });
		move.BeginAnimation(TranslateTransform.YProperty, new DoubleAnimation(y * (h + 58), y * h * 0.96, time) { EasingFunction = ease });
		var show = new DoubleAnimationUsingKeyFrames { Duration = time };
		show.KeyFrames.Add(new LinearDoubleKeyFrame(0, KeyTime.FromPercent(0)));
		show.KeyFrames.Add(new LinearDoubleKeyFrame(0.95, KeyTime.FromPercent(0.55)));
		show.KeyFrames.Add(new LinearDoubleKeyFrame(0, KeyTime.FromPercent(1)));
		show.Completed += delegate { if (Fx.Layer != null) Fx.Layer.Children.Remove(p); };
		p.BeginAnimation(UIElement.OpacityProperty, show);
	}

	/// The picture of a page falls apart into blocks, beginning where the mouse is.
	public static void Shatter(BitmapSource bmp, Canvas on, double w, double h, Point from, int way, Action done) {
		const int Cols = 12, Rows = 7;
		double tw = w / Cols, th = h / Rows, longest = -1;
		DoubleAnimation end = null;
		for (int y = 0; y < Rows; y++) for (int x = 0; x < Cols; x++) {
			int px = (int) (bmp.PixelWidth * x / Cols), py = (int) (bmp.PixelHeight * y / Rows), qx = (int) (bmp.PixelWidth * (x + 1) / Cols), qy = (int) (bmp.PixelHeight * (y + 1) / Rows);
			var part = new CroppedBitmap(bmp, new Int32Rect(px, py, Math.Max(1, qx - px), Math.Max(1, qy - py)));
			part.Freeze();
			var tile = new Image { Source = part, Width = tw + 0.5, Height = th + 0.5, Stretch = Stretch.Fill, RenderTransformOrigin = new Point(0.5, 0.5) };
			var size = new ScaleTransform(1, 1);
			var spin = new RotateTransform();
			var move = new TranslateTransform();
			tile.RenderTransform = new TransformGroup { Children = { size, spin, move } };
			Canvas.SetLeft(tile, x * tw);
			Canvas.SetTop(tile, y * th);
			on.Children.Add(tile);
			double dx = (x + 0.5) * tw - from.X, dy = (y + 0.5) * th - from.Y, wait = Math.Sqrt(dx * dx + dy * dy) * 0.20;
			var ease = new CubicEase { EasingMode = EasingMode.EaseIn };
			var time = TimeSpan.FromMilliseconds(250);
			Func<double, DoubleAnimation> go = to => new DoubleAnimation(to, time) { BeginTime = TimeSpan.FromMilliseconds(wait), EasingFunction = ease };
			size.BeginAnimation(ScaleTransform.ScaleXProperty, go(0));
			size.BeginAnimation(ScaleTransform.ScaleYProperty, go(0));
			spin.BeginAnimation(RotateTransform.AngleProperty, go((Dice.NextDouble() - 0.5) * 90));
			var fall = go(way * (36 + Dice.Next(40)));
			if (wait > longest) {
				longest = wait;
				end = fall;
			}
			move.BeginAnimation(TranslateTransform.YProperty, fall);
		}
		// Animations are copied when they start, so the end is timed instead of listened to.
		var over = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(longest + 290) };
		over.Tick += delegate {
			over.Stop();
			done();
		};
		over.Start();
	}

	/// A headline of separate letters: they jump in one after another and make way for the mouse.
	public static FrameworkElement Letters(string text, double size) {
		var lines = new WrapPanel { Background = Brushes.Transparent };
		var all = new List<TextBlock>();
		var lift = new List<Spring>();
		var paint = new List<SolidColorBrush>();
		string[] words = text.Split(' ');
		int n = 0;
		for (int i = 0; i < words.Length; i++) {
			var word = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 0, i < words.Length - 1 ? size * 0.25 : 0, 0) };
			foreach (char ch in words[i]) {
				var brush = new SolidColorBrush(Colors.White);
				var t = new TextBlock { Text = ch.ToString(), FontSize = size, FontFamily = Ui.Display, FontWeight = FontWeights.Bold, Foreground = brush, LineHeight = size * 1.02, LineStackingStrategy = LineStackingStrategy.BlockLineHeight };
				var move = new TranslateTransform();
				var turn = new RotateTransform();
				t.RenderTransformOrigin = new Point(0.5, 0.8);
				t.RenderTransform = new TransformGroup { Children = { turn, move } };
				double side = n % 2 == 0 ? 1 : -1;
				var up = new Spring(0, 210, 15, v => { move.Y = v; turn.Angle = v * 0.09 * side; });
				if (!Ui.Calm) {
					t.Opacity = 0;
					var late = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(40 + n * 26) };
					late.Tick += delegate {
						late.Stop();
						up.Put(size * 0.75);
						up.To(0);
						t.BeginAnimation(UIElement.OpacityProperty, Ui.Ease(1, 160));
					};
					late.Start();
				}
				word.Children.Add(t);
				all.Add(t);
				lift.Add(up);
				paint.Add(brush);
				n++;
			}
			lines.Children.Add(word);
		}
		lines.MouseMove += delegate(object s, MouseEventArgs e) {
			if (Ui.Calm) return;
			for (int i = 0; i < all.Count; i++) {
				Point p = e.GetPosition(all[i]);
				double d = Math.Abs(p.X - all[i].ActualWidth / 2) / size, k = p.Y < -size * 0.2 || p.Y > size * 1.2 ? 0 : Math.Exp(-d * d * 2.2);
				lift[i].To(-size * 0.20 * k);
				paint[i].Color = Look.Mix(Colors.White, Look.Now.Accent, k);
			}
		};
		lines.MouseLeave += delegate {
			for (int i = 0; i < all.Count; i++) {
				lift[i].To(0);
				paint[i].BeginAnimation(SolidColorBrush.ColorProperty, new ColorAnimation(Colors.White, TimeSpan.FromMilliseconds(260)) { FillBehavior = FillBehavior.Stop });
				paint[i].Color = Colors.White;
			}
		};
		return lines;
	}

	/// A number that runs up to its value.
	public static void Count(TextBlock t, double to, Func<double, string> words) {
		t.Text = words(to);
		if (Ui.Calm) return;
		t.Loaded += delegate {
			var s = new Spring(0, 40, 13, v => t.Text = words(Math.Max(0, v)));
			s.Put(0);
			s.To(to);
		};
	}

	/// Flies a picture in an arc to somewhere else.
	public static void Fly(Border pic, Point to, Action there) {
		Point from;
		if (Fx.Layer == null || Ui.Calm || !pic.IsVisible) return;
		try { from = pic.TranslatePoint(new Point(pic.ActualWidth / 2, pic.ActualHeight / 2), Fx.Layer); } catch (Exception) { return; }
		var copy = new Border { Width = pic.ActualWidth, Height = pic.ActualHeight, CornerRadius = pic.CornerRadius, Background = pic.Background is ImageBrush ? pic.Background : Ui.Blaze(), IsHitTestVisible = false, RenderTransformOrigin = new Point(0.5, 0.5) };
		var size = new ScaleTransform(1, 1);
		var spin = new RotateTransform();
		copy.RenderTransform = new TransformGroup { Children = { size, spin } };
		Fx.Layer.Children.Add(copy);
		var clock = System.Diagnostics.Stopwatch.StartNew();
		var beat = new DispatcherTimer(DispatcherPriority.Render) { Interval = TimeSpan.FromMilliseconds(15) };
		int puff = 0;
		Action step = delegate {
			double k = Math.Min(1, clock.ElapsedMilliseconds / 680.0), s = k * k * (3 - 2 * k), high = Math.Min(from.Y, to.Y) - 130;
			double x = (1 - s) * (1 - s) * from.X + 2 * (1 - s) * s * (from.X + to.X) / 2 + s * s * to.X, y = (1 - s) * (1 - s) * from.Y + 2 * (1 - s) * s * high + s * s * to.Y;
			Canvas.SetLeft(copy, x - copy.Width / 2);
			Canvas.SetTop(copy, y - copy.Height / 2);
			size.ScaleX = size.ScaleY = 1 + 0.25 * Math.Sin(Math.PI * k) - 0.72 * s;
			spin.Angle = -s * 360;
			if (++puff % 4 == 0) Fx.Splinters(new Point(x, y), 2, 26, 420);
			if (k < 1) return;
			beat.Stop();
			Fx.Layer.Children.Remove(copy);
			there();
		};
		step();
		beat.Tick += delegate { step(); };
		beat.Start();
	}
}
