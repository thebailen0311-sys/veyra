using System;
using System.Diagnostics;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;

/// The background: a slow flight over a small world of blocks at night, drawn pixel by pixel in the colours of the look.
/// Every column of the picture walks from block to block until it is full; what is left over is sky.
class World {
	const int W = 400, H = 248, N = 256;
	const float Sea = 15, Cloud = 74, Far = 170;
	public readonly WriteableBitmap Picture = new WriteableBitmap(W, H, 96, 96, PixelFormats.Bgr32, null);
	/// -1 to 1 across the window: the view leans a little toward the mouse.
	public Point Eye;
	readonly int[] pixels = new int[W * H];
	readonly Stopwatch clock = Stopwatch.StartNew();
	static readonly byte[] High = new byte[N * N], Kind = new byte[N * N], Grain8 = new byte[4096];
	static readonly bool[] Clouds = new bool[64 * 64];
	static readonly float[] Lattice = new float[4096];
	const byte Ground = 0, Tree = 1, Wall = 2, Roof = 3, Ice = 4;
	Color a = Look.Now.VaporA, b = Look.Now.VaporB;
	float tall = 40, eyeX, eyeY;
	static readonly int[] StarX = new int[90], StarY = new int[90];

	static World() {
		var r = new Random(77);
		for (int i = 0; i < Lattice.Length; i++) Lattice[i] = (float) r.NextDouble();
		for (int i = 0; i < Grain8.Length; i++) Grain8[i] = (byte) r.Next(256);
		for (int i = 0; i < StarX.Length; i++) {
			StarX[i] = r.Next(W * 2);
			StarY[i] = r.Next(H / 2);
		}
		for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) {
			float h = 25 * Hills(x, z, 5, 0) + 13 * Hills(x, z, 11, 900) + 4 * Hills(x, z, 30, 1900) - 2;
			int at = z * N + x;
			High[at] = (byte) Math.Max(Sea, h);
			if (h <= Sea) Kind[at] = Ice;
		}
		for (int i = 0; i < 34; i++) {
			int x = r.Next(N), z = r.Next(N), y = High[z * N + x];
			if (Kind[z * N + x] == Ice) continue;
			for (int dz = -1; dz < 8; dz++) for (int dx = -1; dx < 9; dx++) {
				int at = At(x + dx, z + dz);
				bool yard = dz < 0 || dx < 0 || dz > 6 || dx > 7;
				Kind[at] = yard ? Ground : dx == 0 || dx == 7 || dz == 0 || dz == 6 ? Wall : Roof;
				High[at] = (byte) (yard ? y : y + 4 + Math.Min(dz, 6 - dz));
			}
			// A chimney.
			High[At(x + 6, z + 4)] += 3;
		}
		for (int i = 0; i < 2600; i++) {
			int x = r.Next(N), z = r.Next(N), y = High[z * N + x], big = r.Next(3);
			if (Hills(x, z, 9, 2500) < 0.42F) continue;
			bool free = true;
			for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) free &= Kind[At(x + dx, z + dz)] == Ground;
			if (!free) continue;
			for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
				int d = Math.Abs(dx) + Math.Abs(dz);
				if (d > 3) continue;
				Kind[At(x + dx, z + dz)] = Tree;
				High[At(x + dx, z + dz)] = (byte) (y + (d == 0 ? 8 : d == 1 ? 6 : d == 2 ? 4 : 2) + big);
			}
		}
		for (int z = 0; z < 64; z++) for (int x = 0; x < 64; x++) Clouds[z * 64 + x] = Hills(x * 4, z * 4, 16, 3000) * 0.7F + Hills(x * 4, z * 4, 32, 3600) * 0.3F > 0.60F;
	}

	static int At(int x, int z) {
		return (z & N - 1) * N + (x & N - 1);
	}

	/// Smooth random hills, 0 to 1, that repeat with the world.
	static float Hills(float x, float y, int period, int seed) {
		x = x * period / N;
		y = y * period / N;
		int xi = (int) Math.Floor(x), yi = (int) Math.Floor(y);
		float u = x - xi, v = y - yi;
		u = u * u * (3 - 2 * u);
		v = v * v * (3 - 2 * v);
		Func<int, int, float> g = (p, q) => Lattice[(seed + ((q % period + period) % period) * 61 + (p % period + period) % period) & 4095];
		float top = g(xi, yi) + (g(xi + 1, yi) - g(xi, yi)) * u, low = g(xi, yi + 1) + (g(xi + 1, yi + 1) - g(xi, yi + 1)) * u;
		return top + (low - top) * v;
	}

	static float Wave(float x, int seed) {
		int i = (int) Math.Floor(x);
		float u = x - i;
		u = u * u * (3 - 2 * u);
		float p = Lattice[(i + seed) & 4095], q = Lattice[(i + 1 + seed) & 4095];
		return p + (q - p) * u;
	}

	static Color Step(Color from, Color to) {
		Func<byte, byte, byte> k = (x, y) => (byte) (Math.Abs(y - x) < 2 ? y : x + (y - x) * 0.09 + Math.Sign(y - x));
		return Color.FromRgb(k(from.R, to.R), k(from.G, to.G), k(from.B, to.B));
	}

	static int Pack(float r, float g, float l) {
		int x = r > 255 ? 255 : (int) r, y = g > 255 ? 255 : (int) g, z = l > 255 ? 255 : (int) l;
		return x << 16 | y << 8 | z;
	}

	public void Draw() {
		// A new look flows in over about a second.
		a = Step(a, Look.Now.VaporA);
		b = Step(b, Look.Now.VaporB);
		double sec = clock.Elapsed.TotalSeconds + 60;
		float t = (float) (sec % 100000), pace = Ui.Calm ? 0.5F : 2.6F;
		eyeX += ((float) Eye.X - eyeX) * 0.06F;
		eyeY += ((float) Eye.Y - eyeY) * 0.06F;
		float camZ = (float) (sec * pace % N), camX = 128 + (float) Math.Sin(sec * 0.021) * 46, yaw = (float) Math.Sin(sec * 0.037) * 0.22F + eyeX * 0.09F;
		float sin = (float) Math.Sin(yaw), cos = (float) Math.Cos(yaw), top = 0;
		for (int dz = 0; dz < 64; dz += 4) for (int dx = -12; dx <= 12; dx += 4) top = Math.Max(top, High[At((int) (camX + sin * dz) + dx, (int) camZ + dz)]);
		tall += (top + 9 - tall) * 0.018F;
		float cam = tall, hor = H * 0.47F + eyeY * 7, lens = W * 0.68F;

		Color night = Look.Mix(Look.Now.Tint, Colors.Black, 0.90), glow = Look.Mix(night, Look.Mix(a, b, 0.5), 0.46), zenith = Look.Mix(night, b, 0.13);
		float fr = glow.R, fg = glow.G, fb = glow.B;
		bool snow = Prefs.Festive;
		// Moonlit colours; the look tints all of them.
		Color ice = Look.Mix(Color.FromRgb(58, 88, 128), a, 0.22), white = Look.Mix(Color.FromRgb(168, 182, 214), b, 0.16), grass = Look.Mix(Color.FromRgb(66, 104, 62), a, 0.14), cover = snow ? white : grass;
		Color dirt = Look.Mix(Color.FromRgb(74, 54, 42), b, 0.10), stone = Look.Mix(Color.FromRgb(66, 68, 78), b, 0.12), spruce = Look.Mix(Color.FromRgb(26, 58, 46), a, 0.06), plank = Color.FromRgb(92, 64, 40), roof = Color.FromRgb(66, 42, 32);

		float moonAt = W * 0.5F + lens * (float) Math.Tan(Math.Max(-1.2, Math.Min(1.2, -0.36 - yaw))), moonY = H * 0.125F + eyeY * 5;
		for (int i = 0; i < W; i++) {
			float side = (i - W * 0.5F) / lens, dx = sin + cos * side, dz = cos - sin * side;
			int cx = (int) Math.Floor(camX), cz = (int) Math.Floor(camZ), sx = dx < 0 ? -1 : 1, sz = dz < 0 ? -1 : 1;
			float perX = Math.Abs(dx) < 1E-5F ? 1E9F : Math.Abs(1 / dx), perZ = Math.Abs(dz) < 1E-5F ? 1E9F : Math.Abs(1 / dz);
			float toX = (dx < 0 ? camX - cx : cx + 1 - camX) * perX, toZ = (dz < 0 ? camZ - cz : cz + 1 - camZ) * perZ, from = 0;
			bool acrossX = false;
			int low = H;
			while (from < Far && low > 0) {
				float to = Math.Min(toX, toZ);
				int at = At(cx, cz);
				float h = High[at];
				if (to > 1.2F) {
					float near = Math.Max(from, 1.2F), yf = hor + (cam - h) * lens / near, yb = hor + (cam - h) * lens / to;
					byte kind = Kind[at];
					float fog = near / Far;
					fog = fog * fog * (1.55F - 0.55F * fog);
					if (fog > 1) fog = 1;
					float clear = 1 - fog;
					int f0 = Math.Max(0, (int) Math.Ceiling(yf));
					if (f0 < low) {
						// The side that looks at us.
						float along = acrossX ? camZ + dz * near : camX + dx * near, u = along - (float) Math.Floor(along), shade = acrossX ? 0.66F : 0.86F;
						for (int y = low - 1; y >= f0; y--) {
							float deep = h - (cam - (y - hor) * near / lens);
							int v = (int) (deep * 4), g = Grain8[(at * 7 + v * 31 + (int) (u * 4) * 131) & 4095];
							float k = shade * (0.86F + g / 910F);
							Color c = kind == Tree ? deep < 0.45F && snow ? white : spruce : kind == Wall ? plank : kind == Roof ? deep < 0.4F && snow ? white : roof : kind == Ice ? ice : deep < 0.4F ? cover : deep < 3 ? dirt : stone;
							float r = c.R * k, e = c.G * k, l = c.B * k, seen = clear;
							if (kind == Wall) {
								int foot = v / 4;
								// Someone is home: warm light in every second block of the wall.
								if (foot == 2 + (int) h % 1 && ((acrossX ? cz : cx) & 1) == 0 && u > 0.12F && u < 0.88F) {
									r = 255;
									e = 186;
									l = 84;
									seen = Math.Min(1, clear + 0.35F);
								} else if (deep < 0.35F && snow) {
									r = white.R * shade;
									e = white.G * shade;
									l = white.B * shade;
								}
							}
							pixels[y * W + i] = Pack(fr + (r - fr) * seen, fg + (e - fg) * seen, fb + (l - fb) * seen);
						}
						low = f0;
					}
					int t0 = Math.Max(0, (int) Math.Ceiling(yb));
					if (cam > h && t0 < low) {
						Color c = kind == Ice ? ice : kind == Tree ? snow ? white : Look.Mix(spruce, Colors.White, 0.10) : kind == Wall || kind == Roof ? snow ? white : roof : cover;
						for (int y = low - 1; y >= t0; y--) {
							float d = (cam - h) * lens / Math.Max(0.5F, y - hor), wx = camX + dx * d, wz = camZ + dz * d;
							int g = Grain8[((int) (wx * 4) * 57 + (int) (wz * 4) * 113) & 4095];
							float k = 0.90F + g / 1700F;
							float r = c.R * k, e = c.G * k, l = c.B * k;
							if (kind == Ice) {
								// The sky lies in the ice.
								float s = 0.35F + 0.35F * Wave(wx * 0.22F + wz * 0.09F, 300);
								r += (a.R - r) * s * 0.5F;
								e += (a.G - e) * s * 0.5F;
								l += (a.B - l) * s * 0.5F;
							}
							pixels[y * W + i] = Pack(fr + (r - fr) * clear, fg + (e - fg) * clear, fb + (l - fb) * clear);
						}
						low = t0;
					}
				}
				from = to;
				acrossX = toX < toZ;
				if (acrossX) {
					toX += perX;
					cx += sx;
				} else {
					toZ += perZ;
					cz += sz;
				}
			}
			if (low <= 0) continue;

			// Sky: two curtains of light, the moon and flat square clouds.
			float ang = yaw + side * 0.9F;
			float c1 = H * 0.27F + 15 * (float) Math.Sin(ang * 4.2F + t * 0.10F) + 9 * Wave(ang * 9 + t * 0.12F, 10), c2 = H * 0.17F + 13 * (float) Math.Sin(ang * 3.1F - t * 0.08F + 2) + 8 * Wave(ang * 8 - t * 0.10F, 80);
			float s1 = (0.25F + 0.95F * Wave(ang * 5 + t * 0.09F, 150)) * (0.62F + 0.38F * Wave(ang * 46 + t * 0.5F, 700)), s2 = 0.85F * Wave(ang * 4 - t * 0.07F, 420) * (0.62F + 0.38F * Wave(ang * 38 - t * 0.4F, 1200));
			for (int y = 0; y < low; y++) {
				float k = Math.Max(0, Math.Min(1, y / hor));
				k = k * k * k;
				float r = zenith.R + (fr - zenith.R) * k, g = zenith.G + (fg - zenith.G) * k, l = zenith.B + (fb - zenith.B) * k;
				float d1 = c1 - y, d2 = c2 - y, p = s1 * (d1 > 0 ? 1 / (1 + d1 * d1 * 0.0011F + d1 * 0.022F) : Math.Max(0, 1 + d1 * 0.16F)), q = s2 * (d2 > 0 ? 1 / (1 + d2 * d2 * 0.0016F + d2 * 0.025F) : Math.Max(0, 1 + d2 * 0.18F));
				r += a.R * p * 0.72F + b.R * q * 0.80F;
				g += a.G * p * 0.72F + b.G * q * 0.80F;
				l += a.B * p * 0.72F + b.B * q * 0.80F;
				float mx = i - moonAt, my = y - moonY, far = mx * mx + my * my;
				float halo = 60 / (1 + far * 0.012F);
				r += halo;
				g += halo;
				l += halo * 1.08F;
				if (Math.Abs(mx) < 9 && Math.Abs(my) < 9) {
					float m = 0.90F + Grain8[((int) (mx + 9) / 3 * 5 + (int) (my + 9) / 3 * 23) & 4095] / 2500F;
					r = 248 * m;
					g = 246 * m;
					l = 255 * m;
				}
				float up = hor - y;
				if (up > 3) {
					float d = (Cloud - cam) * lens / up;
					if (d < 420) {
						int px = (int) Math.Floor((camX + dx * d + t * 1.2F) / 11), pz = (int) Math.Floor((camZ + dz * d) / 11);
						if (Clouds[(pz & 63) * 64 + (px & 63)]) {
							float w = 0.30F * (1 - d / 420);
							r += (white.R - r) * w;
							g += (white.G - g) * w;
							l += (white.B - l) * w;
						}
					}
				}
				pixels[y * W + i] = Pack(r, g, l);
			}
			columns[i] = low;
		}
		for (int i = 0; i < StarX.Length; i++) {
			int x = (int) (StarX[i] - yaw * lens * 0.9F) % (W * 2);
			if (x < 0) x += W * 2;
			if (x >= W || StarY[i] >= columns[x] - 4) continue;
			float k = 0.35F + 0.65F * Wave(t * 1.7F + i * 13, 40);
			int at = StarY[i] * W + x, p = pixels[at];
			pixels[at] = Pack((p >> 16) + 170 * k, (p >> 8 & 255) + 170 * k, (p & 255) + 185 * k);
		}
		Picture.WritePixels(new Int32Rect(0, 0, W, H), pixels, W * 4, 0);
	}

	readonly int[] columns = new int[W];

	/// Fine noise over the top; dark gradients show steps without it.
	public static Brush Grain() {
		var r = new Random(7);
		var dots = new int[128 * 128];
		for (int i = 0; i < dots.Length; i++) {
			int k = r.Next(0, 9);
			dots[i] = r.Next(2) == 0 ? k << 24 : k << 24 | k << 16 | k << 8 | k;
		}
		var bmp = new WriteableBitmap(128, 128, 96, 96, PixelFormats.Pbgra32, null);
		bmp.WritePixels(new Int32Rect(0, 0, 128, 128), dots, 512, 0);
		return new ImageBrush(bmp) { TileMode = TileMode.Tile, Viewport = new Rect(0, 0, 128, 128), ViewportUnits = BrushMappingMode.Absolute };
	}
}
