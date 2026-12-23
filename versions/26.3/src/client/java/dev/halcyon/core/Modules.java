package dev.halcyon.core;

import dev.halcyon.combat.AimAssist;
import dev.halcyon.combat.CartMacro;
import dev.halcyon.combat.HitSwap;
import dev.halcyon.combat.Movement;
import dev.halcyon.combat.SpearAim;
import dev.halcyon.combat.TriggerBot;
import dev.halcyon.bot.Pilot;
import dev.halcyon.bot.SparModule;
import dev.halcyon.hud.HudModules;
import dev.halcyon.visual.Ambience;
import dev.halcyon.visual.VisualModules;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class Modules {
	private static final List<Module> ALL = new ArrayList<>();

	public static TriggerBot trigger;
	public static dev.halcyon.combat.HitFix hitFix;
	public static AimAssist aim;
	public static SpearAim spear;
	public static dev.halcyon.combat.Rotations rotations;
	public static HitSwap.ShieldBreaker breaker;
	public static HitSwap.AttributeSwap swap;
	public static Movement.JumpReset jumpReset;
	public static Movement.SprintReset sprintReset;
	public static Movement.AutoTotem totem;
	public static CartMacro crossbowCart, instantCart;
	public static dev.halcyon.combat.MaceModules.AutoMace mace;
	public static dev.halcyon.combat.MaceModules.LungeMacro lunge;
	public static dev.halcyon.combat.CrystalModules.HitCrystal hitCrystal;
	public static dev.halcyon.combat.CrystalModules.AutoCrystal autoCrystal;
	public static dev.halcyon.combat.CrystalModules.AnchorMacro anchor;
	public static dev.halcyon.combat.CrystalModules.AutoHeal heal;
	public static dev.halcyon.combat.CrystalModules.InventoryTotem inventoryTotem;
	public static dev.halcyon.combat.AutoDrain drain;
	public static dev.halcyon.combat.AutoTrap trap;
	public static SparModule spar;
	public static Pilot pilot;

	/** Mouse buttons share the key field, above every keyboard code. */
	public static final int MOUSE = 400;

	public static String keyName(int key) {
		if (key < 0) return "None";
		if (key >= MOUSE) return switch (key - MOUSE) {
			case 0 -> "Left click";
			case 1 -> "Right click";
			case 2 -> "Middle";
			default -> "Mouse " + (key - MOUSE + 1);
		};
		String s = com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(GLFW.toGame(key)).getDisplayName().getString();
		return s.length() == 1 ? s.toUpperCase(java.util.Locale.ROOT) : s;
	}

	private Modules() {
	}

	public static void init() {
		trigger = add(new TriggerBot());
		hitFix = add(new dev.halcyon.combat.HitFix());
		aim = add(new AimAssist());
		spear = add(new SpearAim());
		rotations = add(new dev.halcyon.combat.Rotations());
		pilot = add(new Pilot());
		var rocket = add(new dev.halcyon.bot.RocketModule());
		breaker = add(new HitSwap.ShieldBreaker());
		swap = add(new HitSwap.AttributeSwap());
		mace = add(new dev.halcyon.combat.MaceModules.AutoMace());
		lunge = add(new dev.halcyon.combat.MaceModules.LungeMacro());
		sprintReset = add(new Movement.SprintReset());
		jumpReset = add(new Movement.JumpReset());
		crossbowCart = add(new CartMacro(true));
		instantCart = add(new CartMacro(false));
		hitCrystal = add(new dev.halcyon.combat.CrystalModules.HitCrystal());
		autoCrystal = add(new dev.halcyon.combat.CrystalModules.AutoCrystal());
		anchor = add(new dev.halcyon.combat.CrystalModules.AnchorMacro());
		totem = add(new Movement.AutoTotem());
		inventoryTotem = add(new dev.halcyon.combat.CrystalModules.InventoryTotem());
		heal = add(new dev.halcyon.combat.CrystalModules.AutoHeal());
		drain = add(new dev.halcyon.combat.AutoDrain());
		trap = add(new dev.halcyon.combat.AutoTrap());
		VisualModules.register();
		dev.halcyon.visual.Guide.register(trigger, aim, spear, rotations, pilot, rocket, breaker, swap, mace, lunge, crossbowCart, instantCart, hitCrystal, autoCrystal, anchor, heal, drain, trap);
		dev.halcyon.visual.Extras.register();
		dev.halcyon.visual.Esp.register();
		Ambience.register();
		dev.halcyon.cosmetic.Cosmetics.register();
		HudModules.register();
		dev.halcyon.misc.Speed.register();
		spar = add(new SparModule());
	}

	public static <T extends Module> T add(T module) {
		if (Edition.leavesOut(module)) module.restore(false);
		else ALL.add(module);
		return module;
	}

	public static List<Module> all() {
		return Collections.unmodifiableList(ALL);
	}

	public static List<Module> in(Category category) {
		return ALL.stream().filter(m -> m.category == category).toList();
	}

	private static final java.util.Set<Integer> DOWN = new java.util.HashSet<>();

	/** Keyboard and mouse report every change here, so a key of our own can be held as well as pressed. */
	public static void track(int key, boolean down) {
		if (down) DOWN.add(key);
		else DOWN.remove(key);
	}

	public static boolean held(int key) {
		return key >= 0 && DOWN.contains(key) && net.minecraft.client.Minecraft.getInstance().isWindowActive();
	}

	public static void onKey(int key) {
		// A combat module never starts on a key that is not set.
		if (key < 0) return;
		for (Module m : ALL) {
			if (m.key == key) m.toggle();
			else if (m.enabled()) m.pressed(key);
		}
	}
}
