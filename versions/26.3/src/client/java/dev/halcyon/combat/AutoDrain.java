package dev.halcyon.combat;

import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Takes away water and lava that somebody else has just placed: with an empty bucket, or by putting a cobweb in its
 * place. Lakes, oceans and what you placed yourself stay. Every use is one normal right click within normal reach.
 */
public final class AutoDrain extends CrystalModules.Hands {
	private final Setting.Toggle auto = toggle("Auto aim", "Turns to the water or lava. Off: it drains what you look at yourself", true);
	private final Setting.Toggle silent = when(toggle("Silent aim", "Your camera stays where it is", true), () -> auto.on);
	private final Setting.Range pace = when(range("Aim speed", "", 18, 1, 20, 0.5, ""), () -> auto.on);
	private final Setting.Range soft = when(range("Smoothing", "How softly a turn starts and settles", 1, 1, 10, 0.5, ""), () -> auto.on);
	private final Setting.Choice pick = when(choice("Target", "Which one goes first", 0, "Nearest", "Newest", "Crosshair"), () -> auto.on);
	private final Setting.Toggle sticky = when(toggle("Sticky target", "Stays on one until it is gone", true), () -> auto.on);
	private final Setting.Range reach = range("Range", "Never further than the game lets you reach", 4.5, 1, 4.5, 0.1, " m");
	private final Setting.Range delay = range("Delay", "From the moment it is placed", 0, 0, 20, 1, " ticks");
	private final Setting.Range between = range("Between two", "Pause before the next one", 1, 0, 20, 1, " ticks");
	private final Setting.Toggle water = toggle("Water", "", true);
	private final Setting.Toggle lava = toggle("Lava", "", true);
	private final Setting.Toggle webs = toggle("Cobwebs", "Puts a cobweb in its place when there is no empty bucket", true);

	/** Sources that appeared while you were watching, with the tick they were first and last seen. */
	private static final Map<BlockPos, int[]> FOUND = new HashMap<>();
	/** What you placed yourself. */
	private static final Map<BlockPos, int[]> OWN = new HashMap<>();
	private static ClientLevel world;

	private BlockPos target;
	private Vec3 spot;
	private boolean web;
	private int rest, idle;

	public AutoDrain() {
		super("Auto Drain", "Drains water and lava others place, with a bucket or a cobweb");
		presets(2, new String[] {"Smooth", "Balanced", "Fast"}, new double[][] {{5, 4, 7, 4}, {2, 2, 12, 2}, {0, 1, 18, 1}}, delay, between, pace, soft);
	}

	private static boolean source(BlockState s) {
		return s.getBlock() instanceof LiquidBlock && s.getFluidState().isSource();
	}

	private static int now() {
		return mc.player == null ? 0 : mc.player.tickCount;
	}

	private static void sameWorld() {
		if (world == mc.level) return;
		world = mc.level;
		FOUND.clear();
		OWN.clear();
	}

	/** The server changes one block; whole chunks do not come through here. */
	public static void changed(ClientLevel level, BlockPos pos, BlockState to) {
		if (mc.player == null || level != mc.level || !source(to)) return;
		sameWorld();
		if (source(level.getBlockState(pos)) || OWN.containsKey(pos)) return;
		// Two sources side by side make a third: it belongs to whoever placed those, and a lake refills itself.
		int quiet = 0;
		boolean own = false;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos beside = pos.relative(d);
			if (FOUND.containsKey(beside) || !source(level.getBlockState(beside))) continue;
			quiet++;
			own |= OWN.containsKey(beside);
		}
		if (quiet >= 2) {
			if (own) OWN.put(pos.immutable(), new int[] {now(), now()});
			return;
		}
		if (FOUND.size() < 256) FOUND.put(pos.immutable(), new int[] {now(), now()});
	}

	/** Right after a right click of yours: water or lava that is there now and came out of your bucket is yours. */
	public static void placed(ItemStack main, ItemStack off) {
		if (mc.player == null || !full(main) && !full(off)) return;
		sameWorld();
		if (!(Look.pick() instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
		for (BlockPos p : new BlockPos[] {hit.getBlockPos(), hit.getBlockPos().relative(hit.getDirection())}) {
			if (!source(mc.level.getBlockState(p)) || FOUND.containsKey(p)) continue;
			OWN.put(p.immutable(), new int[] {now(), now()});
		}
	}

	private static boolean full(ItemStack s) {
		return s.is(Items.WATER_BUCKET) || s.is(Items.LAVA_BUCKET);
	}

	/** Forgets what is gone. A short gap is kept, the server may put it back. */
	private static void tidy(Map<BlockPos, int[]> all) {
		int now = now();
		all.entrySet().removeIf(e -> {
			if (source(mc.level.getBlockState(e.getKey()))) e.getValue()[1] = now;
			return now - e.getValue()[1] > 20 || now < e.getValue()[1];
		});
	}

	private boolean wanted(BlockPos p) {
		if (!FOUND.containsKey(p) || OWN.containsKey(p)) return false;
		BlockState s = mc.level.getBlockState(p);
		return source(s) && (s.getFluidState().is(FluidTags.LAVA) ? lava.on : water.on);
	}

	private double limit(LocalPlayer self) {
		return Math.min(reach.get(), self.blockInteractionRange());
	}

	private static BlockHitResult clip(LocalPlayer self, Vec3 direction, double far, boolean fluids) {
		Vec3 eye = self.getEyePosition();
		return mc.level.clip(new ClipContext(eye, eye.add(direction.scale(far)), ClipContext.Block.OUTLINE, fluids ? ClipContext.Fluid.SOURCE_ONLY : ClipContext.Fluid.NONE, self));
	}

	/** The source a click along this direction would take, or null. */
	private BlockPos under(LocalPlayer self, Vec3 direction, boolean web) {
		BlockHitResult hit = clip(self, direction, limit(self), !web);
		if (hit.getType() != HitResult.Type.BLOCK) return null;
		BlockPos p = web ? hit.getBlockPos().relative(hit.getDirection()) : hit.getBlockPos();
		return wanted(p) ? p.immutable() : null;
	}

	/** Where to look so that the click reaches it: its surface for a bucket, a face around it for a cobweb. */
	private Vec3 point(LocalPlayer self, BlockPos p, boolean web) {
		Vec3 eye = self.getEyePosition(), middle = Vec3.atCenterOf(p), best = null;
		double least = Double.MAX_VALUE;
		if (!web) {
			for (double[] o : new double[][] {{0, 0.3, 0}, {0, 0, 0}, {0, -0.4, 0}, {0.35, 0.3, 0}, {-0.35, 0.3, 0}, {0, 0.3, 0.35}, {0, 0.3, -0.35}}) {
				Vec3 at = middle.add(o[0], o[1], o[2]);
				if (p.equals(under(self, at.subtract(eye).normalize(), false))) return at;
			}
			return null;
		}
		for (Direction d : Direction.values()) {
			Vec3 out = new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
			for (int i = 0; i < 5; i++) {
				double a = i == 1 ? 0.3 : i == 2 ? -0.3 : 0, b = i == 3 ? 0.3 : i == 4 ? -0.3 : 0;
				Vec3 at = middle.add(out.scale(0.5)).add(d.getAxis() == Direction.Axis.X ? new Vec3(0, a, b) : d.getAxis() == Direction.Axis.Y ? new Vec3(a, 0, b) : new Vec3(a, b, 0));
				double far = at.distanceTo(eye) + i * 0.01;
				if (far < least && p.equals(under(self, at.subtract(eye).normalize(), true))) {
					least = far;
					best = at;
				}
			}
		}
		return best;
	}

	private void choose(LocalPlayer self) {
		if (sticky.on && target != null && wanted(target) && (spot = point(self, target, web)) != null) return;
		target = null;
		spot = null;
		Vec3 eye = self.getEyePosition(), look = self.getLookAngle();
		double least = Double.MAX_VALUE;
		for (var e : FOUND.entrySet()) {
			BlockPos p = e.getKey();
			Vec3 to = Vec3.atCenterOf(p).subtract(eye);
			if (to.length() > limit(self) + 1 || !wanted(p)) continue;
			double score = pick.is("Nearest") ? to.length() : pick.is("Newest") ? -e.getValue()[0] : -to.normalize().dot(look);
			if (score >= least) continue;
			Vec3 at = point(self, p, web);
			if (at == null) continue;
			least = score;
			target = p;
			spot = at;
		}
	}

	void tick(LocalPlayer self) {
		sameWorld();
		tidy(FOUND);
		tidy(OWN);
		if (rest > 0) rest--;
		if (!enabled() || mc.gui.screen() != null || self.isUsingItem() || Modules.crossbowCart.running() || Modules.instantCart.running() || Modules.trap.running()) {
			quit();
			return;
		}
		int bucket = slot(s -> s.is(Items.BUCKET)), slot = bucket >= 0 ? bucket : webs.on ? slot(s -> s.is(Items.COBWEB)) : -1;
		web = bucket < 0;
		if (slot < 0 || FOUND.isEmpty()) {
			quit();
			return;
		}
		if (auto.on) {
			choose(self);
			if (target == null) {
				quit();
				return;
			}
			Look.gently(spot, silent.on, pace.get(), soft.get());
		} else {
			target = under(self, Look.sent(), web);
			spot = null;
			if (target == null) {
				quit();
				return;
			}
		}
		idle = 0;
		// The item is already in your hand while the turn is still going on.
		boolean ready = take(self, slot);
		int[] since = FOUND.get(target);
		if (!ready || rest > 0 || since == null || self.tickCount - since[0] < delay.i() || busy(self)) return;
		BlockPos hit = under(self, Look.sent(), web);
		if (hit == null) return;
		HitResult seen = Look.pick();
		// Somebody stands in front of the face: a cobweb would not go there.
		if (web && !(seen instanceof BlockHitResult)) return;
		use(self, seen);
		rest = between.i() + 1;
	}

	/** Gives your own item back shortly after the last one. */
	private void quit() {
		target = null;
		spot = null;
		if (++idle >= 2) giveBack();
	}

	@Override
	protected void onDisable() {
		target = null;
		spot = null;
		super.onDisable();
	}

	@Override
	public String status() {
		return target == null ? "" : web ? "cobweb" : "bucket";
	}

	@Override
	public void plan(dev.halcyon.visual.Guide.Plan p) {
		if (target == null) return;
		p.cell(target, 1, 0).step(web ? "Cobweb" : "Bucket", 0, 1);
		if (spot != null) p.aim(spot);
	}

	/** For the tests: how many foreign sources it knows. */
	public static int known() {
		return FOUND.size();
	}
}
