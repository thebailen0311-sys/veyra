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

[assembly: AssemblyTitle("Glasune Launcher")]
[assembly: AssemblyVersion("1.5.0.0")]

/// Look and movement shared by everything on screen.
static class Ui {
	public static readonly FontFamily Font = new FontFamily("Segoe UI Variable Display, Segoe UI");
	public static FontFamily Display = Font;
	public const string Logo = "M21.79 12.58 C21.67 15.93 19.91 19 17.08 20.8 C14.26 22.6 10.73 22.9 7.64 21.6 C4.55 20.3 2.3 17.56 1.62 14.28 C0.93 11 1.9 7.6 4.21 5.17 C6.52 2.74 9.87 1.6 13.18 2.12 C10.69 2.75 8.68 4.61 7.88 7.05 C7.07 9.49 7.57 12.18 9.21 14.17 C10.85 16.15 13.39 17.16 15.94 16.84 C18.49 16.52 20.7 14.91 21.79 12.58 Z M16 3.1 C16.55 5 18.53 6.65 19.15 8.35 C19.52 9.38 19.37 10.53 18.74 11.42 C18.12 12.32 17.09 12.85 16 12.85 C14.91 12.85 13.88 12.32 13.26 11.42 C12.63 10.53 12.48 9.38 12.85 8.35 C13.47 6.65 15.45 5 16 3.1 Z";

	static readonly Dictionary<string, BitmapImage> Pictures = new Dictionary<string, BitmapImage>();
	static readonly Dictionary<string, List<Border>> Waiting = new Dictionary<string, List<Border>>();

	public static Brush Paint(string c) {
		return new SolidColorBrush(Look.Of(c));
	}

	public static TextBlock Text(string s, double size, string color, bool strong = false) {
		return new TextBlock { Text = s, FontSize = size, Foreground = Paint(color), FontFamily = Font, FontWeight = strong ? FontWeights.SemiBold : FontWeights.Normal, TextTrimming = TextTrimming.CharacterEllipsis };
	}

	/// Headlines: the wide bold face, set tight.
	public static TextBlock Title(string s, double size) {
		return new TextBlock { Text = s, FontSize = size, Foreground = Brushes.White, FontFamily = Display, FontWeight = FontWeights.Bold, TextTrimming = TextTrimming.CharacterEllipsis };
	}

	/// The accent running into the second colour of the look, light enough for dark letters.
	public static Brush Blaze() {
		var b = new LinearGradientBrush(Look.Mix(Look.Now.Accent, Colors.White, 0.12), Look.Far, new Point(0, 0), new Point(1, 1));
		b.Freeze();
		return b;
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
		if (b.CornerRadius.TopLeft == 0) b.CornerRadius = new CornerRadius(double.IsNaN(b.Height) ? 18 : b.Height <= 44 ? b.Height / 2 : 20);
		bool glass = idle == "glass";
		if (glass) Frost.Glass(b, b.CornerRadius.TopLeft);
		else b.Background = Paint(idle);
		b.Cursor = Cursors.Hand;
		// Wide things move less, or they would grow by a hand's width.
		Func<double> much = () => Math.Min(1, 90 / Math.Max(40, b.ActualWidth));
		// Like a drop: what it loses in height it gains in width, and it takes a moment to calm down.
		double big = 1, bulge = 0;
		Action shape = delegate { scale.ScaleX = big * (1 + bulge); scale.ScaleY = big * (1 - bulge); };
		var size = new Spring(1, 420, 17, v => { big = v; shape(); });
		var jelly = new Spring(0, 330, 9, v => { bulge = v; shape(); });
		Action<double> to = k => size.To(1 + (k - 1) * (0.35 + 1.9 * much()));
		b.MouseEnter += delegate { if (glass) Frost.Hot(b, true); else Tint(b, hot); to(1.03); jelly.Kick(0.9 * much()); Sound.Play("hover"); };
		b.MouseLeave += delegate { if (glass) Frost.Hot(b, false); else Tint(b, idle); to(1); };
		b.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { to(0.94); jelly.Kick(2.2 * much()); Motion.Ripple(b, e); e.Handled = true; };
		b.MouseLeftButtonUp += delegate(object s, MouseButtonEventArgs e) { to(1.03); size.Kick(1.4 * much()); jelly.Kick(-2.6 * much()); Sound.Play("click"); Fx.Click(e); e.Handled = true; act(); };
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
		Spring mx = new Spring(0, 170, 15, v => move.X = v), my = new Spring(0, 170, 15, v => move.Y = v), lean2 = new Spring(0, 150, 13, v => tilt.AngleY = v), lean3 = new Spring(0, 150, 13, v => tilt.AngleX = v);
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
			mx.To((x - 0.5) * lean * 1.5);
			my.To((y - 0.5) * lean);
			lean2.To((x - 0.5) * lean * 0.22);
			lean3.To((0.5 - y) * lean * 0.22);
		};
		b.MouseEnter += delegate { glow.BeginAnimation(Brush.OpacityProperty, Ease(1, 160)); };
		b.MouseLeave += delegate {
			glow.BeginAnimation(Brush.OpacityProperty, Ease(0, 260));
			mx.To(0);
			my.To(0);
			lean2.To(0);
			lean3.To(0);
		};
		return b;
	}

	public static Border Button(string label, bool strong, Action act, double height = 34) {
		var t = Text(label, height > 40 ? 14 : 12.5, strong ? "#0C0C0D" : "#D6D6DC", true);
		t.HorizontalAlignment = HorizontalAlignment.Center;
		t.VerticalAlignment = VerticalAlignment.Center;
		var b = new Border { Height = height, Padding = new Thickness(16, 0, 16, 0), Child = t, BorderBrush = Paint(strong ? "#80FFFFFF" : "#26FFFFFF"), BorderThickness = new Thickness(1) };
		return Press(b, strong ? "#F4F4F6" : "#1CFFFFFF", strong ? "#FFFFFFFF" : "#36FFFFFF", act);
	}

	public static Border Switch(bool on, Action<bool> changed) {
		var knob = new Border { CornerRadius = new CornerRadius(7), Width = 14, Height = 14, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(3, 0, 0, 0), Background = Paint(on ? "#0C0C0D" : "#77777F") };
		var move = new TranslateTransform(on ? 16 : 0, 0);
		knob.RenderTransform = move;
		var slide = new Spring(on ? 16 : 0, 380, 24, v => move.X = Math.Max(-1.5, Math.Min(17.5, v)));
		var b = new Border { CornerRadius = new CornerRadius(10), Width = 36, Height = 20, Child = knob, Background = Paint(on ? "#F4F4F6" : "#30FFFFFF"), Cursor = Cursors.Hand, VerticalAlignment = VerticalAlignment.Center };
		b.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { e.Handled = true; };
		b.MouseLeftButtonUp += delegate {
			on = !on;
			Sound.Play("click");
			slide.To(on ? 16 : 0);
			if (!Calm) knob.BeginAnimation(FrameworkElement.WidthProperty, new DoubleAnimation(14, 19, TimeSpan.FromMilliseconds(90)) { AutoReverse = true, FillBehavior = FillBehavior.Stop });
			Tint(b, on ? "#F4F4F6" : "#30FFFFFF");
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
		var f = new Border { CornerRadius = new CornerRadius(18), Height = 36, Background = Paint("#40000000"), BorderBrush = Paint("#24FFFFFF"), BorderThickness = new Thickness(1), Padding = new Thickness(11, 0, 11, 0), Child = g };
		box.GotFocus += delegate { f.BorderBrush = Paint("#5A5A62"); };
		box.LostFocus += delegate { f.BorderBrush = Paint("#24FFFFFF"); };
		f.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { box.Focus(); e.Handled = true; };
		frame = f;
		return box;
	}

	/// A picture from the web (PNG or WebP), or the first letter until (or unless) it arrives.
	public static Border Picture(string url, string title, double size) {
		var b = new Border { CornerRadius = new CornerRadius(size * 0.26), Width = size, Height = size, Background = Paint("#20FFFFFF") };
		SetPicture(b, url, title, size);
		return b;
	}

	public static void SetPicture(Border b, string url, string title, double size) {
		var letter = Text(title.Length > 0 ? title.Substring(0, 1).ToUpperInvariant() : "?", size * 0.42, "#B9B9C4", true);
		letter.HorizontalAlignment = HorizontalAlignment.Center;
		letter.VerticalAlignment = VerticalAlignment.Center;
		b.Child = letter;
		b.Background = Paint("#20FFFFFF");
		if (string.IsNullOrEmpty(url) || !url.StartsWith("https://")) return;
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
					w.Headers[HttpRequestHeader.UserAgent] = "glasune-launcher/1.3";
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

/// Short-lived shapes above everything: rings, splinters and the big moments.
static class Fx {
	public static Canvas Layer;
	/// The three pieces of the mark.
	static readonly string[] Pieces = { "M21.79 12.58 C21.67 15.93 19.91 19 17.08 20.8 C14.26 22.6 10.73 22.9 7.64 21.6 L9.21 14.17 C10.85 16.15 13.39 17.16 15.94 16.84 C18.49 16.52 20.7 14.91 21.79 12.58 Z", "M7.64 21.6 C4.55 20.3 2.3 17.56 1.62 14.28 C0.93 11 1.9 7.6 4.21 5.17 C6.52 2.74 9.87 1.6 13.18 2.12 C10.69 2.75 8.68 4.61 7.88 7.05 C7.07 9.49 7.57 12.18 9.21 14.17 Z", "M16 3.1 C16.55 5 18.53 6.65 19.15 8.35 C19.52 9.38 19.37 10.53 18.74 11.42 C18.12 12.32 17.09 12.85 16 12.85 C14.91 12.85 13.88 12.32 13.26 11.42 C12.63 10.53 12.48 9.38 12.85 8.35 C13.47 6.65 15.45 5 16 3.1 Z" };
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

	/// Slivers of glass, flying outward.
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
		if (Gift.Click != "") Festive.Crumbs(at, Gift.Click == "Cookies" ? "item/cookie" : Gift.Click == "Diamonds" ? "item/diamond" : "item/snowball");
		Ring(at, 3, 17, 2, 420);
		Splinters(at, 5, 24, 380);
	}

	/// The mark comes together out of its three pieces. Impact is where they meet, in milliseconds.
	public static Grid Assemble(double size, int impact) {
		var g = new Grid { Width = size, Height = size };
		double[][] away = { new[] { -2.6, -0.9, -75.0 }, new[] { 2.8, -1.1, 85.0 }, new[] { 0.1, 2.9, 200.0 } };
		for (int i = 0; i < 3; i++) {
			// Every piece keeps the whole 24 by 24 field, so they line up without any measuring.
			var piece = new System.Windows.Shapes.Path { Data = Geometry.Parse("M0 0 M24 24 " + Pieces[i]), StrokeThickness = i == 2 ? 0 : 0.14, Stroke = new SolidColorBrush(Color.FromRgb(244, 244, 246)), Fill = new SolidColorBrush(i == 2 ? Look.Now.Accent : Color.FromRgb(244, 244, 246)), Width = 24, Height = 24, RenderTransformOrigin = new Point(0.5, 0.5), Opacity = 0 };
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
		NewsIcon = "M12 3.5 L13.9 10.1 L20.5 12 L13.9 13.9 L12 20.5 L10.1 13.9 L3.5 12 L10.1 10.1 Z", CopyIcon = "M9 9 L19 9 L19 19 L9 19 Z M5 15 L5 5 L15 5";
	static readonly string[][] Categories = { new[] { "All", "" }, new[] { "Performance", "optimization" }, new[] { "Utility", "utility" }, new[] { "Decoration", "decoration" }, new[] { "Equipment", "equipment" }, new[] { "Adventure", "adventure" }, new[] { "Libraries", "library" } };

	readonly Grid page = new Grid();
	readonly Grid rail = new Grid { HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Bottom, Margin = new Thickness(0, 0, 0, 22), Height = 84 };
	/// What pages other than the first are written on. It comes up from below.
	readonly Border sheet = new Border { Margin = new Thickness(62, 66, 62, 124), Visibility = Visibility.Collapsed };
	readonly TranslateTransform sheetAt = new TranslateTransform(0, 800);
	Spring sheetUp;
	bool sheeted;
	Isles isles;
	Grid hud;
	readonly Grid shell = new Grid();
	readonly TextBlock note = Ui.Text("", 12.5, "#B9B9C4");
	readonly Border toast, card;
	readonly Sky world;
	/// Dark behind the words of the first page, darker behind pages full of text.
	readonly Border shade = new Border { IsHitTestVisible = false }, dim = new Border { IsHitTestVisible = false, Background = Ui.Paint("#9A0A0910"), Opacity = 0 };
	readonly Snow snow = new Snow();
	readonly Border rainbow = new Border { IsHitTestVisible = false, Opacity = 0 };
	readonly RotateTransform over = new RotateTransform(0);
	readonly DispatcherTimer hush = new DispatcherTimer { Interval = TimeSpan.FromSeconds(4) };
	Border soundButton;
	int turn;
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
		Title = "Glasune Launcher";
		Width = 1224;
		Height = Math.Min(730, SystemParameters.WorkArea.Height);
		WindowStyle = WindowStyle.None;
		// A see-through window loses graphics memory with every picture it draws, two gigabytes within an hour. This one is solid.
		Background = Ui.Paint("#0C0C10");
		ResizeMode = ResizeMode.CanMinimize;
		System.Windows.Shell.WindowChrome.SetWindowChrome(this, new System.Windows.Shell.WindowChrome { CaptionHeight = 0, GlassFrameThickness = new Thickness(0, 0, 0, 1), ResizeBorderThickness = new Thickness(0), CornerRadius = new CornerRadius(0), UseAeroCaptionButtons = false });
		WindowStartupLocation = WindowStartupLocation.CenterScreen;
		Prefs.Load();
		Accounts.Load();
		Look.Pick(Prefs.Theme);
		world = new Sky();
		world.Show.Popped = Caught;
		if (!testing) Sound.Init();
		Sound.Enabled = Prefs.Sound;
		LoadFont();
		try {
			using (Stream ico = Store.Resource("glasune.ico")) {
				if (ico != null) Icon = BitmapDecoder.Create(ico, BitmapCreateOptions.None, BitmapCacheOption.OnLoad).Frames[0];
			}
		} catch (Exception) {
			// The default window icon is fine if the picture cannot be read.
		}
		all = Store.All();
		now = all.FirstOrDefault();

		shell.Children.Add(rail);
		page.ClipToBounds = false;
		Frost.Glass(sheet, 32);
		sheet.RenderTransform = sheetAt;
		sheetUp = new Spring(800, 120, 19, v => {
			sheetAt.Y = v;
			if (v > 790 && !sheeted) sheet.Visibility = Visibility.Collapsed;
		});
		shell.Children.Add(sheet);
		shell.Children.Add(page);
		Panel.SetZIndex(rail, 3);

		var bar = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 18, 18, 0) };
		soundButton = Round(SpeakerIcon, ToggleSound);
		soundButton.ToolTip = Prefs.Sound ? "Sound on" : "Sound off";
		soundButton.Opacity = Prefs.Sound ? 1 : 0.45;
		bar.Children.Add(Round(HelpIcon, delegate { Tour(0); }));
		var seek = Round(BrowseIcon, delegate { Seek(); });
		seek.ToolTip = "Quick search, Ctrl K";
		bar.Children.Add(seek);
		bar.Children.Add(soundButton);
		bar.Children.Add(Round(SmallIcon, delegate { WindowState = WindowState.Minimized; }));
		bar.Children.Add(Round(CloseIcon, Leave));
		Grid.SetColumnSpan(bar, 2);
		Panel.SetZIndex(bar, 6);
		shell.Children.Add(bar);

		note.TextWrapping = TextWrapping.Wrap;
		toast = new Border { Padding = new Thickness(18, 11, 18, 11), Child = note, MaxWidth = 520, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 100, 0, 0), Opacity = 0, IsHitTestVisible = false, RenderTransform = new TranslateTransform(0, -16) };
		Grid.SetColumnSpan(toast, 2);
		Panel.SetZIndex(toast, 5);
		shell.Children.Add(toast);
		Frost.Glass(toast, 20);
		hush.Tick += delegate {
			hush.Stop();
			toast.BeginAnimation(OpacityProperty, Ui.Ease(0, 250));
		};

		card = new Border { Background = Ui.Paint("#0C0C10"), ClipToBounds = true, Child = shell };
		dim.Background = Ui.Paint("#26060608");
		shell.Children.Insert(0, dim);
		shell.Children.Insert(0, shade);
		shade.Background = Brushes.Transparent;
		shell.Children.Insert(0, world);
		snow.Visibility = Prefs.Festive ? Visibility.Visible : Visibility.Collapsed;
		snow.ClipToBounds = true;
		shell.Children.Insert(2, snow);
		shell.Children.Insert(2, rainbow);
		Fx.Layer = new Canvas { IsHitTestVisible = false };
		card.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) {
			Keyboard.ClearFocus();
			if (e.GetPosition(card).Y < 62 && e.ButtonState == MouseButtonState.Pressed) DragMove();
			else if (Prefs.Festive && tour == null && where == "home") Festive.Throw(e.GetPosition(Fx.Layer));
		};
		card.MouseMove += delegate(object s, MouseEventArgs e) { snow.Wind = e.GetPosition(snow); world.Eye = new Point(snow.Wind.X / Math.Max(1, card.ActualWidth) * 2 - 1, snow.Wind.Y / Math.Max(1, card.ActualHeight) * 2 - 1);
			Motion.Eye(world.Eye);
			if (isles != null) isles.Eye = world.Eye;
			Point dust = e.GetPosition(world);
			if (NewYear.On && (dust - trail).Length > 9) {
				trail = dust;
				world.Show.Dust(dust);
			}
		};
		card.MouseLeave += delegate {
			snow.Wind = new Point(-999, -999);
			world.Eye = new Point();
			Motion.Eye(new Point());
			if (isles != null) isles.Eye = new Point();
		};
		PreviewKeyDown += Keys;
		PreviewKeyDown += delegate(object s, KeyEventArgs e) { if (Keyboard.Modifiers == ModifierKeys.None && Walk(e.Key, true)) e.Handled = true; };
		PreviewKeyUp += delegate(object s, KeyEventArgs e) { Walk(e.Key, false); };
		Deactivated += delegate { Still(); };
		var whole = new Grid();
		whole.Children.Add(card);
		whole.Children.Add(Fx.Layer);
		whole.RenderTransformOrigin = new Point(0.5, 0.5);
		whole.RenderTransform = over;
		Content = whole;
		PreviewTextInput += delegate(object s, TextCompositionEventArgs e) {
			if (Keyboard.FocusedElement is TextBox) return;
			typed = (typed + e.Text.ToLowerInvariant());
			if (typed.Length > 24) typed = typed.Substring(typed.Length - 24);
			string hit = Secrets.FirstOrDefault(w => typed.EndsWith(w));
			if (hit == null) return;
			typed = "";
			Egg(hit);
		};

		SourceInitialized += delegate { Frost.Corners(this); };
		AllowDrop = true;
		DragOver += delegate(object s, DragEventArgs e) { if (e.Data.GetDataPresent(DataFormats.FileDrop)) Offer(true); };
		Drop += delegate(object s, DragEventArgs e) {
			Offer(false);
			if (e.Data.GetDataPresent(DataFormats.FileDrop)) {
				string[] files = e.Data.GetData(DataFormats.FileDrop) as string[];
				if (files != null && files.Length > 0) AddFiles(files);
			}
			e.Handled = true;
		};

		var beat = new DispatcherTimer(DispatcherPriority.Render) { Interval = TimeSpan.FromMilliseconds(22) };
		beat.Tick += delegate {
			// Behind another window, a few pictures a second are plenty.
			if (WindowState != WindowState.Minimized && (IsActive || testing || turn++ % 6 == 0)) {
				world.Show.Auto = NewYear.On && where == "home" && !sheeted && greeted && upgrade == null && tour == null && running == null;
				world.Step();
				Midnight();
				Frost.Watch.Start();
				Frost.Step(world, where == "home" && !sheeted ? isles : null, world.Eye);
				Frost.Watch.Stop();
				Frost.Times++;
				if (isles != null) isles.Shine(world.Show.Tone, NewYear.On ? world.Show.Glow : 0);
				snow.Step();
			}
			// The music rests while you play or have the launcher out of sight.
			Sound.Music(Prefs.Sound && Prefs.Ambience && greeted && !testing && WindowState != WindowState.Minimized && running == null);
		};
		beat.Start();
	}

	static void LoadFont() {
		string dir = IOPath.Combine(IOPath.GetTempPath(), "glasune-launcher-inter");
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
		return Ui.Press(new Border { Width = 36, Height = 36, Margin = new Thickness(4, 0, 0, 0), Child = Ui.Line(icon, 17, "#FFFFFE") }, "glass", "glass", act);
	}

	// ---- hidden things: type a word anywhere outside a text field ----

	static readonly string[] Secrets = { "dinnerbone", "grumm", "jeb_", "santa", "cookie", "herobrine", "totem" };
	string typed = "";

	void Egg(string word) {
		if (word == "dinnerbone" || word == "grumm") {
			// Mobs with these names stand on their heads.
			over.BeginAnimation(RotateTransform.AngleProperty, new DoubleAnimation(over.Angle > 90 ? 0 : 180, TimeSpan.FromMilliseconds(Ui.Calm ? 1 : 900)) { EasingFunction = new BackEase { Amplitude = 0.25, EasingMode = EasingMode.EaseInOut } });
			Sound.Play("open");
			Say(over.Angle > 90 ? "Back on your feet." : "Type it again to turn back.");
		} else if (word == "jeb_") {
			// Sheep called jeb_ run through every colour.
			var brush = new SolidColorBrush(Colors.Red);
			rainbow.Background = brush;
			var run = new ColorAnimationUsingKeyFrames { Duration = TimeSpan.FromSeconds(3), RepeatBehavior = new RepeatBehavior(5) };
			Color[] all = { Colors.Red, Colors.Orange, Colors.Yellow, Colors.Lime, Colors.Cyan, Colors.Blue, Colors.Magenta, Colors.Red };
			for (int i = 0; i < all.Length; i++) run.KeyFrames.Add(new LinearColorKeyFrame(all[i], KeyTime.FromPercent(i / 7.0)));
			brush.BeginAnimation(SolidColorBrush.ColorProperty, run);
			var fade = new DoubleAnimationUsingKeyFrames();
			fade.KeyFrames.Add(new LinearDoubleKeyFrame(0.42, KeyTime.FromTimeSpan(TimeSpan.FromSeconds(0.6))));
			fade.KeyFrames.Add(new LinearDoubleKeyFrame(0.42, KeyTime.FromTimeSpan(TimeSpan.FromSeconds(13))));
			fade.KeyFrames.Add(new LinearDoubleKeyFrame(0, KeyTime.FromTimeSpan(TimeSpan.FromSeconds(15))));
			rainbow.BeginAnimation(OpacityProperty, fade);
			Say("Every colour at once.");
		} else if (word == "santa") {
			snow.Storm();
			Festive.Rain(34, "item/cookie", "item/diamond", "item/emerald", "item/golden_apple", "item/snowball", "item/totem_of_undying");
			Sound.Play("success");
			Say("Ho ho ho!");
		} else if (word == "cookie") {
			Festive.Rain(40, "item/cookie");
			Say("Leave some for Santa.");
		} else if (word == "totem") {
			Festive.Rain(26, "item/totem_of_undying");
			Fx.Splinters(new Point(ActualWidth / 2, ActualHeight / 2), 60, 620, 1500);
			Sound.Play("success");
			Say("Saved you.");
		} else if (word == "herobrine") {
			var eyes = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center, Opacity = 0 };
			for (int i = 0; i < 2; i++) eyes.Children.Add(new Border { Width = 74, Height = 37, Background = Brushes.White, Margin = new Thickness(38, 0, 38, 0), Effect = new DropShadowEffect { BlurRadius = 40, ShadowDepth = 0, Color = Colors.White } });
			var night = new Border { Background = Brushes.Black, Child = eyes, Opacity = 0, IsHitTestVisible = false };
			Panel.SetZIndex(night, 30);
			shell.Children.Add(night);
			eyes.BeginAnimation(OpacityProperty, Ui.Ease(1, 500, 900));
			night.BeginAnimation(OpacityProperty, Ui.Ease(1, 500));
			var end = new DispatcherTimer { Interval = TimeSpan.FromSeconds(2.6) };
			end.Tick += delegate {
				end.Stop();
				shell.Children.Remove(night);
				Say("Removed Herobrine.");
			};
			end.Start();
		}
	}

	/// The day's present, shown big with a choice to use it at once.
	void Present(Crystal gem) {
		Gift g = Gift.Open();
		gem.Rattle = false;
		if (giftNote != null) giftNote.Text = "Next present in " + Gift.Until;
		if (g == null) {
			Festive.Rain(40, Tex.Orbit);
			Say("You have found every present. Here is a shower of treasure.");
			return;
		}
		Festive.Rain(16, "item/diamond", "item/emerald", "item/golden_apple", "item/cookie");
		Grid veil = new Grid { Opacity = 0 };
		veil.Children.Add(new Border { Background = Ui.Paint("#C4060308") });
		var col = new StackPanel { Width = 420, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
		var pic = Tex.Get(g.Picture);
		if (pic != null) {
			var img = new Image { Source = pic, Width = 168, Height = 168, RenderTransformOrigin = new Point(0.5, 0.5) };
			RenderOptions.SetBitmapScalingMode(img, BitmapScalingMode.NearestNeighbor);
			var grow = new ScaleTransform(0.2, 0.2);
			img.RenderTransform = grow;
			var pop = new DoubleAnimation(1, TimeSpan.FromMilliseconds(Ui.Calm ? 1 : 700)) { EasingFunction = new ElasticEase { Oscillations = 2, Springiness = 6 } };
			grow.BeginAnimation(ScaleTransform.ScaleXProperty, pop);
			grow.BeginAnimation(ScaleTransform.ScaleYProperty, pop);
			col.Children.Add(img);
		}
		var head = Centred(Ui.Title(g.Name, 46));
		head.Margin = new Thickness(0, 22, 0, 6);
		col.Children.Add(Ui.Rise(head, 160));
		col.Children.Add(Ui.Rise(Centred(Ui.Text(g.About, 16, "#DEDEE4")), 220));
		Action close = delegate {
			var end = Ui.Ease(0, 200);
			end.Completed += delegate { shell.Children.Remove(veil); };
			veil.IsHitTestVisible = false;
			veil.BeginAnimation(OpacityProperty, end);
		};
		var use = Ui.Button("Use it now", true, delegate {
			g.Use();
			close();
			Go("home");
		}, 52);
		use.Margin = new Thickness(0, 28, 0, 8);
		col.Children.Add(Ui.Rise(use, 300));
		col.Children.Add(Ui.Rise(Ui.Button("Keep for later", false, delegate {
			close();
			Say("It is under Style whenever you want it.");
		}, 42), 350));
		veil.Children.Add(col);
		Panel.SetZIndex(veil, 12);
		shell.Children.Add(veil);
		veil.BeginAnimation(OpacityProperty, Ui.Ease(1, 260));
	}

	TextBlock giftNote;

	/// The crystal and the chest next to it.
	int hits;
	DateTime struck;

	void Touch(Crystal gem, Point at) {
		var spot = gem.TranslatePoint(at, Fx.Layer);
		if (gem.IsChest(at)) {
			gem.OpenChest();
			Sound.Play("success");
			Fx.Splinters(spot, 22, 200, 900);
			if (Prefs.Festive && Gift.Waiting) {
				Present(gem);
				return;
			}
			if (Prefs.Festive) Say("Next present in " + Gift.Until + ".");
			Festive.Rain(14, "item/diamond", "item/emerald", "item/golden_apple", "item/cookie", "item/totem_of_undying");
			return;
		}
		if (gem.Broken) return;
		hits = (DateTime.Now - struck).TotalSeconds < 1.6 ? hits + 1 : 1;
		struck = DateTime.Now;
		var middle = gem.TranslatePoint(new Point(gem.Width * 0.5, gem.Height * 0.42), Fx.Layer);
		if (hits < 5) {
			gem.Hit();
			Sound.Play("open");
			Fx.Splinters(middle, 14 + hits * 5, 240 + hits * 40, 900);
			Fx.Ring(middle, 50, 260, 4, 700);
			return;
		}
		hits = 0;
		gem.Break();
		Sound.Play("launch");
		Fx.Shake(card, 20, 0);
		Fx.Ring(middle, 30, 620, 9, 1100);
		Fx.Ring(middle, 20, 420, 4, 900, 90);
		Fx.Splinters(middle, 70, 640, 1400);
		Say("Boom. Another one grows back.");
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
		var pictures = Task.Run(delegate { Tex.Load(); });
		if (Ui.Calm) shell.BeginAnimation(OpacityProperty, Ui.Ease(1, 220));
		else await Opening();
		await pictures;
		Rail();
		Go("home");
		if (!File.Exists(Seen)) {
			News.Mark();
			Tour(0);
		} else if (News.Unread) {
			// The first start of a new version opens with what it brings.
			News.Mark();
			Go("news");
			Say("You are on Glasune " + Update.Version);
		}
		if (testing) return;
		await Task.Run(delegate {
			Update.Tidy();
			try { fresh = Update.Look(); } catch (Exception) { }
			try { News.Refresh(); } catch (Exception) { }
		});
		if (fresh && tour == null && !busy) {
			Upgrade();
			return;
		}
		if (where == "home" && tour == null && !busy) Go("home");
	}

	async Task Opening() {
		// Three pieces fly in and strike together at half a second; the name shoots out of the blow.
		const int Impact = 500;
		var words = new Grid { HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
		var line = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center };
		line.Children.Add(Fx.Assemble(122, Impact));
		var name = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 0, 0) };
		int at = 0;
		foreach (char ch in "Glasune") {
			var letter = new TextBlock { Text = ch.ToString(), FontFamily = Ui.Display, FontWeight = FontWeights.Bold, FontSize = 86, Foreground = Brushes.White, Opacity = 0 };
			var slide = new TranslateTransform(-46 - at * 16, 0);
			letter.RenderTransform = slide;
			letter.BeginAnimation(OpacityProperty, Ui.Ease(1, 220, Impact + 20 + at * 34));
			slide.BeginAnimation(TranslateTransform.XProperty, new DoubleAnimation(0, TimeSpan.FromMilliseconds(620)) { BeginTime = TimeSpan.FromMilliseconds(Impact + 20 + at * 34), EasingFunction = new BackEase { Amplitude = 0.55, EasingMode = EasingMode.EaseOut } });
			name.Children.Add(letter);
			at++;
		}
		var room = new Border { Child = name, Width = 0, ClipToBounds = false };
		room.BeginAnimation(WidthProperty, Ui.Ease(290, 460, Impact));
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

	Grid upgrade;

	static string Size(double bytes) {
		return (bytes / 1048576).ToString("0.0", System.Globalization.CultureInfo.InvariantCulture) + " MB";
	}

	/// The whole window turns into the update: from which version to which, how far it is, and what it brings.
	async void Upgrade(bool pretend = false) {
		if (busy || upgrade != null || !pretend && string.IsNullOrEmpty(Update.Tag)) return;
		busy = true;
		string tag = pretend ? "9.9.9" : Update.Tag;
		News news = News.Of(tag) ?? News.From(tag, Update.Notes);
		upgrade = new Grid { Opacity = 0, Background = Brushes.Transparent };
		upgrade.Children.Add(new Border { Background = new RadialGradientBrush(Color.FromArgb(120, 8, 7, 14), Color.FromArgb(236, 6, 5, 11)) { RadiusX = 0.8, RadiusY = 0.9 } });
		Panel.SetZIndex(upgrade, 14);
		shell.Children.Add(upgrade);
		upgrade.BeginAnimation(OpacityProperty, Ui.Ease(1, 420));
		Aside(true);
		Sound.Play("open");

		var both = new Grid { Margin = new Thickness(70, 60, 70, 50) };
		both.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(430) });
		both.ColumnDefinitions.Add(new ColumnDefinition());
		upgrade.Children.Add(both);
		var gem = new Crystal(430) { VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Center };
		both.Children.Add(Ui.Rise(new Grid { Children = { gem } }, 80, 50));

		var col = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(40, 0, 0, 0) };
		Grid.SetColumn(col, 1);
		both.Children.Add(col);
		var old = Ui.Title(Update.Version, 34);
		old.Opacity = 0.45;
		old.TextDecorations = TextDecorations.Strikethrough;
		old.Margin = new Thickness(4, 0, 0, -8);
		col.Children.Add(Ui.Rise(old, 160));
		var big = Ui.Title(tag, 124);
		big.Foreground = Ui.Blaze();
		big.TextTrimming = TextTrimming.None;
		col.Children.Add(Ui.Rise(big, 240, 60));
		var title = Ui.Text(news.Title == "" ? "A new Glasune is here" : news.Title, 22, "#FFFFFF", true);
		title.TextWrapping = TextWrapping.Wrap;
		title.Margin = new Thickness(4, 0, 0, 14);
		col.Children.Add(Ui.Rise(title, 320));
		int n = 0;
		foreach (string change in news.Changes.Take(4)) col.Children.Add(Ui.Rise(Change(change, 14, 2), 400 + 90 * n++, 26));

		const double Wide = 520;
		var bar = new Border { CornerRadius = new CornerRadius(5), Height = 10, Background = Ui.Blaze(), HorizontalAlignment = HorizontalAlignment.Left, Width = 10, Effect = new DropShadowEffect { BlurRadius = 22, ShadowDepth = 0, Opacity = 0.9, Color = Look.Now.Accent } };
		col.Children.Add(new Grid { Width = Wide, Height = 10, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(4, 24, 0, 10), Children = { new Border { CornerRadius = new CornerRadius(5), Background = Ui.Paint("#30FFFFFF") }, bar } });
		var stage = Ui.Text("Connecting", 14, "#FFFFFF", true);
		var count = Ui.Text("", 14, "#C8C8D0");
		count.HorizontalAlignment = HorizontalAlignment.Right;
		col.Children.Add(new Grid { Width = Wide, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(4, 0, 0, 0), Children = { stage, count } });

		var watch = Stopwatch.StartNew();
		long shown = -1000;
		Action<long, long> tell = (got, all) => {
			// Often enough to look smooth, not for every packet.
			if (got < all && watch.ElapsedMilliseconds - shown < 60) return;
			shown = watch.ElapsedMilliseconds;
			Dispatcher.BeginInvoke(new Action(delegate {
				double part = all > 0 ? Math.Min(1, (double) got / all) : 0;
				bar.BeginAnimation(WidthProperty, Ui.Ease(Math.Max(10, Wide * part), 140));
				Crystal.Drive = 1 + part * 9;
				stage.Text = part >= 1 ? "Checking the download" : "Downloading, " + (int) (part * 100) + "%";
				count.Text = Size(got) + (all > 0 ? " of " + Size(all) : "") + ", " + Size(got / Math.Max(0.2, watch.Elapsed.TotalSeconds)) + "/s";
			}));
		};
		string wrong = null, start = "";
		await Task.Run(delegate {
			try {
				if (pretend) for (int i = 0; i <= 40; i++) {
					tell(i * 716800L, 40 * 716800L);
					Thread.Sleep(40);
				} else start = Update.Get(tell);
			} catch (Exception e) {
				wrong = e.Message;
			}
		});
		if (wrong != null) {
			Crystal.Drive = 1;
			stage.Text = "The update did not work. Your version is unchanged.";
			count.Text = "";
			var why = Ui.Text(wrong, 13, "#F0807B");
			why.TextWrapping = TextWrapping.Wrap;
			why.Margin = new Thickness(4, 6, 0, 14);
			col.Children.Add(why);
			var row = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(4, 0, 0, 0) };
			row.Children.Add(Ui.Button("Try again", true, delegate { EndUpgrade(); Upgrade(); }, 42));
			var skip = Ui.Button("Continue without it", false, delegate { EndUpgrade(); Go("home"); }, 42);
			skip.Margin = new Thickness(10, 0, 0, 0);
			row.Children.Add(skip);
			col.Children.Add(row);
			Sound.Play("fail");
			return;
		}
		await Task.Delay(260);
		stage.Text = pretend ? "Ready" : "Restarting";
		Sound.Play("launch");
		var middle = gem.TranslatePoint(new Point(gem.Width * 0.5, gem.Height * 0.42), Fx.Layer);
		gem.Break();
		Fx.Shake(card, 16, 0);
		Fx.Ring(middle, 30, 900, 9, 1200);
		Fx.Ring(middle, 20, 560, 4, 900, 110);
		Fx.Splinters(middle, 80, 760, 1500);
		if (pretend) return;
		await Task.Delay(1000);
		Process.Start(start);
		Leave();
	}

	void EndUpgrade() {
		if (upgrade == null) return;
		shell.Children.Remove(upgrade);
		upgrade = null;
		busy = false;
		Crystal.Drive = 1;
		Aside(false);
	}

	// ---- what is new ----

	/// One change: a small star of the mark and the sentence.
	static Border Change(string text, double size, int lines) {
		var row = new DockPanel();
		var star = new Shape { Data = Geometry.Parse(NewsIcon), Fill = Ui.Blaze(), Width = 13, Height = 13, Stretch = Stretch.Uniform, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 3, 12, 0) };
		row.Children.Add(star);
		var t = Ui.Text(text, size, "#E6E6EA");
		t.TextWrapping = TextWrapping.Wrap;
		t.LineHeight = size * 1.45;
		if (lines > 0) t.MaxHeight = lines * size * 1.45 + 1;
		row.Children.Add(t);
		return new Border { Child = row, Padding = new Thickness(4, 5, 0, 5) };
	}

	string reading = "";

	void NewsPage() {
		var g = new Grid();
		g.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(236) });
		g.ColumnDefinitions.Add(new ColumnDefinition());
		page.Children.Add(g);
		var all = News.All;
		if (all.Count == 0) {
			g.Children.Add(Ui.Text("There are no notes yet.", 16, "#DEDEE4"));
			return;
		}
		News it = all.FirstOrDefault(x => x.Version == reading) ?? News.Of(Update.Version) ?? all[0];

		var left = new StackPanel { Margin = new Thickness(0, 0, 22, 0) };
		int k = 0;
		foreach (News x in all) {
			News to = x;
			bool on = x == it;
			var c = new StackPanel();
			var line = new DockPanel();
			var day = Ui.Text(x.When, 12, on ? "#0C0C0D" : "#C2C2CC");
			day.VerticalAlignment = VerticalAlignment.Center;
			DockPanel.SetDock(day, Dock.Right);
			line.Children.Add(day);
			line.Children.Add(Ui.Text(x.Version + (x.Version == Update.Version ? "  installed" : ""), 14.5, on ? "#0C0C0D" : "#FFFFFF", true));
			c.Children.Add(line);
			var what = Ui.Text(x.Title, 12.5, on ? "#0C0C0D" : "#C8C8D0");
			what.Margin = new Thickness(0, 3, 0, 0);
			c.Children.Add(what);
			var tile = Ui.Press(new Border { Padding = new Thickness(15, 11, 15, 12), Child = c }, on ? "#F4F4F6" : "#14FFFFFF", on ? "#F4F4F6" : "#2CFFFFFF", delegate {
				reading = to.Version;
				Go("news");
			});
			left.Children.Add(Ui.Rise(new Grid { Margin = new Thickness(0, 0, 0, 8), Children = { tile } }, 40 * k++, 20));
		}
		var past = new ScrollViewer { Content = left, VerticalScrollBarVisibility = ScrollBarVisibility.Hidden };
		Ui.Glide(past);
		g.Children.Add(past);

		var col = new StackPanel { Margin = new Thickness(26, 0, 10, 20) };
		var head = Head(it.Version, 92, 640);
		head.Margin = new Thickness(0, 0, 0, 12);
		col.Children.Add(Ui.Rise(head, 40, 50));
		var name = Ui.Title(it.Title, 30);
		name.TextWrapping = TextWrapping.Wrap;
		name.Margin = new Thickness(0, 0, 0, 8);
		col.Children.Add(Ui.Rise(name, 110, 30));
		if (it.Summary != "") {
			var sum = Ui.Text(it.Summary, 15.5, "#C8C8D0");
			sum.TextWrapping = TextWrapping.Wrap;
			sum.LineHeight = 23;
			sum.MaxWidth = 640;
			sum.HorizontalAlignment = HorizontalAlignment.Left;
			sum.Margin = new Thickness(0, 0, 0, 14);
			col.Children.Add(Ui.Rise(sum, 160, 24));
		}
		int n = 0;
		foreach (string change in it.Changes) col.Children.Add(Ui.Rise(Change(change, 15, 0), 210 + 60 * Math.Min(n++, 9), 24));
		var read = new ScrollViewer { Content = col, VerticalScrollBarVisibility = ScrollBarVisibility.Hidden };
		Ui.Glide(read);
		Grid.SetColumn(read, 1);
		g.Children.Add(read);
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
		sheet.BeginAnimation(OpacityProperty, Ui.Ease(away ? 0 : 1, 240));
		page.BeginAnimation(OpacityProperty, Ui.Ease(away ? 0 : 1, 240));
		rail.BeginAnimation(OpacityProperty, Ui.Ease(away ? 0 : 1, 240));
	}

	void Tour(int step) {
		string[][] cards = {
			new[] { "", "Welcome to Glasune", "This launcher sets up Minecraft with Glasune for you. Here is how it works, in under a minute." },
			new[] { PlusIcon, "Make an instance", "An instance is its own copy of Minecraft with its own version, mods, settings and worlds. Press Create instance, pick a version marked Glasune and give it a name." },
			new[] { BrowseIcon, "Add mods and packs", "Discover finds mods, texture packs and shaders for your version. My mods lists everything: switch items off, or press Add files to drop in a mod or pack from your PC." },
			new[] { PlayIcon, "Pick an account and play", "Add an offline name or sign in with Microsoft in the last slot of the bar. Then press Play: Minecraft starts right from here with Glasune." },
			new[] { "key", "In the game", "Press Right Shift to open the Glasune menu. Click a module to switch it on, or its gear for settings. Keybinds and the HUD editor are at the top of that menu." }
		};
		if (tour == null) {
			tour = new Grid { Opacity = 0 };
			tour.Children.Add(new Border { Background = Ui.Paint("#E40C0C10") });
			Aside(true);
			Grid.SetColumnSpan(tour, 2);
			Panel.SetZIndex(tour, 4);
			shell.Children.Add(tour);
			tour.BeginAnimation(OpacityProperty, Ui.Ease(1, 240));
		}
		while (tour.Children.Count > 1) tour.Children.RemoveAt(1);
		string[] c = cards[step];
		bool last = step == cards.Length - 1;
		var col = new StackPanel { Width = 520, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
		FrameworkElement sign = c[0] == "" ? new Crystal(250) : c[0] == "key" ? (FrameworkElement) Ui.Text("Right Shift", 14, "#F4F4F6", true) : Ui.Line(c[0], 34, "#F4F4F6");
		sign.HorizontalAlignment = HorizontalAlignment.Center;
		sign.VerticalAlignment = VerticalAlignment.Center;
		bool key = c[0] == "key";
		if (c[0] == "") col.Children.Add(Ui.Rise(new Grid { Height = 230, Children = { sign } }, 0, 22));
		else col.Children.Add(Ui.Rise(new Border { Width = key ? 132 : 82, Height = key ? 54 : 82, Margin = new Thickness(0, key ? 14 : 0, 0, key ? 14 : 0), CornerRadius = new CornerRadius(22), Background = Ui.Paint("#1CFFFFFF"), BorderBrush = Ui.Paint("#34FFFFFF"), BorderThickness = new Thickness(key ? 1 : 0, key ? 1 : 0, key ? 1 : 0, key ? 4 : 0), Child = sign, HorizontalAlignment = HorizontalAlignment.Center }, 0, 22));
		var head = Ui.Title(c[1], 38);
		head.HorizontalAlignment = HorizontalAlignment.Center;
		head.Margin = new Thickness(0, 18, 0, 8);
		col.Children.Add(Ui.Rise(head, 60));
		var text = Ui.Text(c[2], 15.5, "#C8C8D0");
		text.TextWrapping = TextWrapping.Wrap;
		text.TextAlignment = TextAlignment.Center;
		text.LineHeight = 24;
		text.Height = 84;
		col.Children.Add(Ui.Rise(text, 100));
		var dots = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 12, 0, 18) };
		for (int i = 0; i < cards.Length; i++) dots.Children.Add(new Border { CornerRadius = new CornerRadius(3), Width = i == step ? 18 : 6, Height = 6, Margin = new Thickness(3, 0, 3, 0), Background = Ui.Paint(i == step ? "#F4F4F6" : "#34343A") });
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

	static readonly string[][] Pages = { new[] { "home", HomeIcon, "Home", "item/compass_00" }, new[] { "mods", ModsIcon, "My mods", "item/bundle" }, new[] { "browse", BrowseIcon, "Discover", "item/spyglass" }, new[] { "look", LookIcon, "Style", "item/brush" }, new[] { "news", NewsIcon, "New", "item/writable_book" }, new[] { "accounts", AccountIcon, "Accounts" } };
	readonly TranslateTransform mark = new TranslateTransform(0, 0);
	readonly Spring[] near = new Spring[6];
	Border drop;
	Spring head = new Spring(0, 1, 1, v => { }), tail = new Spring(Tab, 1, 1, v => { });

	Spring Edge(Spring old, double stiff, double damp) {
		return new Spring(old.At, stiff, damp, v => Melt()) { Speed = old.Speed };
	}

	void Melt() {
		if (drop == null) return;
		mark.X = Math.Min(head.At, tail.At - 20);
		drop.Width = Math.Max(20, tail.At - head.At - 12);
		// Stretched it gets thinner, as a drop does.
		drop.Height = 72 - Math.Max(0, Math.Min(26, (drop.Width - Tab + 12) * 0.22));
	}

	/// Where a tab is, above everything.
	Point TabAt(string page) {
		return shell.TranslatePoint(new Point(shell.ActualWidth / 2 + (Array.FindIndex(Pages, p => p[0] == page) + 0.5 - Pages.Length / 2.0) * Tab, shell.ActualHeight - 64), Fx.Layer);
	}
	const double Tab = 80;

	/// The hotbar: every page is a thing in a slot, and a white frame slides to the one you hold.
	void Rail() {
		rail.Children.Clear();
		int at = Array.FindIndex(Pages, p => p[0] == where), many = Pages.Length;
		var slots = new StackPanel { Orientation = Orientation.Horizontal, Background = Brushes.Transparent };
		for (int i = 0; i < many; i++) {
			string to = Pages[i][0];
			bool on = i == at;
			var col = Centred(new StackPanel());
			FrameworkElement icon;
			Account acc = Accounts.Current;
			if (to == "accounts") icon = acc == null ? Ui.Line(PlusIcon, 32, "#FFFFFE") : (FrameworkElement) Face(acc, 32);
			else {
				var pic = Tex.Get(Pages[i][3]);
				if (pic != null) {
					icon = new Image { Source = pic, Width = 36, Height = 36, Margin = new Thickness(0, -2, 0, -2) };
					RenderOptions.SetBitmapScalingMode(icon, BitmapScalingMode.NearestNeighbor);
				} else icon = Ui.Line(Pages[i][1], 32, "#FFFFFE");
			}
			icon.HorizontalAlignment = HorizontalAlignment.Center;
			col.Children.Add(icon);
			var t = Ui.Text(to == "accounts" ? acc == null ? "Account" : acc.Name : Pages[i][2], 12, on ? "#FFFFFE" : "#C4C4CC", true);
			t.MaxWidth = Tab - 26;
			if (to == "accounts") t.FontSize = 11;
			t.HorizontalAlignment = HorizontalAlignment.Center;
			t.Margin = new Thickness(0, 6, 0, 0);
			col.Children.Add(t);
			var grow = new ScaleTransform(1, 1);
			var lift = new TranslateTransform();
			icon.RenderTransformOrigin = new Point(0.5, 1);
			icon.RenderTransform = new TransformGroup { Children = { grow, lift } };
			near[i] = new Spring(1, 260, 15, v => { grow.ScaleX = grow.ScaleY = v; lift.Y = (1 - v) * 14; });
			var tab = new Border { Width = Tab, Height = 84, Background = Brushes.Transparent, Cursor = Cursors.Hand, Child = col, ToolTip = "Key " + (i + 1) };
			int n = i;
			tab.MouseEnter += delegate { Sound.Play("hover"); };
			tab.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { e.Handled = true; near[n].Kick(-5); };
			tab.MouseLeftButtonUp += delegate(object s, MouseButtonEventArgs e) { e.Handled = true; Sound.Play("click"); Go(to); };
			slots.Children.Add(tab);
		}
		// The nearer the mouse, the higher a thing jumps out of its slot.
		slots.MouseMove += delegate(object s, MouseEventArgs e) {
			double x = e.GetPosition(slots).X;
			for (int i = 0; i < many; i++) {
				double d = (x - (i + 0.5) * Tab) / Tab;
				near[i].To(1 + 0.42 * Math.Exp(-d * d * 2));
			}
		};
		slots.MouseLeave += delegate { foreach (Spring n in near) n.To(1); };
		slots.MouseWheel += delegate(object s, MouseWheelEventArgs e) {
			e.Handled = true;
			int to = Math.Max(0, Array.FindIndex(Pages, p => p[0] == where)) + (e.Delta < 0 ? 1 : -1);
			if (to >= 0 && to < many) Go(Pages[to][0]);
		};
		var lines = new Canvas { IsHitTestVisible = false };
		for (int i = 1; i < many; i++) {
			var line = new Border { Width = 1, Height = 36, Background = Ui.Paint("#1CFFFFFF") };
			Canvas.SetTop(line, 24);
			Canvas.SetLeft(line, i * Tab);
			lines.Children.Add(line);
		}
		drop = new Border { CornerRadius = new CornerRadius(24), Height = 72, Background = Ui.Paint("#3CFFFFFF"), Child = Frost.Edge(24, 1.8), HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(6, 0, 0, 0), RenderTransform = mark, Opacity = at >= 0 ? 1 : 0, IsHitTestVisible = false };
		Melt();
		if (at >= 0) {
			bool down = at * Tab > head.Goal;
			if (down) { head = Edge(head, 150, 20); tail = Edge(tail, 420, 30); }
			else { head = Edge(head, 420, 30); tail = Edge(tail, 150, 20); }
			head.To(at * Tab);
			tail.To(at * Tab + Tab);
		}
		rail.Children.Add(Frost.Glass(new Border(), 30));
		rail.Children.Add(lines);
		rail.Children.Add(drop);
		rail.Children.Add(slots);
	}

	Border Face(Account acc, double size) {
		var steve = Tex.Get(Tex.Steve);
		if (acc.Offline && steve != null) {
			var brush = new ImageBrush(new CroppedBitmap(steve, new Int32Rect(8, 8, 8, 8)));
			var b = new Border { CornerRadius = new CornerRadius(size * 0.26), Width = size, Height = size, Background = brush };
			RenderOptions.SetBitmapScalingMode(b, BitmapScalingMode.NearestNeighbor);
			return b;
		}
		return acc.Offline ? Avatar(acc.Name, size) : Ui.Picture("https://mc-heads.net/avatar/" + acc.Uuid + "/64", acc.Name, size);
	}

	/// Brings the sheet up for a page with things to read, or takes it away.
	void Sheet(bool on) {
		page.Margin = on ? new Thickness(94, 92, 94, 136) : new Thickness(0);
		dim.BeginAnimation(OpacityProperty, Ui.Ease(on ? 1 : 0, 400));
		snow.BeginAnimation(OpacityProperty, Ui.Ease(on ? 0.35 : 1, 400));
		if (on) sheet.Visibility = Visibility.Visible;
		if (on == sheeted) return;
		sheeted = on;
		sheetUp.To(on ? 0 : 800);
	}

	void Go(string to) {
		if (to != "home" && to != "accounts" && to != "look" && to != "news" && now == null) {
			Say("Make an instance first.");
			to = "home";
		}
		int from = Array.FindIndex(Pages, p => p[0] == where), next = Array.FindIndex(Pages, p => p[0] == to);
		if (next != from && page.ActualWidth > 0 && page.Children.Count > 0) {
			Ghost(next > from ? -1 : 1);
			Sound.Play("page");
			world.Rush = 9;
		}
		where = to;
		world.Try = null;
		Still();
		clockRow = null;
		Motion.Forget();
		fill = null;
		Sheet(to != "home");
		Rail();
		page.Children.Clear();
		if (to == "home") Home();
		else if (to == "mods") Mods();
		else if (to == "accounts") AccountPage();
		else if (to == "look") LookPage();
		else if (to == "instance") InstancePage();
		else if (to == "news") NewsPage();
		else Browse();
		Swell(next == from ? 0 : to == "home" ? 0 : 60);
	}

	Canvas blocks;

	/// A picture of the page you leave, which falls apart into blocks while the next one follows.
	void Ghost(int way) {
		if (Ui.Calm) return;
		try {
			var dpi = PresentationSource.FromVisual(this).CompositionTarget.TransformToDevice.M11;
			var bmp = new RenderTargetBitmap((int) (page.ActualWidth * dpi), (int) (page.ActualHeight * dpi), 96 * dpi, 96 * dpi, PixelFormats.Pbgra32);
			var draw = new DrawingVisual();
			using (var dc = draw.RenderOpen()) dc.DrawRectangle(new VisualBrush(page) { Stretch = Stretch.None, AlignmentX = AlignmentX.Left, AlignmentY = AlignmentY.Top }, null, new Rect(0, 0, page.ActualWidth, page.ActualHeight));
			bmp.Render(draw);
			if (blocks != null) shell.Children.Remove(blocks);
			var old = blocks = new Canvas { Width = page.ActualWidth, Height = page.ActualHeight, Margin = page.Margin, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Top, IsHitTestVisible = false };
			Grid.SetColumn(old, 1);
			shell.Children.Add(old);
			Point from = IsMouseOver ? Mouse.GetPosition(page) : new Point(0, page.ActualHeight / 2);
			Motion.Shatter(bmp, old, page.ActualWidth, page.ActualHeight, from, way, delegate {
				shell.Children.Remove(old);
				if (blocks == old) blocks = null;
			});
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
		return new Border { CornerRadius = new CornerRadius(size * 0.26), Width = size, Height = size, Background = Ui.Paint("#20FFFFFF"), Child = letter };
	}

	Border LogoPic(double size) {
		var mark = Ui.Mark(size * 0.55, "#F4F4F6");
		mark.HorizontalAlignment = HorizontalAlignment.Center;
		mark.VerticalAlignment = VerticalAlignment.Center;
		return new Border { CornerRadius = new CornerRadius(size * 0.26), Width = size, Height = size, Background = Ui.Paint("#20FFFFFF"), Child = mark };
	}

	// ---- quick search ----

	class Way {
		public string Name, About, Icon;
		public Action Act;
	}

	Grid seeker;

	List<Way> Ways() {
		var list = new List<Way>();
		if (now != null) list.Add(new Way { Name = "Play " + now.Name, About = "Minecraft " + now.Game, Icon = PlayIcon, Act = delegate { Go("home"); Play(new TextBlock()); } });
		foreach (Instance i in all) {
			Instance it = i;
			if (it != now) list.Add(new Way { Name = it.Name, About = "Switch to Minecraft " + it.Game, Icon = PlayIcon, Act = delegate { now = it; Go("home"); } });
		}
		foreach (string[] p in Pages) {
			string to = p[0];
			list.Add(new Way { Name = p[2], About = "Page", Icon = p[1], Act = delegate { Go(to); } });
		}
		if (now != null) {
			list.Add(new Way { Name = "Settings", About = "Memory, speed mods and more", Icon = ModsIcon, Act = delegate { Go("instance"); } });
			list.Add(new Way { Name = "Open folder", About = now.Name, Icon = CopyIcon, Act = delegate { Process.Start("explorer.exe", "\"" + now.Folder + "\""); } });
		}
		list.Add(new Way { Name = "New instance", About = "Pick a version", Icon = PlusIcon, Act = New });
		foreach (Look l in Look.All.Where(x => x.Open)) {
			Look it = l;
			list.Add(new Way { Name = it.Name, About = "Style", Icon = LookIcon, Act = delegate {
				Look.Now = it;
				Prefs.Theme = it.Name;
				Prefs.Save();
				Motion.Wave(new Point(ActualWidth / 2, ActualHeight / 2), it.VaporA, it.Accent);
				Go(where);
			} });
		}
		list.Add(new Way { Name = Prefs.Sound ? "Sound off" : "Sound on", About = "Notes and music", Icon = SpeakerIcon, Act = ToggleSound });
		list.Add(new Way { Name = "Tutorial", About = "A short tour", Icon = HelpIcon, Act = delegate { Tour(0); } });
		return list;
	}

	void EndSeek() {
		if (seeker == null) return;
		var gone = seeker;
		seeker = null;
		gone.IsHitTestVisible = false;
		var end = Ui.Ease(0, 160);
		end.Completed += delegate { shell.Children.Remove(gone); };
		gone.BeginAnimation(OpacityProperty, end);
		Keyboard.ClearFocus();
	}

	/// Type a few letters, press Enter. Ctrl K from anywhere.
	void Seek() {
		if (seeker != null || tour != null || upgrade != null) return;
		const double Line = 52;
		var every = Ways();
		var hits = new List<Way>();
		int at = 0;
		seeker = new Grid { Opacity = 0 };
		Grid.SetColumnSpan(seeker, 2);
		Panel.SetZIndex(seeker, 14);
		var veil = new Border { Background = Ui.Paint("#60060308") };
		veil.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { e.Handled = true; EndSeek(); };
		seeker.Children.Add(veil);
		Border frame;
		TextBox box = Ui.Input("Where to?", out frame);
		box.FontSize = 18;
		((TextBlock) ((Grid) frame.Child).Children[1]).FontSize = 18;
		frame.Height = 54;
		frame.CornerRadius = new CornerRadius(24);
		var bar = new Border { CornerRadius = new CornerRadius(20), Height = Line - 4, Background = Ui.Blaze(), VerticalAlignment = VerticalAlignment.Top };
		var move = new TranslateTransform();
		bar.RenderTransform = move;
		var slide = new Spring(0, 420, 30, v => move.Y = v);
		var rows = new StackPanel();
		var room = new Grid { Margin = new Thickness(0, 10, 0, 0), Height = 0, ClipToBounds = true, Children = { bar, rows } };
		var tall = new Spring(0, 260, 26, v => room.Height = Math.Max(0, v));
		var col = new StackPanel { Children = { frame, room } };
		var size = new ScaleTransform(0.94, 0.94);
		var box2 = new Border { Width = 560, Padding = new Thickness(12), VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 120, 0, 0), Child = col, RenderTransformOrigin = new Point(0.5, 0), RenderTransform = size };
		Frost.Glass(box2, 32);
		box2.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { e.Handled = true; };
		seeker.Children.Add(box2);
		Action paint = delegate {
			for (int i = 0; i < rows.Children.Count; i++) {
				var d = (DockPanel) ((Border) rows.Children[i]).Child;
				((Shape) d.Children[0]).Stroke = Ui.Paint(i == at ? "#0C0C0D" : "#D6D6DC");
				((TextBlock) d.Children[1]).Foreground = Ui.Paint(i == at ? "#330C0C0D" : "#B9B9C4");
				if (i == at) ((TextBlock) d.Children[1]).Foreground = Ui.Paint("#B00C0C0D");
				((TextBlock) d.Children[2]).Foreground = Ui.Paint(i == at ? "#0C0C0D" : "#FFFFFE");
			}
			slide.To(at * Line);
			bar.Opacity = hits.Count > 0 ? 1 : 0;
		};
		Action<int> choose = n => {
			if (n < 0 || n >= hits.Count) return;
			var act = hits[n].Act;
			Sound.Play("click");
			EndSeek();
			act();
		};
		Action find = delegate {
			string[] want = box.Text.ToLowerInvariant().Split(new[] { ' ' }, StringSplitOptions.RemoveEmptyEntries);
			hits = every.Where(w => want.All(x => (w.Name + " " + w.About).ToLowerInvariant().Contains(x))).OrderBy(w => want.Length > 0 && !w.Name.ToLowerInvariant().StartsWith(want[0]) ? 1 : 0).Take(7).ToList();
			at = 0;
			rows.Children.Clear();
			for (int i = 0; i < hits.Count; i++) {
				int n = i;
				var icon = Ui.Line(hits[i].Icon, 19, "#D6D6DC");
				icon.VerticalAlignment = VerticalAlignment.Center;
				icon.Margin = new Thickness(0, 0, 14, 0);
				var about = Ui.Text(hits[i].About, 12.5, "#B9B9C4");
				about.VerticalAlignment = VerticalAlignment.Center;
				DockPanel.SetDock(about, Dock.Right);
				var name = Ui.Text(hits[i].Name, 15, "#FFFFFE", true);
				name.VerticalAlignment = VerticalAlignment.Center;
				var row = new Border { Height = Line, Padding = new Thickness(16, 0, 16, 4), Background = Brushes.Transparent, Cursor = Cursors.Hand, Child = new DockPanel { Children = { icon, about, name } } };
				row.MouseMove += delegate { if (at != n) { at = n; Sound.Play("hover"); paint(); } };
				row.MouseLeftButtonUp += delegate(object s, MouseButtonEventArgs e) { e.Handled = true; choose(n); };
				rows.Children.Add(row);
			}
			tall.To(hits.Count * Line);
			paint();
		};
		box.TextChanged += delegate { find(); };
		box.PreviewKeyDown += delegate(object s, KeyEventArgs e) {
			if (e.Key == Key.Down || e.Key == Key.Up) {
				if (hits.Count > 0) at = (at + (e.Key == Key.Down ? 1 : hits.Count - 1)) % hits.Count;
				Sound.Play("hover");
				paint();
				e.Handled = true;
			} else if (e.Key == Key.Enter) {
				choose(at);
				e.Handled = true;
			}
		};
		shell.Children.Add(seeker);
		find();
		seeker.BeginAnimation(OpacityProperty, Ui.Ease(1, 160));
		new Spring(0.94, 380, 22, v => size.ScaleX = size.ScaleY = v).To(1);
		Sound.Play("open");
		box.Focus();
	}

	void Keys(object s, KeyEventArgs e) {
		bool ctrl = (Keyboard.Modifiers & ModifierKeys.Control) != 0;
		if (!greeted || tour != null || upgrade != null) return;
		if (ctrl && e.Key == Key.K) {
			if (seeker == null) Seek();
			else EndSeek();
			e.Handled = true;
		} else if (e.Key == Key.Escape && seeker != null) {
			EndSeek();
			e.Handled = true;
		} else if (seeker == null && !(Keyboard.FocusedElement is TextBox) && e.Key >= Key.D1 && e.Key <= Key.D6) {
			Go(Pages[e.Key - Key.D1][0]);
			e.Handled = true;
		} else if (seeker == null && where == "home" && !busy && all.Count > 1 && !(Keyboard.FocusedElement is TextBox) && (e.Key == Key.Left || e.Key == Key.Right)) {
			int n = all.IndexOf(now) + (e.Key == Key.Right ? 1 : all.Count - 1);
			Choose(n % all.Count);
			e.Handled = true;
		}
	}

	// ---- files dragged over the window ----

	Grid offer;
	DispatcherTimer unheld;

	void Offer(bool on) {
		if (unheld == null) {
			// Leaving is told for every small thing the mouse passes, so silence counts instead.
			unheld = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(260) };
			unheld.Tick += delegate { Offer(false); };
		}
		unheld.Stop();
		if (on) unheld.Start();
		if (on && offer == null) {
			var line = new System.Windows.Shapes.Rectangle { RadiusX = 30, RadiusY = 30, Stroke = new SolidColorBrush(Look.Now.Accent), StrokeThickness = 3, StrokeDashArray = new DoubleCollection { 5, 4 }, Margin = new Thickness(26) };
			if (!Ui.Calm) line.BeginAnimation(Shape.StrokeDashOffsetProperty, new DoubleAnimation(0, -9, TimeSpan.FromSeconds(0.7)) { RepeatBehavior = RepeatBehavior.Forever });
			var fall = new TranslateTransform();
			var arrow = Centred(Ui.Line("M12 4 L12 17 M6 11.5 L12 17.5 L18 11.5 M5 21 L19 21", 84, "#FFFFFE"));
			arrow.RenderTransform = fall;
			if (!Ui.Calm) fall.BeginAnimation(TranslateTransform.YProperty, new DoubleAnimation(-9, 9, TimeSpan.FromSeconds(0.55)) { AutoReverse = true, RepeatBehavior = RepeatBehavior.Forever, EasingFunction = new SineEase { EasingMode = EasingMode.EaseInOut } });
			var words = Centred(Ui.Title(now == null ? "Make an instance first" : "Drop it into " + now.Name, 38));
			words.Margin = new Thickness(0, 24, 0, 4);
			var col = Centred(new StackPanel { Children = { arrow, words, Centred(Ui.Text("Mods as .jar, texture packs and shaders as .zip", 15, "#C8C8D0")) } });
			offer = new Grid { Opacity = 0, IsHitTestVisible = false, Children = { new Border { Background = Ui.Paint("#D80A0812") }, line, col } };
			Grid.SetColumnSpan(offer, 2);
			Panel.SetZIndex(offer, 15);
			shell.Children.Add(offer);
			offer.BeginAnimation(OpacityProperty, Ui.Ease(1, 160));
			world.Rush = 6;
			Sound.Play("open");
		} else if (!on && offer != null) {
			var gone = offer;
			offer = null;
			var end = Ui.Ease(0, 160);
			end.Completed += delegate { shell.Children.Remove(gone); };
			gone.BeginAnimation(OpacityProperty, end);
		}
	}

	static T Centred<T>(T e) where T : FrameworkElement {
		e.HorizontalAlignment = HorizontalAlignment.Center;
		e.VerticalAlignment = VerticalAlignment.Center;
		return e;
	}

	/// Headlines in the letters of the game; plain ones where the game has no letters for them.
	static TextBlock Head(string text, double size, double most) {
		var t = Ui.Title(text, size);
		t.MaxWidth = most;
		t.HorizontalAlignment = HorizontalAlignment.Left;
		System.Windows.Documents.Typography.SetNumeralAlignment(t, FontNumeralAlignment.Tabular);
		return t;
	}

	static FrameworkElement Pixel(string text, double unit, double most, bool dark = false) {
		if (text.All(c => c >= ' ' && c < 127)) {
			var img = Tex.Words(text, 1, dark ? Color.FromRgb(20, 20, 24) : Colors.White, true);
			if (img != null) {
				double k = Math.Min(unit, most / img.Width);
				img.Width *= k;
				img.Height *= k;
				img.HorizontalAlignment = HorizontalAlignment.Left;
				return img;
			}
		}
		var t = Ui.Title(text, unit * 8.5);
		t.MaxWidth = most;
		t.HorizontalAlignment = HorizontalAlignment.Left;
		return t;
	}

	const double PlayWide = 300;

	Border PlayButton(TextBlock label) {
		const double High = 62;
		var inner = Centred(new StackPanel { Orientation = Orientation.Horizontal });
		if (now != null) inner.Children.Add(new Shape { Data = Geometry.Parse(PlayIcon), Fill = Ui.Paint("#0C0C0D"), Width = 17, Height = 20, Stretch = Stretch.Uniform, Margin = new Thickness(0, 0, 14, 0), VerticalAlignment = VerticalAlignment.Center });
		inner.Children.Add(label);
		var face = new Grid { Width = PlayWide, Height = High, Clip = new RectangleGeometry(new Rect(0, 0, PlayWide, High), 28, 28) };
		face.Children.Add(new Border { Background = Ui.Blaze() });
		fill = new Border { Background = Ui.Paint("#8CFFFFFF"), HorizontalAlignment = HorizontalAlignment.Left, Width = 0, IsHitTestVisible = false };
		face.Children.Add(fill);
		face.Children.Add(new Border { CornerRadius = new CornerRadius(24), Height = High * 0.46, Margin = new Thickness(5, 4, 5, 0), VerticalAlignment = VerticalAlignment.Top, IsHitTestVisible = false, Background = new LinearGradientBrush(Color.FromArgb(150, 255, 255, 255), Color.FromArgb(12, 255, 255, 255), 90) });
		face.Children.Add(Frost.Edge(28, 2));
		face.Children.Add(inner);
		// The action belongs inside the button: a handler added afterwards never hears a click the button has dealt with.
		var play = Ui.Press(new Border { CornerRadius = new CornerRadius(28), Width = PlayWide, Height = High, Child = face }, "#00F4F4F5", "#00F4F4F5", delegate {
			if (now == null) New();
			else Play(label);
		});
		play.MouseEnter += delegate { Crystal.Drive = 5; if (isles != null && !busy) isles.Who.Hop(2.6); };
		play.MouseLeave += delegate { Crystal.Drive = busy ? 7 : 1; };
		play.Unloaded += delegate { if (!busy) Crystal.Drive = 1; };
		Motion.Gather(play);
		return play;
	}

	bool arrived;
	string built = "";
	/// Kept from page to page: a new scene costs far more than an old one that rests.
	Crystal homeGem;
	string gemOf = "";

	/// Goes over to another instance: you jump, and its island comes in below you.
	void Choose(int n) {
		if (busy || n < 0 || n >= all.Count || where != "home" || isles == null) return;
		int way = n > all.IndexOf(now) ? 1 : -1;
		now = all[n];
		world.Rush = 5;
		Sound.Play("page");
		isles.To(n);
		Words(way);
	}

	void Home() {
		var g = new Grid();
		page.Children.Add(g);
		string want = string.Join("|", all.Select(i => i.Id + i.Name).ToArray()) + "#" + NewYear.On + Prefs.Festive + Tex.Ready + (Accounts.Current == null ? "" : Accounts.Current.Id);
		int at = Math.Max(0, all.IndexOf(now));
		number = new Grid { IsHitTestVisible = false, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 66, 0, 0) };
		g.Children.Add(Motion.Depth(number, -14));
		if (isles == null || built != want) {
			built = want;
			isles = new Isles(all.Select(i => i.Name).ToArray(), at, Accounts.Current, Choose);
			if (!arrived) isles.Who.Arrive();
			arrived = true;
			isles.Sky = Rocket;
			isles.Struck = Hit;
			isles.Tnt.Bang = Boom;
			isles.Who.Fell = delegate { Sound.Play("off"); };
			isles.Tunes = delegate {
				Prefs.Ambience = !Prefs.Ambience;
				Prefs.Save();
				isles.Box.Bounce = isles.Who.Dance = Prefs.Ambience && Prefs.Sound;
				Sound.Play("click");
				Say(!Prefs.Sound ? "Sound is off. Switch it on in the upper corner." : Prefs.Ambience ? "Music on" : "Music off");
			};
			isles.Who.Landed = delegate {
				if (where != "home" || isles.ActualWidth < 1) return;
				Point feet = isles.TranslatePoint(new Point(isles.ActualWidth / 2 + isles.Who.X * 92, isles.ActualHeight * 0.62), Fx.Layer);
				Fx.Splinters(feet, 12, 130, 600);
			};
		} else {
			var was = isles.Parent as Panel;
			if (was != null) was.Children.Remove(isles);
			if (now != null) isles.To(at);
		}
		isles.Run = busy;
		isles.Box.Bounce = isles.Who.Dance = Prefs.Ambience && Prefs.Sound;
		g.Children.Add(isles);

		string dress = Look.Now.Name + Tex.Ready + Gift.Block;
		if (dress != gemOf) homeGem = null;
		gemOf = dress;
		// The crystal floats beside you, with the chest at its foot.
		var gem = homeGem ?? new Crystal(186) { Cursor = Cursors.Hand };
		bool ready = homeGem != null;
		if (ready && gem.Parent != null) ((Panel) gem.Parent).Children.Remove(gem);
		if (!ready) {
		homeGem = gem;
		double grip = 0, pulled = 0;
		gem.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) {
			grip = e.GetPosition(page).X;
			pulled = 0;
			gem.CaptureMouse();
			e.Handled = true;
		};
		gem.MouseMove += delegate(object s, MouseEventArgs e) {
			if (!gem.IsMouseCaptured) return;
			double x = e.GetPosition(page).X;
			pulled += Math.Abs(x - grip);
			gem.Push(x - grip);
			grip = x;
		};
		gem.MouseLeftButtonUp += delegate(object s, MouseButtonEventArgs e) {
			if (!gem.IsMouseCaptured) return;
			gem.ReleaseMouseCapture();
			if (pulled < 6) Touch(gem, e.GetPosition(gem));
			e.Handled = true;
		};
		}
		giftNote = null;
		var corner = new StackPanel { HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 62, 26, 0) };
		corner.Children.Add(gem);
		if (Prefs.Festive && now != null && Tex.Get(Tex.Chest) != null) {
			gem.Rattle = Gift.Waiting;
			giftNote = Ui.Text(Gift.Waiting ? "Open today's present" : "Next present in " + Gift.Until, 13, "#FFFFFF", true);
			corner.Children.Add(Ui.Press(new Border { Height = 32, Padding = new Thickness(14, 0, 14, 1), Child = Centred(giftNote), HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 2, 0, 0) }, Gift.Waiting ? "#E0D41C36" : "glass", Gift.Waiting ? "#F0344C" : "glass", delegate { Touch(gem, new Point(gem.Width * 0.25, gem.Height * 0.8)); }));
		}
		g.Children.Add(Motion.Depth(Ui.Rise(corner, 200, 60), 16));

		// Name, news and updates in the upper corner.
		var top = new StackPanel { HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(26, 20, 0, 0) };
		var brand = new StackPanel { Orientation = Orientation.Horizontal, Children = { Ui.Mark(30, "#FFFFFE") } };
		var called = Head("Glasune", 24, 200);
		called.VerticalAlignment = VerticalAlignment.Center;
		called.Margin = new Thickness(11, 0, 0, 0);
		brand.Children.Add(called);
		top.Children.Add(brand);
		News it = News.Of(Update.Version) ?? News.All.FirstOrDefault();
		if (it != null) {
			var line = new StackPanel { Orientation = Orientation.Horizontal, Children = { Ui.Text(it.Version, 13, "#FFFFFE", true), Ui.Text("  " + it.Title, 13, "#D6D6DC") } };
			line.VerticalAlignment = VerticalAlignment.Center;
			top.Children.Add(Ui.Rise(new Grid { Margin = new Thickness(0, 16, 0, 0), HorizontalAlignment = HorizontalAlignment.Left, Children = { Ui.Press(new Border { Height = 34, Padding = new Thickness(12, 0, 14, 1), Child = line }, "glass", "glass", delegate { reading = ""; Go("news"); }) } }, 300, 20));
		}
		if (fresh && now != null) {
			Border get = Ui.Button("Update to " + Update.Tag, true, delegate { Upgrade(); }, 38);
			get.HorizontalAlignment = HorizontalAlignment.Left;
			get.Margin = new Thickness(0, 8, 0, 0);
			top.Children.Add(Ui.Rise(get, 380));
		}
		g.Children.Add(top);

		if (all.Count > 1) for (int side = -1; side < 2; side += 2) {
			int by = side;
			var arrow = Ui.Press(new Border { Width = 52, Height = 52, CornerRadius = new CornerRadius(26), HorizontalAlignment = side < 0 ? HorizontalAlignment.Left : HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(26, 60, 26, 0), Child = Centred(Ui.Line(side < 0 ? "M15 5 L8 12 L15 19" : "M9 5 L16 12 L9 19", 28, "#FFFFFE")) }, "glass", "glass", delegate { Choose((all.IndexOf(now) + by + all.Count) % all.Count); });
			g.Children.Add(arrow);
		}
		if (NewYear.On) {
			clockRow = new StackPanel();
			clockWas = "";
			var until = Ui.Text(NewYear.Here ? "It is 2027" : "until 2027", 12.5, "#D6D6DC", true);
			until.HorizontalAlignment = HorizontalAlignment.Center;
			until.Margin = new Thickness(0, 5, 0, 0);
			var plate = Ui.Press(new Border { CornerRadius = new CornerRadius(26), MinWidth = 250, Padding = new Thickness(22, 10, 22, 11), HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 18, 0, 0), ToolTip = "Try the show", Child = new StackPanel { Children = { clockRow, until } } }, "glass", "glass", Party);
			g.Children.Add(plate);
			Midnight();
		}
		hud = new Grid();
		g.Children.Add(hud);
		Words(0);
	}

	Grid number;
	StackPanel clockRow;
	string clockWas = "";
	bool before = !NewYear.Here;
	Point trail;
	int streak;
	DateTime lastPop;
	readonly bool[] hitYear = new bool[4];

	/// The countdown in the letters of the game, and the moment it is over.
	void Midnight() {
		if (!NewYear.On) return;
		if (before && NewYear.Here) {
			before = false;
			Party();
			Say("Happy New Year! Welcome to 2027.");
			if (where == "home") Go("home");
		}
		string now = NewYear.Left;
		if (clockRow == null || now == clockWas) return;
		clockWas = now;
		clockRow.Children.Clear();
		var t = Head(now, 25, 420);
		t.HorizontalAlignment = HorizontalAlignment.Center;
		clockRow.Children.Add(t);
	}

	/// Everything that flies, at once.
	void Party() {
		world.Show.Finale(world.ActualWidth, world.ActualHeight);
		snow.Storm();
		Sound.Play("success");
		if (isles == null) return;
		isles.Who.Twist();
		for (int i = 0; i < 4; i++) isles.Spin(i);
	}

	void Rocket(Point at) {
		if (!NewYear.On) {
			if (Prefs.Festive) Festive.Throw(at);
			return;
		}
		Point p = Fx.Layer.TranslatePoint(at, world);
		if (world.Show.Shot(p)) return;
		Sound.Play("page");
		world.Show.Send(p.X, p.Y, world.ActualHeight, -1, 0, true);
	}

	/// A lantern was hit. Hits within three seconds count together.
	void Caught(Point p) {
		streak = (DateTime.Now - lastPop).TotalSeconds < 3 ? streak + 1 : 1;
		lastPop = DateTime.Now;
		Sound.Play(streak % 5 == 0 ? "success" : "tick");
		bool best = streak > Prefs.Best;
		if (best) {
			Prefs.Best = streak;
			Prefs.Save();
		}
		// The number jumps out of the lantern.
		var t = Pixel(streak == 1 ? "Hit!" : "x" + streak + (best && streak > 2 ? " best!" : ""), 3 + Math.Min(4, streak * 0.4), 300);
		t.IsHitTestVisible = false;
		var up = new TranslateTransform();
		var size = new ScaleTransform(0.3, 0.3);
		t.RenderTransformOrigin = new Point(0.5, 0.5);
		t.RenderTransform = new TransformGroup { Children = { size, up } };
		Point at = world.TranslatePoint(p, Fx.Layer);
		Canvas.SetLeft(t, at.X - 30);
		Canvas.SetTop(t, at.Y - 20);
		Fx.Layer.Children.Add(t);
		new Spring(0.3, 380, 14, v => size.ScaleX = size.ScaleY = v).To(1);
		up.BeginAnimation(TranslateTransform.YProperty, Ui.Ease(-70, 1100));
		var end = Ui.Ease(0, 500, 650);
		end.Completed += delegate { Fx.Layer.Children.Remove(t); };
		t.BeginAnimation(OpacityProperty, end);
		if (streak % 5 == 0) world.Show.Send(p.X, Math.Max(80, p.Y - 60), world.ActualHeight, 2, 0, true, 1.3);
	}

	void Boom() {
		Point p = isles.TranslatePoint(new Point(isles.ActualWidth * 0.62, isles.ActualHeight * 0.60), Fx.Layer);
		Sound.Play("launch");
		Fx.Shake(card, 18, 0);
		Fx.Ring(p, 20, 420, 8, 800);
		Fx.Splinters(p, 60, 480, 1200);
		isles.Who.Twist();
		if (NewYear.On) for (int i = 0; i < 4; i++) world.Show.Send(world.ActualWidth * (0.3 + 0.15 * i), world.ActualHeight * (0.12 + 0.07 * (i % 2)), world.ActualHeight, i % 3, 0.15 + i * 0.12);
	}

	void Hit(int n, Point at) {
		Sound.Play("open");
		Fx.Splinters(at, 16, 220, 800);
		hitYear[n] = true;
		if (n == 0) for (int i = 1; i < 4; i++) hitYear[i] = false;
		if (!hitYear.All(x => x)) return;
		for (int i = 0; i < 4; i++) hitYear[i] = false;
		Party();
		Say("2, 0, 2, 7. That is the whole show.");
	}

	readonly HashSet<Key> held = new HashSet<Key>();

	/// W, A, S and D walk around the island, Space jumps.
	bool Walk(Key k, bool down) {
		if (isles == null) return false;
		bool may = where == "home" && !sheeted && seeker == null && tour == null && upgrade == null && !(Keyboard.FocusedElement is TextBox);
		if (k == Key.Space && down && may) {
			isles.Who.Hop();
			return true;
		}
		if (k != Key.W && k != Key.A && k != Key.S && k != Key.D) return false;
		if (down && may) held.Add(k);
		else held.Remove(k);
		isles.Who.GoX = (held.Contains(Key.D) ? 1 : 0) - (held.Contains(Key.A) ? 1 : 0);
		isles.Who.GoZ = (held.Contains(Key.S) ? 1 : 0) - (held.Contains(Key.W) ? 1 : 0);
		return false;
	}

	void Still() {
		held.Clear();
		if (isles != null) isles.Who.GoX = isles.Who.GoZ = 0;
	}

	/// Everything that is written about the chosen instance.
	void Words(int way) {
		foreach (UIElement old in number.Children.OfType<UIElement>().ToList()) {
			UIElement gone = old;
			var fly = new TranslateTransform();
			gone.RenderTransform = fly;
			var end = Ui.Ease(0, 260);
			end.Completed += delegate { number.Children.Remove(gone); };
			fly.BeginAnimation(TranslateTransform.XProperty, Ui.Ease(-way * 420, 320));
			gone.BeginAnimation(OpacityProperty, end);
		}
		if (Ui.Calm) number.Children.Clear();
		if (!NewYear.On) {
		var big = Pixel(now == null ? "Glasune" : now.Game, 34, 800);
		big.HorizontalAlignment = HorizontalAlignment.Center;
		big.MaxHeight = 330;
		var come = new TranslateTransform(way * 620, way == 0 ? 160 : 0);
		big.RenderTransform = come;
		big.Opacity = 0;
		big.BeginAnimation(OpacityProperty, Ui.Ease(0.95, 300));
		new Spring(come.X, 95, 13, v => come.X = v).To(0);
		new Spring(come.Y, 95, 13, v => come.Y = v).To(0);
		number.Children.Add(big);
		}

		hud.Children.Clear();
		// On the left what it is, on the right what to do with it.
		var c = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
		c.Children.Add(Head(now == null ? "Ready to play?" : now.Name, 25, 290));
		int n = now == null ? 0 : now.Mods.Count(m => m.On);
		var facts = Ui.Text(now == null ? "Make your first instance to start playing." : now.Game + "  /  " + (now.Glasune ? now.Legit ? "Glasune Legit" : "Glasune PvP" : "Fabric") + "  /  " + n + (n == 1 ? " mod" : " mods") + "  /  " + Math.Round(now.Memory / 1024.0, 1).ToString(System.Globalization.CultureInfo.InvariantCulture) + " GB", 12.5, "#D6D6DC", true);
		facts.Margin = new Thickness(1, 3, 0, 0);
		c.Children.Add(facts);
		var left = new Border { Width = 328, Height = 84, Padding = new Thickness(22, 0, 12, 0), HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Bottom, Margin = new Thickness(26, 0, 0, 22), Child = c };
		Frost.Glass(left, 28);
		hud.Children.Add(way == 0 ? Ui.Rise(left, 80, 50) : left);
		if (way != 0) Ui.Rise(c, 0, 14);

		TextBlock label = Ui.Text(now == null ? "Create instance" : "Play", 20, "#0C0C0D", true);
		label.VerticalAlignment = VerticalAlignment.Center;
		label.Margin = new Thickness(0, 0, 0, 2);
		var right = new StackPanel { Width = PlayWide, HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Bottom, Margin = new Thickness(0, 0, 26, 22) };
		if (now != null) {
			var two = new System.Windows.Controls.Primitives.UniformGrid { Rows = 1, Margin = new Thickness(0, 0, 0, 6) };
			foreach (bool first in new[] { true, false }) {
				bool make = first;
				two.Children.Add(Ui.Press(new Border { Height = 40, Margin = new Thickness(make ? 0 : 3, 0, make ? 3 : 0, 0), Child = Centred(Ui.Text(make ? "New instance" : "Settings", 13.5, "#FFFFFE", true)) }, "glass", "glass", delegate { if (make) New(); else Go("instance"); }));
			}
			right.Children.Add(two);
		}
		right.Children.Add(PlayButton(label));
		hud.Children.Add(way == 0 ? Ui.Rise(right, 160, 50) : right);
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
				var t = Ui.Text(names[i], 13, n == at ? "#0C0C0D" : "#CECED8", n == at);
				t.HorizontalAlignment = HorizontalAlignment.Center;
				t.VerticalAlignment = VerticalAlignment.Center;
				g.Children.Add(Ui.Press(new Border { Height = 32, Child = t }, n == at ? "#F4F4F6" : "#00222226", n == at ? "#FFFFFF" : "#2CFFFFFF", delegate {
					at = n;
					fill();
					set(n);
				}));
			}
		};
		fill();
		return new Border { CornerRadius = new CornerRadius(20), Background = Ui.Paint("#38000000"), Padding = new Thickness(4), Child = g };
	}

	static Border Titled(string title, string about, FrameworkElement below) {
		var c = new StackPanel();
		c.Children.Add(Ui.Text(title, 15.5, "#FFFFFF", true));
		var t = Ui.Text(about, 13, "#C8C8D2");
		t.Margin = new Thickness(0, 2, 0, 10);
		c.Children.Add(t);
		c.Children.Add(below);
		return new Border { CornerRadius = new CornerRadius(20), BorderBrush = Ui.Paint("#1EFFFFFF"), BorderThickness = new Thickness(1), Background = Ui.Paint("#14FFFFFF"), Padding = new Thickness(20, 14, 20, 17), Margin = new Thickness(0, 0, 0, 9), Child = c };
	}

	void InstancePage() {
		StackPanel list;
		ScrollViewer scroll;
		Instance i = now;
		var g = Listing(i.Name, "Minecraft " + i.Game, null, out list, out scroll);
		var parts = new List<FrameworkElement>();
		if (i.Glasune) parts.Add(Titled("Client", "PvP has everything. Legit leaves out combat help, ESP and sparring", Pick(new[] { "PvP client", "Legit client" }, i.Legit ? 1 : 0, n => { i.Legit = n == 1; i.Save(); })));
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

	// ---- look and sound ----

	/// A bar to drag, 0 to 100.
	static Grid Slide(int value, Action<int> set, Action done) {
		const double Wide = 170;
		var full = new Border { CornerRadius = new CornerRadius(2), Height = 4, Background = Ui.Paint("#38FFFFFF"), VerticalAlignment = VerticalAlignment.Center };
		var part = new Border { CornerRadius = new CornerRadius(2), Height = 4, Background = Ui.Paint("#F4F4F6"), VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Left, Width = Wide * value / 100 };
		var knob = new Border { CornerRadius = new CornerRadius(7), Width = 14, Height = 14, Background = Brushes.White, VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(Wide * value / 100 - 7, 0, 0, 0) };
		var g = new Grid { Width = Wide, Height = 30, Background = Brushes.Transparent, Cursor = Cursors.Hand, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 7, 0), Children = { full, part, knob } };
		var tell = Centred(Ui.Text("", 12, "#0C0C0D", true));
		var pop = new ScaleTransform(0, 0);
		var bubble = new Border { CornerRadius = new CornerRadius(12), Width = 44, Height = 24, Background = Brushes.White, Child = tell, IsHitTestVisible = false, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Top, RenderTransformOrigin = new Point(0.5, 1), RenderTransform = pop };
		g.Children.Add(bubble);
		var grow = new Spring(0, 420, 20, v => pop.ScaleX = pop.ScaleY = Math.Max(0, v));
		Action<MouseEventArgs> pull = delegate(MouseEventArgs e) {
			int v = (int) Math.Round(Math.Max(0, Math.Min(1, e.GetPosition(g).X / Wide)) * 100);
			part.Width = Wide * v / 100;
			knob.Margin = new Thickness(Wide * v / 100 - 7, 0, 0, 0);
			tell.Text = v + "%";
			bubble.Margin = new Thickness(Wide * v / 100 - 22, -30, 0, 0);
			set(v);
		};
		g.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) {
			e.Handled = true;
			g.CaptureMouse();
			pull(e);
			grow.To(1);
		};
		g.MouseMove += delegate(object s, MouseEventArgs e) { if (g.IsMouseCaptured) pull(e); };
		g.MouseLeftButtonUp += delegate {
			if (!g.IsMouseCaptured) return;
			g.ReleaseMouseCapture();
			grow.To(0);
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
		t.Children.Add(Ui.Text(title, 15.5, "#FFFFFF", true));
		t.Children.Add(Ui.Text(about, 13, "#C8C8D2"));
		d.Children.Add(t);
		return new Border { CornerRadius = new CornerRadius(20), BorderBrush = Ui.Paint("#1EFFFFFF"), BorderThickness = new Thickness(1), Background = Ui.Paint("#14FFFFFF"), Padding = new Thickness(20, 14, 18, 15), Margin = new Thickness(0, 0, 0, 9), Child = d };
	}

	void LookPage() {
		StackPanel list;
		ScrollViewer scroll;
		var g = Listing("Style", "Colours, sound and motion", null, out list, out scroll);
		var tiles = new System.Windows.Controls.Primitives.UniformGrid { Columns = 7, Margin = new Thickness(-4, 0, -4, 14) };
		int n = 0;
		foreach (Look l in Look.All.Where(x => x.Open)) {
			Look it = l;
			bool on = l == Look.Now;
			var swatch = new Border { CornerRadius = new CornerRadius(14), Height = 84, Background = new LinearGradientBrush(new GradientStopCollection { new GradientStop(l.VaporA, 0), new GradientStop(l.VaporB, 0.55), new GradientStop(l.Accent, 1) }, new Point(0, 1), new Point(1, 0)) };
			var name = Ui.Text(l.Name, 13, on ? "#0C0C0D" : "#D6D6DC", on);
			name.HorizontalAlignment = HorizontalAlignment.Center;
			name.Margin = new Thickness(0, 7, 0, 1);
			var c = new StackPanel();
			c.Children.Add(swatch);
			c.Children.Add(name);
			var tile = Ui.Press(new Border { CornerRadius = new CornerRadius(20), Padding = new Thickness(6), Child = c }, on ? "#F4F4F6" : "#14FFFFFF", on ? "#F4F4F6" : "#2CFFFFFF", delegate {
				Look.Now = it;
				Prefs.Theme = it.Name;
				Prefs.Save();
				Motion.Wave(IsMouseOver ? Mouse.GetPosition(Fx.Layer) : new Point(ActualWidth / 2, ActualHeight / 2), it.VaporA, it.Accent);
				Go("look");
			});
			tile.MouseEnter += delegate { world.Try = it; };
			tile.MouseLeave += delegate { if (world.Try == it) world.Try = null; };
			tiles.Children.Add(Ui.Rise(new Grid { Margin = new Thickness(4), Children = { tile } }, 30 * n++));
		}
		list.Children.Add(tiles);
		// What the chest has given so far; the plain choice always comes first.
		var kinds = new[] { new[] { "snow", "Snow", "White" }, new[] { "block", "Block under the crystal", "Obsidian" }, new[] { "click", "Clicks", "Sparks" } };
		foreach (string[] k in kinds) {
			string sort = k[0];
			var mine = Gift.All.Where(x => x.Kind == sort && Gift.Mine.Contains(x.Id)).ToArray();
			if (mine.Length == 0) continue;
			string current = sort == "snow" ? Gift.Snow : sort == "block" ? Gift.Block : Gift.Click;
			var pick = Pick(new[] { k[2] }.Concat(mine.Select(x => x.Name)).ToArray(), Array.FindIndex(mine, x => x.Name == current) + 1, m => {
				if (m > 0) mine[m - 1].Use();
				else {
					if (sort == "snow") Gift.Snow = "";
					else if (sort == "block") Gift.Block = "";
					else Gift.Click = "";
					Prefs.Save();
				}
			});
			list.Children.Add(Ui.Rise(Titled(k[1], "From the Christmas chest", pick), 240));
		}
		list.Children.Add(Ui.Rise(Choice("Sounds", "Soft notes on clicks and when something is done", Prefs.Sound, on => ToggleSound()), 260));
		list.Children.Add(Ui.Rise(Choice("Season", "Fireworks, the countdown and confetti; with the Christmas colours snow, lights and carols", Prefs.Festive, on => {
			Prefs.Festive = on;
			Prefs.Save();
			snow.Visibility = on ? Visibility.Visible : Visibility.Collapsed;
			Sound.Tune();
			Go("look");
		}), 280));
		list.Children.Add(Ui.Rise(Choice("Background music", "Plays quietly while the launcher is open and rests during the game", Prefs.Ambience, on => {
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

	Border fill;

	void Progress(double part) {
		if (isles != null) isles.Run = busy;
		if (fill != null) fill.BeginAnimation(WidthProperty, Ui.Ease(part > 0 && part < 1 ? part * PlayWide : 0, 300));
	}

	/// The game is on its way: everything goes dark, the mark strikes together and the window folds away.
	async Task Launch(string name) {
		var dark = new Border { Background = new SolidColorBrush(Color.FromArgb(205, 8, 5, 24)), Opacity = 0 };
		var col = new StackPanel { VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Center };
		col.Children.Add(Fx.Assemble(190, 950));
		var t = Ui.Title(name, 46);
		t.HorizontalAlignment = HorizontalAlignment.Center;
		t.Margin = new Thickness(0, 22, 0, 0);
		col.Children.Add(Ui.Rise(t, 1000, 26));
		var sub = Ui.Text("Minecraft is starting", 17, "#C8C8D0");
		sub.HorizontalAlignment = HorizontalAlignment.Center;
		sub.Margin = new Thickness(0, 4, 0, 0);
		col.Children.Add(Ui.Rise(sub, 1090, 20));
		dark.Child = col;
		Grid.SetColumnSpan(dark, 2);
		Panel.SetZIndex(dark, 20);
		shell.Children.Add(dark);
		dark.BeginAnimation(OpacityProperty, Ui.Ease(1, 420));
		Sound.Play("launch");
		world.Rush = 60;
		if (NewYear.On) world.Show.Finale(world.ActualWidth, world.ActualHeight);
		var middle = new Point(ActualWidth / 2, ActualHeight / 2 - 50);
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
		if (isles != null) isles.Run = true;
		Crystal.Drive = 7;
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
		Crystal.Drive = 1;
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
				if (code != 0) Say(text != "" ? text : "Minecraft closed with an error. See launch.log in the Glasune folder.", true);
				else Say(i.Name + " closed.");
			}));
		});
	}

	async void New() {
		page.Children.Clear();
		Sheet(true);
		var col = new StackPanel { Width = 460, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
		col.Children.Add(Ui.Rise(Head("New instance", 40, 460), 0));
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
				var t = Ui.Text("Minecraft " + game, 13, game == chosen ? "#FFFFFF" : "#CECED8", game == chosen);
				t.VerticalAlignment = VerticalAlignment.Center;
				row.Children.Add(t);
				if (Store.Builds.Contains(game)) {
					var v = Ui.Text(game == "26.3" || game == "26.2" ? "Glasune, Vulkan" : "Glasune", 12, "#B9B9C4");
					v.VerticalAlignment = VerticalAlignment.Center;
					DockPanel.SetDock(v, Dock.Right);
					row.Children.Add(v);
				}
				list.Children.Add(Ui.Press(new Border { Height = 34, Padding = new Thickness(11, 0, 11, 0), Margin = new Thickness(0, 0, 0, 3), Child = row }, game == chosen ? "#2CFFFFFF" : "#00222226", "#2CFFFFFF", delegate {
					chosen = game;
					fill();
				}));
			}
		};
		fill();
		var pickScroll = new ScrollViewer { MaxHeight = 152, Content = list, VerticalScrollBarVisibility = ScrollBarVisibility.Hidden };
		Ui.Glide(pickScroll);
		col.Children.Add(Ui.Rise(new Border { CornerRadius = new CornerRadius(20), BorderBrush = Ui.Paint("#1EFFFFFF"), BorderThickness = new Thickness(1), Background = Ui.Paint("#14FFFFFF"), Child = pickScroll }, 110));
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
		var back = Ui.Button("Back", false, delegate { Go("home"); });
		back.Height = 44;
		back.Margin = new Thickness(0, 0, 8, 0);
		var last = new Grid { Margin = new Thickness(0, 14, 0, 0) };
		last.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(120) });
		last.ColumnDefinitions.Add(new ColumnDefinition());
		Grid.SetColumn(go, 1);
		last.Children.Add(back);
		last.Children.Add(go);
		col.Children.Add(Ui.Rise(last, 160));
		page.Children.Add(col);
		Swell();
		List<string> found = null;
		if (games.Count <= Store.Builds.Length && await Work(delegate { found = Store.Games(); })) {
			// Versions Glasune runs on come first, then everything else Fabric supports.
			games = Store.Builds.Concat(found.Where(g => !Store.Builds.Contains(g))).ToList();
			fill();
		}
	}

	// ---- installed content ----

	Grid Listing(string title, string about, UIElement extra, out StackPanel list, out ScrollViewer scroll) {
		var g = new Grid { MaxWidth = 1010 };
		g.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
		g.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
		g.RowDefinitions.Add(new RowDefinition());
		var head = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(2, 0, 0, 18) };
		head.Children.Add(Head(title, 42, 640));
		var t = Ui.Text(about, 15, "#D6D6DC");
		t.VerticalAlignment = VerticalAlignment.Bottom;
		t.Margin = new Thickness(16, 0, 0, 9);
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
		t.Children.Add(Ui.Text(title, 15.5, "#FFFFFF", true));
		var a = Ui.Text(about, 13, "#C8C8D2");
		a.Margin = new Thickness(0, 2, 0, 0);
		t.Children.Add(a);
		d.Children.Add(t);
		var slide = new TranslateTransform(0, 0);
		d.RenderTransform = slide;
		var b = new Border { CornerRadius = new CornerRadius(20), BorderBrush = Ui.Paint("#1EFFFFFF"), BorderThickness = new Thickness(1), Background = Ui.Paint("#14FFFFFF"), Padding = new Thickness(14, 13, 16, 13), Margin = new Thickness(0, 0, 0, 9), Child = d };
		b.MouseEnter += delegate { Ui.Tint(b, "#28FFFFFF"); slide.BeginAnimation(TranslateTransform.XProperty, Ui.Ease(3, 160)); };
		b.MouseLeave += delegate { Ui.Tint(b, "#14FFFFFF"); slide.BeginAnimation(TranslateTransform.XProperty, Ui.Ease(0, 160)); };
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

	/// One thing in a chest. Bright when it is on, grey when it is off.
	static Grid Slot(Border pic, string title, string file, Func<bool> on, Func<bool> flip, Action<Point> remove) {
		pic.HorizontalAlignment = HorizontalAlignment.Center;
		pic.IsHitTestVisible = false;
		var jump = new TranslateTransform();
		var size = new ScaleTransform(1.35, 1.35);
		pic.RenderTransformOrigin = new Point(0.5, 0.5);
		pic.RenderTransform = new TransformGroup { Children = { size, jump } };
		var up = new Spring(0, 300, 11, v => jump.Y = v);
		var name = Ui.Text(title, 13, "#FFFFFE", true);
		name.HorizontalAlignment = HorizontalAlignment.Center;
		name.Margin = new Thickness(0, 20, 0, 0);
		var state = Ui.Text("", 11.5, "#C8C8D2", true);
		state.HorizontalAlignment = HorizontalAlignment.Center;
		var lamp = new Border { CornerRadius = new CornerRadius(2), Width = 34, Height = 4, Margin = new Thickness(0, 0, 0, 9), VerticalAlignment = VerticalAlignment.Bottom, HorizontalAlignment = HorizontalAlignment.Center };
		var col = new StackPanel { Margin = new Thickness(10, 18, 10, 0), Children = { pic, name, state } };
		var face = new Border { CornerRadius = new CornerRadius(24), Height = 142, Cursor = Cursors.Hand, ToolTip = file, BorderThickness = new Thickness(1.5), Child = new Grid { Children = { col, lamp } } };
		Action paint = delegate {
			bool yes = on();
			face.Background = Ui.Paint(yes ? "#22FFFFFF" : "#0AFFFFFF");
			face.BorderBrush = Ui.Paint(yes ? "#46FFFFFF" : "#16FFFFFF");
			lamp.Background = yes ? Ui.Blaze() : Ui.Paint("#24FFFFFF");
			state.Text = yes ? "On" : "Off";
			pic.Opacity = yes ? 1 : 0.32;
			name.Opacity = yes ? 1 : 0.55;
		};
		paint();
		var cross = Ui.Press(new Border { Width = 26, Height = 26, HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 6, 6, 0), Opacity = 0, ToolTip = "Remove", Child = Centred(Ui.Line(CloseIcon, 14, "#FFFFFE")) }, "#FFB3202B", "#E2303A", delegate { });
		var g = new Grid { Width = 156, Margin = new Thickness(4), Children = { face, cross } };
		cross.AddHandler(UIElement.MouseLeftButtonUpEvent, new MouseButtonEventHandler(delegate { remove(g.TranslatePoint(new Point(78, 60), Fx.Layer)); }), true);
		face.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { e.Handled = true; };
		face.MouseLeftButtonUp += delegate(object s, MouseButtonEventArgs e) {
			e.Handled = true;
			if (!flip()) return;
			Sound.Play(on() ? "on" : "off");
			up.Kick(-190);
			paint();
			if (on()) Fx.Splinters(g.TranslatePoint(new Point(78, 60), Fx.Layer), 10, 120, 500);
		};
		g.MouseEnter += delegate { Sound.Play("hover"); up.To(-7); face.BorderBrush = Brushes.White; cross.BeginAnimation(OpacityProperty, Ui.Ease(1, 120)); };
		g.MouseLeave += delegate { up.To(0); paint(); cross.BeginAnimation(OpacityProperty, Ui.Ease(0, 160)); };
		return g;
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
			var t = Ui.Text(k[1] + "  " + count, 12.5, on ? "#0C0C0D" : "#CECED8", on);
			t.VerticalAlignment = VerticalAlignment.Center;
			tabs.Children.Add(Ui.Press(new Border { Height = 30, Padding = new Thickness(14, 0, 14, 0), Margin = new Thickness(0, 0, 6, 0), Child = t }, on ? "#F4F4F6" : "#14FFFFFF", on ? "#FFFFFFFF" : "#2CFFFFFF", delegate { shelf = id; Go("mods"); }));
		}
		var g = Listing("My mods", now.Name + ", Minecraft " + now.Game, bar, out list, out scroll);
		int n = 0;
		bool glasuneRow = shelf == Kinds.Mod && Store.Builds.Contains(now.Game);
		if (glasuneRow) {
			list.Children.Add(Ui.Rise(Row(LogoPic(44), "Glasune", "The client itself, kept up to date by the launcher", Ui.Switch(now.Glasune, on => {
				now.Glasune = on;
				now.Save();
			})), 40 * n++));
		}
		// Everything else lies in slots like in a chest: a click switches it, the cross takes it out.
		var chest = new WrapPanel { Margin = new Thickness(-4, 4, -4, 0) };
		foreach (Mod m in now.Mods.Where(x => x.Kind == shelf).ToList()) {
			Mod mod = m;
			Grid whole = null;
			whole = Slot(IconFor(mod), mod.Title, mod.File, () => mod.On, delegate {
				try {
					Store.Toggle(now, mod);
					return true;
				} catch (Exception e) {
					Say(e.Message, true);
					return false;
				}
			}, delegate(Point at) {
				try {
					Store.Remove(now, mod);
					Fx.Splinters(at, 18, 200, 700);
					chest.Children.Remove(whole);
					Say(mod.Title + " removed.");
				} catch (Exception e) {
					Say("Could not remove it. Close the game first. (" + e.Message + ")", true);
				}
			});
			chest.Children.Add(Ui.Rise(whole, 30 * Math.Min(n++, 14)));
		}
		list.Children.Add(chest);
		if (n == 0 && !glasuneRow) {
			string empty = shelf == Kinds.Mod ? "Nothing here yet. Find mods under Discover, or add a file." : "Nothing here yet. Browse " + (shelf == Kinds.Shader ? "shaders" : "texture packs") + ", or add a file.";
			list.Children.Add(Ui.Rise(Ui.Text(empty, 15, "#C8C8D0"), 120));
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
		string heading = browseType == Kinds.Pack ? "Texture packs" : browseType == Kinds.Shader ? "Shaders" : "Discover";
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
				list.Children.Add(Ui.Rise(Ui.Text("Searching", 15, "#C8C8D0"), 120));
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
			if (offset == 0) list.Children.Add(Ui.Text("No " + what + " found for Minecraft " + game + ".", 15, "#C8C8D0"));
			int n = 0;
			var tiles = list.Children.OfType<System.Windows.Controls.Primitives.UniformGrid>().FirstOrDefault();
			if (tiles == null) list.Children.Add(tiles = new System.Windows.Controls.Primitives.UniformGrid { Columns = 2, Margin = new Thickness(-5, 0, -5, 0) });
			foreach (Hit h in hits) tiles.Children.Add(Ui.Rise(new Grid { Margin = new Thickness(5, 0, 5, 10), Children = { Found(h) } }, 35 * Math.Min(n++, 10)));
		};
		Action paint = null;
		paint = delegate {
			types.Children.Clear();
			var group = new[] { new[] { Kinds.Mod, "Mods" }, new[] { Kinds.Pack, "Texture packs" }, new[] { Kinds.Shader, "Shaders" } };
			foreach (string[] t in group) {
				string id = t[0];
				bool on = browseType == id;
				var label = Ui.Text(t[1], 13, on ? "#0C0C0D" : "#D6D6DC", on);
				label.VerticalAlignment = VerticalAlignment.Center;
				types.Children.Add(Ui.Press(new Border { Height = 32, Padding = new Thickness(14, 0, 14, 0), Margin = new Thickness(0, 0, 6, 0), Child = label }, on ? "#F4F4F6" : "#14FFFFFF", on ? "#FFFFFFFF" : "#2CFFFFFF", async delegate {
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
				var t = Ui.Text(c[0], 12.5, on ? "#0C0C0D" : "#CECED8", on);
				t.VerticalAlignment = VerticalAlignment.Center;
				chips.Children.Add(Ui.Press(new Border { Height = 28, Padding = new Thickness(13, 0, 13, 0), Margin = new Thickness(0, 0, 6, 0), Child = t }, on ? "#F4F4F6" : "#14FFFFFF", on ? "#FFFFFFFF" : "#2CFFFFFF", async delegate {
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

	static Border Hover(Border b) {
		b.MouseEnter += delegate { Ui.Tint(b, "#28FFFFFF"); };
		b.MouseLeave += delegate { Ui.Tint(b, "#14FFFFFF"); };
		return b;
	}

	Border Found(Hit h) {
		bool has = now.Mods.Any(m => m.Project == h.Project);
		Border get = null, pic = null;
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
				Motion.Fly(pic, TabAt("mods"), delegate {
					Fx.Ring(TabAt("mods"), 10, 60, 3, 520);
					if (near[1] != null) near[1].Kick(9);
				});
				Say(h.Title + " added to " + i.Name + ".");
				Sound.Play("success");
			}
		}, 32);
		if (has) get.Opacity = 0.55;
		get.MinWidth = 92;
		string many = h.Downloads >= 1000000 ? (h.Downloads / 1000000.0).ToString("0.#") + "M" : h.Downloads >= 1000 ? h.Downloads / 1000 + "k" : h.Downloads.ToString();
		pic = Ui.Picture(h.Icon, h.Title, 72);
		pic.Margin = new Thickness(0, 0, 16, 0);
		pic.VerticalAlignment = VerticalAlignment.Top;
		var d = new DockPanel();
		d.Children.Add(pic);
		var words = new DockPanel { LastChildFill = true };
		var foot = new DockPanel { Margin = new Thickness(0, 8, 0, 0) };
		DockPanel.SetDock(foot, Dock.Bottom);
		DockPanel.SetDock(get, Dock.Right);
		foot.Children.Add(get);
		var much = Ui.Text(many + " downloads", 12.5, "#C8C8D0", true);
		much.VerticalAlignment = VerticalAlignment.Center;
		foot.Children.Add(much);
		words.Children.Add(foot);
		var about = new StackPanel();
		about.Children.Add(Ui.Text(h.Title, 16.5, "#FFFFFF", true));
		about.Children.Add(Ui.Text("by " + h.Author, 12.5, "#C8C8D2"));
		var text = Ui.Text(h.About, 13, "#C8C8D0");
		text.TextWrapping = TextWrapping.Wrap;
		text.LineHeight = 18;
		text.MaxHeight = 36;
		text.Margin = new Thickness(0, 6, 0, 0);
		about.Children.Add(text);
		words.Children.Add(about);
		d.Children.Add(words);
		return Ui.Follow(Hover(new Border { CornerRadius = new CornerRadius(24), BorderBrush = Ui.Paint("#1EFFFFFF"), BorderThickness = new Thickness(1), Height = 158, Background = Ui.Paint("#14FFFFFF"), Padding = new Thickness(16, 15, 16, 14), Child = d }), 5);
	}

	// ---- accounts ----

	void AccountPage() {
		page.Children.Clear();
		var col = new StackPanel { Width = 640, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 8, 0, 0) };
		var head = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(2, 0, 0, 16) };
		head.Children.Add(Head("Accounts", 42, 640));
		var sub = Ui.Text("Who is playing?", 15, "#D6D6DC");
		sub.VerticalAlignment = VerticalAlignment.Bottom;
		sub.Margin = new Thickness(16, 0, 0, 9);
		head.Children.Add(sub);
		col.Children.Add(Ui.Rise(head, 0));

		if (Accounts.All.Count == 0) col.Children.Add(Ui.Rise(Ui.Text("No accounts yet. Add an offline name below, or sign in with Microsoft.", 15, "#C8C8D0"), 50));
		foreach (Account a in Accounts.All.ToList()) {
			Account acc = a;
			var right = new StackPanel { Orientation = Orientation.Horizontal };
			if (acc == Accounts.Current) {
				var on = Ui.Text("Active", 12, "#B9B9C4", true);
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
			Border pic = Face(acc, 40);
			var row = Row(pic, acc.Name, acc.Offline ? "Offline account" : "Microsoft account", right);
			col.Children.Add(Ui.Rise(row, 40 * Math.Min(col.Children.Count, 8)));
		}

		// Microsoft: sign in with a code, no Azure setup.
		var msCol = new StackPanel();
		msCol.Children.Add(Ui.Text("Microsoft account", 15.5, "#FFFFFF", true));
		var msAbout = Ui.Text("Sign in with a short code in your browser.", 12.5, "#B9B9C4");
		msAbout.Margin = new Thickness(0, 3, 0, 12);
		msCol.Children.Add(msAbout);
		var msHolder = new StackPanel();
		msCol.Children.Add(msHolder);
		if (loginBusy) {
			if (device != null) ShowDevice(msHolder, device);
			else msHolder.Children.Add(Ui.Text("Starting sign-in...", 13, "#CECED8"));
		} else {
			var signIn = Ui.Button("Sign in with Microsoft", true, delegate { SignInMicrosoft(msHolder); }, 36);
			signIn.HorizontalAlignment = HorizontalAlignment.Left;
			msHolder.Children.Add(signIn);
		}
		col.Children.Add(Ui.Rise(new Border { CornerRadius = new CornerRadius(20), BorderBrush = Ui.Paint("#1EFFFFFF"), BorderThickness = new Thickness(1), Background = Ui.Paint("#14FFFFFF"), Padding = new Thickness(20, 17, 20, 20), Margin = new Thickness(0, 10, 0, 0), Child = msCol }, 150));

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
		offCol.Children.Add(Ui.Text("Offline account", 15.5, "#FFFFFF", true));
		var offAbout = Ui.Text("No sign-in needed. Works for single player and offline servers.", 12.5, "#B9B9C4");
		offAbout.Margin = new Thickness(0, 3, 0, 0);
		offCol.Children.Add(offAbout);
		offCol.Children.Add(offRow);
		col.Children.Add(Ui.Rise(new Border { CornerRadius = new CornerRadius(20), BorderBrush = Ui.Paint("#1EFFFFFF"), BorderThickness = new Thickness(1), Background = Ui.Paint("#14FFFFFF"), Padding = new Thickness(20, 17, 20, 20), Margin = new Thickness(0, 16, 0, 0), Child = offCol }, 120));

		var scroll = new ScrollViewer { Content = col, VerticalScrollBarVisibility = ScrollBarVisibility.Hidden, Padding = new Thickness(0, 0, 6, 0) };
		Ui.Glide(scroll);
		page.Children.Add(scroll);
		var me = new Mirror(330, 440, Accounts.Current) { HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Center };
		me.Who.Hop();
		page.Children.Add(me);
		Sound.Play("page");
	}

	void ShowDevice(StackPanel holder, DeviceLogin d) {
		holder.Children.Clear();
		holder.Children.Add(Ui.Text("Open this page and enter the code:", 13, "#CECED8"));
		var code = new TextBlock { Text = d.UserCode, FontFamily = Ui.Font, FontSize = 28, FontWeight = FontWeights.SemiBold, Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 8, 0, 9) };
		var codeBox = new Border { CornerRadius = new CornerRadius(22), Background = Ui.Paint("#1CFFFFFF"), BorderBrush = Ui.Paint("#34FFFFFF"), BorderThickness = new Thickness(1), Padding = new Thickness(18, 8, 18, 10), Child = code, HorizontalAlignment = HorizontalAlignment.Left };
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
		holder.Children.Add(Ui.Text("Waiting for you to sign in...", 12.5, "#B9B9C4"));
	}

	void OpenUrl(string url) {
		try { Process.Start(url); } catch (Exception e) { Say("Could not open the browser. Go to microsoft.com/link and type the code. (" + e.Message + ")", true); }
	}

	async void SignInMicrosoft(StackPanel holder) {
		if (loginBusy) return;
		loginBusy = true;
		cancelLogin = false;
		holder.Children.Clear();
		holder.Children.Add(Ui.Text("Starting sign-in...", 13, "#CECED8"));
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

	static T Find<T>(DependencyObject root) where T : DependencyObject {
		for (int i = 0; i < VisualTreeHelper.GetChildrenCount(root); i++) {
			var child = VisualTreeHelper.GetChild(root, i);
			var hit = child as T ?? Find<T>(child);
			if (hit != null) return hit;
		}
		return null;
	}

	static bool Boosted() {
		var i = Store.Create("Boost", "1.21.11", true, true);
		Store.Prepare(i, (t, p) => { });
		return !i.Boost && i.Mods.Count(m => m.Project == "AANobbMI" || m.Project == "gvQqBUqZ" || m.Project == "5ZwdcRci" || m.Project == "uXXizFIs") == 4;
	}

	static void Shoot(Launcher w, string file) {
		if (Environment.GetEnvironmentVariable("GLASUNE_NOSHOT") != null) return;
		w.UpdateLayout();
		var bmp = new RenderTargetBitmap((int) (w.ActualWidth * 2), (int) (w.ActualHeight * 2), 192, 192, PixelFormats.Pbgra32);
		bmp.Render(w);
		var png = new PngBitmapEncoder();
		png.Frames.Add(BitmapFrame.Create(bmp));
		using (Stream s = File.Create(file)) png.Save(s);
	}

	[STAThread]
	static int Main(string[] args) {
		if (Environment.GetEnvironmentVariable("GLASUNE_SLOW") == null) {
			// Icons load many at a time; with the two connections and few threads .NET starts with, a search would wait behind them.
			ServicePointManager.DefaultConnectionLimit = 16;
			ThreadPool.SetMinThreads(32, 16);
		}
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
				foreach (string f in Directory.GetFiles(copy.Substring(5), "*.jar")) if (!IOPath.GetFileName(f).Contains("-client-")) File.Copy(f, IOPath.Combine(inst.ModFolder, IOPath.GetFileName(f)));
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
			Store.Local = IOPath.Combine(dir, "local");
			Directory.CreateDirectory(Store.Root);
			var log = new StringWriter();
			var a = new Application();
			try {
				// From the time the launcher had another name: everything comes along, and nothing is lost while a file is open.
				string was = IOPath.Combine(dir, "adopt", "VeyraLauncher"), now = IOPath.Combine(dir, "adopt", "GlasuneLauncher"), deep = IOPath.Combine("instances", "one", "instance.json");
				Directory.CreateDirectory(IOPath.Combine(was, "instances", "one"));
				File.WriteAllText(IOPath.Combine(was, deep), "kept");
				string busy;
				using (File.Open(IOPath.Combine(was, deep), FileMode.Open, FileAccess.Read, FileShare.Read)) busy = Store.Adopt(was, now);
				log.WriteLine((busy == was && File.Exists(IOPath.Combine(was, deep)) && !Directory.Exists(now) ? "OK" : "FAIL") + " a folder in use stays whole under its old name");
				log.WriteLine((Store.Adopt(was, now) == now && File.ReadAllText(IOPath.Combine(now, deep)) == "kept" && !Directory.Exists(was) ? "OK" : "FAIL") + " the old folder comes along under the new name");
				Directory.CreateDirectory(was);
				log.WriteLine((Store.Adopt(was, now) == now && File.Exists(IOPath.Combine(now, deep)) && Directory.Exists(was) ? "OK" : "FAIL") + " what is there already is left alone");
				// Accounts from the old place have to move over, both kinds.
				File.WriteAllText(IOPath.Combine(Store.Root, "accounts.json"), "{\"current\":\"b\",\"accounts\":[{\"id\":\"a\",\"kind\":\"offline\",\"name\":\"OldOffline\",\"uuid\":\"1\",\"access\":\"0\",\"refresh\":\"\",\"expires\":\"1\"},{\"id\":\"b\",\"kind\":\"microsoft\",\"name\":\"OldMicrosoft\",\"uuid\":\"2\",\"access\":\"x\",\"refresh\":\"y\",\"expires\":\"1\"}]}");
				Accounts.Load();
				bool moved = Accounts.All.Count == 2 && Accounts.Current != null && Accounts.Current.Name == "OldMicrosoft" && Accounts.Current.Refresh == "y" && File.Exists(IOPath.Combine(Store.Local, "accounts.json")) && !File.Exists(IOPath.Combine(Store.Root, "accounts.json"));
				log.WriteLine((moved ? "OK" : "FAIL") + " accounts moved to the local folder");
				foreach (Account old in Accounts.All.ToList()) Accounts.Remove(old);
				var off = Accounts.AddOffline("TestPlayer");
				Accounts.Load();
				log.WriteLine((Accounts.All.Count == 1 && Accounts.Current.Name == "TestPlayer" ? "OK" : "FAIL") + " accounts are read back from the local folder");
				log.WriteLine("OK offline account: " + off.Name + " " + off.Uuid);
				foreach (string game in Store.Builds) {
					Instance i = Store.Create("Test " + game, game);
					File.WriteAllText(IOPath.Combine(i.ModFolder, "veyra-client-" + game + ".jar"), "old");
					Modrinth.Install(i, "AANobbMI", "Sodium", "", new HashSet<string>());
					string id = Store.Prepare(i, (t, p) => { });
					Store.Toggle(i, i.Mods[0]);
					log.WriteLine((Directory.GetFiles(i.ModFolder, "veyra-*").Length == 0 && File.Exists(IOPath.Combine(i.ModFolder, "glasune-client-" + game + ".jar")) ? "OK " : "FAIL ") + game + " " + id + ": " + string.Join(", ", Directory.GetFiles(i.ModFolder).Select(IOPath.GetFileName)));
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
			// The window has to find the accounts by itself, as at every real start.
			Accounts.All.Clear();
			Accounts.Current = null;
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
				Action<string> heavy = what => File.AppendAllText(IOPath.Combine(dir, "log.txt"), "OK memory " + what + " " + (GC.GetTotalMemory(true) >> 20) + " managed, " + (Process.GetCurrentProcess().PrivateMemorySize64 >> 20) + " private\r\n");
				await intro;
				heavy("after the opening");
				await Task.Delay(1000);
				check("accounts are there after a restart", Accounts.All.Count == 1 && Accounts.Current != null && Accounts.Current.Name == "TestPlayer");
				Accounts.AddOffline("Second");
				Accounts.Load();
				check("a new account does not push out the old one", Accounts.All.Count == 2 && Accounts.Current.Name == "Second");
				File.WriteAllText(IOPath.Combine(Store.Local, "accounts.json"), "{broken");
				Accounts.Load();
				check("a damaged list comes back from its copy", Accounts.All.Count >= 1 && Accounts.All.Any(x => x.Name == "TestPlayer"));
				foreach (Account x in Accounts.All.Where(x => x.Name != "TestPlayer").ToList()) Accounts.Remove(x);
				Accounts.Select(Accounts.All[0]);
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
				heavy("on the first page");
				Action<string> cost = where => {
					double ms = Frost.Watch.Elapsed.TotalMilliseconds, n = Math.Max(1, Frost.Times);
					check("glass " + where + ": " + (ms / n).ToString("0.00") + " ms a frame, a refresh " + ((Frost.SkyTime.Elapsed.TotalMilliseconds + Frost.BlurTime.Elapsed.TotalMilliseconds) / n * 6).ToString("0.0") + " ms (blur " + (Frost.BlurTime.Elapsed.TotalMilliseconds / n * 6).ToString("0.0") + "), islands " + (Frost.IsleTime.Elapsed.TotalMilliseconds / Math.Max(1, Frost.IsleTimes)).ToString("0") + " ms x " + Frost.IsleTimes, ms / n < 3);
				};
				if (Environment.GetEnvironmentVariable("GLASUNE_GLASS") != null) {
					cost("so far");
					w.Close();
					return;
				}
				check("the year stands in the sky", NewYear.On && Look.Now.Name == "2027");
				w.Party();
				await Task.Delay(1500);
				Shoot(w, IOPath.Combine(dir, "show.png"));
				await Task.Delay(1700);
				Shoot(w, IOPath.Combine(dir, "show-year.png"));
				w.Rocket(new Point(300, 260));
				check("a click sends a rocket", w.world.Show.Count > 0);
				w.world.Show.Lantern(420, 300);
				w.world.Show.Lantern(520, 420);
				await Task.Delay(100);
				Shoot(w, IOPath.Combine(dir, "lanterns.png"));
				w.Rocket(new Point(420, 298));
				check("a lantern can be hit", w.streak >= 1 && Prefs.Best >= 1);
				w.isles.Light();
				await Task.Delay(1900);
				Shoot(w, IOPath.Combine(dir, "tnt.png"));
				check("the TNT goes off and comes back", w.isles.Tnt.Gone > 0);
				w.isles.Who.GoX = 1;
				await Task.Delay(500);
				check("the figure walks", w.isles.Who.X > 0.5);
				Shoot(w, IOPath.Combine(dir, "walk.png"));
				w.isles.Who.GoX = 0;
				for (int i = 0; i < 4; i++) w.Hit(i, new Point(600, 200));
				check("2-0-2-7 starts the show", w.note.Text.StartsWith("2, 0, 2, 7"));
				var soon = NewYear.Zero.AddSeconds(-1.5) - DateTime.Now;
				NewYear.Clock = () => DateTime.Now + soon;
				await Task.Delay(2300);
				check("midnight is noticed", w.note.Text.StartsWith("Happy New Year") && NewYear.Left == "Happy New Year!");
				Shoot(w, IOPath.Combine(dir, "midnight.png"));
				NewYear.Clock = () => DateTime.Now;
				w.Go("home");
				await Task.Delay(1000);
				check("another instance can be chosen", Click(w, "Test 26.2") && w.now.Name == "Test 26.2");
				await Task.Delay(230);
				Shoot(w, IOPath.Combine(dir, "slide.png"));
				await Task.Delay(1200);
				check("a far instance can be chosen", Click(w, "Test 1.21.11") && w.now.Game == "1.21.11");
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
				heavy("after the styles");
				w.Go("news");
				await Task.Delay(1500);
				Shoot(w, IOPath.Combine(dir, "news.png"));
				check("an older version can be read", Click(w, "1.5.4") && w.reading == "1.5.4");
				await Task.Delay(900);
				w.Go("home");
				await Task.Delay(700);
				w.Upgrade(true);
				await Task.Delay(1300);
				Shoot(w, IOPath.Combine(dir, "update.png"));
				await Task.Delay(1500);
				Shoot(w, IOPath.Combine(dir, "update-done.png"));
				w.EndUpgrade();
				check("the update screen goes away", w.upgrade == null && !w.busy);
				w.Go("home");
				await Task.Delay(700);
				check("settings open", Click(w, "Settings"));
				await Task.Delay(900);
				check("legit can be chosen", Click(w, "Legit client") && w.now.Legit && Store.All().First(x => x.Id == w.now.Id).Legit);
				check("memory can be chosen", Click(w, "2 GB") && Store.All().First(x => x.Id == w.now.Id).Memory == 2048);
				await Task.Delay(300);
				Shoot(w, IOPath.Combine(dir, "settings.png"));
				check("checksum list is read", Update.Expected("ab\n" + new string('a', 64) + "  GlasuneLauncher.exe\n", "GlasuneLauncher.exe") == new string('a', 64) && Update.Expected("x", "GlasuneLauncher.exe") == "");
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
				var waited = Stopwatch.StartNew();
				await Task.Delay(100);
				while (waited.ElapsedMilliseconds < 15000 && Find<System.Windows.Controls.Primitives.UniformGrid>(w) == null) await Task.Delay(50);
				check("texture packs are there after " + waited.ElapsedMilliseconds + " ms", waited.ElapsedMilliseconds < 3000);
				await Task.Delay(1500);
				Shoot(w, IOPath.Combine(dir, "packs.png"));
				check("shader tab opens", Click(w, "Shaders"));
				await Task.Delay(5000);
				Shoot(w, IOPath.Combine(dir, "shaders.png"));
				w.Go("mods");
				await Task.Delay(1500);
				Shoot(w, IOPath.Combine(dir, "mods.png"));
				Mod sod = w.now.Mods.First(x => x.Title == "Sodium");
				bool wasOn = sod.On;
				check("a click on a slot switches the mod", Click(w, "Sodium") && sod.On != wasOn && Store.All().First(x => x.Id == w.now.Id).Mods.First(x => x.Title == "Sodium").On != wasOn);
				Func<DependencyObject, Border> crossOf = null;
				crossOf = root => {
					for (int i = 0; i < VisualTreeHelper.GetChildrenCount(root); i++) {
						var c = VisualTreeHelper.GetChild(root, i);
						var b = c as Border;
						if (b != null && "Remove".Equals(b.ToolTip)) return b;
						b = crossOf(c);
						if (b != null) return b;
					}
					return null;
				};
				int mods = w.now.Mods.Count;
				crossOf(w).RaiseEvent(new MouseButtonEventArgs(Mouse.PrimaryDevice, Environment.TickCount, MouseButton.Left) { RoutedEvent = Mouse.MouseUpEvent });
				check("the cross takes one mod out", w.now.Mods.Count == mods - 1);
				w.shelf = Kinds.Pack;
				w.Go("mods");
				await Task.Delay(1500);
				Shoot(w, IOPath.Combine(dir, "installed_packs.png"));
				heavy("after every page");
				w.Go("home");
				await Task.Delay(900);
				w.Seek();
				await Task.Delay(500);
				Shoot(w, IOPath.Combine(dir, "seek.png"));
				var ask = Keyboard.FocusedElement as TextBox ?? Find<TextBox>(w.seeker);
				ask.Text = "sunset style";
				await Task.Delay(400);
				Shoot(w, IOPath.Combine(dir, "seek-found.png"));
				check("quick search finds a style and uses it", Click(w.seeker, "Sunset") && w.seeker == null && Look.Now.Name == "Sunset");
				await Task.Delay(350);
				Shoot(w, IOPath.Combine(dir, "wave.png"));
				await Task.Delay(1200);
				w.Offer(true);
				await Task.Delay(200);
				Shoot(w, IOPath.Combine(dir, "drop.png"));
				await Task.Delay(700);
				check("the drop zone goes away by itself", w.offer == null);
				w.Go("look");
				await Task.Delay(140);
				Shoot(w, IOPath.Combine(dir, "shatter.png"));
				await Task.Delay(900);
				check("the blocks are cleared away", w.blocks == null);
				var from = new Border { Width = 60, Height = 60 };
				w.page.Children.Add(from);
				w.UpdateLayout();
				bool landed = false;
				Motion.Fly(from, w.TabAt("mods"), delegate { landed = true; });
				await Task.Delay(300);
				Shoot(w, IOPath.Combine(dir, "fly.png"));
				await Task.Delay(900);
				check("an installed mod lands at its tab", landed);
				w.Go("home");
				await Task.Delay(1300);
				check("play button starts working", !w.busy && Click(w, "Play") && w.busy);
				for (int i = 0; i < 150 && w.busy; i++) await Task.Delay(200);
				check("play finished: " + w.note.Text, !w.busy && w.note.Text.StartsWith("Ready"));
				w.Go("home");
				await Task.Delay(700);
				Look.Pick("");
				w.Go("home");
				await Task.Delay(1500);
				Shoot(w, IOPath.Combine(dir, "christmas.png"));
				check("the game's own pictures are used", Tex.Ready);
				var gem = Find<Crystal>(w);
				for (int i = 0; i < 5; i++) w.Touch(gem, new Point(280, 230));
				check("five hits break the crystal", gem.Broken);
				await Task.Delay(260);
				Shoot(w, IOPath.Combine(dir, "egg-boom.png"));
				await Task.Delay(2200);
				check("it grows back", !gem.Broken);
				w.Go("home");
				await Task.Delay(900);
				var day = new DateTime(2026, 12, 24, 10, 0, 0);
				Gift.Clock = () => day;
				Gift.Day = "";
				w.Go("home");
				await Task.Delay(1500);
				Shoot(w, IOPath.Combine(dir, "present.png"));
				check("the present can be opened", Click(w, "Open today's present") && Gift.Mine.Count == 1);
				await Task.Delay(1200);
				Shoot(w, IOPath.Combine(dir, "egg-chest.png"));
				check("the present can be used", Click(w, "Use it now") && Gift.Snow == "Golden snow");
				await Task.Delay(1500);
				Shoot(w, IOPath.Combine(dir, "gold.png"));
				check("only one present a day", !Gift.Waiting);
				day = day.AddHours(-30);
				check("a clock set back gives nothing", !Gift.Waiting);
				for (int i = 0; i < 14; i++) {
					day = new DateTime(2026, 12, 25, 9, 0, 0).AddDays(i);
					if (!Gift.Waiting) check("a new day brings a new present", false);
					Gift.Open();
				}
				Prefs.Load();
				check("all presents are found and kept", Gift.Mine.Count == Gift.All.Length && Gift.Snow == "Golden snow" && Gift.Day == "2027-01-07");
				w.Go("look");
				await Task.Delay(1200);
				Shoot(w, IOPath.Combine(dir, "style-gifts.png"));
				w.Go("home");
				await Task.Delay(800);
				gem = Find<Crystal>(w);
				Festive.Throw(new Point(420, 330));
				await Task.Delay(520);
				Shoot(w, IOPath.Combine(dir, "snowball.png"));
				foreach (string word in Secrets) {
					w.Egg(word);
					await Task.Delay(1500);
					Shoot(w, IOPath.Combine(dir, "egg-" + word + ".png"));
					await Task.Delay(word == "herobrine" ? 1500 : 300);
				}
				check("both turns bring the window back up", Math.Abs(w.over.Angle) < 1);
				Func<long> used = delegate {
					for (int i = 0; i < 3; i++) {
						GC.Collect();
						GC.WaitForPendingFinalizers();
					}
					return Process.GetCurrentProcess().PrivateMemorySize64 >> 20;
				};
				await Task.Delay(500);
				// The first rounds fill the caches; what counts is whether it goes on after that.
				long early = 0;
				for (int round = 0; round < 4; round++) {
				if (round == 2) early = used();
				for (int i = 0; i < 40; i++) {
					w.Go(i % 2 == 0 ? "look" : "home");
					await Task.Delay(120);
				}
				await Task.Delay(1200);
				heavy("after round " + (round + 1));
				}
				long late = used();
				heavy("at the end");
				cost("over everything");
				check("memory " + early + " MB, after 80 more pages " + late + " MB", late - early < 80);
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
		Store.Adopt();
		var win = new Launcher();
		win.ContentRendered += async delegate { await win.Intro(); };
		return app.Run(win);
	}
}
