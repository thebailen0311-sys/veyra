package dev.halcyon.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.halcyon.render.World3D;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What comes back out of the toilet. Every drop flies, falls and sticks where it lands: on blocks for as long as you
 * are on the server, on players until they get wet. It is only drawn; the world itself stays clean. A whole mess is
 * its place and a number, from which every client works out the same drops.
 */
public final class Splatter {
	private static final Minecraft mc = Minecraft.getInstance();
	private static final int DROPS = 100, MOST = 900, STAINS = 16;
	private static final int[] BROWNS = {0xFF6B4320, 0xFF5A3719, 0xFF7C5228, 0xFF4C2E14};
	private static final double GRAVITY = 0.05, DRAG = 0.985;

	private static final class Mess {
		final String world;
		final double x, y, z;
		final int seed;
		/** Told by the server because it happened before you came. */
		final boolean old;
		boolean done;

		Mess(String world, double x, double y, double z, int seed, boolean old) {
			this.world = world;
			this.x = x;
			this.y = y;
			this.z = z;
			this.seed = seed;
			this.old = old;
		}
	}

	private static final class Drop {
		Vec3 at, was, way;
		int wait, age, color, shape;
		float size;
		boolean old;
	}

	private static final class Splat {
		double x, y, z;
		Direction side;
		BlockPos on;
		float size, slid, slide;
		int color, shape;
		float light = 1;
	}

	/** One spot on a player: which part of the body, where on it, and which way it faces. */
	private record Stain(int part, float x, float y, float z, boolean flank, float size, int color) {
	}

	private static final List<Mess> MESSES = new ArrayList<>();
	private static final List<Drop> DROPLETS = new ArrayList<>();
	private static final ArrayDeque<Splat> SPLATS = new ArrayDeque<>();
	private static final Map<UUID, List<Stain>> STAINED = new HashMap<>();
	private static Object connection, level;
	private static int ticks, quiet;

	private Splatter() {
	}

	public static void clean() {
		DROPLETS.clear();
		SPLATS.clear();
		STAINED.clear();
	}

	/** For the tests: drops in the air, spots on blocks, spots on players. */
	public static int[] count() {
		return new int[] {DROPLETS.size(), SPLATS.size(), STAINED.values().stream().mapToInt(List::size).sum()};
	}

	public static String world() {
		return mc.level == null ? "" : mc.level.dimension().toString();
	}

	/** Somebody's toilet gave up here. */
	public static void add(String world, double x, double y, double z, int seed, boolean old) {
		join();
		if (!Double.isFinite(x + y + z)) return;
		for (Mess m : MESSES) if (m.seed == seed) return;
		if (MESSES.size() >= 60) MESSES.removeFirst();
		MESSES.add(new Mess(world, x, y, z, seed, old));
	}

	private static void join() {
		if (mc.getConnection() == connection) return;
		connection = mc.getConnection();
		MESSES.clear();
		clean();
	}

	static void tick() {
		join();
		if (mc.level != level) {
			// Another dimension: what lies there is worked out again when you are near it.
			level = mc.level;
			DROPLETS.clear();
			SPLATS.clear();
			for (Mess m : MESSES) m.done = false;
		}
		ticks++;
		if (quiet > 0) quiet--;
		if (!Emotes.messy()) {
			if (!SPLATS.isEmpty() || !STAINED.isEmpty() || !DROPLETS.isEmpty()) clean();
			for (Mess m : MESSES) m.done = true;
			return;
		}
		for (Mess m : MESSES) if (!m.done && m.world.equals(world()) && mc.player.distanceToSqr(m.x, m.y, m.z) < 56 * 56 && mc.level.isLoaded(BlockPos.containing(m.x, m.y, m.z))) {
			m.done = true;
			burst(m, m.old || ticksSince(m));
		}
		for (Iterator<Drop> i = DROPLETS.iterator(); i.hasNext(); ) if (fly(i.next())) i.remove();
		if (ticks % 20 == 0) SPLATS.removeIf(Splatter::gone);
		for (Splat s : SPLATS) if (s.slid < s.slide) s.slid += (s.slide - s.slid) * 0.018F + 0.0004F;
		if (ticks % 10 == 0) STAINED.entrySet().removeIf(e -> {
			Player p = mc.level.getPlayerByUUID(e.getKey());
			if (p == null) return false;
			if (p.isDeadOrDying()) return true;
			if (p.isInWaterOrRain() && !e.getValue().isEmpty()) e.getValue().removeLast();
			return e.getValue().isEmpty();
		});
	}

	private static final java.util.Set<Integer> SEEN = new java.util.HashSet<>();

	/** Seen once already: coming back from another dimension it just lies there. */
	private static boolean ticksSince(Mess m) {
		return !SEEN.add(m.seed);
	}

	private static void burst(Mess m, boolean old) {
		Random r = new Random(m.seed);
		List<Drop> all = new ArrayList<>();
		for (int i = 0; i < DROPS; i++) {
			Drop d = new Drop();
			double a = r.nextDouble() * Math.PI * 2, out = Math.pow(r.nextDouble(), 0.7) * 0.34, up = 0.38 + r.nextDouble() * 0.42;
			d.at = d.was = new Vec3(m.x + Math.cos(a) * 0.12, m.y + 0.75, m.z + Math.sin(a) * 0.12);
			d.way = new Vec3(Math.cos(a) * out, up, Math.sin(a) * out);
			d.wait = (int) (Math.pow(r.nextDouble(), 1.4) * 28);
			d.size = 0.05F + (float) Math.pow(r.nextDouble(), 2.2) * 0.13F;
			d.color = BROWNS[r.nextInt(BROWNS.length)];
			d.shape = r.nextInt();
			d.old = old;
			all.add(d);
		}
		if (!old) {
			DROPLETS.addAll(all);
			return;
		}
		for (Drop d : all) {
			d.wait = 0;
			for (int i = 0; i < 160 && !fly(d); i++) { }
		}
	}

	/** One tick of one drop; true when it has landed or is lost. */
	private static boolean fly(Drop d) {
		if (d.wait-- > 0) return false;
		if (++d.age > 160) return true;
		Vec3 to = d.at.add(d.way);
		if (!mc.level.isLoaded(BlockPos.containing(to))) return true;
		BlockHitResult hit = mc.level.clip(new ClipContext(d.at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
		boolean lands = hit.getType() != HitResult.Type.MISS;
		if (!d.old) {
			Vec3 end = lands ? hit.getLocation() : to;
			for (Player p : mc.level.players()) {
				if (p.isSpectator() || p.isInvisible() || d.age < 4 && Emotes.of(p.getId()) != null) continue;
				var on = p.getBoundingBox().inflate(0.06).clip(d.at, end);
				if (on.isEmpty()) continue;
				stain(p, on.get(), d);
				sound(on.get(), 0.5F);
				return true;
			}
		}
		if (lands) {
			land(d, hit);
			return true;
		}
		d.was = d.at;
		d.at = to;
		d.way = new Vec3(d.way.x * DRAG, d.way.y * DRAG - GRAVITY, d.way.z * DRAG);
		return false;
	}

	private static void sound(Vec3 at, float loud) {
		if (quiet > 0) return;
		quiet = 2;
		mc.level.playLocalSound(at.x, at.y, at.z, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.PLAYERS, loud, 0.6F + (float) Math.random() * 0.5F, false);
	}

	private static void land(Drop d, BlockHitResult hit) {
		Splat s = new Splat();
		Vec3 at = hit.getLocation();
		s.side = hit.getDirection();
		s.on = hit.getBlockPos().immutable();
		// A hair above the block, each a little different, so they lie over each other without flicker.
		double lift = 0.006 + (d.shape & 255) / 255.0 * 0.010;
		s.x = at.x + s.side.getStepX() * lift;
		s.y = at.y + s.side.getStepY() * lift;
		s.z = at.z + s.side.getStepZ() * lift;
		// Faster and bigger drops make wider spots.
		s.size = d.size * (1.7F + (float) Math.min(1.6, d.way.length() * 1.5));
		s.color = d.color;
		s.shape = d.shape;
		if (s.side.getAxis().isHorizontal()) s.slide = d.size * (2 + (d.shape >>> 8 & 255) / 60F);
		if (d.old) s.slid = s.slide;
		else sound(at, 0.35F);
		s.light = light(s);
		if (SPLATS.size() >= MOST) SPLATS.removeFirst();
		SPLATS.add(s);
	}

	private static float light(Splat s) {
		return light(s.on.relative(s.side));
	}

	private static float light(BlockPos at) {
		int l = Math.max(mc.level.getBrightness(LightLayer.BLOCK, at), mc.level.getBrightness(LightLayer.SKY, at) - mc.level.getSkyDarken());
		return 0.16F + 0.84F * (float) Math.pow(Mth.clamp(l, 0, 15) / 15F, 1.3);
	}

	/** Once a second: no block, no spot. */
	private static boolean gone(Splat s) {
		if (!mc.level.isLoaded(s.on)) return false;
		s.light = light(s);
		return mc.level.getBlockState(s.on).getCollisionShape(mc.level, s.on).isEmpty();
	}

	// ---- on blocks and in the air ----

	static void render(float partial) {
		for (Drop d : DROPLETS) {
			if (d.wait > 0) continue;
			Vec3 at = d.was.lerp(d.at, partial);
			if (!World3D.visible(at.x, at.y, at.z, 1, 64)) continue;
			float l = light(BlockPos.containing(at)), wobble = 1 + 0.18F * Mth.sin((d.age + partial) * 1.3F + (d.shape & 7));
			glob(at, d.size * 0.60F * wobble, d.size * 0.60F / wobble * (1 + (float) Math.min(0.6, Math.abs(d.way.y))), d.color, l);
			glob(at.subtract(d.way.scale(0.45)), d.size * 0.32F, d.size * 0.36F, d.color, l);
		}
		for (Splat s : SPLATS) {
			if (!World3D.visible(s.x, s.y, s.z, 1, 44)) continue;
			boolean near = mc.player.distanceToSqr(s.x, s.y, s.z) < 16 * 16;
			// Two directions along the face.
			double ax, ay, az, bx, by, bz;
			if (s.side.getAxis() == Direction.Axis.Y) {
				ax = 1; ay = 0; az = 0; bx = 0; by = 0; bz = 1;
			} else {
				ax = s.side.getStepZ(); ay = 0; az = -s.side.getStepX(); bx = 0; by = 1; bz = 0;
			}
			blob(s, 0, 0, s.size, near ? 14 : 8, ax, ay, az, bx, by, bz, s.slid);
			if (!near) continue;
			// Small ones thrown out around it.
			for (int i = 0; i < 3; i++) {
				float a = noise(s.shape, 40 + i) * Mth.TWO_PI, far = s.size * (1.25F + 0.7F * noise(s.shape, 50 + i));
				blob(s, Mth.cos(a) * far, Mth.sin(a) * far, s.size * (0.13F + 0.14F * noise(s.shape, 60 + i)), 6, ax, ay, az, bx, by, bz, 0);
			}
		}
	}

	/** A round drop, lighter on top. */
	private static void glob(Vec3 at, float wide, float high, int color, float light) {
		int rows = 5, columns = 8;
		double[] x = new double[4], y = new double[4], z = new double[4];
		for (int r = 0; r < rows; r++) {
			float a = Mth.PI * r / rows, b = Mth.PI * (r + 1) / rows;
			int top = shade(color, light * (0.62F + 0.24F * Mth.cos(a))), low = shade(color, light * (0.62F + 0.24F * Mth.cos(b)));
			for (int c = 0; c < columns; c++) {
				float p = Mth.TWO_PI * c / columns, q = Mth.TWO_PI * (c + 1) / columns;
				for (int i = 0; i < 4; i++) {
					float v = i < 2 ? a : b, u = i == 0 || i == 3 ? p : q;
					x[i] = at.x + Mth.sin(v) * Mth.cos(u) * wide;
					y[i] = at.y + Mth.cos(v) * high;
					z[i] = at.z + Mth.sin(v) * Mth.sin(u) * wide;
				}
				World3D.facet(x, y, z, top, top, low, low);
			}
		}
	}

	private static float noise(int seed, int k) {
		int h = seed * 31 + k * 0x9E3779B1;
		h = (h ^ h >>> 15) * 0x85EBCA6B;
		return ((h ^ h >>> 13) & 0xFFFF) / 65535F;
	}

	private static int shade(int c, float k) {
		return 0xFF000000 | Math.min(255, (int) ((c >> 16 & 255) * k)) << 16 | Math.min(255, (int) ((c >> 8 & 255) * k)) << 8 | Math.min(255, (int) ((c & 255) * k));
	}

	/** An uneven round spot, dark at its edge and shiny in the middle; on a wall its lower half runs down. */
	private static void blob(Splat s, float u, float v, float size, int n, double ax, double ay, double az, double bx, double by, double bz, float run) {
		int rim = shade(s.color, 0.50F * s.light), body = shade(s.color, 0.80F * s.light), wet = shade(s.color, 1.08F * s.light);
		float lu = 0, lv = 0;
		for (int i = 0; i <= n; i++) {
			float a = Mth.TWO_PI * i / n, r = size * (0.72F + 0.5F * noise(s.shape, i % n)), pu = Mth.cos(a) * r, pv = Mth.sin(a) * r;
			if (run > 0 && pv < 0) {
				// Narrow tongues, not the whole edge.
				float tongue = 0.35F + 0.65F * noise(s.shape, 20 + i % n);
				pv -= run * tongue * Math.min(1, -pv / size * 1.5F);
			}
			if (i > 0) {
				quad(s, u, v, lu, lv, pu, pv, 0.62F, 1, body, rim, ax, ay, az, bx, by, bz);
				quad(s, u, v, lu, lv, pu, pv, 0, 0.62F, wet, body, ax, ay, az, bx, by, bz);
			}
			lu = pu;
			lv = pv;
		}
	}

	private static void quad(Splat s, float u, float v, float lu, float lv, float pu, float pv, float in, float out, int inner, int outer, double ax, double ay, double az, double bx, double by, double bz) {
		double[] x = new double[4], y = new double[4], z = new double[4];
		float[] us = {u + lu * in, u + pu * in, u + pu * out, u + lu * out}, vs = {v + lv * in, v + pv * in, v + pv * out, v + lv * out};
		for (int i = 0; i < 4; i++) {
			x[i] = s.x + ax * us[i] + bx * vs[i];
			y[i] = s.y + ay * us[i] + by * vs[i];
			z[i] = s.z + az * us[i] + bz * vs[i];
		}
		World3D.facet(x, y, z, inner, inner, outer, outer);
	}

	// ---- on players ----

	private static void stain(Player p, Vec3 at, Drop d) {
		double yaw = Math.toRadians(p.yBodyRot), dx = at.x - p.getX(), dz = at.z - p.getZ(), high = (at.y - p.getY()) / p.getBbHeight();
		// In the space of the model: x to its left, the front is at -z.
		float left = (float) (dx * Math.cos(yaw) + dz * Math.sin(yaw)), front = (float) (-dx * Math.sin(yaw) + dz * Math.cos(yaw));
		spot(p.getUUID(), high, left, front, d.size, d.color, d.shape);
	}

	/** Parts: 0 head, 1 body, 2 right arm, 3 left arm, 4 right leg, 5 left leg. */
	private static void spot(UUID who, double high, float left, float front, float size, int color, int shape) {
		boolean flank = Math.abs(left) > Math.abs(front) * 1.2F;
		int part = high > 0.76 ? 0 : high > 0.38 ? flank ? left > 0 ? 3 : 2 : 1 : left > 0 ? 5 : 4;
		// Half width, top, bottom and half depth in pixels, and how far the middle lies beside the joint.
		float[][] boxes = {{4, -8, 0, 4, 0}, {4, 0, 12, 2, 0}, {2, -2, 10, 2, -1}, {2, -2, 10, 2, 1}, {2, 0, 12, 2, 0}, {2, 0, 12, 2, 0}};
		float[] b = boxes[part];
		float a = noise(shape, 1) * 1.6F - 0.8F, y = Mth.lerp(0.12F + 0.76F * noise(shape, 2), b[1], b[2]);
		float x = b[4] + (flank ? Math.signum(left) * (b[0] + 0.35F) : a * b[0]), z = flank ? a * b[3] : -Math.signum(front) * (b[3] + 0.35F);
		List<Stain> all = STAINED.computeIfAbsent(who, k -> new ArrayList<>());
		if (all.size() >= STAINS) all.removeFirst();
		all.add(new Stain(part, x / 16, y / 16, z / 16, flank, Mth.clamp(size * 0.95F, 0.05F, 0.11F), color));
	}

	/** Whoever stands next to it when it goes off gets it in the face. */
	static void soak(Player p, int seed) {
		if (!Emotes.messy()) return;
		for (int i = 0; i < 9; i++) spot(p.getUUID(), new double[] {0.9, 0.6, 0.9, 0.55, 0.2, 0.6, 0.85, 0.25, 0.5}[i], (noise(seed, i) - 0.5F) * 0.8F, 1, 0.07F + 0.05F * noise(seed, 10 + i), BROWNS[i % 4], seed + i * 77);
	}

	static void submit(PlayerModel m, PoseStack pose, UUID who, BiConsumer<RenderType, Consumer<Sculpt>> put, RenderType skin) {
		List<Stain> all = STAINED.get(who);
		if (all == null || all.isEmpty()) return;
		Player p = mc.level.getPlayerByUUID(who);
		ModelPart[] parts = {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg};
		pose.pushPose();
		m.root().translateAndRotate(pose);
		for (int i = 0; i < parts.length; i++) {
			int part = i;
			if (!parts[i].visible || all.stream().noneMatch(s -> s.part == part)) continue;
			List<Stain> here = all.stream().filter(s -> s.part == part).toList();
			// Over the armour, not under it.
			var slot = i == 0 ? null : i < 4 ? net.minecraft.world.entity.EquipmentSlot.CHEST : net.minecraft.world.entity.EquipmentSlot.LEGS;
			float over = slot == null || p == null || p.getItemBySlot(slot).isEmpty() ? 0 : 0.75F / 16, middle = i == 2 ? -1 / 16F : i == 3 ? 1 / 16F : 0;
			pose.pushPose();
			parts[i].translateAndRotate(pose);
			put.accept(skin, b -> {
				for (Stain s : here) {
					b.color = s.color;
					float flat = 0.016F, r = s.size, x = s.x + (s.flank ? Math.signum(s.x - middle) * over : 0), z = s.z + (s.flank ? 0 : Math.signum(s.z) * over);
					b.ball(x, -s.y, z, s.flank ? flat : r, r * 0.85F, s.flank ? r : flat, 8, 14);
					// One drip under each.
					b.ball(x, -s.y - r * 0.9F, z, s.flank ? flat * 0.8F : r * 0.28F, r * 0.7F, s.flank ? r * 0.28F : flat * 0.8F, 6, 10);
				}
			});
			pose.popPose();
		}
		pose.popPose();
	}
}
