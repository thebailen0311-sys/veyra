package dev.halcyon.combat;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;
import dev.halcyon.misc.ClickBridge;
import java.util.function.Predicate;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * TNT minecart combos. A burning arrow sets a cart off at once, so everything comes down to order.
 * <ul>
 * <li>Crossbow: light a fire, rail and cart one block behind it, shoot through the flames.</li>
 * <li>Instant (Flame bow): let go of the bow first, then rail and cart while the arrow is on its way.</li>
 * </ul>
 * Both aim at the top of the block under the cart: the line there runs through the cart (and the fire),
 * so once the first aim is right no more turning is needed. Every step is a real right click along the
 * direction the server already has. It stays switched on; its trigger key, or your own shot, runs it once.
 */
public final class CartMacro extends Module {
	private enum Step { READY, FIRE, RAIL, CART, SHOOT, DONE }

	private final boolean crossbow;
	private final Setting.Choice place = choice("Place", "", 0, "At opponent", "At crosshair");
	private final Setting.Toggle silent = toggle("Silent aim", "Your camera stays where it is", false);
	private final Setting.Range speed = when(range("Aim speed", "Top turning speed on the way down", 10, 1, 10, 0.5, ""), Rotations::own);
	private final Setting.Range smoothing = when(range("Smoothing", "How softly the aim starts and stops", 2, 1, 10, 0.5, ""), Rotations::own);
	private final Setting.Range safety = range("Safe distance", "Refuses to place a cart closer than this", 2.8, 1.5, 4, 0.1, " m");
	private Setting.Range draw, fireDelay, shotDelay;
	private Setting.Choice when;
	private final Setting.Bind trigger = bind("Trigger key", "Runs it once while the module is on");
	private Setting.Range railDelay, cartDelay;

	private Step step = Step.DONE;
	private BlockPos cart, fire;
	private int from = -1, wait, age;
	private boolean holding;
	private String state = "";

	public CartMacro(boolean crossbow) {
		super(crossbow ? "Crossbow Cart" : "Instant Cart", crossbow ? "Fire, rail, cart, shot through the flames" : "Flame bow shot, then rail and cart under it", Category.COMBAT, false);
		this.crossbow = crossbow;
		bold();
		if (!crossbow) when = choice("Runs on", "On shoot drops rail and cart the moment you let go of your Flame bow", 1, "Trigger key", "On shoot", "Both");
		if (crossbow) fireDelay = range("Fire delay", "", 1, 0, 10, 1, " ticks");
		else draw = when(range("Draw", "How long the macro pulls the bow itself", 9, 8, 24, 1, " ticks"), () -> !when.is("On shoot"));
		// With the bow the arrow is already flying, so rail and cart have to follow in the same tick.
		if (crossbow) {
			railDelay = range("Rail delay", "", 0, 0, 10, 1, " ticks");
			cartDelay = range("Cart delay", "", 0, 0, 10, 1, " ticks");
		}
		String[] names = {"Smooth", "Balanced", "Fast"};
		if (crossbow) {
			shotDelay = range("Shot delay", "", 1, 0, 10, 1, " ticks");
			presets(2, names, new double[][] {{4, 5, 4, 4, 4, 4}, {8, 2, 1, 1, 1, 1}, {10, 1, 0, 0, 0, 1}}, speed, smoothing, fireDelay, railDelay, cartDelay, shotDelay);
		} else {
			presets(2, names, new double[][] {{4, 5, 20}, {8, 2, 12}, {10, 1, 9}}, speed, smoothing, draw);
		}
	}

	/** True from the trigger until the cart is down. */
	public boolean running() {
		return enabled() && step != Step.DONE;
	}

	/** One run. */
	public void start() {
		if (!enabled() || running()) return;
		step = Step.READY;
		cart = fire = null;
		from = -1;
		wait = age = 0;
		state = "";
	}

	@Override
	public void pressed(int key) {
		if (key == trigger.key && (crossbow || !when.is("On shoot"))) start();
	}

	@Override
	public String status() {
		return state;
	}

	@Override
	protected void onDisable() {
		rest();
	}

	/** Gives the hands back and waits for the next trigger. */
	private void rest() {
		if (holding) mc.options.keyUse.setDown(Keys.held(mc.options.keyUse));
		holding = false;
		if (from >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(from);
		from = -1;
		step = Step.DONE;
		state = "";
	}

	/** You let go of a drawn Flame bow this very tick: shoot, then rail and cart before the arrow lands. */
	private boolean shot(LocalPlayer self) {
		if (crossbow || when.is("Trigger key") || !self.isUsingItem() || mc.options.keyUse.isDown() || self.getTicksUsingItem() < 3) return false;
		if (!(self.getUseItem().getItem() instanceof BowItem) || !HitSwap.has(self.getUseItem(), Enchantments.FLAME)) return false;
		if (find(s -> s.is(ItemTags.RAILS)) < 0 || find(s -> s.is(Items.TNT_MINECART)) < 0) return false;
		start();
		// Where you are looking counts first; the arrow is going there.
		boolean spot = mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && fits(self, hit.getBlockPos(), null) || choose(self);
		if (!spot) {
			rest();
			return false;
		}
		from = self.getInventory().getSelectedSlot();
		mc.gameMode.releaseUsingItem(self);
		step = Step.RAIL;
		return true;
	}

	private void finished() {
		step = Step.DONE;
		dev.halcyon.hud.Toasts.success(name, "Cart set off");
		stop(null);
	}

	private void stop(String why) {
		if (why != null && mc.player != null) {
			dev.halcyon.hud.Toasts.fail(name, why);
		}
		rest();
	}

	private static int find(Predicate<ItemStack> wanted) {
		return HitSwap.slot(wanted);
	}

	void tick(LocalPlayer self) {
		if (!enabled() || mc.gui.screen() != null) return;
		if (step == Step.DONE && !shot(self)) return;
		if (++age > 100) {
			stop("gave up, the line never cleared");
			return;
		}
		int weapon = find(s -> crossbow ? s.getItem() instanceof CrossbowItem : s.getItem() instanceof BowItem && HitSwap.has(s, Enchantments.FLAME));
		int rail = find(s -> s.is(ItemTags.RAILS)), minecart = find(s -> s.is(Items.TNT_MINECART));
		int lighter = crossbow ? find(s -> s.is(Items.FLINT_AND_STEEL) || s.is(Items.FIRE_CHARGE)) : 0;
		if (step == Step.READY || step == Step.FIRE) {
			String missing = weapon < 0 ? crossbow ? "a crossbow" : "a Flame bow" : rail < 0 ? "a rail" : minecart < 0 ? "a TNT minecart" : lighter < 0 ? "flint and steel" : null;
			if (missing != null) {
				stop("you need " + missing + " in your hotbar");
				return;
			}
		}
		if (from < 0) from = self.getInventory().getSelectedSlot();
		if (wait > 0) {
			wait--;
			Look.toward(aim(step == Step.FIRE ? fire : cart), silent.on, speed.get() + 10, smoothing.get());
			return;
		}

		switch (step) {
			case READY -> {
				if (cart == null && !choose(self)) {
					stop("no free spot in reach");
					return;
				}
				if (crossbow) {
					self.getInventory().setSelectedSlot(weapon);
					Look.toward(aim(fire), silent.on, speed.get() + 10, smoothing.get());
					if (CrossbowItem.isCharged(self.getInventory().getItem(weapon))) {
						hold(false);
						next(Step.FIRE, fireDelay);
					} else {
						state = "loading";
						hold(true);
					}
				} else {
					state = "drawing";
					self.getInventory().setSelectedSlot(weapon);
					Look.toward(aim(cart), silent.on, speed.get() + 10, smoothing.get());
					hold(true);
					if (self.isUsingItem() && self.getTicksUsingItem() >= draw.i() && sees(cart) && Look.settled(aim(cart), 1.2)) {
						// The arrow leaves first; rail and cart are down before it gets there.
						hold(false);
						mc.gameMode.releaseUsingItem(self);
						next(Step.RAIL, railDelay);
					}
				}
			}
			case FIRE -> {
				state = "fire";
				Look.toward(aim(fire), silent.on, speed.get() + 10, smoothing.get());
				if (mc.level.getBlockState(fire.above()).is(BlockTags.FIRE)) step = Step.RAIL;
				else if (sees(fire)) {
					use(self, lighter);
					next(Step.RAIL, railDelay);
				}
			}
			case RAIL -> {
				state = "rail";
				Look.toward(aim(cart), silent.on, speed.get() + 10, smoothing.get());
				if (crossbow && !mc.level.getBlockState(fire.above()).is(BlockTags.FIRE)) {
					stop("the fire went out");
					return;
				}
				if (mc.level.getBlockState(cart.above()).is(BlockTags.RAILS)) step = Step.CART;
				else if (sees(cart)) {
					use(self, rail);
					next(Step.CART, cartDelay);
				}
			}
			case CART -> {
				state = "cart";
				Look.toward(aim(cart), silent.on, speed.get() + 10, smoothing.get());
				if (sees(cart)) {
					use(self, minecart);
					if (crossbow) next(Step.SHOOT, shotDelay);
					else finished();
				}
			}
			case SHOOT -> {
				state = "shot";
				Look.toward(aim(cart), silent.on, speed.get() + 10, smoothing.get());
				self.getInventory().setSelectedSlot(weapon);
				if (!Look.settled(aim(cart), 1.2)) return;
				// Along the same line, straight through the fire.
				mc.hitResult = Look.pick();
				((ClickBridge) mc).halcyon$use();
				finished();
			}
			default -> stop(null);
		}
		// Steps without a pause between them belong to the same tick.
		if (advanced && running() && wait == 0) {
			advanced = false;
			tick(self);
		}
		advanced = false;
	}

	private boolean advanced;

	private void next(Step to, Setting.Range delay) {
		step = to;
		wait = delay == null ? 0 : delay.i();
		advanced = wait == 0;
	}

	private void hold(boolean on) {
		mc.options.keyUse.setDown(on);
		holding = on;
	}

	/** A right click with this slot along the direction the server has. */
	private void use(LocalPlayer self, int slot) {
		self.getInventory().setSelectedSlot(slot);
		mc.hitResult = Look.pick();
		((ClickBridge) mc).halcyon$use();
	}

	/** Middle of the top face of the block. */
	private static Vec3 aim(BlockPos block) {
		return new Vec3(block.getX() + 0.5, block.getY() + 1, block.getZ() + 0.5);
	}

	/** Would a click land on top of this block, or on the rail already lying there? */
	private boolean sees(BlockPos block) {
		if (!(Look.pick() instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return false;
		return hit.getBlockPos().equals(block) && hit.getDirection() == Direction.UP
			|| hit.getBlockPos().equals(block.above()) && mc.level.getBlockState(hit.getBlockPos()).is(BlockTags.RAILS);
	}

	private boolean choose(LocalPlayer self) {
		LivingEntity foe = place.is("At opponent") ? Targets.nearCrosshair(6.5, 60) : null;
		if (foe == null) {
			return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && fits(self, hit.getBlockPos(), null);
		}
		BlockPos best = null, feet = BlockPos.containing(foe.getX(), foe.getY() - 0.3, foe.getZ());
		double bestScore = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(feet.offset(-2, -1, -2), feet.offset(2, 1, 2))) {
			double score = aim(p).distanceTo(foe.position());
			if (score < bestScore && fits(self, p, foe)) {
				bestScore = score;
				best = p.immutable();
			}
		}
		// The last call to fits() may have been for another block.
		return best != null && fits(self, best, foe);
	}

	/** Checks room for the cart, reach, a clear line, and for the crossbow a cell on that line for the fire. */
	private boolean fits(LocalPlayer self, BlockPos block, LivingEntity foe) {
		if (!floor(block) || !open(block.above())) return false;
		Vec3 eye = self.getEyePosition(), to = aim(block);
		if (to.distanceTo(eye) > self.blockInteractionRange() - 0.1 || to.distanceTo(self.position()) < safety.get()) return false;
		if (foe != null && foe.getBoundingBox().inflate(0.1).clip(eye, to).isPresent()) return false;
		var line = mc.level.clip(new net.minecraft.world.level.ClipContext(eye, to.add(0, 0.01, 0), net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, self));
		if (line.getType() != HitResult.Type.MISS && !line.getBlockPos().equals(block)) return false;
		cart = block.immutable();
		if (!crossbow) return true;
		Vec3 back = eye.subtract(to).normalize();
		for (double t = 0.3; t < 3; t += 0.05) {
			BlockPos cell = BlockPos.containing(to.add(back.scale(t)).add(0, 0.01, 0));
			if (cell.equals(cart.above())) continue;
			// Only the first cell in front of the cart, and only if the arrow crosses it low enough to be in it.
			if (cell.getY() != cart.getY() + 1 || !floor(cell.below()) || !open(cell)) return false;
			fire = cell.below().immutable();
			return aim(fire).distanceTo(self.position()) > 1.1;
		}
		return false;
	}

	private static boolean floor(BlockPos p) {
		return mc.level.getBlockState(p).isFaceSturdy(mc.level, p, Direction.UP);
	}

	private static boolean open(BlockPos p) {
		BlockState s = mc.level.getBlockState(p);
		return s.canBeReplaced() && s.getFluidState().isEmpty() || s.is(BlockTags.RAILS) || s.is(BlockTags.FIRE);
	}
}
