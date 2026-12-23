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
[assembly: AssemblyVersion("1.5.0.0")]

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
		var letter = Text(title.Length > 0 ? title.Substring(0, 1).ToUpperInvariant() : "?", size * 0.42, "#8C8C95", true);
		letter.HorizontalAlignment = HorizontalAlignment.Center;
		letter.VerticalAlignment = VerticalAlignment.Center;
		b.Child = letter;
		b.Background = Paint("#222226");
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
		NewsIcon = "M12 3.5 L13.9 10.1 L20.5 12 L13.9 13.9 L12 20.5 L10.1 13.9 L3.5 12 L10.1 10.1 Z", CopyIcon = "M9 9 L19 9 L19 19 L9 19 Z M5 15 L5 5 L15 5";
	static readonly string[][] Categories = { new[] { "All", "" }, new[] { "Performance", "optimization" }, new[] { "Utility", "utility" }, new[] { "Decoration", "decoration" }, new[] { "Equipment", "equipment" }, new[] { "Adventure", "adventure" }, new[] { "Libraries", "library" } };

	readonly Grid page = new Grid();
	readonly Grid rail = new Grid { HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(20, 34, 0, 22), Width = 84 };
	readonly Grid shell = new Grid();
	readonly TextBlock note = Ui.Text("", 12.5, "#8C8C95");
	readonly Border toast, card;
	readonly World world;
	/// Dark behind the words of the first page, darker behind pages full of text.
	readonly Border shade = new Border { IsHitTestVisible = false, CornerRadius = new CornerRadius(25) }, dim = new Border { IsHitTestVisible = false, CornerRadius = new CornerRadius(25), Background = Ui.Paint("#9A0A0910"), Opacity = 0 };
	readonly Snow snow = new Snow();
	readonly Border rainbow = new Border { IsHitTestVisible = false, CornerRadius = new CornerRadius(25), Opacity = 0 };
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
		Title = "Veyra Launcher";
		Width = 1264;
		Height = Math.Min(770, SystemParameters.WorkArea.Height);
		WindowStyle = WindowStyle.None;
		AllowsTransparency = true;
		Background = Brushes.Transparent;
		WindowStartupLocation = WindowStartupLocation.CenterScreen;
		Prefs.Load();
		Look.Pick(Prefs.Theme);
		world = new World();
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

		shell.Children.Add(rail);
		page.Margin = new Thickness(134, 82, 38, 26);
		page.ClipToBounds = false;
		Grid.SetColumn(page, 1);
		shell.Children.Add(page);

		var bar = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 34, 28, 0) };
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
		toast = new Border { CornerRadius = new CornerRadius(12), Background = Ui.Paint("#1C1C1F"), Padding = new Thickness(18, 11, 18, 11), Child = note, MaxWidth = 520, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 84, 0, 0), Opacity = 0, IsHitTestVisible = false, RenderTransform = new TranslateTransform(0, -16) };
		Grid.SetColumnSpan(toast, 2);
		Panel.SetZIndex(toast, 5);
		shell.Children.Add(toast);
		hush.Tick += delegate {
			hush.Stop();
			toast.BeginAnimation(OpacityProperty, Ui.Ease(0, 250));
		};

		var picture = new ImageBrush(world.Picture) { Stretch = Stretch.Fill };
		RenderOptions.SetBitmapScalingMode(picture, BitmapScalingMode.NearestNeighbor);
		card = new Border { Margin = new Thickness(20), CornerRadius = new CornerRadius(26), Background = picture, BorderBrush = new SolidColorBrush(Color.FromArgb(26, 255, 255, 255)), BorderThickness = new Thickness(1), Child = shell };
		var grain = new Border { Background = World.Grain(), IsHitTestVisible = false, CornerRadius = new CornerRadius(25) };
		Grid.SetColumnSpan(grain, 2);
		shell.Children.Insert(0, grain);
		shade.Background = new LinearGradientBrush(new GradientStopCollection { new GradientStop(Color.FromArgb(190, 8, 7, 14), 0), new GradientStop(Color.FromArgb(120, 8, 7, 14), 0.38), new GradientStop(Color.FromArgb(0, 8, 7, 14), 0.72) }, new Point(0, 0.4), new Point(1, 0.6));
		shell.Children.Insert(0, dim);
		shell.Children.Insert(0, shade);
		snow.Visibility = Prefs.Festive ? Visibility.Visible : Visibility.Collapsed;
		snow.ClipToBounds = true;
		shell.Children.Insert(1, snow);
		shell.Children.Insert(1, rainbow);
		Fx.Layer = new Canvas { IsHitTestVisible = false };
		card.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) {
			Keyboard.ClearFocus();
			if (e.GetPosition(card).Y < 86 && e.ButtonState == MouseButtonState.Pressed) DragMove();
			else if (Prefs.Festive && tour == null && where == "home") Festive.Throw(e.GetPosition(Fx.Layer));
		};
		card.MouseMove += delegate(object s, MouseEventArgs e) { snow.Wind = e.GetPosition(snow); world.Eye = new Point(snow.Wind.X / Math.Max(1, card.ActualWidth) * 2 - 1, snow.Wind.Y / Math.Max(1, card.ActualHeight) * 2 - 1); };
		card.MouseLeave += delegate {
			snow.Wind = new Point(-999, -999);
			world.Eye = new Point();
		};
		// The shadow has a shape of its own, so the moving background never makes it redraw.
		var whole = new Grid();
		whole.Children.Add(new Border { Margin = new Thickness(21), CornerRadius = new CornerRadius(26), Background = Ui.Paint("#0C0C0D"), Effect = new DropShadowEffect { BlurRadius = 24, ShadowDepth = 4, Opacity = 0.5 } });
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
			// Behind another window, a few pictures a second are plenty.
			if (WindowState != WindowState.Minimized && (IsActive || testing || turn++ % 6 == 0)) {
				world.Draw();
				snow.Step();
			}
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
			var night = new Border { Background = Brushes.Black, CornerRadius = new CornerRadius(25), Child = eyes, Opacity = 0, IsHitTestVisible = false };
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
		veil.Children.Add(new Border { Background = Ui.Paint("#C4060308"), CornerRadius = new CornerRadius(25) });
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
			Say("You are on Veyra " + Update.Version);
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
		foreach (char ch in "Veyra") {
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
		upgrade.Children.Add(new Border { Background = new RadialGradientBrush(Color.FromArgb(120, 8, 7, 14), Color.FromArgb(236, 6, 5, 11)) { RadiusX = 0.8, RadiusY = 0.9 }, CornerRadius = new CornerRadius(25) });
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
		var title = Ui.Text(news.Title == "" ? "A new Veyra is here" : news.Title, 22, "#FFFFFF", true);
		title.TextWrapping = TextWrapping.Wrap;
		title.Margin = new Thickness(4, 0, 0, 14);
		col.Children.Add(Ui.Rise(title, 320));
		int n = 0;
		foreach (string change in news.Changes.Take(4)) col.Children.Add(Ui.Rise(Change(change, 14, 2), 400 + 90 * n++, 26));

		const double Wide = 520;
		var bar = new Border { Height = 10, CornerRadius = new CornerRadius(5), Background = Ui.Blaze(), HorizontalAlignment = HorizontalAlignment.Left, Width = 10, Effect = new DropShadowEffect { BlurRadius = 22, ShadowDepth = 0, Opacity = 0.9, Color = Look.Now.Accent } };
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
			var day = Ui.Text(x.When, 12, on ? "#0C0C0D" : "#9A9AA2");
			day.VerticalAlignment = VerticalAlignment.Center;
			DockPanel.SetDock(day, Dock.Right);
			line.Children.Add(day);
			line.Children.Add(Ui.Text(x.Version + (x.Version == Update.Version ? "  installed" : ""), 14.5, on ? "#0C0C0D" : "#FFFFFF", true));
			c.Children.Add(line);
			var what = Ui.Text(x.Title, 12.5, on ? "#0C0C0D" : "#C8C8D0");
			what.Margin = new Thickness(0, 3, 0, 0);
			c.Children.Add(what);
			var tile = Ui.Press(new Border { CornerRadius = new CornerRadius(16), Padding = new Thickness(15, 11, 15, 12), Child = c }, on ? "#F4F4F6" : "#A0101014", on ? "#F4F4F6" : "#2A2A2E", delegate {
				reading = to.Version;
				Go("news");
			});
			left.Children.Add(Ui.Rise(new Grid { Margin = new Thickness(0, 0, 0, 8), Children = { tile } }, 40 * k++, 20));
		}
		var past = new ScrollViewer { Content = left, VerticalScrollBarVisibility = ScrollBarVisibility.Hidden };
		Ui.Glide(past);
		g.Children.Add(past);

		var col = new StackPanel { Margin = new Thickness(26, 0, 10, 20) };
		var head = Ui.Title(it.Version, 128);
		head.Foreground = Ui.Blaze();
		head.TextTrimming = TextTrimming.None;
		head.Margin = new Thickness(-6, -26, 0, -8);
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

	/// The newest version in short, on the first page every time the launcher opens.
	Border NewsCard() {
		News it = News.Of(Update.Version) ?? News.All.FirstOrDefault();
		if (it == null) return null;
		var row = new DockPanel();
		var badge = new Border { Background = Ui.Blaze(), CornerRadius = new CornerRadius(14), Padding = new Thickness(13, 0, 13, 1), Height = 48, Margin = new Thickness(0, 0, 15, 0), Child = Centred(new TextBlock { Text = it.Version, FontFamily = Ui.Display, FontWeight = FontWeights.Bold, FontSize = 19, Foreground = Ui.Paint("#0C0C0D") }) };
		row.Children.Add(badge);
		var c = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
		c.Children.Add(Ui.Text("What's new: " + it.Title, 14.5, "#FFFFFF", true));
		var about = Ui.Text(it.Changes.Count > 0 ? it.Changes[0] : it.Summary, 12.5, "#C8C8D0");
		about.Margin = new Thickness(0, 3, 0, 0);
		c.Children.Add(about);
		row.Children.Add(c);
		var b = Ui.Press(new Border { Width = 500, HorizontalAlignment = HorizontalAlignment.Left, CornerRadius = new CornerRadius(20), Padding = new Thickness(11, 11, 18, 11), Margin = new Thickness(0, 24, 0, 0), BorderBrush = Ui.Paint("#26FFFFFF"), BorderThickness = new Thickness(1), Child = row }, "#B0101014", "#2A2A2E", delegate {
			reading = "";
			Go("news");
		});
		return Ui.Follow(b, 5);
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
			new[] { BrowseIcon, "Add mods and packs", "Discover finds mods, texture packs and shaders for your version. My mods lists everything: switch items off, or press Add files to drop in a mod or pack from your PC." },
			new[] { PlayIcon, "Pick an account and play", "Add an offline name or sign in with Microsoft on the account page, bottom left. Then press Play: Minecraft starts right from here with Veyra." },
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
		var col = new StackPanel { Width = 520, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
		FrameworkElement sign = c[0] == "" ? new Crystal(250) : c[0] == "key" ? (FrameworkElement) Ui.Text("Right Shift", 14, "#F4F4F6", true) : Ui.Line(c[0], 34, "#F4F4F6");
		sign.HorizontalAlignment = HorizontalAlignment.Center;
		sign.VerticalAlignment = VerticalAlignment.Center;
		bool key = c[0] == "key";
		if (c[0] == "") col.Children.Add(Ui.Rise(new Grid { Height = 230, Children = { sign } }, 0, 22));
		else col.Children.Add(Ui.Rise(new Border { Width = key ? 132 : 82, Height = key ? 54 : 82, Margin = new Thickness(0, key ? 14 : 0, 0, key ? 14 : 0), CornerRadius = new CornerRadius(key ? 13 : 26), Background = Ui.Paint("#1A1A1D"), BorderBrush = Ui.Paint("#2A2A2F"), BorderThickness = new Thickness(key ? 1 : 0, key ? 1 : 0, key ? 1 : 0, key ? 4 : 0), Child = sign, HorizontalAlignment = HorizontalAlignment.Center }, 0, 22));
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

	static readonly string[][] Pages = { new[] { "home", HomeIcon, "Home" }, new[] { "mods", ModsIcon, "My mods" }, new[] { "browse", BrowseIcon, "Discover" }, new[] { "look", LookIcon, "Style" }, new[] { "news", NewsIcon, "New" }, new[] { "accounts", AccountIcon, "Accounts" } };
	readonly TranslateTransform mark = new TranslateTransform(0, 0);
	const double Tab = 66;

	/// The bar on the left: the mark, pages with a light that slides between them, and who is playing.
	void Rail() {
		rail.Children.Clear();
		int at = Array.FindIndex(Pages, p => p[0] == where);
		var brand = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Left };
		var sign = new Grid { Children = { Ui.Mark(25, "#FFFFFE") } };
		if (Prefs.Festive) {
			// A hat on the corner of the V. Santa hears it when you touch it.
			var hat = new Canvas { Width = 20, Height = 17, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(-8, -9, 0, 0), Background = Brushes.Transparent, Cursor = Cursors.Hand, RenderTransform = new RotateTransform(-14) };
			foreach (var r in new[] { new[] { 4.0, 4, 12, 8, 0 }, new[] { 6.0, 1, 9, 4, 0 }, new[] { 13.0, 3, 5, 3, 0 }, new[] { 2.0, 11, 16, 5, 1 }, new[] { 16.0, 5, 5, 5, 1 } }) {
				var b = new Border { Width = r[2], Height = r[3], Background = r[4] == 1 ? Brushes.White : new SolidColorBrush(Color.FromRgb(224, 36, 40)) };
				Canvas.SetLeft(b, r[0]);
				Canvas.SetTop(b, r[1]);
				hat.Children.Add(b);
			}
			hat.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { e.Handled = true; Egg("santa"); };
			sign.Children.Add(hat);
		}
		brand.Children.Add(sign);
		sign.HorizontalAlignment = HorizontalAlignment.Center;
		sign.VerticalAlignment = VerticalAlignment.Top;
		sign.Margin = new Thickness(0, 20, 0, 0);
		rail.Children.Add(new Border { Background = Ui.Paint("#B00E0E12"), CornerRadius = new CornerRadius(26), BorderBrush = Ui.Paint("#1CFFFFFF"), BorderThickness = new Thickness(1) });
		brand.HorizontalAlignment = HorizontalAlignment.Center;
		rail.Children.Add(brand);

		var tabs = new StackPanel();
		const int Main = 5;
		for (int i = 0; i < Main; i++) {
			string to = Pages[i][0];
			bool on = i == at;
			var col = new StackPanel { HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
			var icon = Ui.Line(Pages[i][1], 21, on ? "#0C0C0D" : "#D6D6DC");
			icon.HorizontalAlignment = HorizontalAlignment.Center;
			col.Children.Add(icon);
			var t = Ui.Text(Pages[i][2], 11.5, on ? "#0C0C0D" : "#C8C8D0", true);
			t.HorizontalAlignment = HorizontalAlignment.Center;
			t.Margin = new Thickness(0, 5, 0, 0);
			col.Children.Add(t);
			tabs.Children.Add(Ui.Press(new Border { Width = 72, Height = Tab - 4, Margin = new Thickness(0, 2, 0, 2), CornerRadius = new CornerRadius(20), Child = col }, "#000C0C0D", on ? "#000C0C0D" : "#28FFFFFF", delegate { Go(to); }));
		}
		var pill = new Border { Width = 72, Height = Tab - 4, Margin = new Thickness(0, 2, 0, 0), CornerRadius = new CornerRadius(20), Background = Ui.Blaze(), VerticalAlignment = VerticalAlignment.Top, RenderTransform = mark, Opacity = at >= 0 && at < Main ? 1 : 0, Effect = new DropShadowEffect { BlurRadius = 26, ShadowDepth = 0, Opacity = 0.55, Color = Look.Now.Accent } };
		if (at >= 0 && at < Main) mark.BeginAnimation(TranslateTransform.YProperty, new DoubleAnimation(at * Tab, TimeSpan.FromMilliseconds(420)) { EasingFunction = new BackEase { Amplitude = 0.35, EasingMode = EasingMode.EaseOut } });
		rail.Children.Add(new Grid { VerticalAlignment = VerticalAlignment.Top, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 78, 0, 0), Children = { pill, tabs } });

		var foot = new StackPanel { VerticalAlignment = VerticalAlignment.Bottom, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 0, 0, 14) };
		var help = Round(HelpIcon, delegate { Tour(0); });
		help.ToolTip = "Tutorial";
		help.HorizontalAlignment = HorizontalAlignment.Center;
		help.Margin = new Thickness(0, 0, 0, 8);
		foot.Children.Add(help);
		foot.Children.Add(AccountChip());
		rail.Children.Add(foot);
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
		}
		where = to;
		// Quieter behind pages full of text.
		snow.BeginAnimation(OpacityProperty, Ui.Ease(to == "home" ? 1 : 0.35, 400));
		dim.BeginAnimation(OpacityProperty, Ui.Ease(to == "home" ? 0 : 1, 400));
		Rail();
		page.Children.Clear();
		if (to == "home") Home();
		else if (to == "mods") Mods();
		else if (to == "accounts") AccountPage();
		else if (to == "look") LookPage();
		else if (to == "instance") InstancePage();
		else if (to == "news") NewsPage();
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
		Border pic = acc == null ? Avatar("+", 40) : acc.Offline ? Avatar(acc.Name, 40) : Ui.Picture("https://mc-heads.net/avatar/" + acc.Uuid + "/64", acc.Name, 40);
		var d = new StackPanel();
		d.Children.Add(Centred(pic));
		var t = Centred(Ui.Text(acc == null ? "Add" : acc.Name, 11, "#E6E6EA", true));
		t.MaxWidth = 64;
		t.Margin = new Thickness(0, 5, 0, 0);
		d.Children.Add(t);
		return Ui.Press(new Border { Width = 72, CornerRadius = new CornerRadius(18), Padding = new Thickness(0, 7, 0, 7), Child = d, ToolTip = acc == null ? "Add an offline name or sign in with Microsoft" : acc.Name + (acc.Offline ? ", offline account" : ", Microsoft account") }, where == "accounts" ? "#3A3A42" : "#000C0C0D", "#28FFFFFF", delegate { Go("accounts"); });
	}

	/// A small rounded fact below the headline.
	static Border Fact(string text) {
		return new Border { Height = 30, CornerRadius = new CornerRadius(15), Background = Ui.Paint("#B0101012"), Padding = new Thickness(13, 0, 13, 1), Margin = new Thickness(0, 0, 7, 0), Child = Centred(Ui.Text(text, 13, "#E6E6EA", true)) };
	}

	static T Centred<T>(T e) where T : FrameworkElement {
		e.HorizontalAlignment = HorizontalAlignment.Center;
		e.VerticalAlignment = VerticalAlignment.Center;
		return e;
	}

	/// A cover for every instance: its version in huge letters over its own mix of the two colours.
	Border InstanceCard(Instance it) {
		bool on = it == now;
		double k = (it.Game.Sum(c => c * 37) % 100) / 100.0;
		Color from = Look.Mix(Look.Now.VaporA, Look.Now.VaporB, k), to = Look.Mix(Look.Now.VaporB, Look.Now.VaporA, k);
		var g = new Grid { Clip = new RectangleGeometry(new Rect(0, 0, 204, 112), 18, 18) };
		g.Children.Add(new Border { Background = new LinearGradientBrush(Look.Mix(from, Colors.Black, on ? 0.12 : 0.5), Look.Mix(to, Colors.Black, on ? 0.45 : 0.78), new Point(0, 0), new Point(1, 1)) });
		var block = Tex.Get(Tex.Covers[it.Name.Sum(c => c) % Tex.Covers.Length]);
		if (block != null) {
			// A wall of one block from the game behind the colours.
			var wall = new ImageBrush(Tex.Big(Tex.Covers[it.Name.Sum(c => c) % Tex.Covers.Length])) { TileMode = TileMode.Tile, Viewport = new Rect(0, 0, 56, 56), ViewportUnits = BrushMappingMode.Absolute, Opacity = on ? 0.62 : 0.40 };
			RenderOptions.SetBitmapScalingMode(wall, BitmapScalingMode.NearestNeighbor);
			g.Children.Add(new Border { Background = wall });
			g.Children.Add(new Border { Background = new LinearGradientBrush(Color.FromArgb(20, 0, 0, 0), Color.FromArgb(225, 6, 4, 8), new Point(0, 0), new Point(0, 0.85)) });
		}
		var big = Ui.Title(it.Game, it.Game.Length > 5 ? 50 : 66);
		big.TextTrimming = TextTrimming.None;
		big.Opacity = on ? 0.30 : 0.16;
		big.HorizontalAlignment = HorizontalAlignment.Right;
		big.VerticalAlignment = VerticalAlignment.Top;
		big.Margin = new Thickness(0, it.Game.Length > 5 ? -4 : -12, -6, 0);
		big.IsHitTestVisible = false;
		g.Children.Add(big);
		var words = new StackPanel { VerticalAlignment = VerticalAlignment.Bottom, Margin = new Thickness(15, 0, 14, 12) };
		words.Children.Add(Ui.Text(it.Name, 15, "#FFFFFF", true));
		int n = it.Mods.Count(m => m.On);
		words.Children.Add(Ui.Text((it.Veyra ? it.Legit ? "Legit, " : "PvP, " : "Fabric, ") + n + (n == 1 ? " mod" : " mods"), 12.5, "#DEDEE4"));
		if (Prefs.Festive) g.Children.Add(Festive.Drift(204, it.Name.Sum(c => c)));
		g.Children.Add(words);
		var edge = new Border { CornerRadius = new CornerRadius(18), BorderThickness = new Thickness(on ? 2.5 : 1), BorderBrush = on ? Ui.Blaze() : Ui.Paint("#26FFFFFF"), IsHitTestVisible = false };
		g.Children.Add(edge);
		return Ui.Follow(Ui.Press(new Border { Width = 204, Height = 112, Margin = new Thickness(0, 8, 12, 8), CornerRadius = new CornerRadius(18), Child = g }, "#00222226", "#00222226", delegate {
			now = it;
			Go("home");
		}), 9);
	}

	Border PlayButton(TextBlock label) {
		const double Wide = 292, High = 70;
		var inner = Centred(new StackPanel { Orientation = Orientation.Horizontal });
		if (now != null) inner.Children.Add(new Shape { Data = Geometry.Parse(PlayIcon), Fill = Ui.Paint("#0C0C0D"), Width = 17, Height = 20, Stretch = Stretch.Uniform, Margin = new Thickness(0, 0, 14, 0), VerticalAlignment = VerticalAlignment.Center });
		inner.Children.Add(label);
		var face = new Grid { Width = Wide, Height = High, Clip = new RectangleGeometry(new Rect(0, 0, Wide, High), 22, 22) };
		face.Children.Add(new Border { Background = Ui.Blaze() });
		// A streak of light crosses it every few seconds.
		var sheen = new Border { Width = 90, HorizontalAlignment = HorizontalAlignment.Left, IsHitTestVisible = false, Background = new LinearGradientBrush(new GradientStopCollection { new GradientStop(Color.FromArgb(0, 255, 255, 255), 0), new GradientStop(Color.FromArgb(150, 255, 255, 255), 0.5), new GradientStop(Color.FromArgb(0, 255, 255, 255), 1) }, new Point(0, 0), new Point(1, 0)) };
		var slide = new TranslateTransform(-140, 0);
		sheen.RenderTransform = new TransformGroup { Children = { new SkewTransform(-18, 0), slide } };
		if (!Ui.Calm) {
			var run = new DoubleAnimationUsingKeyFrames { RepeatBehavior = RepeatBehavior.Forever, Duration = TimeSpan.FromSeconds(4.2) };
			run.KeyFrames.Add(new DiscreteDoubleKeyFrame(-140, KeyTime.FromTimeSpan(TimeSpan.Zero)));
			run.KeyFrames.Add(new EasingDoubleKeyFrame(Wide + 60, KeyTime.FromTimeSpan(TimeSpan.FromSeconds(0.95)), new CubicEase { EasingMode = EasingMode.EaseInOut }));
			slide.BeginAnimation(TranslateTransform.XProperty, run);
		}
		if (Prefs.Festive) face.Children.Add(Festive.Drift(Wide, 9));
		face.Children.Add(sheen);
		face.Children.Add(inner);
		// The action belongs inside the button: a handler added afterwards never hears a click the button has dealt with.
		var play = Ui.Press(new Border { Width = Wide, Height = High, CornerRadius = new CornerRadius(22), Child = face }, "#00F4F4F5", "#00F4F4F5", delegate {
			if (now == null) New();
			else Play(label);
		});
		play.MouseEnter += delegate { Crystal.Drive = 5; };
		play.MouseLeave += delegate { Crystal.Drive = busy ? 7 : 1; };
		play.Unloaded += delegate { if (!busy) Crystal.Drive = 1; };
		return Ui.Follow(play, 8);
	}

	void Home() {
		var g = new Grid();
		g.RowDefinitions.Add(new RowDefinition());
		g.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
		page.Children.Add(g);

		var gem = new Crystal(560) { HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, -70, -44, now == null ? -40 : -50), Cursor = Cursors.Hand };
		// Drag to turn it, click to hit it.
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
		giftNote = null;
		if (Prefs.Festive && now != null && Tex.Get(Tex.Chest) != null) {
			gem.Rattle = Gift.Waiting;
			giftNote = Ui.Text(Gift.Waiting ? "Open today's present" : "Next present in " + Gift.Until, 13, "#FFFFFF", true);
			var tag = Ui.Press(new Border { Height = 32, CornerRadius = new CornerRadius(16), Padding = new Thickness(14, 0, 14, 1), Child = Centred(giftNote), HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Bottom, Margin = new Thickness(0, 0, 462, 10) }, Gift.Waiting ? "#D0C2121F" : "#C0101012", Gift.Waiting ? "#E2303A" : "#2A2A2E", delegate { Touch(gem, new Point(gem.Width * 0.25, gem.Height * 0.8)); });
			Panel.SetZIndex(tag, 3);
			g.Children.Add(Ui.Rise(new Grid { Children = { tag } }, 500));
			Panel.SetZIndex((UIElement) tag.Parent, 3);
			((Grid) tag.Parent).Background = null;
		}
		g.Children.Add(Ui.Rise(new Grid { Children = { gem } }, 60, 40));

		var col = new StackPanel { Width = 560, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(6, 0, 0, 10) };
		string title = now == null ? "Ready to play?" : now.Name;
		double size = title.Length > 18 ? 52 : title.Length > 12 ? 70 : 88;
		var head = Ui.Title(title, size);
		head.TextWrapping = TextWrapping.Wrap;
		head.LineHeight = size * 1.02;
		head.MaxHeight = size * 2.1;
		head.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
		var top = new Grid { Children = { head } };
		head.HorizontalAlignment = HorizontalAlignment.Left;
		if (Prefs.Festive) {
			var splash = Festive.Splash();
			splash.Opacity = 0;
			top.Children.Add(splash);
			top.Loaded += delegate {
				splash.Margin = new Thickness(Math.Max(120, Math.Min(500, head.ActualWidth) - splash.ActualWidth * 0.5), -52, -200, 0);
				splash.BeginAnimation(OpacityProperty, Ui.Ease(1, 300, 500));
			};
		}
		col.Children.Add(Ui.Rise(top, 40, 34));
		if (now == null) {
			var sub = Ui.Text("Make your first instance to start playing.", 18, "#DEDEE4");
			sub.Margin = new Thickness(3, 14, 0, 0);
			col.Children.Add(Ui.Rise(sub, 110, 24));
		} else {
			int n = now.Mods.Count(m => m.On);
			var facts = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(2, 18, 0, 0) };
			facts.Children.Add(Fact("Version " + now.Game));
			if (now.Veyra) facts.Children.Add(Fact(now.Legit ? "Veyra Legit" : "Veyra PvP"));
			facts.Children.Add(Fact(n + (n == 1 ? " mod" : " mods")));
			facts.Children.Add(Fact(Math.Round(now.Memory / 1024.0, 1) + " GB memory"));
			col.Children.Add(Ui.Rise(facts, 110, 24));
		}

		TextBlock label = Ui.Text(now == null ? "Create instance" : "Play", 21, "#0C0C0D", true);
		label.VerticalAlignment = VerticalAlignment.Center;
		label.Margin = new Thickness(0, 0, 0, 2);
		var row = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 34, 0, 0) };
		var glow = new Border { CornerRadius = new CornerRadius(22), Background = new SolidColorBrush(Look.Now.Accent), Margin = new Thickness(8), Effect = new DropShadowEffect { BlurRadius = 46, ShadowDepth = 0, Opacity = 0.75, Color = Look.Now.Accent }, IsHitTestVisible = false };
		row.Children.Add(new Grid { Children = { glow, PlayButton(label) } });
		if (now != null) {
			var set = Ui.Button("Settings", false, delegate { Go("instance"); }, 70);
			set.Padding = new Thickness(26, 0, 26, 0);
			set.CornerRadius = new CornerRadius(22);
			set.Margin = new Thickness(12, 0, 0, 0);
			((TextBlock) set.Child).FontSize = 15.5;
			row.Children.Add(set);
		}
		col.Children.Add(Ui.Rise(row, 190, 24));
		// Fills up while the game gets ready.
		load = new Border { Height = 5, CornerRadius = new CornerRadius(2.5), Background = Ui.Blaze(), HorizontalAlignment = HorizontalAlignment.Left, Width = 0, Margin = new Thickness(4, 14, 0, 0), Opacity = 0 };
		if (now != null) col.Children.Add(load);
		if (fresh && now != null) {
			Border get = Ui.Button("Update to " + Update.Tag, true, delegate { Upgrade(); }, 38);
			get.Margin = new Thickness(0, 16, 0, 0);
			get.HorizontalAlignment = HorizontalAlignment.Left;
			col.Children.Add(Ui.Rise(get, 280));
		}
		var card = NewsCard();
		if (card != null) col.Children.Add(Ui.Rise(new Grid { Children = { card } }, 280, 24));
		g.Children.Add(col);
		if (now == null) return;

		// Every instance in reach along the bottom.
		var strip = new DockPanel();
		var plus = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
		plus.Children.Add(Centred(Ui.Line(PlusIcon, 30, "#FFFFFF")));
		var word = Centred(Ui.Text("New instance", 12.5, "#E6E6EA", true));
		word.Margin = new Thickness(0, 8, 0, 0);
		plus.Children.Add(word);
		var more = Ui.Press(new Border { Width = 112, Height = 112, Margin = new Thickness(0, 8, 12, 8), CornerRadius = new CornerRadius(18), BorderThickness = new Thickness(1), BorderBrush = Ui.Paint("#26FFFFFF"), Child = plus }, "#B0101012", "#2A2A2E", New);
		strip.Children.Add(Ui.Rise(new Grid { Children = { more } }, 200, 40));
		var list = new StackPanel { Orientation = Orientation.Horizontal };
		int k = 0, chosen = 0;
		foreach (Instance i in all) {
			if (i == now) chosen = k;
			list.Children.Add(Ui.Rise(new Grid { Children = { InstanceCard(i) } }, 240 + 55 * Math.Min(k++, 8), 40));
		}
		var scroll = new ScrollViewer { Content = list, VerticalScrollBarVisibility = ScrollBarVisibility.Disabled, HorizontalScrollBarVisibility = ScrollBarVisibility.Hidden };
		scroll.PreviewMouseWheel += delegate(object s, MouseWheelEventArgs e) {
			scroll.ScrollToHorizontalOffset(scroll.HorizontalOffset - e.Delta);
			e.Handled = true;
		};
		scroll.Loaded += delegate { scroll.ScrollToHorizontalOffset(Math.Max(0, chosen * 216 - 432)); };
		strip.Children.Add(scroll);
		Grid.SetRow(strip, 1);
		g.Children.Add(strip);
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
		c.Children.Add(Ui.Text(title, 15.5, "#FFFFFF", true));
		var t = Ui.Text(about, 13, "#A9A9B2");
		t.Margin = new Thickness(0, 2, 0, 10);
		c.Children.Add(t);
		c.Children.Add(below);
		return new Border { CornerRadius = new CornerRadius(18), Background = Ui.Paint("#E0131315"), Padding = new Thickness(20, 14, 20, 17), Margin = new Thickness(0, 0, 0, 9), Child = c };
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
		t.Children.Add(Ui.Text(title, 15.5, "#FFFFFF", true));
		t.Children.Add(Ui.Text(about, 13, "#A9A9B2"));
		d.Children.Add(t);
		return new Border { CornerRadius = new CornerRadius(18), Background = Ui.Paint("#E0131315"), Padding = new Thickness(20, 14, 18, 15), Margin = new Thickness(0, 0, 0, 9), Child = d };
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
			var swatch = new Border { Height = 84, CornerRadius = new CornerRadius(14), Background = new LinearGradientBrush(new GradientStopCollection { new GradientStop(l.VaporA, 0), new GradientStop(l.VaporB, 0.55), new GradientStop(l.Accent, 1) }, new Point(0, 1), new Point(1, 0)) };
			var name = Ui.Text(l.Name, 13, on ? "#0C0C0D" : "#D6D6DC", on);
			name.HorizontalAlignment = HorizontalAlignment.Center;
			name.Margin = new Thickness(0, 7, 0, 1);
			var c = new StackPanel();
			c.Children.Add(swatch);
			c.Children.Add(name);
			var tile = Ui.Press(new Border { CornerRadius = new CornerRadius(20), Padding = new Thickness(6), Child = c }, on ? "#F4F4F6" : "#131315", on ? "#F4F4F6" : "#222226", delegate {
				Look.Now = it;
				Prefs.Theme = it.Name;
				Prefs.Save();
				toast.Background = Ui.Paint("#1C1C1F");
				Go("look");
			});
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
		list.Children.Add(Ui.Rise(Choice("Christmas", "Snow, lights, a hat for the logo and carols instead of lofi", Prefs.Festive, on => {
			Prefs.Festive = on;
			Prefs.Save();
			snow.Visibility = on ? Visibility.Visible : Visibility.Collapsed;
			Sound.Tune();
			Rail();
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

	Border load;

	void Progress(double part) {
		if (load == null) return;
		load.BeginAnimation(OpacityProperty, Ui.Ease(part > 0 && part < 1 ? 1 : 0, 200));
		load.BeginAnimation(WidthProperty, Ui.Ease(Math.Max(0, Math.Min(1, part)) * 284, 300));
	}

	/// The game is on its way: everything goes dark, the mark strikes together and the window folds away.
	async Task Launch(string name) {
		var dark = new Border { CornerRadius = new CornerRadius(25), Background = new SolidColorBrush(Color.FromArgb(236, 8, 5, 14)), Opacity = 0 };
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
				if (code != 0) Say(text != "" ? text : "Minecraft closed with an error. See launch.log in the Veyra folder.", true);
				else Say(i.Name + " closed.");
			}));
		});
	}

	async void New() {
		page.Children.Clear();
		snow.BeginAnimation(OpacityProperty, Ui.Ease(0.35, 400));
		var col = new StackPanel { Width = 460, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
		col.Children.Add(Ui.Rise(Ui.Title("New instance", 44), 0));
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
		var pickScroll = new ScrollViewer { MaxHeight = 190, Content = list, VerticalScrollBarVisibility = ScrollBarVisibility.Hidden };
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
		var g = new Grid { MaxWidth = 1010 };
		g.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
		g.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
		g.RowDefinitions.Add(new RowDefinition());
		var head = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(2, 0, 0, 18) };
		head.Children.Add(Ui.Title(title, 44));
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
		var a = Ui.Text(about, 13, "#A9A9B2");
		a.Margin = new Thickness(0, 2, 0, 0);
		t.Children.Add(a);
		d.Children.Add(t);
		var slide = new TranslateTransform(0, 0);
		d.RenderTransform = slide;
		var b = new Border { CornerRadius = new CornerRadius(18), Background = Ui.Paint("#131315"), Padding = new Thickness(14, 13, 16, 13), Margin = new Thickness(0, 0, 0, 9), Child = d };
		b.MouseEnter += delegate { Ui.Tint(b, "#232327"); slide.BeginAnimation(TranslateTransform.XProperty, Ui.Ease(3, 160)); };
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
		var g = Listing("My mods", now.Name + ", Minecraft " + now.Game, bar, out list, out scroll);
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
				types.Children.Add(Ui.Press(new Border { Height = 32, CornerRadius = new CornerRadius(10), Padding = new Thickness(14, 0, 14, 0), Margin = new Thickness(0, 0, 6, 0), Child = label }, on ? "#F4F4F6" : "#C018181B", on ? "#FFFFFFFF" : "#26262A", async delegate {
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

	static Border Hover(Border b) {
		b.MouseEnter += delegate { Ui.Tint(b, "#232327"); };
		b.MouseLeave += delegate { Ui.Tint(b, "#131315"); };
		return b;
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
		var pic = Ui.Picture(h.Icon, h.Title, 72);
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
		about.Children.Add(Ui.Text("by " + h.Author, 12.5, "#A9A9B2"));
		var text = Ui.Text(h.About, 13, "#C8C8D0");
		text.TextWrapping = TextWrapping.Wrap;
		text.LineHeight = 18;
		text.MaxHeight = 36;
		text.Margin = new Thickness(0, 6, 0, 0);
		about.Children.Add(text);
		words.Children.Add(about);
		d.Children.Add(words);
		return Ui.Follow(Hover(new Border { Height = 158, CornerRadius = new CornerRadius(20), Background = Ui.Paint("#131315"), Padding = new Thickness(16, 15, 16, 14), Child = d }), 5);
	}

	// ---- accounts ----

	void AccountPage() {
		page.Children.Clear();
		var col = new StackPanel { Width = 760, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 8, 0, 0) };
		var head = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(2, 0, 0, 16) };
		head.Children.Add(Ui.Title("Accounts", 44));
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
		msCol.Children.Add(Ui.Text("Microsoft account", 15.5, "#FFFFFF", true));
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
		col.Children.Add(Ui.Rise(new Border { CornerRadius = new CornerRadius(18), Background = Ui.Paint("#131315"), Padding = new Thickness(20, 17, 20, 20), Margin = new Thickness(0, 10, 0, 0), Child = msCol }, 150));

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
		var offAbout = Ui.Text("No sign-in needed. Works for single player and offline servers.", 12.5, "#8C8C95");
		offAbout.Margin = new Thickness(0, 3, 0, 0);
		offCol.Children.Add(offAbout);
		offCol.Children.Add(offRow);
		col.Children.Add(Ui.Rise(new Border { CornerRadius = new CornerRadius(18), Background = Ui.Paint("#131315"), Padding = new Thickness(20, 17, 20, 20), Margin = new Thickness(0, 16, 0, 0), Child = offCol }, 120));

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
		w.UpdateLayout();
		var bmp = new RenderTargetBitmap((int) (w.ActualWidth * 2), (int) (w.ActualHeight * 2), 192, 192, PixelFormats.Pbgra32);
		bmp.Render(w);
		var png = new PngBitmapEncoder();
		png.Frames.Add(BitmapFrame.Create(bmp));
		using (Stream s = File.Create(file)) png.Save(s);
	}

	[STAThread]
	static int Main(string[] args) {
		if (Environment.GetEnvironmentVariable("VEYRA_SLOW") == null) {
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
			Store.Local = IOPath.Combine(dir, "local");
			Directory.CreateDirectory(Store.Root);
			var log = new StringWriter();
			var a = new Application();
			try {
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
				long early = used();
				for (int i = 0; i < 40; i++) {
					w.Go(i % 2 == 0 ? "look" : "home");
					await Task.Delay(120);
				}
				await Task.Delay(1200);
				long late = used();
				check("memory " + early + " MB, after 40 pages " + late + " MB", late - early < 80);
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
