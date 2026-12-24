using System;
using System.Collections.Generic;
using System.Linq;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Imaging;

/// Liquid glass. What lies behind is drawn very small a few times a second and blurred there, which costs next to nothing;
/// every pane shows its own piece of it, bent at the rim, with an edge of light that follows the mouse.
static class Frost {
	const int W = 136, H = 82;
	static readonly RenderTargetBitmap small = new RenderTargetBitmap(W, H, 96, 96, PixelFormats.Pbgra32);
	/// The islands are heavy to draw, so they are drawn once each time they have come to rest.
	static readonly RenderTargetBitmap still = new RenderTargetBitmap(W, H, 96, 96, PixelFormats.Pbgra32);
	static FrameworkElement stillOf;
	static double stillAt;
	static bool stillSkins;
	static readonly WriteableBitmap deep = new WriteableBitmap(W, H, 96, 96, PixelFormats.Bgr32, null), clear = new WriteableBitmap(W, H, 96, 96, PixelFormats.Bgr32, null);
	static readonly int[] a = new int[W * H], b = new int[W * H];
	static readonly List<Pane> Panes = new List<Pane>();
	/// How long all of it took so far, for the check.
	public static readonly System.Diagnostics.Stopwatch Watch = new System.Diagnostics.Stopwatch(), SkyTime = new System.Diagnostics.Stopwatch(), IsleTime = new System.Diagnostics.Stopwatch(), BlurTime = new System.Diagnostics.Stopwatch();
	public static int IsleTimes;
	public static int Times;
	static int turn;
	/// The rim of light, shared by every pane. It turns with the mouse.
	static readonly LinearGradientBrush rim = new LinearGradientBrush(new GradientStopCollection { new GradientStop(Color.FromArgb(225, 255, 255, 255), 0), new GradientStop(Color.FromArgb(70, 255, 255, 255), 0.28), new GradientStop(Color.FromArgb(22, 255, 255, 255), 0.55), new GradientStop(Color.FromArgb(150, 255, 255, 255), 1) }, new Point(0, 0), new Point(1, 1));
	static double angle = 0.9;

	public class Pane {
		public Border Body;
		public Border Light;
		public ImageBrush Fill, Bend;
	}

	static ImageBrush Piece(BitmapSource of) {
		var p = new ImageBrush(of) { ViewboxUnits = BrushMappingMode.RelativeToBoundingBox, Stretch = Stretch.Fill };
		RenderOptions.SetBitmapScalingMode(p, BitmapScalingMode.Linear);
		return p;
	}

	/// Only the edge of light, for things with a colour of their own.
	public static Border Edge(double radius, double thick = 1.4) {
		return new Border { CornerRadius = new CornerRadius(radius), BorderBrush = rim, BorderThickness = new Thickness(thick), IsHitTestVisible = false };
	}

	/// Turns a border into a pane of glass, with whatever it holds on top.
	public static T Glass<T>(T e, double radius) where T : Border {
		e.CornerRadius = new CornerRadius(radius);
		e.BorderThickness = new Thickness(0);
		var pane = new Pane { Body = e, Fill = Piece(deep), Bend = Piece(clear) };
		e.Background = pane.Fill;
		var held = e.Child;
		e.Child = null;
		Thickness p = e.Padding, over = new Thickness(-p.Left, -p.Top, -p.Right, -p.Bottom);
		double wide = Math.Min(9, radius * 0.45);
		var layers = new Grid();
		// Thick at the rim: there it shows more of the picture, brighter, like the edge of a lens.
		var bend = new Border { CornerRadius = e.CornerRadius, BorderBrush = pane.Bend, BorderThickness = new Thickness(wide), Opacity = 0.55, IsHitTestVisible = false };
		var gloss = new Border { CornerRadius = e.CornerRadius, IsHitTestVisible = false, Background = Gloss };
		pane.Light = new Border { CornerRadius = e.CornerRadius, IsHitTestVisible = false, Background = Brushes.White, Opacity = 0 };
		var all = new Grid { Margin = over, IsHitTestVisible = false, Children = { bend, gloss, pane.Light, Edge(radius) } };
		layers.Children.Add(all);
		if (held != null) layers.Children.Add(held);
		e.Child = layers;
		e.Loaded += delegate { if (!Panes.Contains(pane)) Panes.Add(pane); };
		e.Unloaded += delegate { Panes.Remove(pane); };
		return e;
	}

	/// Lights a pane up while the mouse is on it.
	public static void Hot(Border e, bool on) {
		Pane p = Panes.FirstOrDefault(x => x.Body == e);
		if (p != null) p.Light.BeginAnimation(UIElement.OpacityProperty, Ui.Ease(on ? 0.16 : 0, 180));
	}

	static readonly Brush Gloss = MakeGloss();

	static Brush MakeGloss() {
		var g = new LinearGradientBrush(new GradientStopCollection { new GradientStop(Color.FromArgb(46, 255, 255, 255), 0), new GradientStop(Color.FromArgb(10, 255, 255, 255), 0.42), new GradientStop(Color.FromArgb(0, 255, 255, 255), 0.7), new GradientStop(Color.FromArgb(16, 255, 255, 255), 1) }, new Point(0, 0), new Point(0, 1));
		g.Freeze();
		return g;
	}

	static void Blur(int[] from, int[] to, int w, int h, int r) {
		// One direction, and the picture is turned on its side; twice makes it whole.
		int n = r * 2 + 1;
		for (int y = 0; y < h; y++) {
			int R = 0, G = 0, B = 0, row = y * w;
			for (int i = -r; i <= r; i++) {
				int c = from[row + Math.Max(0, Math.Min(w - 1, i))];
				R += c >> 16 & 255;
				G += c >> 8 & 255;
				B += c & 255;
			}
			for (int x = 0; x < w; x++) {
				to[x * h + y] = R / n << 16 | G / n << 8 | B / n;
				int c = from[row + Math.Min(w - 1, x + r + 1)], d = from[row + Math.Max(0, x - r)];
				R += (c >> 16 & 255) - (d >> 16 & 255);
				G += (c >> 8 & 255) - (d >> 8 & 255);
				B += (c & 255) - (d & 255);
			}
		}
	}

	static void Look2(WriteableBitmap to, double keep, double colour, int r0, int g0, int b0) {
		for (int i = 0; i < a.Length; i++) {
			int c = a[i];
			double R = c >> 16 & 255, G = c >> 8 & 255, B = c & 255, grey = R * 0.3 + G * 0.59 + B * 0.11;
			int x = (int) Math.Max(0, Math.Min(255, (grey + (R - grey) * colour) * keep + r0)), y = (int) Math.Max(0, Math.Min(255, (grey + (G - grey) * colour) * keep + g0)), z = (int) Math.Max(0, Math.Min(255, (grey + (B - grey) * colour) * keep + b0));
			b[i] = x << 16 | y << 8 | z;
		}
		to.WritePixels(new Int32Rect(0, 0, W, H), b, W * 4, 0);
	}

	/// Called with every picture of the background.
	public static void Step(Sky sky, Isles front, Point eye) {
		if (Panes.Count == 0 || sky.ActualWidth < 1) return;
		if (turn++ % 6 == 0) {
			var all = new Rect(0, 0, W, H);
			bool isle = front != null && front.IsVisible && front.ActualWidth > 0;
			if (isle && front.Rests && (stillOf != front || Math.Abs(stillAt - front.At) > 0.01 || stillSkins != Tex.Ready)) {
				IsleTime.Start();
				var one = new DrawingVisual();
				using (var dc = one.RenderOpen()) dc.DrawRectangle(new VisualBrush(front) { Stretch = Stretch.Fill, ViewboxUnits = BrushMappingMode.Absolute, Viewbox = new Rect(0, 0, front.ActualWidth, front.ActualHeight) }, null, all);
				still.Clear();
				still.Render(one);
				stillOf = front;
				stillAt = front.At;
				stillSkins = Tex.Ready;
				IsleTime.Stop();
				IsleTimes++;
			}
			SkyTime.Start();
			var draw = new DrawingVisual();
			using (var dc = draw.RenderOpen()) {
				dc.PushTransform(new ScaleTransform(W / sky.ActualWidth, H / sky.ActualHeight));
				sky.Paint(dc);
				dc.Pop();
				if (isle && stillOf == front) dc.DrawImage(still, all);
			}
			small.Clear();
			small.Render(draw);
			small.CopyPixels(a, W * 4, 0);
			SkyTime.Stop();
			BlurTime.Start();
			for (int i = 0; i < 2; i++) {
				Blur(a, b, W, H, 3);
				Blur(b, a, H, W, 3);
			}
			Look2(deep, 0.40, 1.35, 13, 12, 22);
			Look2(clear, 0.95, 1.5, 34, 32, 40);
			BlurTime.Stop();
		}
		// The light sits where the mouse is, seen from the middle.
		double want = eye.X == 0 && eye.Y == 0 ? 0.9 : Math.Atan2(-eye.Y, -eye.X) + Math.PI;
		want = 0.785 + Math.Max(-1.2, Math.Min(1.2, eye.X * 0.9 - eye.Y * 0.5));
		angle += (want - angle) * 0.12;
		double cx = Math.Cos(angle) * 0.62, cy = Math.Sin(angle) * 0.62;
		rim.StartPoint = new Point(0.5 - cx, 0.5 - cy);
		rim.EndPoint = new Point(0.5 + cx, 0.5 + cy);
		foreach (Pane p in Panes) {
			if (!p.Body.IsVisible || p.Body.ActualWidth < 1) continue;
			Rect at;
			try {
				at = p.Body.TransformToVisual(sky).TransformBounds(new Rect(0, 0, p.Body.ActualWidth, p.Body.ActualHeight));
			} catch (InvalidOperationException) {
				continue;
			}
			double w = sky.ActualWidth, h = sky.ActualHeight;
			var box = new Rect(at.X / w, at.Y / h, at.Width / w, at.Height / h);
			if (Far(p.Fill.Viewbox, box)) {
				p.Fill.Viewbox = Inside(box);
				double gx = 46 / w, gy = 46 / h;
				p.Bend.Viewbox = Inside(new Rect(box.X - gx, box.Y - gy, box.Width + gx * 2, box.Height + gy * 2));
			}
		}
	}

	static bool Far(Rect x, Rect y) {
		return Math.Abs(x.X - y.X) + Math.Abs(x.Y - y.Y) + Math.Abs(x.Width - y.Width) + Math.Abs(x.Height - y.Height) > 0.0008;
	}

	static Rect Inside(Rect r) {
		double x = Math.Max(0, Math.Min(0.98, r.X)), y = Math.Max(0, Math.Min(0.98, r.Y));
		return new Rect(x, y, Math.Max(0.01, Math.Min(1, r.Right) - x), Math.Max(0.01, Math.Min(1, r.Bottom) - y));
	}

	[DllImport("dwmapi.dll")]
	static extern int DwmSetWindowAttribute(IntPtr window, int what, ref int value, int size);

	/// Round corners for the window itself, where Windows can do that.
	public static void Corners(Window w) {
		try {
			int round = 2;
			DwmSetWindowAttribute(new WindowInteropHelper(w).Handle, 33, ref round, 4);
		} catch (Exception) {
			// Older versions of Windows keep the plain corners.
		}
	}
}
