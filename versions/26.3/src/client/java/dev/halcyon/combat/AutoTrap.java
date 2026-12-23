package dev.halcyon.combat;

import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.hud.Toasts;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Closes somebody in with obsidian: the sides at feet and head, the roof, and holes in the floor. What is already
 * solid, like the walls of a corner, stays as it is. One normal right click per block, on a face you can really see.
 */
public final class AutoTrap extends CrystalModules.Hands {
	private final Setting.Bind trigger = bind("Trigger key", "Keyboard or mouse; the module has to be on");
	private final Setting.Choice mode = choice("Key", "Press runs until they are closed in or you press again, Hold only while the key is down", 0, "Press", "Hold");
	private final Setting.Toggle silent = toggle("Silent aim", "Your camera stays where it is", true);
	private final Setting.Range pace = range("Aim speed", "", 18, 1, 20, 0.5, "");
	private final Setting.Range soft = range("Smoothing", "How softly a turn starts and settles", 1, 1, 10, 0.5, "");
	private final Setting.Range delay = range("Delay", "Between two blocks", 0, 0, 10, 1, " ticks");
	private final Setting.Choice pick = choice("Target", "", 0, "Crosshair", "Nearest");
	private final Setting.Range reach = range("Range", "How far away they may be when you press the key", 4, 1, 4.5, 0.1, " m");
	private final Setting.Toggle roof = toggle("Roof", "", true);
	private final Setting.Toggle jump = when(toggle("Jump for the roof", "The top of the walls is above your eyes, so a jump is needed to place on it", true), () -> roof.on);
	private final Setting.Toggle floor = toggle("Close the floor", "Fills holes under them", true);
	private final Setting.Toggle any = toggle("Other blocks when out", "Goes on with other full blocks when there is no obsidian left", false);
	private final Setting.Toggle mobs = toggle("Mobs too", "", true);

	private LivingEntity target;
	private BlockPos now;
	private Vec3 spot;
	private boolean jumped;
	private int wait, age, stuck;

	public AutoTrap() {
		super("Auto Trap", "One key: closes your opponent in with obsidian from all sides");
		presets(2, new String[] {"Smooth", "Balanced", "Fast"}, new double[][] {{3, 8, 4}, {1, 13, 2}, {0, 18, 1}}, delay, pace, soft);
	}

	public boolean running() {
		return target != null;
	}

	@Override
	public void pressed(int key) {
		if (key < 0 || key != trigger.key || mc.player == null || mc.gui.screen() != null) return;
		if (running()) {
			stop();
			return;
		}
		target = find(mc.player);
		if (target == null) {
			Toasts.fail(name, "nobody close enough");
			return;
		}
		wait = age = stuck = 0;
		now = null;
	}

	private LivingEntity find(LocalPlayer self) {
		if (pick.is("Crosshair")) return Targets.nearCrosshair(reach.get() + 0.5, 100, mobs.on);
		LivingEntity best = null;
		for (Entity e : mc.level.getEntities(self, self.getBoundingBox().inflate(reach.get()), e -> Targets.valid(e, true, mobs.on, false))) {
			if (self.distanceTo(e) <= reach.get() && self.hasLineOfSight(e) && (best == null || self.distanceTo(e) < self.distanceTo(best))) best = (LivingEntity) e;
		}
		return best;
	}

	private void stop() {
		target = null;
		now = null;
		spot = null;
		release();
		giveBack();
	}

	private void release() {
		if (jumped) mc.options.keyJump.setDown(Keys.held(mc.options.keyJump));
		jumped = false;
	}

	@Override
	protected void onDisable() {
		stop();
	}

	/** Whether nobody gets through here any more, or nothing can be put here. */
	private static boolean shut(BlockPos p) {
		return !mc.level.getBlockState(p).canBeReplaced();
	}

	private static boolean room(BlockPos p) {
		return mc.level.getEntities((Entity) null, new AABB(p), e -> e.blocksBuilding && e.isAlive()).isEmpty();
	}

	/** The columns they stand in: one, or up to four between blocks. */
	private static List<BlockPos> columns(LivingEntity e) {
		AABB b = e.getBoundingBox().deflate(0.001, 0, 0.001);
		int y = Mth.floor(b.minY + 0.01);
		List<BlockPos> all = new ArrayList<>();
		for (int x = Mth.floor(b.minX); x <= Mth.floor(b.maxX); x++) for (int z = Mth.floor(b.minZ); z <= Mth.floor(b.maxZ); z++) all.add(new BlockPos(x, y, z));
		return all;
	}

	private static double flat(Vec3 eye, BlockPos p) {
		double x = p.getX() + 0.5 - eye.x, z = p.getZ() + 0.5 - eye.z;
		return Math.sqrt(x * x + z * z);
	}

	/** Everything still open: holes in the floor, then the sides with the far ones first, the roof last. */
	private List<BlockPos> open(Vec3 eye) {
		List<BlockPos> inside = columns(target), sides = new ArrayList<>(), all = new ArrayList<>();
		if (floor.on) for (BlockPos p : inside) if (!shut(p.below())) all.add(p.below());
		for (int up = 0; up < 2; up++) {
			for (BlockPos p : inside) {
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos side = p.relative(d);
					if (!inside.contains(side) && !sides.contains(side.above(up)) && !shut(side.above(up))) sides.add(side.above(up));
				}
			}
		}
		int low = inside.getFirst().getY();
		sides.sort(java.util.Comparator.comparingDouble(p -> (p.getY() - low) * 0.3 - flat(eye, p)));
		all.addAll(sides);
		if (roof.on) for (BlockPos p : inside) if (!shut(p.above(2))) all.add(p.above(2));
		return all;
	}

	/** Where a block goes that is placed with this click. */
	private static BlockPos lands(BlockHitResult hit) {
		return mc.level.getBlockState(hit.getBlockPos()).canBeReplaced() ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
	}

	/** A click on these opens or changes them instead of placing. */
	private static boolean reacts(BlockPos p) {
		BlockState s = mc.level.getBlockState(p);
		return mc.level.getBlockEntity(p) != null || s.is(Blocks.CRAFTING_TABLE) || s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock || s.getBlock() instanceof net.minecraft.world.level.block.TrapDoorBlock
			|| s.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock || s.getBlock() instanceof net.minecraft.world.level.block.AnvilBlock || s.getBlock() instanceof net.minecraft.world.level.block.ButtonBlock || s.getBlock() instanceof net.minecraft.world.level.block.LeverBlock;
	}

	/** A point on a neighbouring face you can see and reach from here, so that a click there fills the cell. */
	private static Vec3 point(LocalPlayer self, Vec3 eye, BlockPos cell) {
		if (shut(cell) || !room(cell)) return null;
		double far = self.blockInteractionRange();
		if (Vec3.atCenterOf(cell).distanceTo(eye) > far + 1) return null;
		List<AABB> bodies = new ArrayList<>();
		for (Entity e : mc.level.getEntities(self, self.getBoundingBox().inflate(6), Entity::isPickable)) bodies.add(e.getBoundingBox().inflate(e.getPickRadius() + 0.02));
		Vec3 middle = Vec3.atCenterOf(cell), best = null;
		double least = Double.MAX_VALUE;
		for (Direction d : Direction.values()) {
			BlockPos support = cell.relative(d);
			if (mc.level.getBlockState(support).canBeReplaced() || reacts(support)) continue;
			Vec3 out = new Vec3(d.getStepX(), d.getStepY(), d.getStepZ()), centre = middle.add(out.scale(0.5));
			if (eye.subtract(centre).dot(out) > -0.03) continue;
			for (int i = 0; i < 9; i++) {
				double a = (i % 3 - 1) * 0.4, b = (i / 3 - 1) * 0.4;
				Vec3 at = centre.add(d.getAxis() == Direction.Axis.X ? new Vec3(0, a, b) : d.getAxis() == Direction.Axis.Y ? new Vec3(a, 0, b) : new Vec3(a, b, 0));
				double way = at.distanceTo(eye);
				// Close to the middle of a face is the calmest spot to aim at.
				double score = way + (Math.abs(a) + Math.abs(b)) * 0.5;
				if (way > far - 0.05 || score >= least) continue;
				Vec3 end = eye.add(at.subtract(eye).normalize().scale(far));
				BlockHitResult hit = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, self));
				if (hit.getType() != HitResult.Type.BLOCK || !lands(hit).equals(cell) || reacts(hit.getBlockPos())) continue;
				Vec3 stop = hit.getLocation();
				if (bodies.stream().anyMatch(box -> box.contains(eye) || box.clip(eye, stop).isPresent())) continue;
				least = score;
				best = at;
			}
		}
		return best;
	}

	/** Something to hold on to for a cell that touches nothing yet; for the roof that is a block on top of a wall. */
	private BlockPos helper(LocalPlayer self, Vec3 eye, BlockPos cell, List<BlockPos> inside) {
		BlockPos best = null;
		double most = -1;
		for (Direction d : Direction.values()) {
			BlockPos h = cell.relative(d);
			if (d == Direction.UP || shut(h) || inside.contains(h) || inside.contains(h.below())) continue;
			Vec3 out = new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
			// Its face towards the cell has to be one you will see.
			if (eye.subtract(Vec3.atCenterOf(cell).add(out.scale(0.5))).dot(out) > -0.03 || flat(eye, h) <= most || point(self, eye, h) == null) continue;
			most = flat(eye, h);
			best = h;
		}
		return best;
	}

	private int item() {
		int stone = slot(s -> s.is(Items.OBSIDIAN) || s.is(Items.CRYING_OBSIDIAN));
		Predicate<ItemStack> other = s -> s.getItem() instanceof BlockItem b && !(b.getBlock() instanceof FallingBlock) && b.getBlock().defaultBlockState().isCollisionShapeFullBlock(mc.level, BlockPos.ZERO) && b.getBlock() != Blocks.TNT;
		return stone >= 0 || !any.on ? stone : slot(other);
	}

	void tick(LocalPlayer self) {
		if (jumped) release();
		if (!running()) return;
		if (!enabled() || mc.gui.screen() != null || mode.is("Hold") && !Modules.held(trigger.key)) {
			stop();
			return;
		}
		if (!target.isAlive() || target.isRemoved() || self.distanceTo(target) > 6.5) {
			Toasts.fail(name, "they got away");
			stop();
			return;
		}
		Vec3 eye = self.getEyePosition();
		List<BlockPos> all = open(eye);
		if (all.isEmpty()) {
			Toasts.success(name, "Closed in " + target.getName().getString());
			stop();
			return;
		}
		if (++age > 140) {
			Toasts.fail(name, all.size() + (all.size() == 1 ? " spot" : " spots") + " could not be reached");
			stop();
			return;
		}
		int slot = item();
		if (slot < 0) {
			Toasts.fail(name, "no obsidian in your hotbar");
			stop();
			return;
		}
		// Stays on one spot until it is filled, so the aim never jumps back and forth.
		spot = now != null && !shut(now) ? point(self, eye, now) : null;
		if (spot == null) {
			now = null;
			for (BlockPos p : all) {
				if ((spot = point(self, eye, p)) == null) continue;
				now = p;
				break;
			}
		}
		if (now == null) {
			List<BlockPos> inside = columns(target);
			for (BlockPos p : all) {
				if ((now = helper(self, eye, p, inside)) == null) continue;
				spot = point(self, eye, now);
				break;
			}
		}
		boolean ready = take(self, slot);
		if (spot == null) {
			now = null;
			if (jump.on && roof.on && self.onGround() && ++stuck > 1) {
				mc.options.keyJump.setDown(true);
				jumped = true;
				stuck = 0;
			}
			return;
		}
		stuck = 0;
		Look.gently(spot, silent.on, pace.get(), soft.get());
		if (wait > 0) {
			wait--;
			return;
		}
		if (!ready || busy(self)) return;
		// Only when the aim the server has is really on it.
		if (!(Look.pick() instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
		BlockPos to = lands(hit);
		if (!to.equals(now) && !all.contains(to) || !room(to) || reacts(hit.getBlockPos())) return;
		use(self, hit);
		wait = delay.i();
	}

	@Override
	public String status() {
		return running() ? "closing" : "";
	}

	@Override
	public void plan(dev.halcyon.visual.Guide.Plan p) {
		if (!running() || mc.player == null) return;
		List<BlockPos> all = open(mc.player.getEyePosition());
		for (BlockPos c : all) p.cell(c, 1, c.equals(now) ? 0 : 1);
		p.target(target).step(all.size() + " left", 0, 1);
		if (spot != null) p.aim(spot);
	}
}
