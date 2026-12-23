package dev.halcyon.visual;

import dev.halcyon.combat.Targets;
import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.gui.BlockScreen;
import dev.halcyon.gui.PreviewScreen;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Post;
import dev.halcyon.render.Projection;
import dev.halcyon.render.Type;
import dev.halcyon.render.World3D;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Everything that points out where things are: flat and solid player ESP, tracers and blocks. */
public final class Esp {
	private static final Minecraft mc = Minecraft.getInstance();

	public static Flat flat;
	public static Solid solid;
	static Tracers tracers;
	public static Finder finder;
	/** Set while the game collects entities for a frame that has at least one silhouette. */
	private static boolean marked;

	private Esp() {
	}

	public static void register() {
		flat = Modules.add(new Flat());
		solid = Modules.add(new Solid());
		Modules.add(new HandShader());
		ArmorShader.register();
		tracers = Modules.add(new Tracers());
		finder = Modules.add(new Finder());
	}

	private static List<LivingEntity> seen(boolean players, boolean mobs, double range) {
		List<LivingEntity> out = new ArrayList<>();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof LivingEntity living && wanted(living, players, mobs, range)) out.add(living);
		}
		return out;
	}

	private static boolean wanted(LivingEntity e, boolean players, boolean mobs, double range) {
		if (e == mc.player || !e.isAlive() || mc.player.distanceToSqr(e) > range * range) return false;
		return e instanceof Player ? players && !e.isSpectator() : mobs && Targets.valid(e, false, true, true);
	}

	private static AABB box(Entity e, float partial) {
		return e.getBoundingBox().move(Mth.lerp(partial, e.xo, e.getX()) - e.getX(), Mth.lerp(partial, e.yo, e.getY()) - e.getY(), Mth.lerp(partial, e.zo, e.getZ()) - e.getZ());
	}

	public static void tick() {
		finder.tick();
	}

	public static void render(float partial) {
		if (solid.enabled()) solid.render(partial);
		if (finder.enabled()) finder.render();
	}

	public static void overlay(Draw d, float partial) {
		if (tracers.enabled()) tracers.render(d, partial);
		if (finder.enabled() && finder.lines.on) finder.trace(d);
		silent(d, partial);
		if (flat.enabled()) flat.render(d, partial);
	}

	// ---- hooks for the shader version ----

	public static boolean shading() {
		return solid != null && solid.enabled() && solid.shader();
	}

	/** Asked for every entity about to be drawn. */
	public static boolean marks(Entity e) {
		if (!shading() || mc.player == null || !(e instanceof LivingEntity living) || !wanted(living, solid.players.on, solid.mobs.on, solid.range.get())) return false;
		if (!solid.walls.on && !mc.player.hasLineOfSight(e)) return false;
		return marked = true;
	}

	public static void composite() {
		if (!marked) return;
		marked = false;
		var mask = ((dev.halcyon.mixin.LevelRendererAccessor) mc.levelRenderer).halcyon$outlines();
		if (mask == null || !shading()) return;
		Setting.Tint t = solid.tint;
		Post.esp(mask.getColorTextureView(), HandShader.colour(t.a(), solid.cycle, solid.hue, solid.sat, solid.lit, 0), HandShader.colour(t.b(), solid.cycle, solid.hue, solid.sat, solid.lit, 0.12), solid.width.f() * Draw.unitPixels() / 2, solid.glow.f() / 45, solid.fill.f() / 100, solid.inside.index, t.animate ? t.speed * 2.4F : 0, solid.bands.f(), solid.wild.f() / 100);
	}

	private static float dot;

	/** Where the server sees you look while your camera points elsewhere. */
	private static void silent(Draw d, float partial) {
		float[] to = Modules.rotations.shows() ? dev.halcyon.combat.Look.shown(partial) : null;
		dot += ((to == null ? 0 : 1) - dot) * 0.2F;
		if (to == null || mc.player == null) return;
		float[] at = Projection.toScreen(mc.player.getEyePosition(partial).add(Vec3.directionFromRotation(to[1], to[0]).scale(24)));
		if (at == null) return;
		at[0] /= d.scale;
		at[1] /= d.scale;
		float r = 2.2F;
		d.rect(at[0] - r - 0.8F, at[1] - r - 0.8F, (r + 0.8F) * 2, (r + 0.8F) * 2, r + 0.8F, (int) (dot * 150) << 24);
		d.rect(at[0] - r, at[1] - r, r * 2, r * 2, r, (int) (dot * 235) << 24 | 0xFFFFFF);
	}

	// ---- flat ----

	/** Boxes, bars and labels over players. What sits where is arranged in the preview. */
	public static final class Flat extends Module {
		/** Sides of the box. */
		public static final int LEFT = 0, RIGHT = 1, TOP = 2, BOTTOM = 3;

		public final class Part {
			public final String name;
			public final Setting.Toggle on;
			final Setting.Range side, order;
			/** Where it was drawn last in the preview: x, y, w, h. */
			public final float[] at = new float[4];

			Part(String name, boolean on, int side, int order) {
				this.name = name;
				this.on = toggle(name, "", on);
				this.side = when(range(name + " side", "", side, 0, 3, 1, ""), () -> false);
				this.order = when(range(name + " order", "", order, 0, 40, 1, ""), () -> false);
			}

			public int side() {
				return side.i();
			}

			boolean bar() {
				return this == health;
			}
		}

		private final Setting.Choice shape = choice("Box", "", 0, "Corners", "Full", "None");
		public final Setting.Tint tint = tint("Colour", "", 0);
		private final Setting.Toggle dim = toggle("Shade inside", "", true);
		public final Setting.Toggle skeleton = toggle("Skeleton", "", true);
		private final Setting.Toggle players = toggle("Players", "", true);
		private final Setting.Toggle mobs = toggle("Mobs", "", false);
		private final Setting.Range range = range("Range", "", 96, 16, 256, 8, " m");
		public final List<Part> parts = new ArrayList<>();
		private final Part name, health, points, distance, item, armor;

		Flat() {
			super("2D ESP", "Box, name, health, skeleton and gear", Category.VISUALS, false);
			bold();
			parts.add(name = new Part("Name tag", true, TOP, 1));
			parts.add(armor = new Part("Armour", true, TOP, 2));
			parts.add(health = new Part("Health bar", true, LEFT, 1));
			parts.add(points = new Part("Health number", false, LEFT, 2));
			parts.add(distance = new Part("Distance", true, BOTTOM, 2));
			parts.add(item = new Part("Held item", true, BOTTOM, 1));
			action("Preview", "", () -> "Arrange on a player", () -> mc.gui.setScreen(new PreviewScreen()));
		}

		public boolean hidesTag(int id) {
			return enabled() && name.on.on && mc.level != null && mc.level.getEntity(id) instanceof LivingEntity e && wanted(e, players.on, mobs.on, range.get());
		}

		/** Puts a part on a side, in front of whatever is at that place. */
		public void drop(Part part, int side, int place) {
			part.side.set(side);
			part.on.on = true;
			List<Part> row = new ArrayList<>(parts.stream().filter(p -> p != part && p.side() == side).sorted(Comparator.comparingDouble(p -> p.order.get())).toList());
			row.add(Math.max(0, Math.min(place, row.size())), part);
			for (int i = 0; i < row.size(); i++) row.get(i).order.set(i + 1);
		}

		/** The parts that are on, by side and in order. */
		private List<List<Part>> sides() {
			List<List<Part>> all = new ArrayList<>(4);
			for (int side = 0; side < 4; side++) {
				List<Part> row = new ArrayList<>();
				for (Part p : parts) if (p.on.on && p.side() == side) row.add(p);
				row.sort(Comparator.comparingDouble(q -> q.order.get()));
				all.add(row);
			}
			return all;
		}

		void render(Draw d, float partial) {
			List<List<Part>> sides = sides();
			for (LivingEntity e : seen(players.on, mobs.on, range.get())) {
				AABB b = box(e, partial).inflate(0.08, 0.05, 0.08);
				float[] r = Projection.around(b);
				if (r == null) continue;
				float k = 1 / d.scale;
				if (r[2] * k < 0 || r[0] * k > d.width() || r[3] * k < 0 || r[1] * k > d.height()) continue;
				if (skeleton.on && e instanceof Player && !e.isVisuallySwimming()) bones(d, e, partial);
				draw(d, r[0] * k, r[1] * k, r[2] * k, r[3] * k, e, false, sides);
			}
		}

		/** Used in the world and in the preview alike. */
		public void draw(Draw d, float x0, float y0, float x1, float y1, LivingEntity e, boolean preview) {
			draw(d, x0, y0, x1, y1, e, preview, sides());
		}

		private void draw(Draw d, float x0, float y0, float x1, float y1, LivingEntity e, boolean preview, List<List<Part>> sides) {
			float w = x1 - x0, h = y1 - y0;
			// Far away there is only room for the essentials.
			float small = preview ? 1 : Mth.clamp(h / 46, 0, 1), before = d.fade();
			if (dim.on) d.rect(x0, y0, w, h, 1.5F, (u, v) -> Theme.alpha(tint.at(v * 0.5F), v < 0.5F ? 0.02F : 0.20F));
			if (shape.is("Full")) {
				d.border(x0 - 0.8F, y0 - 0.8F, w + 1.6F, h + 1.6F, 1.6F, 2.4F, 0x90000000);
				d.border(x0, y0, w, h, 1, 1, (u, v) -> tint.at(v * 0.5F + u * 0.15F));
			} else if (shape.is("Corners")) {
				float cw = Math.min(w * 0.28F, 16), ch = Math.min(h * 0.20F, 16);
				for (int pass = 0; pass < 2; pass++) {
					float o = pass == 0 ? 0.7F : 0, t = 1.1F + o * 2;
					for (int c = 0; c < 4; c++) {
						boolean right = (c & 1) != 0, low = (c & 2) != 0;
						int color = pass == 0 ? 0xA0000000 : tint.at((low ? 0.5F : 0) + (right ? 0.15F : 0));
						d.rect(right ? x1 - cw - o : x0 - o, low ? y1 - 1.1F - o : y0 - o, cw + o * 2, t, 0.4F, color);
						d.rect(right ? x1 - 1.1F - o : x0 - o, low ? y1 - ch - o : y0 - o, t, ch + o * 2, 0.4F, color);
					}
				}
			}
			float[] edge = {x0 - 3, x1 + 3, y0 - 3, y1 + 3};
			float[] text = {y0, y0};
			for (int side = 0; side < 4; side++) {
				for (Part p : sides.get(side)) {
					if (!p.bar() && small < 0.35F && p != name) continue;
					part(d, p, x0, y0, x1, y1, edge, text, e, preview);
				}
			}
			d.fade(before);
		}

		private void part(Draw d, Part p, float x0, float y0, float x1, float y1, float[] edge, float[] text, LivingEntity e, boolean preview) {
			int side = p.side();
			boolean flank = side <= RIGHT;
			if (p.bar()) {
				float share = Mth.clamp((e.getHealth() + e.getAbsorptionAmount()) / Math.max(e.getMaxHealth(), e.getHealth() + e.getAbsorptionAmount()), 0, 1), t = 2;
				float bx = flank ? side == LEFT ? edge[LEFT] - t : edge[RIGHT] : x0, by = flank ? y0 : side == TOP ? edge[TOP] - t : edge[BOTTOM], bw = flank ? t : x1 - x0, bh = flank ? y1 - y0 : t;
				d.rect(bx - 0.75F, by - 0.75F, bw + 1.5F, bh + 1.5F, 1.4F, 0xB0000000);
				int full = Theme.mix(0xFFE5484D, 0xFF4CD27C, share), low = Theme.mix(0xFFB02A34, 0xFF2FA864, share);
				if (flank) d.rect(bx, by + bh * (1 - share), bw, bh * share, 1, (u, v) -> Theme.mix(full, low, v));
				else d.rect(bx, by, bw * share, bh, 1, (u, v) -> Theme.mix(low, full, u));
				edge[side] += side == LEFT || side == TOP ? -t - 3 : t + 3;
				note(p, bx - 2, by - 2, bw + 4, bh + 4);
				return;
			}
			if (p == armor) {
				List<ItemStack> worn = new ArrayList<>();
				for (EquipmentSlot s : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) if (!e.getItemBySlot(s).isEmpty()) worn.add(e.getItemBySlot(s));
				if (preview && worn.isEmpty()) worn = List.of(new ItemStack(net.minecraft.world.item.Items.NETHERITE_HELMET), new ItemStack(net.minecraft.world.item.Items.NETHERITE_CHESTPLATE),
					new ItemStack(net.minecraft.world.item.Items.NETHERITE_LEGGINGS), new ItemStack(net.minecraft.world.item.Items.NETHERITE_BOOTS));
				if (worn.isEmpty()) return;
				float s = 11, aw = flank ? s : worn.size() * s, ah = flank ? worn.size() * s : s;
				float ax = flank ? side == LEFT ? edge[LEFT] - aw : edge[RIGHT] : (x0 + x1 - aw) / 2, ay = flank ? text[side] : side == TOP ? edge[TOP] - ah : edge[BOTTOM];
				var pose = d.graphics().pose();
				for (int i = 0; i < worn.size(); i++) {
					pose.pushMatrix();
					pose.scale(d.scale);
					pose.translate(ax + (flank ? 0 : i * s), ay + (flank ? i * s : 0));
					pose.scale(s / 16);
					d.graphics().item(worn.get(i), 0, 0);
					pose.popMatrix();
				}
				if (flank) text[side] += ah + 2;
				else edge[side] += side == TOP ? -ah - 2 : ah + 2;
				note(p, ax, ay, aw, ah);
				return;
			}
			ItemStack held = e.getMainHandItem();
			String s = p == name ? e.getName().getString() : p == points ? String.format(Locale.ROOT, "%.1f", e.getHealth() + e.getAbsorptionAmount())
				: p == distance ? Math.round(mc.player.distanceTo(e)) + " m" : held.isEmpty() ? preview ? "Netherite Spear" : "" : held.getHoverName().getString();
			if (s.isEmpty()) return;
			Type type = p == name ? Type.STRONG : Type.SMALL;
			float tw = type.width(s) + 7, th = p == name ? 12 : 10;
			float tx = flank ? side == LEFT ? edge[LEFT] - tw : edge[RIGHT] : (x0 + x1 - tw) / 2, ty = flank ? text[side] : side == TOP ? edge[TOP] - th : edge[BOTTOM];
			d.rect(tx, ty, tw, th, 3, 0xC60B0B0D);
			if (p == name) d.rect(tx + 3, ty + th - 1, tw - 6, 1, 0.5F, (u, v) -> tint.at(u * 0.4F));
			d.text(type, s, tx + 3.5F, ty + th / 2 - type.cap() / 2, p == name ? 0xFFFFFFFF : 0xFFD0D0D8);
			if (flank) text[side] += th + 2;
			else edge[side] += side == TOP ? -th - 2 : th + 2;
			note(p, tx, ty, tw, th);
		}

		private static void note(Part p, float x, float y, float w, float h) {
			p.at[0] = x;
			p.at[1] = y;
			p.at[2] = w;
			p.at[3] = h;
		}

		/** Joints worked out the way the player model swings its limbs. */
		private void bones(Draw d, LivingEntity e, float partial) {
			double yaw = Math.toRadians(Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)), unit = e.getScale() * 0.9375 / 16;
			double walk = e.walkAnimation.position(partial) * 0.6662, much = Math.min(1, e.walkAnimation.speed(partial));
			double crouch = e.isCrouching() ? 3.5 : 0, lean = e.isCrouching() ? 0.45 : 0;
			Vec3 base = new Vec3(Mth.lerp(partial, e.xo, e.getX()), Mth.lerp(partial, e.yo, e.getY()), Mth.lerp(partial, e.zo, e.getZ()));
			double[][] j = new double[14][];
			double chest = 22.5 - crouch, hips = 12 - crouch * 0.4, fwd = Math.sin(lean) * 10;
			j[0] = new double[] {0, chest + 6, fwd};
			j[1] = new double[] {0, chest, fwd};
			j[2] = new double[] {0, hips, 0};
			for (int side = 0; side < 2; side++) {
				double s = side == 0 ? 1 : -1, swing = Math.cos(walk + (side == 0 ? Math.PI : 0)) * much, attack = side == 1 ? Math.sin(e.getSwingAnimation(partial) * Math.PI) * 1.4 : 0;
				double arm = swing * 1.0 + attack, leg = -swing * 1.2;
				j[3 + side] = new double[] {s * 5.5, chest, fwd};
				j[5 + side] = new double[] {s * 6, chest - 5 * Math.cos(arm), fwd + 5 * Math.sin(arm)};
				j[7 + side] = new double[] {s * 6, chest - 10 * Math.cos(arm + 0.15), fwd + 10 * Math.sin(arm + 0.15)};
				j[9 + side] = new double[] {s * 2, hips, 0};
				j[11 + side] = new double[] {s * 2, Math.max(0, hips - 12 * Math.cos(leg)), 12 * Math.sin(leg)};
			}
			float[][] p = new float[14][];
			for (int i = 0; i < 13; i++) {
				// Right-hand side of the model is -x when it faces +z.
				double x = j[i][0] * unit, z = j[i][2] * unit;
				p[i] = Projection.toScreen(base.add(Math.cos(yaw) * x - Math.sin(yaw) * z, j[i][1] * unit, Math.sin(yaw) * x + Math.cos(yaw) * z));
			}
			int[][] lines = {{0, 1}, {1, 2}, {3, 4}, {3, 5}, {5, 7}, {4, 6}, {6, 8}, {9, 10}, {9, 11}, {10, 12}};
			for (int pass = 0; pass < 2; pass++) {
				for (int[] l : lines) {
					float[] a = p[l[0]], b = p[l[1]];
					if (a == null || b == null) continue;
					d.path(pass == 0 ? 2.2F : 1, pass == 0 ? 0x80000000 : Theme.mix(tint.at((float) (1 - j[l[0]][1] / 32) * 0.5F), 0xFFFFFFFF, 0.35F), a[0] / d.scale, a[1] / d.scale, b[0] / d.scale, b[1] / d.scale);
				}
			}
		}
	}

	// ---- solid ----

	public static final class Solid extends Module {
		private final Setting.Choice style = choice("Style", "", 0, "Shader", "Box", "Hologram", "Wireframe");
		final Setting.Tint tint = tint("Gradient", "", 2);
		final Setting.Choice inside = when(choice("Fill", "", 1, HandShader.FILLS), () -> style.index == 0);
		private final Setting.Toggle cycle = when(toggle("Colour cycle", "Runs through all colours", false), () -> style.index == 0);
		private final Setting.Range hue = when(range("Cycle speed", "", 1, 0.1, 5, 0.1, "×"), () -> cycle.on && style.index == 0);
		private final Setting.Range sat = when(range("Saturation", "", 80, 0, 100, 5, "%"), () -> cycle.on && style.index == 0);
		private final Setting.Range lit = when(range("Lightness", "", 60, 10, 90, 5, "%"), () -> cycle.on && style.index == 0);
		final Setting.Range fill = when(range("Fill strength", "", 20, 0, 100, 5, "%"), () -> style.index == 0);
		final Setting.Range width = when(range("Outline", "", 1.5, 0, 6, 0.5, ""), () -> style.index == 0);
		final Setting.Range glow = when(range("Glow", "", 60, 0, 150, 5, "%"), () -> style.index == 0);
		final Setting.Range wild = when(range("Electric edges", "", 0, 0, 100, 5, "%"), () -> style.index == 0);
		final Setting.Range bands = when(range("Bands", "How often the gradient repeats", 1, 0.2, 5, 0.1, "×"), () -> style.index == 0);
		final Setting.Toggle walls = toggle("Through walls", "", true);
		final Setting.Toggle players = toggle("Players", "", true);
		final Setting.Toggle mobs = toggle("Mobs", "", false);
		final Setting.Range range = range("Range", "", 72, 8, 200, 4, " m");

		Solid() {
			super("3D ESP", "Shader bodies, boxes, holograms or wireframes", Category.VISUALS, false);
			bold();
		}

		boolean shader() {
			return style.index == 0;
		}

		void render(float partial) {
			if (shader()) return;
			for (LivingEntity e : seen(players.on, mobs.on, range.get())) {
				AABB b = box(e, partial).inflate(0.06);
				World3D.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, Theme.alpha(tint.at(0), 0.9F), Theme.alpha(tint.at(0.4F), 0.9F), new int[] {0, 0, 1, 2}[style.index], walls.on, 63);
			}
		}
	}

	static final class Tracers extends Module {
		private final Setting.Choice from = choice("From", "", 0, "Bottom", "Crosshair");
		private final Setting.Tint tint = tint("Colour", "", 0);
		private final Setting.Range width = range("Width", "", 1, 0.5, 3, 0.25, "");
		private final Setting.Toggle mobs = toggle("Mobs", "", false);

		Tracers() {
			super("Tracers", "A line to everyone around you", Category.VISUALS, false);
			bold();
		}

		void render(Draw d, float partial) {
			float sx = d.width() / 2, sy = from.is("Bottom") ? d.height() : d.height() / 2;
			for (LivingEntity e : seen(true, mobs.on, 128)) {
				float[] s = Projection.toScreen(box(e, partial).getBottomCenter());
				if (s == null) continue;
				float near = 1 - Math.min(1, s[2] / 128);
				d.path(width.f(), Theme.alpha(tint.at(s[2] / 40), 0.35F + 0.6F * near), sx, sy, s[0] / d.scale, s[1] / d.scale);
			}
		}
	}

	// ---- blocks ----

	/** Finds the chosen blocks in loaded chunks, a few sections per tick, and keeps the result until the chunk is due again. */
	public static final class Finder extends Module {
		private static final int CAP = 3000, PER_TICK = 20;

		private static final class Hit {
			final int x, y, z, color;
			byte faces;
			boolean open = true;

			Hit(int x, int y, int z, int color) {
				this.x = x;
				this.y = y;
				this.z = z;
				this.color = color;
			}
		}

		public final Setting.Blocks chosen = blocks("Blocks", "Choose from every block", "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore", "minecraft:ancient_debris", "minecraft:chest", "minecraft:ender_chest", "minecraft:spawner");
		private final Setting.Choice style = choice("Shader", "", 0, "Glass", "Hologram", "Wireframe");
		private final Setting.Toggle own = toggle("Block's own colour", "", true);
		private final Setting.Tint tint = when(tint("Gradient", "", 0), () -> !own.on);
		private final Setting.Range range = range("Range", "", 48, 16, 128, 16, " m");
		private final Setting.Toggle walls = toggle("Through walls", "", true);
		private final Setting.Toggle rays = when(toggle("Ray cast", "Blocks out of your sight are dimmer", true), () -> walls.on);
		final Setting.Toggle lines = toggle("Tracers", "", false);
		private final Setting.Range strength = range("Strength", "", 80, 10, 100, 5, "%");

		private final Map<Long, List<Hit>> found = new HashMap<>();
		private final ArrayDeque<Long> queue = new ArrayDeque<>();
		private final Set<Block> wanted = new HashSet<>();
		private int version = -1, ray;
		private Object level;
		private int total;

		Finder() {
			super("Block ESP", "Ores, chests or any block you pick", Category.VISUALS, false);
			bold();
			action("Choose", "", () -> "Choose blocks", () -> mc.gui.setScreen(new BlockScreen(chosen)));
		}

		@Override
		public String status() {
			return total == 0 ? "" : Integer.toString(total);
		}

		@Override
		protected void onDisable() {
			found.clear();
			queue.clear();
			total = 0;
		}

		void tick() {
			if (!enabled()) return;
			if (version != chosen.version || level != mc.level) {
				version = chosen.version;
				level = mc.level;
				found.clear();
				queue.clear();
				wanted.clear();
				for (String id : chosen.ids) {
					Identifier key = Identifier.tryParse(id);
					if (key != null) BuiltInRegistries.BLOCK.getOptional(key).ifPresent(wanted::add);
				}
			}
			SectionPos at = SectionPos.of(mc.player.blockPosition());
			int r = range.i() / 16;
			if (queue.isEmpty()) {
				// Closest first, so what matters shows up at once.
				List<SectionPos> all = new ArrayList<>();
				for (int x = -r; x <= r; x++) {
					for (int z = -r; z <= r; z++) {
						for (int y = Math.max(mc.level.getMinSectionY(), at.y() - r); y <= Math.min(mc.level.getMaxSectionY(), at.y() + r); y++) all.add(SectionPos.of(at.x() + x, y, at.z() + z));
					}
				}
				all.sort(Comparator.comparingInt(s -> Math.abs(s.x() - at.x()) + Math.abs(s.y() - at.y()) + Math.abs(s.z() - at.z())));
				all.forEach(s -> queue.add(s.asLong()));
				found.keySet().removeIf(k -> Math.abs(SectionPos.x(k) - at.x()) > r || Math.abs(SectionPos.y(k) - at.y()) > r || Math.abs(SectionPos.z(k) - at.z()) > r);
			}
			for (int i = 0; i < PER_TICK && !queue.isEmpty(); i++) scan(queue.poll());
			total = found.values().stream().mapToInt(List::size).sum();
			if (rays.on && walls.on) look();
		}

		private void scan(long key) {
			LevelChunk chunk = mc.level.getChunkSource().getChunkNow(SectionPos.x(key), SectionPos.z(key));
			if (chunk == null) {
				found.remove(key);
				return;
			}
			LevelChunkSection section = chunk.getSection(mc.level.getSectionIndexFromSectionY(SectionPos.y(key)));
			Predicate<BlockState> match = s -> wanted.contains(s.getBlock());
			// The section's palette answers for all 4096 blocks at once; most sections end here.
			if (section.hasOnlyAir() || !section.maybeHas(match)) {
				found.remove(key);
				return;
			}
			List<Hit> before = found.get(key), hits = new ArrayList<>();
			int ox = SectionPos.x(key) << 4, oy = SectionPos.y(key) << 4, oz = SectionPos.z(key) << 4;
			BlockPos.MutableBlockPos near = new BlockPos.MutableBlockPos();
			for (int n = 0; n < 4096 && hits.size() < 600; n++) {
				int x = n & 15, y = n >> 8, z = n >> 4 & 15;
				BlockState s = section.getBlockState(x, y, z);
				if (!match.test(s)) continue;
				Hit h = new Hit(ox + x, oy + y, oz + z, 0xFF000000 | bright(s.getMapColor(mc.level, near.set(ox + x, oy + y, oz + z)).col));
				// Sides between two blocks of the same kind are left out, so veins read as one shape.
				for (Direction dir : Direction.values()) {
					if (!mc.level.getBlockState(near.setWithOffset(new BlockPos(h.x, h.y, h.z), dir)).is(s.getBlock())) h.faces |= (byte) (1 << dir.get3DDataValue());
				}
				hits.add(h);
			}
			if (before != null) for (Hit h : hits) for (Hit b : before) if (b.x == h.x && b.y == h.y && b.z == h.z) h.open = b.open;
			if (hits.isEmpty()) found.remove(key);
			else found.put(key, hits);
		}

		private static int bright(int c) {
			return Theme.mix(0xFF000000 | c, 0xFFFFFFFF, 0.25F) & 0xFFFFFF;
		}

		/** Forty rays a tick, taking turns over everything that was found. */
		private void look() {
			if (total == 0) return;
			Vec3 eye = mc.player.getEyePosition();
			int skip = ray % total, left = 40;
			ray += left;
			for (List<Hit> hits : found.values()) {
				if (skip >= hits.size()) {
					skip -= hits.size();
					continue;
				}
				for (int i = skip; i < hits.size() && left > 0; i++, left--) {
					Hit h = hits.get(i);
					var line = mc.level.clip(new ClipContext(eye, new Vec3(h.x + 0.5, h.y + 0.5, h.z + 0.5), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
					h.open = line.getType() == HitResult.Type.MISS || line.getBlockPos().equals(new BlockPos(h.x, h.y, h.z));
				}
				skip = 0;
				if (left <= 0) return;
			}
		}

		void render() {
			int drawn = 0;
			double far = range.get() + 8;
			for (List<Hit> hits : found.values()) {
				for (Hit h : hits) {
					if (h.faces == 0 || !World3D.visible(h.x + 0.5, h.y + 0.5, h.z + 0.5, 1, far)) continue;
					if (++drawn > CAP) return;
					float a = strength.f() / 100 * (rays.on && walls.on && !h.open ? 0.45F : 1), t = (h.x + h.z) * 0.05F;
					int low = Theme.alpha(own.on ? h.color : tint.at(t), a), high = Theme.alpha(own.on ? Theme.mix(h.color, 0xFFFFFFFF, 0.3F) : tint.at(t + 0.2F), a);
					double e = 0.002;
					World3D.box(h.x - e, h.y - e, h.z - e, h.x + 1 + e, h.y + 1 + e, h.z + 1 + e, low, high, style.index, walls.on, h.faces);
				}
			}
		}

		void trace(Draw d) {
			int drawn = 0;
			for (List<Hit> hits : found.values()) {
				for (Hit h : hits) {
					float[] s = Projection.toScreen(new Vec3(h.x + 0.5, h.y + 0.5, h.z + 0.5));
					if (s == null) continue;
					if (++drawn > 150) return;
					d.path(0.8F, Theme.alpha(own.on ? h.color : tint.at(h.x * 0.05F), 0.6F), d.width() / 2, d.height() / 2, s[0] / d.scale, s[1] / d.scale);
				}
			}
		}
	}
}
