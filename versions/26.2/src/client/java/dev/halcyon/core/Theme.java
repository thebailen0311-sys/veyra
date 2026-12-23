package dev.halcyon.core;

import java.util.List;

/** Two accents drive everything. Switching crossfades over 250 ms. */
public final class Theme {
	public static final List<Theme> ALL = List.of(
		new Theme("Mono", 0xF4F4F6, 0x9C9CA6),
		new Theme("Graphite", 0x8E929C, 0xD9DBE1),
		new Theme("Ocean", 0x3F7DFF, 0x6FE3EA),
		new Theme("Mint", 0x45CF9E, 0xC9F2B4),
		new Theme("Ember", 0xF0573E, 0xFFBE5C),
		new Theme("Rose", 0xE8588A, 0xFFBACB),
		new Theme("Gold", 0xCB9436, 0xFFE3A3),
		new Theme("Ice", 0x86B8FF, 0xEEF6FF),
		new Theme("Sunset", 0xFF6B4A, 0xFFC2A0),
		new Theme("Forest", 0x4E9A5B, 0xD8E6A8),
		new Theme("Coffee", 0xA9805C, 0xF0DEC4),
		new Theme("Toxic", 0x9BFF1F, 0x1FFFB0),
		new Theme("Lava", 0xFF2D0A, 0xFFD21F),
		new Theme("Blood", 0x8E0B1E, 0xFF4A55),
		new Theme("Aurora", 0x14E39A, 0x2AA9FF),
		new Theme("Voltage", 0xFFE600, 0x19E3FF),
		new Theme("Matrix", 0x0FA84A, 0x9CFFB8),
		new Theme("Heatwave", 0xFF3D6E, 0xFF9A3D),
		new Theme("Glacier", 0x1B6FA8, 0xB8F2FF),
		new Theme("Copper", 0xC2552B, 0x4FC2A8),
		new Theme("Violet", 0x9A45FF, 0xC79BFF),
		new Theme("Custom", 0xF4F4F6, 0x9C9CA6)
	);

	public static Theme custom() {
		return ALL.getLast();
	}

	private static Theme current = ALL.get(0);
	private static Theme previous = current;
	private static long changed;

	public final String name;
	public int first;
	public int second;

	private Theme(String name, int first, int second) {
		this.name = name;
		this.first = 0xFF000000 | first;
		this.second = 0xFF000000 | second;
	}

	public static Theme current() {
		return current;
	}

	public static void select(String name) {
		for (Theme t : ALL) {
			if (t.name.equals(name) && t != current) {
				previous = current;
				current = t;
				changed = System.currentTimeMillis();
			}
		}
	}

	private static float fade() {
		return Math.min(1F, (System.currentTimeMillis() - changed) / 250F);
	}

	public static int primary() {
		if (previous == current) return current.first;
		float k = fade();
		if (k >= 1) previous = current;
		return mix(previous.first, current.first, k);
	}

	public static int secondary() {
		return previous == current ? current.second : mix(previous.second, current.second, fade());
	}

	/** Position 0..1 on the accent gradient. */
	public static int at(float t) {
		return mix(primary(), secondary(), Math.max(0, Math.min(1, t)));
	}

	/** Gradient that drifts back and forth over time; offset shifts the phase. */
	public static int flow(float offset) {
		double phase = System.currentTimeMillis() / 1800.0 + offset;
		return at((float) (0.5 + 0.5 * Math.sin(phase * Math.PI)));
	}

	public static int mix(int a, int b, float t) {
		if (t == 0 || a == b) return a;
		int out = 0;
		for (int shift = 0; shift < 32; shift += 8) {
			int x = a >>> shift & 255, y = b >>> shift & 255;
			out |= Math.round(x + (y - x) * t) << shift;
		}
		return out;
	}

	public static int alpha(int color, float alpha) {
		int a = Math.round((color >>> 24) * Math.max(0, Math.min(1, alpha)));
		return color & 0xFFFFFF | a << 24;
	}
}
