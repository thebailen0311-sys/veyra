package dev.halcyon.combat;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.misc.ClickBridge;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.EntityHitResult;

/**
 * Changes the held slot around a click, the way fast fingers do. The server reads the item at the moment
 * of the hit but only refreshes damage and attack speed on its next tick, so the order of the packets is
 * all there is to it: slot, attack, slot.
 */
public final class HitSwap {
	private static final Minecraft mc = Minecraft.getInstance();
	private static boolean busy;
	private static int back = -1, backIn, rest, raised, mine = -1;

	private HitSwap() {
	}

	public static final class ShieldBreaker extends Module {
		final Setting.Choice when = choice("When", "Auto hits as soon as you aim at a raised shield", 0, "Auto", "On hit");
		final Setting.Choice stun = choice("Stun", "Axe hits again in the very tick the shield breaks. Mace and sword follow one tick later", 0, "Axe", "Mace slam", "Sword", "Off");
		final Setting.Range back = range("Swap back", "", 1, 1, 6, 1, " ticks");
		final Setting.Range react = range("Reaction", "Time a shield has to be up first", 1, 0, 8, 1, " ticks");
		private String state = "";

		public ShieldBreaker() {
			super("Shield Breaker", "Takes the axe, breaks the shield and stuns with a second axe hit", Category.COMBAT, false);
			bold();
			presets(1, new String[] {"Smooth", "Balanced", "Fast"}, new double[][] {{6, 5}, {4, 1}, {3, 0}}, back, react);
		}

		@Override
		public String status() {
			return state.isEmpty() ? when.get() : state;
		}

		@Override
		public void plan(dev.halcyon.visual.Guide.Plan p) {
			LivingEntity on = aimed();
			if (on == null || mc.player == null || !state.isEmpty() && on.isBlocking() || state.isEmpty() && !applies(mc.player, on)) return;
			p.target(on).step(state.isEmpty() ? "Shield up" : "Shield broken", state.isEmpty() ? 0 : 1, 2);
		}

		/** True when a hit on this target should go through the axe first. */
		boolean applies(LocalPlayer self, LivingEntity target) {
			return enabled() && Targets.blocksFrom(target, self) && slot(s -> s.is(ItemTags.AXES)) >= 0;
		}
	}

	public static final class AttributeSwap extends Module {
		final Setting.Toggle smash = toggle("Smash when falling", "Density or plain mace after a 1.5 block fall", true);
		final Setting.Toggle breach = toggle("Breach on the ground", "Sword damage with a breach mace's armour piercing", true);
		final Setting.Range back = range("Swap back", "", 1, 1, 6, 1, " ticks");

		@Override
		public void plan(dev.halcyon.visual.Guide.Plan p) {
			// Shows while your own item is still on its way back.
			if (HitSwap.back >= 0 && aimed() != null) p.target(aimed()).step("Swapped", 0, 1);
		}

		public AttributeSwap() {
			super("Attribute Swap", "Your weapon's speed, the mace's enchantment", Category.COMBAT, false);
			bold();
			presets(1, new String[] {"Smooth", "Balanced", "Fast"}, new double[][] {{6}, {4}, {3}}, back);
		}
	}

	/** Start of the tick: puts the old item back and fires the automatic shield break. */
	static void tick() {
		LocalPlayer self = mc.player;
		if (follow != null) {
			LivingEntity target = follow;
			follow = null;
			if (back < 0) back = self.getInventory().getSelectedSlot();
			self.getInventory().setSelectedSlot(mine = followWith);
			backIn = Math.max(1, Modules.breaker.back.i()) + 1;
			mc.hitResult = Look.pick();
			if (aimed() == target) direct(() -> ((ClickBridge) mc).halcyon$attack());
		}
		// You picked another slot in the meantime: that one stays.
		if (back >= 0 && self.getInventory().getSelectedSlot() != mine) back = -1;
		if (back >= 0 && --backIn <= 0) {
			self.getInventory().setSelectedSlot(back);
			back = -1;
		}
		ShieldBreaker breaker = Modules.breaker;
		breaker.state = "";
		// One hit is enough; the raised shield stays visible until the server has answered.
		if (rest > 0) {
			rest--;
			return;
		}
		if (!breaker.enabled() || !breaker.when.is("Auto") || mc.gui.screen() != null || self.isUsingItem()) return;
		int axe = slot(s -> s.is(ItemTags.AXES));
		boolean inHand = axe >= 0 && self.getInventory().getSelectedSlot() == axe;
		// Another swap is still on its way back.
		if (back >= 0 && !inHand) return;
		LivingEntity target = aimed();
		raised = target != null && target.isAlive() && breaker.applies(self, target) ? raised + 1 : 0;
		if (raised > breaker.react.i() && !Combat.acted()) {
			// First the axe really comes out, the hit follows in the next tick.
			if (!inHand) {
				swap(self, axe, self.getInventory().getSelectedSlot(), breaker.back.i() + 2);
				return;
			}
			raised = 0;
			backIn = breaker.back.i() + 1;
			((ClickBridge) mc).halcyon$attack();
			rest = 8;
		}
	}

	private static LivingEntity aimed() {
		return mc.hitResult instanceof EntityHitResult hit && Targets.valid(hit.getEntity(), true, true, true) ? (LivingEntity) hit.getEntity() : null;
	}

	/** Just before vanilla handles a left click, whoever caused it. */
	public static void beforeClick() {
		if (busy || mc.player == null || Modules.pilot.driving()) return;
		LocalPlayer self = mc.player;
		LivingEntity target = aimed();
		if (target == null) return;
		int from = self.getInventory().getSelectedSlot();
		if (Modules.breaker.applies(self, target)) {
			swap(self, slot(s -> s.is(ItemTags.AXES)), from, Modules.breaker.back.i());
			stunning = target;
			return;
		}
		AttributeSwap swap = Modules.swap;
		if (!swap.enabled() || self.getMainHandItem().getItem() instanceof MaceItem || !Targets.isWeapon(self.getMainHandItem()) || Targets.blocksFrom(target, self)) return;
		int to = -1;
		if (swap.smash.on && MaceItem.canSmashAttack(self)) to = mace(Enchantments.DENSITY, true);
		else if (swap.breach.on && self.onGround()) to = mace(Enchantments.BREACH, false);
		if (to >= 0) swap(self, to, from, swap.back.i());
	}

	/** A click whose slot has been chosen already: no further swapping on top. */
	static void direct(Runnable click) {
		busy = true;
		try {
			click.run();
		} finally {
			busy = false;
		}
	}

	private static LivingEntity stunning, follow;
	private static int followWith;

	/** Right after that click has been sent. */
	public static void afterClick() {
		if (busy || stunning == null) return;
		LivingEntity target = stunning;
		stunning = null;
		LocalPlayer self = mc.player;
		Setting.Choice stun = Modules.breaker.stun;
		int next = -1;
		if (stun.is("Axe")) {
			// That is the stun: the shield is down from this very tick on, so the same axe goes through at once.
			Modules.breaker.state = "stun";
			dev.halcyon.hud.Toasts.success(Modules.breaker.name, "Shield broken and stunned");
			if (aimed() == target) {
				direct(() -> ((ClickBridge) mc).halcyon$attack());
				Combat.doubles--;
			}
			return;
		}
		if (stun.is("Mace slam") && MaceItem.canSmashAttack(self)) next = mace(Enchantments.DENSITY, true);
		else if (stun.is("Sword")) next = slot(s -> s.is(ItemTags.SWORDS));
		Modules.breaker.state = next < 0 ? "broke" : "stun";
		dev.halcyon.hud.Toasts.success(Modules.breaker.name, next < 0 ? "Shield broken" : "Shield broken, follow-up hit");
		if (next < 0) return;
		// The axe is in your hand this tick; the other weapon comes out in the next one.
		follow = target;
		followWith = next;
	}

	private static void swap(LocalPlayer self, int to, int from, int ticks) {
		if (to < 0 || to == from) return;
		if (back < 0) back = from;
		backIn = Math.max(1, ticks);
		self.getInventory().setSelectedSlot(mine = to);
	}

	/** Another item is in your hand for a moment and yours comes back by itself. */
	static boolean pending() {
		return back >= 0;
	}

	/** The slot that is really yours; whoever asks brings it back from now on. */
	public static int home(LocalPlayer self) {
		int slot = back >= 0 ? back : self.getInventory().getSelectedSlot();
		back = -1;
		return slot;
	}

	static void reset() {
		back = mine = -1;
		stunning = follow = null;
		rest = raised = 0;
	}

	static int slot(Predicate<ItemStack> wanted) {
		for (int i = 0; i < 9; i++) if (wanted.test(mc.player.getInventory().getItem(i))) return i;
		return -1;
	}

	/** The mace with the enchantment, or any mace when that is good enough. */
	private static int mace(ResourceKey<Enchantment> enchantment, boolean any) {
		int best = slot(s -> s.getItem() instanceof MaceItem && has(s, enchantment));
		return best >= 0 || !any ? best : slot(s -> s.getItem() instanceof MaceItem);
	}

	static boolean has(ItemStack stack, ResourceKey<Enchantment> enchantment) {
		for (Holder<Enchantment> h : stack.getEnchantments().keySet()) if (h.is(enchantment)) return true;
		return false;
	}
}
