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
 * <li>Instant (Flame bow): rail first, draw, let go, and the cart while the arrow is on its way.</li>
 * </ul>
 * Both aim at the top of the block under the cart: the line there runs through the cart (and the fire),
 * so once the first aim is right no more turning is needed. Every item is really taken into the hand, held, and
 * only then clicked, never more than one click in a tick. It stays switched on; its trigger key, or your own shot, runs it once.
 */
public final class CartMacro extends Module {
	private enum Step { READY, FIRE, RAIL, DRAW, CART, SHOOT, DONE }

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
	private Setting.Range hold;
	private Setting.Toggle refill;
	private Setting.Range refillSlot;
	private int since;

	private Step step = Step.DONE;
	private BlockPos cart, fire;
	private int from = -1, wait, age;
	private boolean holding;
	private String state = "";

	public CartMacro(boolean crossbow) {
		super(crossbow ? "Crossbow Cart" : "Instant Cart", crossbow ? "Fire, rail, cart, shot through the flames" : "Rail, Flame bow shot, and the cart under the arrow", Category.COMBAT, false);
		this.crossbow = crossbow;
		bold();
		if (!crossbow) when = choice("Runs on", "On shoot lays the rail as you draw your Flame bow and drops the cart when you let go; short draws work best", 1, "Trigger key", "On shoot", "Both");
		if (crossbow) fireDelay = delay("Fire delay", "", 50, 0, 500);
		else draw = when(range("Extra draw", "The macro picks a draw that fits the distance; this adds to it", 0, 0, 5, 1, " ticks"), () -> !when.is("On shoot"));
		if (crossbow) {
			railDelay = delay("Rail delay", "", 0, 0, 500);
			cartDelay = delay("Cart delay", "", 0, 0, 500);
		}
		hold = delay("Hold before click", "How long an item is in your hand before it is used", 50, 50, 250);
		refill = toggle("Fetch from inventory", "Opens your inventory for a TNT cart or rail that is not in the hotbar", true);
		refillSlot = when(range("Fetch into slot", "When no hotbar slot is empty", 8, 1, 9, 1, ""), () -> refill.on);
		String[] names = {"Smooth", "Balanced", "Fast"};
		if (crossbow) {
			shotDelay = delay("Shot delay", "", 50, 0, 500);
			presets(2, names, new double[][] {{4, 5, 4, 4, 4, 4}, {8, 2, 1, 1, 1, 1}, {10, 1, 0, 0, 0, 0}}, speed, smoothing, fireDelay, railDelay, cartDelay, shotDelay);
		} else {
			presets(2, names, new double[][] {{4, 5, 2}, {8, 2, 1}, {10, 1, 0}}, speed, smoothing, draw);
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
		wait = age = clear = 0;
		since = -1;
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

	@Override
	public void plan(dev.halcyon.visual.Guide.Plan p) {
		if (!running() || cart == null || mc.player == null) return;
		BlockPos spot = cart.above();
		boolean rails = mc.level.getBlockState(spot).is(BlockTags.RAILS);
		if (crossbow && fire != null) {
			boolean burns = mc.level.getBlockState(fire.above()).is(BlockTags.FIRE);
			int now = switch (step) {
				case READY -> 0;
				case FIRE -> 1;
				case RAIL -> 2;
				case CART -> 3;
				default -> 4;
			};
			p.step(new String[] {"Load", "Fire", "Rail", "Cart", "Shoot"}[now], now, 5);
			p.cell(fire.above(), 0.9, burns ? -1 : now <= 1 ? 0 : 1).cell(spot, now < 3 ? 0.14 : 0.72, now == 2 || now == 3 ? 0 : now > 3 ? -1 : 1);
			p.aim(aim(now <= 1 ? fire : cart));
		} else {
			int now = switch (step) {
				case DRAW -> 1;
				case CART -> 2;
				default -> 0;
			};
			p.step(new String[] {"Rail", "Draw", "Cart"}[now], now, 3).cell(spot, rails ? 0.72 : 0.14, 0).aim(aim(cart));
		}
		if (place.is("At opponent")) p.target(Targets.nearCrosshair(6.5, 60));
	}

	/** Gives the hands back and waits for the next trigger. */
	private void rest() {
		if (holding) mc.options.keyUse.setDown(Keys.held(mc.options.keyUse));
		holding = false;
		if (from >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(from);
		from = -1;
		step = Step.DONE;
		shooting = yours = false;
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
		from = HitSwap.home(self);
		mc.gameMode.releaseUsingItem(self);
		shooting = true;
		boolean lies = mc.level.getBlockState(cart.above()).is(BlockTags.RAILS);
		take(self, find(lies ? s -> s.is(Items.TNT_MINECART) : s -> s.is(ItemTags.RAILS)));
		step = lies ? Step.CART : Step.RAIL;
		return true;
	}

	private void finished() {
		if (hasty) dev.halcyon.hud.Toasts.fail(name, "drawn too far for this distance, let go earlier");
		hasty = false;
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
		if (!enabled() || mc.gui.screen() != null || Refill.running()) return;
		if (step == Step.DONE && !prepare(self) && !shot(self)) return;
		if (yours && step == Step.DRAW) age = 0;
		if (++age > 120) {
			stop("gave up, the line never cleared");
			return;
		}
		if ((step == Step.READY || step == Step.FIRE) && refill.on) {
			for (Predicate<ItemStack> item : java.util.List.<Predicate<ItemStack>>of(s -> s.is(Items.TNT_MINECART), s -> s.is(ItemTags.RAILS))) {
				if (find(item) >= 0 || !Refill.has(self, item)) continue;
				hold(false);
				Refill.fetch(self, item, refillSlot.i() - 1);
				return;
			}
		}
		int weapon = find(s -> crossbow ? s.getItem() instanceof CrossbowItem : s.getItem() instanceof BowItem && HitSwap.has(s, Enchantments.FLAME));
		int rail = find(s -> s.is(ItemTags.RAILS)), minecart = find(s -> s.is(Items.TNT_MINECART));
		int lighter = crossbow ? find(s -> s.is(Items.FLINT_AND_STEEL) || s.is(Items.FIRE_CHARGE)) : 0;
		if (step == Step.READY || step == Step.FIRE) {
			String missing = weapon < 0 ? crossbow ? "a crossbow" : "a Flame bow" : rail < 0 ? "a rail" : minecart < 0 ? "a TNT minecart" : lighter < 0 ? "flint and steel" : null;
			if (missing != null) {
				stop("you need " + missing);
				return;
			}
		}
		if (from < 0) from = HitSwap.home(self);
		renew(self);
		if (cart != null) Look.toward(point(self, step == Step.FIRE || step == Step.READY && crossbow ? fire : cart), silent.on, speed.get() + 10, smoothing.get());
		if (wait > 0) {
			wait--;
			return;
		}
		switch (step) {
			case READY -> {
				if (cart == null && !choose(self)) {
					// People move; a spot that is taken now may be free in a moment.
					if (age > 14) stop("no free spot in reach");
					return;
				}
				if (!crossbow) {
					take(self, rail);
					step = Step.RAIL;
					return;
				}
				take(self, weapon);
				if (CrossbowItem.isCharged(self.getInventory().getItem(weapon))) {
					hold(false);
					take(self, lighter);
					next(Step.FIRE, fireDelay);
				} else {
					state = "loading";
					hold(true);
				}
			}
			case FIRE -> {
				state = "fire";
				if (mc.level.getBlockState(fire.above()).is(BlockTags.FIRE) || sees(fire) && click(self, lighter)) {
					take(self, rail);
					next(Step.RAIL, railDelay);
				}
			}
			case RAIL -> {
				state = "rail";
				if (crossbow && !mc.level.getBlockState(fire.above()).is(BlockTags.FIRE)) {
					stop("the fire went out");
					return;
				}
				if (mc.level.getBlockState(cart.above()).is(BlockTags.RAILS) || sees(cart) && click(self, rail)) {
					boolean draws = !crossbow && !shooting;
					take(self, draws ? weapon : minecart);
					next(draws ? Step.DRAW : Step.CART, cartDelay);
				}
			}
			case DRAW -> {
				state = "drawing";
				if (!held(self, weapon)) return;
				if (yours && !self.isUsingItem() && !Keys.held(mc.options.keyUse)) {
					stop(null);
					return;
				}
				hold(true);
				if (self.isUsingItem() && (yours ? !Keys.held(mc.options.keyUse) && self.getTicksUsingItem() >= 8 : self.getTicksUsingItem() >= pull(self)) && Look.settled(point(self, cart), 1.2) && (!blocked(self, aim(cart), 0.33) || age > 100)) {
					// The arrow is on its way; the cart is under it before it gets there.
					hold(false);
					hasty = yours && pace(self.getTicksUsingItem()) * 2 > aim(cart).distanceTo(self.getEyePosition()) + 0.6;
					mc.gameMode.releaseUsingItem(self);
					take(self, minecart);
					next(Step.CART, null);
				}
			}
			case CART -> {
				state = "cart";
				if (!sees(cart) || !click(self, minecart)) return;
				if (crossbow) {
					take(self, weapon);
					next(Step.SHOOT, shotDelay);
				} else finished();
			}
			case SHOOT -> {
				state = "shot";
				if (!Look.settled(aim(cart), 1.2) || !held(self, weapon) || Combat.acted() || blocked(self, aim(cart), 0.33) && ++clear < 25) return;
				// Along the same line, straight through the fire.
				mc.hitResult = Look.pick();
				((ClickBridge) mc).halcyon$use();
				finished();
			}
			default -> stop(null);
		}
	}

	/** You shot yourself; rail and cart follow. */
	private boolean shooting;
	/** You are drawing: the shot leaves when you let go. */
	private boolean yours;
	private int clear;
	/** The arrow was faster than any hand with a cart. */
	private boolean hasty;

	/** The first moment you pull the bow: rail down, bow back, and the draw goes on while you hold the button. */
	private boolean prepare(LocalPlayer self) {
		if (crossbow || when.is("Trigger key") || !self.isUsingItem() || self.getTicksUsingItem() > 2 || !Keys.held(mc.options.keyUse)) return false;
		if (!(self.getUseItem().getItem() instanceof BowItem) || !HitSwap.has(self.getUseItem(), Enchantments.FLAME)) return false;
		Predicate<ItemStack> minecart = s -> s.is(Items.TNT_MINECART), rail = s -> s.is(ItemTags.RAILS);
		if (find(minecart) < 0 && !(refill.on && Refill.has(self, minecart)) || find(rail) < 0 && !(refill.on && Refill.has(self, rail))) return false;
		if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK || !fits(self, hit.getBlockPos(), null)) return false;
		BlockPos spot = cart;
		start();
		cart = spot;
		yours = true;
		from = HitSwap.home(self);
		// This short a pull shoots nothing.
		mc.options.keyUse.setDown(false);
		mc.gameMode.releaseUsingItem(self);
		return true;
	}

	private void next(Step to, Setting.Range delay) {
		step = to;
		wait = delay == null ? 0 : delay.i();
	}

	/** Puts the item into the hand. From the next tick on it can be used. */
	private void take(LocalPlayer self, int slot) {
		if (slot < 0 || self.getInventory().getSelectedSlot() == slot && since >= 0) return;
		self.getInventory().setSelectedSlot(slot);
		since = self.tickCount;
	}

	private boolean held(LocalPlayer self, int slot) {
		take(self, slot);
		return self.tickCount - since >= hold.i();
	}

	/** One right click with this item, once it has been in the hand long enough. */
	private boolean click(LocalPlayer self, int slot) {
		if (!held(self, slot) || Combat.acted()) return false;
		mc.hitResult = Look.pick();
		if (mc.hitResult instanceof BlockHitResult bhr && bhr.getLocation().distanceTo(self.getEyePosition()) > self.blockInteractionRange()) return false;
		((ClickBridge) mc).halcyon$use();
		return true;
	}

	private void hold(boolean on) {
		mc.options.keyUse.setDown(on);
		holding = on;
	}

	/** Nothing is down yet and the spot has gone bad, out of reach or behind someone: pick another one. */
	private void renew(LocalPlayer self) {
		boolean early = step == Step.READY || step == Step.FIRE || step == Step.RAIL && !crossbow;
		if (!early || cart == null || yours) return;
		if (crossbow && step == Step.FIRE && mc.level.getBlockState(fire.above()).is(BlockTags.FIRE)) return;
		BlockPos wasCart = cart, wasFire = fire;
		if (fits(self, cart, null) && !blocked(self, aim(cart), 0.35)) return;
		if (!choose(self)) {
			cart = wasCart;
			fire = wasFire;
		}
	}

	/** Someone stands in the way of a click on this point. */
	private static boolean blocked(LocalPlayer self, Vec3 at) {
		return blocked(self, at, 0);
	}

	/** An arrow is wider than a crosshair: it needs room on every side, or it hits them instead of the cart. */
	private static boolean blocked(LocalPlayer self, Vec3 at, double margin) {
		Vec3 eye = self.getEyePosition();
		return !mc.level.getEntities(self, new net.minecraft.world.phys.AABB(eye, at).inflate(1), e -> e.isPickable() && !(e instanceof net.minecraft.world.entity.vehicle.minecart.AbstractMinecart) && e.getBoundingBox().inflate(e.getPickRadius() + margin).clip(eye, at).isPresent()).isEmpty();
	}

	private static double pace(int ticks) {
		double f = Math.min(1, ticks / 20.0);
		return (f * f + f * 2) / 3 * 3;
	}

	/** The strongest draw whose arrow still needs more than two ticks: the cart is there by then. */
	private int pull(LocalPlayer self) {
		double far = aim(cart).distanceTo(self.getEyePosition()) - 0.5;
		int n = 8;
		while (n < 17 && pace(n + 1) * 2 < far) n++;
		return n + draw.i();
	}

	private double sag(double far) {
		double t = far / pace(yours ? Math.max(8, mc.player.getTicksUsingItem()) : 13);
		return 0.05 * t * t / 2 * 1.9;
	}

	/** Where to click on the block: its middle, or the nearest part of its top that nobody stands in front of. */
	private Vec3 point(LocalPlayer self, BlockPos block) {
		Vec3 middle = aim(block);
		if (!crossbow && (step == Step.DRAW || step == Step.CART)) {
			// The arrow sinks on its way. Aiming at the far part of the block makes up for it, and the cart still goes there.
			Vec3 flat = middle.subtract(self.getEyePosition()).multiply(1, 0, 1).normalize();
			return middle.add(flat.scale(Math.min(0.42, sag(middle.distanceTo(self.getEyePosition())))));
		}
		if (step == Step.SHOOT || !blocked(self, middle)) return middle;
		for (double[] o : new double[][] {{0.3, 0}, {-0.3, 0}, {0, 0.3}, {0, -0.3}, {0.32, 0.32}, {-0.32, 0.32}, {0.32, -0.32}, {-0.32, -0.32}}) {
			Vec3 p = middle.add(o[0], 0, o[1]);
			if (!blocked(self, p)) return p;
		}
		return middle;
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
			// Right beside them, on our side: under their feet the arrow would only find them.
			double score = aim(p).distanceTo(foe.position()) + (aim(p).distanceTo(self.position()) > foe.distanceTo(self) ? 0.6 : 0);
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
		if (blocked(self, to, step == Step.READY || step == Step.DONE ? 0.45 : 0.35)) return false;
		var line = mc.level.clip(new net.minecraft.world.level.ClipContext(eye, to.add(0, 0.01, 0), net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, self));
		if (line.getType() != HitResult.Type.MISS && !line.getBlockPos().equals(block)) return false;
		if (!crossbow) {
			cart = block.immutable();
			return true;
		}
		Vec3 back = eye.subtract(to).normalize();
		for (double t = 0.3; t < 3; t += 0.05) {
			BlockPos cell = BlockPos.containing(to.add(back.scale(t)).add(0, 0.01, 0));
			if (cell.equals(block.above())) continue;
			// Only the first cell in front of the cart, and only if the arrow crosses it low enough to be in it.
			if (cell.getY() != block.getY() + 1 || !floor(cell.below()) || !open(cell)) return false;
			// Only grazing the flames does not light an arrow: it has to go well through them.
			int inside = 0;
			for (double k = t; k < t + 1.8; k += 0.05) if (BlockPos.containing(to.add(back.scale(k)).add(0, -0.06, 0)).equals(cell)) inside++;
			if (inside < 9) return false;
			if (aim(cell.below()).distanceTo(self.position()) <= 1.1) return false;
			// Both or neither: a cart without its fire is no plan.
			cart = block.immutable();
			fire = cell.below().immutable();
			return true;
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
