package dev.halcyon.cosmetic;

import com.mojang.blaze3d.platform.NativeImage;
import dev.halcyon.Halcyon;
import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.Toasts;
import dev.halcyon.render.World3D;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.Vec3;

/** Halo, aura and cape. You see them, and others with Glasune where a server links you. */
public final class Glows {
	private static final Minecraft mc = Minecraft.getInstance();

	private Glows() {
	}

	static void register() {
		Outfit.MINE.halo = Modules.add(new Halo());
		Outfit.MINE.aura = Modules.add(new Aura());
		Outfit.MINE.cape = Modules.add(new Cape());
	}

	private static double time() {
		return System.nanoTime() / 1.0E9 % 100000;
	}

	private static boolean outside() {
		return !mc.options.getCameraType().isFirstPerson();
	}

	public static void render(float partial) {
		Splatter.render(partial);
		for (var p : mc.level.players()) {
			if (p.isInvisible() || p.isSpectator() || mc.player.distanceToSqr(p) > 48 * 48) continue;
			Outfit o = Outfit.of(p);
			if (o == null) continue;
			boolean seen = p != mc.player || outside();
			if (o.wears(o.halo) && seen) o.halo.render(partial, p);
			if (o.wears(o.aura) && (seen || o.aura.first.on)) o.aura.render(partial, p);
		}
	}

	static final class Halo extends Module {
		private final Setting.Choice style = choice("Style", "", 0, "Ring", "Twin rings", "Shards", "Sun");
		private final Setting.Tint tint = tint("Colour", "", 0);
		private final Setting.Range size = range("Size", "", 1, 0.6, 1.8, 0.05, "×");
		private final Setting.Range height = range("Height", "", 0.42, 0.25, 0.9, 0.01, " m");
		private final Setting.Range spin = range("Turning", "", 1, 0, 4, 0.1, "×");
		private final Setting.Range tilt = range("Tilt", "", 12, 0, 45, 1, "°");

		Halo() {
			super("Halo", "A ring of light over your head", Category.COSMETICS, false);
		}

		void render(float partial, net.minecraft.world.entity.player.Player p) {
			float yaw = Mth.rotLerp(partial, p.yHeadRotO, p.yHeadRot), pitch = Mth.lerp(partial, p.xRotO, p.getXRot());
			double t = time(), r = 0.27 * size.get(), bob = Math.sin(t * 1.7) * 0.015;
			// Sits on the head and leans with it, a little less than the head itself.
			Vec3 up = Vec3.directionFromRotation(pitch * 0.6F - 90 + tilt.f(), yaw), side = Vec3.directionFromRotation(0, yaw + 90), front = side.cross(up);
			Vec3 c = p.getEyePosition(partial).add(up.scale(height.get() + bob));
			switch (style.index) {
				case 0 -> ring(c, side, front, r, 0.034, t * spin.get());
				case 1 -> {
					Vec3 lean = up.scale(Math.sin(0.5)), a = side.scale(Math.cos(0.5)).add(lean), b = side.scale(Math.cos(0.5)).subtract(lean);
					ring(c, a, front, r * 1.1, 0.020, t * spin.get());
					ring(c, b, front, r * 1.1, 0.020, -t * spin.get());
				}
				case 2 -> {
					int n = 8;
					for (int i = 0; i < n; i++) {
						double a = Math.PI * 2 * i / n + t * 0.8 * spin.get();
						Vec3 at = c.add(side.scale(Math.cos(a) * r * 1.15)).add(front.scale(Math.sin(a) * r * 1.15));
						int col = tint.at(0.5F + 0.5F * (float) Math.sin(a));
						World3D.crystal(at.x, at.y + Math.sin(t * 2 + i) * 0.015, at.z, 0.045 * size.get(), a * 2, 0.3, col);
						World3D.orb(at.x, at.y, at.z, 0.07 * size.get(), Theme.alpha(col, 0.35F));
					}
				}
				default -> {
					ring(c, side, front, r * 0.85, 0.026, t * spin.get());
					for (int i = 0; i < 12; i++) {
						double a = Math.PI * 2 * i / 12 + t * 0.35 * spin.get(), to = r * (i % 2 == 0 ? 1.55 : 1.28);
						Vec3 way = side.scale(Math.cos(a)).add(front.scale(Math.sin(a)));
						int col = tint.at(i % 2 == 0 ? 0.1F : 0.7F);
						World3D.point(c.x + way.x * r, c.y + way.y * r, c.z + way.z * r, 0.02, col);
						World3D.point(c.x + way.x * to, c.y + way.y * to, c.z + way.z * to, 0.004, Theme.alpha(col, 0.5F));
						World3D.finish(false);
					}
				}
			}
			World3D.light(c.x, c.y, c.z, 1.6, tint.at(0.3F), 0.35);
		}

		private void ring(Vec3 c, Vec3 a, Vec3 b, double r, double width, double turn) {
			int n = 48;
			for (int i = 0; i < n; i++) {
				double k = Math.PI * 2 * i / n, x = Math.cos(k) * r, y = Math.sin(k) * r;
				float shine = 0.5F + 0.5F * (float) Math.sin(k + turn * 1.6);
				World3D.point(c.x + a.x * x + b.x * y, c.y + a.y * x + b.y * y, c.z + a.z * x + b.z * y, width * (0.8 + 0.4 * shine), Theme.alpha(tint.at(shine), 0.65F + 0.35F * shine));
			}
			World3D.finish(true);
		}
	}

	static final class Aura extends Module {
		private final Setting.Choice style = choice("Style", "", 0, "Embers", "Orbit", "Flames", "Rune circle");
		private final Setting.Tint tint = tint("Colour", "", 0);
		private final Setting.Range amount = range("Amount", "", 50, 10, 100, 5, "%");
		private final Setting.Range pace = range("Speed", "", 1, 0.2, 3, 0.1, "×");
		final Setting.Toggle first = toggle("In first person", "", false);

		Aura() {
			super("Aura", "Light that moves around your body", Category.COSMETICS, false);
		}

		private static double hash(int i, int k) {
			double v = Math.sin(i * 12.9898 + k * 78.233) * 43758.5453;
			return v - Math.floor(v);
		}

		void render(float partial, net.minecraft.world.entity.player.Player p) {
			double t = time() * pace.get(), x = Mth.lerp(partial, p.xo, p.getX()), y = Mth.lerp(partial, p.yo, p.getY()), z = Mth.lerp(partial, p.zo, p.getZ()), tall = p.getBbHeight();
			switch (style.index) {
				case 0 -> {
					int n = (int) (8 + amount.get() * 0.5);
					for (int i = 0; i < n; i++) {
						double life = t * (0.28 + hash(i, 1) * 0.3) + hash(i, 2), age = life - Math.floor(life);
						int round = (int) Math.floor(life) * 31 + i;
						double a = hash(round, 3) * Math.PI * 2 + age * 1.6, r = 0.42 + hash(round, 4) * 0.35 + age * 0.12, size = (0.016 + hash(round, 5) * 0.022) * (1 - age * 0.6);
						float fade = (float) Math.min(1, Math.sin(Math.PI * age) * 1.5);
						World3D.orb(x + Math.cos(a) * r, y + age * (tall + 0.4), z + Math.sin(a) * r, size * 2, Theme.alpha(tint.at((float) age), fade));
					}
				}
				case 1 -> {
					int n = 1 + (int) (amount.get() / 26);
					for (int i = 0; i < n; i++) {
						double off = Math.PI * 2 * i / n;
						for (int k = 0; k < 26; k++) {
							double s = t * 2.2 - k * 0.055, a = s + off;
							float f = 1 - k / 26F;
							World3D.point(x + Math.cos(a) * 0.72, y + tall * (0.5 + 0.38 * Math.sin(s * 0.7 + off)), z + Math.sin(a) * 0.72, 0.035 * f, Theme.alpha(tint.at(1 - f), f));
						}
						World3D.finish(false);
						double a = t * 2.2 + off;
						World3D.orb(x + Math.cos(a) * 0.72, y + tall * (0.5 + 0.38 * Math.sin(t * 2.2 * 0.7 + off)), z + Math.sin(a) * 0.72, 0.09, tint.at(0));
					}
				}
				case 2 -> {
					int n = (int) (6 + amount.get() * 0.12);
					for (int i = 0; i < n; i++) {
						double a = Math.PI * 2 * i / n + hash(i, 6), r = 0.40 + hash(i, 7) * 0.12;
						World3D.flame(x + Math.cos(a) * r, y + 0.02, z + Math.sin(a) * r, 0.17, 0.45 + 0.25 * Math.sin(t * 2 + i * 1.7) + 0.35 * hash(i, 8), i * 7, Theme.alpha(tint.at((float) hash(i, 9)), 0.75F));
					}
				}
				default -> {
					World3D.sigil(x, y + 0.03, z, 0.95, t * 0.5, tint.at(0.2F));
					World3D.veil(x, y + 0.02, z, 0.80, 0.25 + 0.007 * amount.get(), Theme.alpha(tint.at(0.6F), 0.45F));
				}
			}
			World3D.light(x, y + (style.index > 1 ? 0.3 : 1), z, 2.2, tint.at(0.4F), 0.3);
		}
	}

	// ---- cape ----

	static final class Cape extends Module {
		private static final String[] FILES = {"glasune", "marble", "midnight", "ember"};
		private final Setting.Choice style = choice("Picture", "Your own comes from glasune-cape.png in the config folder", 0, "Glasune", "Marble", "Midnight", "Ember", "Your own");
		private PlayerSkin from, made;
		private int madeFor = -1;
		private boolean loaded, there;

		Cape() {
			super("Cape", "A cape of your choice; you can use your own picture", Category.COSMETICS, false);
			when(action("Read it again", "After you changed the picture", () -> "Reload", () -> {
				loaded = false;
				made = null;
			}), () -> style.index == 4);
			when(action("Config folder", "Put a picture named glasune-cape.png here", () -> "Open", () -> net.minecraft.util.Util.getPlatform().openPath(FabricLoader.getInstance().getConfigDir())), () -> style.index == 4);
		}

		/** The picture is a file of your own. */
		boolean custom() {
			return style.index == 4;
		}

		PlayerSkin on(PlayerSkin skin) {
			if (made != null && from == skin && madeFor == style.index) return made;
			from = skin;
			madeFor = style.index;
			Identifier at = style.index < 4 ? Identifier.fromNamespaceAndPath("halcyon", "textures/cape/" + FILES[style.index] + ".png") : own();
			return made = new PlayerSkin(skin.body(), new ClientAsset.ResourceTexture(at, at), skin.elytra(), skin.model(), skin.secure());
		}

		private Identifier own() {
			Identifier id = Identifier.fromNamespaceAndPath("halcyon", "own_cape");
			if (!loaded) {
				loaded = true;
				there = false;
				Path file = FabricLoader.getInstance().getConfigDir().resolve("glasune-cape.png");
				if (!Files.exists(file)) Toasts.fail(name, "no glasune-cape.png in the config folder");
				else try (var in = Files.newInputStream(file); NativeImage picture = NativeImage.read(in)) {
					mc.getTextureManager().register(id, new DynamicTexture(() -> "Glasune cape", sheet(picture)));
					there = true;
				} catch (Exception e) {
					Halcyon.LOG.warn("Could not read {}", file, e);
					Toasts.fail(name, "that picture could not be read");
				}
			}
			return there ? id : Identifier.fromNamespaceAndPath("halcyon", "textures/cape/glasune.png");
		}

		/** A picture twice as wide as high is a finished cape file; any other is cropped onto the back. */
		private static NativeImage sheet(NativeImage p) {
			int w = 512, h = 256;
			NativeImage out = new NativeImage(w, h, false);
			boolean whole = p.getWidth() == p.getHeight() * 2;
			// The back is ten wide and sixteen high.
			double scale = Math.min(p.getWidth() / 80.0, p.getHeight() / 128.0), left = (p.getWidth() - 80 * scale) / 2, top = (p.getHeight() - 128 * scale) / 2;
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					double u = whole ? (x + 0.5) * p.getWidth() / w : left + (Mth.clamp(x < 88 ? x - 8 : 175 - x, 0, 79) + 0.5) * scale;
					double v = whole ? (y + 0.5) * p.getHeight() / h : top + (Mth.clamp(y - 8, 0, 127) + 0.5) * scale;
					out.setPixel(x, y, average(p, u, v, whole ? 1 : scale));
				}
			}
			return out;
		}

		private static int average(NativeImage p, double u, double v, double size) {
			int n = 0, reach = Math.min(6, (int) (size / 2));
			long a = 0, r = 0, g = 0, b = 0;
			for (int dy = -reach; dy <= reach; dy++) {
				for (int dx = -reach; dx <= reach; dx++) {
					int c = p.getPixel(Mth.clamp((int) u + dx, 0, p.getWidth() - 1), Mth.clamp((int) v + dy, 0, p.getHeight() - 1));
					a += c >>> 24;
					r += c >> 16 & 255;
					g += c >> 8 & 255;
					b += c & 255;
					n++;
				}
			}
			return (int) (a / n) << 24 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
		}
	}

	public static PlayerSkin dressed(net.minecraft.world.entity.Entity who, PlayerSkin skin) {
		Outfit o = Outfit.of(who);
		return o != null && o.wears(o.cape) ? o.cape.on(skin) : skin;
	}
}
