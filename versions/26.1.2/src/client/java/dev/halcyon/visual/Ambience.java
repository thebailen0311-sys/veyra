package dev.halcyon.visual;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.render.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributes;

/** Mood of the world: sky, fog, time, stars and what floats in the air. Only you see any of it. */
public final class Ambience {
	private static final long START = System.nanoTime();
	private static final double TAU = Math.PI * 2;

	private static Sky sky;
	private static Fog fog;
	private static Time time;
	private static Air air;

	private Ambience() {
	}

	public static void register() {
		Moods.register();
		WorldLook.register();
		Tones.register();
		sky = Modules.add(new Sky());
		fog = Modules.add(new Fog());
		time = Modules.add(new Time());
		air = Modules.add(new Air());
	}

	static void useSky(int style) {
		sky.style.index = style;
		sky.setEnabled(true);
	}

	private static double now() {
		return (System.nanoTime() - START) / 1.0E9;
	}

	static void render() {
		if (!air.enabled()) return;
		// Drifting specks alone are not worth a whole bloom.
		World3D.faint = true;
		air.render();
		World3D.faint = false;
	}

	/** Asked for every sky and fog value the game looks up; anything we do not touch passes through. */
	public static Object adjust(EnvironmentAttribute<?> attribute, Object value) {
		if (sky == null) return value;
		// Colours come as vectors here; ours are packed numbers.
		if (value instanceof org.joml.Vector3fc v) {
			int packed = net.minecraft.util.ARGB.colorFromFloat(1, v.x(), v.y(), v.z());
			int ours = (Integer) adjust(attribute, packed);
			return ours == packed ? value : new org.joml.Vector3f((ours >> 16 & 255) / 255F, (ours >> 8 & 255) / 255F, (ours & 255) / 255F);
		}
		if (value instanceof org.joml.Vector4fc v) {
			int packed = net.minecraft.util.ARGB.colorFromFloat(v.w(), v.x(), v.y(), v.z());
			int ours = (Integer) adjust(attribute, packed);
			return ours == packed ? value : new org.joml.Vector4f((ours >> 16 & 255) / 255F, (ours >> 8 & 255) / 255F, (ours & 255) / 255F, v.w());
		}
		if (value instanceof Integer color) {
			if (attribute == EnvironmentAttributes.SKY_COLOR) return sky.tint(color, false);
			if (attribute == EnvironmentAttributes.SKY_LIGHT_COLOR) return sky.daylight(color);
			if (attribute == EnvironmentAttributes.CLOUD_COLOR) return sky.tint(color, true);
			if (attribute == EnvironmentAttributes.FOG_COLOR) return fog.enabled() ? fog.tint(color) : sky.tint(color, true);
			return value;
		}
		if (value instanceof Float number) {
			if (attribute == EnvironmentAttributes.SKY_LIGHT_FACTOR) return sky.daylight(number);
			if (!fog.enabled()) return value;
			if (attribute == EnvironmentAttributes.FOG_START_DISTANCE) return Math.min(number, fog.start.f());
			if (attribute == EnvironmentAttributes.FOG_END_DISTANCE || attribute == EnvironmentAttributes.SKY_FOG_END_DISTANCE) return Math.min(number, Math.max(fog.start.f() + 4, fog.end.f()));
		}
		return value;
	}

	public static long dayTime(long real) {
		return time != null && time.enabled() ? time.ticks(real) : real;
	}

	private static final String[] COLOURS = {"Theme", "Violet night", "Dusk rose", "Deep ocean", "Emerald", "Crimson"};

	private static int colour(Setting.Choice choice, boolean second) {
		return switch (choice.get()) {
			case "Violet night" -> second ? 0xFF7B3FD6 : 0xFF3A1580;
			case "Dusk rose" -> second ? 0xFFFF9EB5 : 0xFF8E4BA8;
			case "Deep ocean" -> second ? 0xFF3FA9D6 : 0xFF0B2F6B;
			case "Emerald" -> second ? 0xFF59D6A0 : 0xFF0C4A40;
			case "Crimson" -> second ? 0xFFE0524F : 0xFF4A0B1C;
			default -> second ? Theme.mix(Theme.primary(), Theme.secondary(), 0.45F) : Theme.mix(Theme.primary(), 0xFF14052E, 0.35F);
		};
	}

	private static int blend(int from, int to, float amount) {
		return from & 0xFF000000 | Theme.mix(from, to, amount) & 0xFFFFFF;
	}

	public static boolean ownSky() {
		return sky != null && sky.enabled();
	}

	/** Called in place of the vanilla sky. */
	public static boolean drawSky() {
		if (!ownSky()) return false;
		sky.draw();
		return true;
	}

	static final class Sky extends Module {
		private final Setting.Choice style = choice("Sky", "", 0, "Nebula", "Galaxy", "Aurora", "Sunset", "Moonrise", "Black hole");
		private final Setting.Toggle own = toggle("Its own colours", "The palette made for this sky", true);
		private final Setting.Tint tint = when(tint("Colours", "", 1), () -> !own.on);
		private final Setting.Range brightness = range("Brightness", "", 100, 30, 160, 5, "%");
		private final Setting.Range stars = range("Stars", "", 80, 0, 150, 5, "%");
		private final Setting.Range turn = range("Turn", "", 0, 0, 360, 5, "°");
		private final Setting.Range motion = range("Movement", "", 1, 0, 5, 0.25, "×");
		private final Setting.Toggle relight = toggle("Light the world to match", "Terrain takes the mood of the sky", true);
		private final Setting.Choice detail = choice("Detail", "Auto lowers it when frames get tight", 0, "Auto", "Full", "Half", "Quarter");
		private static final int[][] PALETTE = {{0xFF3F6C9C, 0xFFC08A66}, {0xFF5C7FD0, 0xFFD98A5A}, {0xFF2FD08A, 0xFF3F8FC8}, {0xFF7D6478, 0xFFFFA15E}, {0xFF4A5A70, 0xFFE4DCCB}, {0xFFB0401C, 0xFFFFB05A}};

		Sky() {
			super("Custom Sky", "Nebulae, galaxies, aurora, sunset, moonrise or a black hole", Category.AMBIENCE, true);
			bold();
		}

		private int first() {
			return own.on ? PALETTE[style.index][0] : tint.a();
		}

		private int second() {
			return own.on ? PALETTE[style.index][1] : tint.b();
		}

		private int hazeNow, lightNow;
		private float factorNow = -1;
		private long lastDraw;

		void draw() {
			long at = System.nanoTime();
			float step = factorNow < 0 ? 1 : 1 - (float) Math.exp(-(at - lastDraw) / 1.0E9 * 2.6);
			lastDraw = at;
			if (factorNow < 0) hazeNow = lightNow = 0xFF000000;
			hazeNow = glide(hazeNow, horizon(), step);
			lightNow = glide(lightNow, style.index == 3 ? Theme.mix(0xFFFFD0A0, second(), 0.35F) : Theme.mix(0xFFB8C8E0, first(), 0.30F), step);
			factorNow = factorNow < 0 ? LIGHT[style.index] : factorNow + (LIGHT[style.index] - factorNow) * step;
			dev.halcyon.render.Post.sky(dev.halcyon.render.Post.Sky.values()[style.index], first(), second(), brightness.f() / 100, stars.f() / 100, (float) Math.toRadians(turn.get()), motion.f(), detail.index == 0 ? 3 + dev.halcyon.misc.Speed.less() : 1 << detail.index - 1, tint(0xFFFFFFFF, true));
		}

		/** Fog and clouds take the colour the sky has at the horizon, so far terrain melts into it. */
		int tint(int color, boolean second) {
			if (!enabled() || factorNow < 0) return color;
			return blend(color, second ? hazeNow : Theme.mix(hazeNow, first(), 0.3F), 0.94F);
		}

		private int horizon() {
			return switch (style.index) {
				case 0 -> Theme.mix(0xFF07080E, first(), 0.09F);
				case 1 -> Theme.mix(0xFF080A12, first(), 0.10F);
				case 2 -> Theme.mix(0xFF0E1A24, first(), 0.10F);
				case 3 -> Theme.mix(0xFFE08A5C, second(), 0.45F);
				case 4 -> Theme.mix(0xFF120A0E, first(), 0.26F);
				default -> Theme.mix(0xFF08080C, first(), 0.12F);
			};
		}

		/** Moves each channel by at least one step, so slow changes still arrive. */
		private static int glide(int from, int to, float k) {
			int out = 0xFF000000;
			for (int shift = 0; shift < 24; shift += 8) {
				int a = from >> shift & 255, b = to >> shift & 255, d = Math.round((b - a) * k);
				if (d == 0) d = Integer.signum(b - a);
				out |= a + d << shift;
			}
			return out;
		}

		/** Colour and strength of daylight under this sky. */
		private static final float[] LIGHT = {0.58F, 0.52F, 0.58F, 0.90F, 0.62F, 0.48F};

		int daylight(int color) {
			return enabled() && relight.on && factorNow >= 0 ? blend(color, lightNow, 0.8F) : color;
		}

		float daylight(float factor) {
			return enabled() && relight.on && factorNow >= 0 ? Math.min(factor, factorNow) : factor;
		}
	}

	static final class Fog extends Module {
		private final Setting.Choice colour = choice("Colour", "", 0, COLOURS);
		private final Setting.Range start = range("Start", "", 12, 0, 96, 2, " m");
		private final Setting.Range end = range("End", "", 90, 16, 256, 2, " m");

		Fog() {
			super("Fog", "Coloured haze at the distance you like", Category.AMBIENCE, false);
			bold();
		}

		int tint(int color) {
			return blend(color, colour(colour, true), 0.92F);
		}
	}

	static final class Time extends Module {
		private final Setting.Range hour = range("Hour", "", 19, 0, 23.5, 0.5, ":00");
		private final Setting.Toggle flow = toggle("Let it pass", "A full day in two minutes", false);

		Time() {
			super("Time of Day", "Your own clock, only on your screen", Category.AMBIENCE, false);
		}

		long ticks(long real) {
			double h = hour.get() + (flow.on ? now() / 5 : 0);
			// Minecraft's day starts at six in the morning.
			return real - Math.floorMod(real, 24000L) + (long) (((h + 18) % 24) * 1000);
		}
	}

	static final class Air extends Module {
		private final Setting.Choice style = choice("Style", "", 0, "Crystals", "Fireflies", "Embers", "Petals", "Snow");
		private final Setting.Range amount = range("Amount", "", 40, 6, 160, 2, "");
		private final Setting.Range size = range("Size", "", 1, 0.5, 2, 0.1, "×");

		private final Setting.Tint tint = tint("Colour", "", 2);

		Air() {
			super("Air Particles", "Petals, snow, embers, fireflies or crystals around you", Category.AMBIENCE, true);
			bold();
		}

		void render() {
			// Positions come from a formula and wrap around the camera, so nothing is stored or updated.
			double t = now(), span = 24;
			boolean snow = style.is("Snow"), petals = style.is("Petals") || snow;
			for (int i = 0; i < amount.i() * (4 - dev.halcyon.misc.Speed.less()) / 4; i++) {
				double sx = frac(i * 0.7548776662) * span, sy = frac(i * 0.5698402910) * span * 0.6, sz = frac(i * 0.3819660113) * span, own = frac(i * 0.61);
				double x = wrap(sx + Math.sin(t * 0.3 + i) * (petals ? 1.6 : 0.8), World3D.eyeX(), span);
				double y = wrap(sy + t * (petals ? -0.45 - own * 0.3 : 0.1 + 0.1 * own), World3D.eyeY(), span * 0.6);
				double z = wrap(sz + Math.cos(t * 0.26 + i * 2) * (petals ? 1.6 : 0.8), World3D.eyeZ(), span);
				double dx = x - World3D.eyeX(), dy = y - World3D.eyeY(), dz = z - World3D.eyeZ(), far = Math.sqrt(dx * dx + dy * dy + dz * dz);
				float fade = (float) (Mth.clamp((far - 2.5) / 2.5, 0, 1) * Mth.clamp((span * 0.5 - far) / 3, 0, 1));
				if (fade < 0.03F) continue;
				int c = tint.at((float) frac(i * 0.23));
				double s = size.get() * (0.085 + 0.07 * own);
				switch (style.get()) {
					case "Fireflies" -> {
						float blink = (float) Math.pow(0.5 + 0.5 * Math.sin(t * (1.2 + own) + i * 3), 3);
						World3D.orb(x, y, z, s * 2.2, Theme.alpha(c, fade * (0.15F + blink)));
						if (blink > 0.3F && far < 9) World3D.light(x, y, z, 3, c, 0.9 * blink * fade);
					}
					case "Snow" -> World3D.orb(x, y, z, s * 0.55, Theme.alpha(0xFFF4F8FF, 0.9F * fade));
					case "Embers" -> World3D.orb(x, y, z, s * 0.5, Theme.alpha(Theme.mix(0xFFFF6A22, 0xFFFFC46A, (float) (0.5 + 0.5 * Math.sin(t * 5 + i * 2))), fade));
					case "Petals" -> World3D.petal(x, y, z, s * 0.42, t * (0.9 + own) + i, Math.sin(t * 1.4 + i) * 0.9, Theme.alpha(Theme.mix(c, 0xFFFFFFFF, 0.35F), fade));
					default -> {
						World3D.orb(x, y, z, s * 2.4, Theme.alpha(c, 0.22F * fade));
						World3D.wire(x, y, z, s, t * 0.7 + i, t * 0.4 + i * 2, Theme.alpha(c, 0.7F * fade));
					}
				}
			}
		}

		private static double frac(double v) {
			return v - Math.floor(v);
		}

		private static double wrap(double v, double center, double span) {
			return center - span / 2 + frac((v - center) / span + 0.5) * span;
		}
	}
}
