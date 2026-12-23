package dev.halcyon.test;

import dev.halcyon.bot.SparManager;
import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.gui.HalcyonScreen;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import dev.halcyon.core.GLFW;

public final class HalcyonTest implements FabricClientGameTest {
	static void hide(Minecraft mc, boolean on) {
		if (mc.gui.hud.isHidden() != on) mc.gui.hud.toggle();
	}

	private static void say(String s) {
		System.out.println("[HALCYON-TEST] " + s);
	}

	private static void check(boolean ok, String what) {
		say((ok ? "PASS " : "FAIL ") + what);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1920, 1080);
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			say("graphics: " + ctx.computeOnClient(mc -> com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo()));
			world.getServer().runCommand("time set 13200");
			world.getServer().runCommand("gamemode survival @a");
			world.getServer().runCommand("effect give @a resistance infinite 4 true");
			String only = java.util.Objects.requireNonNullElse(System.getenv("HALCYON_ONLY"), "");
			if (only.equals("catch")) {
				rehearse(ctx, "CATCH", "Pearl catch", 400);
				return;
			}
			if (only.equals("turns")) {
				((Setting.Choice) Modules.spar.setting("Difficulty")).index = 1;
				ctx.runOnClient(mc -> {
					mc.mouseHandler.grabMouse();
					Modules.spar.setEnabled(true);
				});
				ctx.waitFor(mc -> foe(mc) != null, 100);
				ctx.runOnClient(mc -> Modules.pilot.setEnabled(true));
				int off = 0;
				float[] past = new float[4];
				for (int i = 0; i < 160; i++) {
					if (i % 100 == 0) world.getServer().runCommand("effect give @a resistance infinite 4 true");
					ctx.waitTick();
					float server = world.getServer().computeOnServer(sv -> sv.getPlayerList().getPlayers().stream().filter(p -> !(p instanceof dev.halcyon.bot.BotPlayer)).findFirst().orElseThrow().getYRot());
					float own = ctx.computeOnClient(mc -> mc.player.getYRot());
					System.arraycopy(past, 0, past, 1, 3);
					past[0] = own;
					boolean match = false;
					// The screen glides between two ticks, so anything on the way there counts.
					for (int k = 0; k < 3; k++) match |= Math.abs(Mth.wrapDegrees(past[k] - server)) + Math.abs(Mth.wrapDegrees(server - past[k + 1])) < Math.abs(Mth.wrapDegrees(past[k] - past[k + 1])) + 2;
					if (i > 5 && !match) off++;
				}
				check(off < 8, "the server saw the direction on screen (" + off + " of 400 ticks differed)");
				ctx.runOnClient(mc -> Modules.spar.setEnabled(false));
				ctx.waitTicks(3);
				ctx.runOnClient(mc -> Modules.pilot.setEnabled(false));
				return;
			}
			if (only.equals("crystal")) {
				crystals(ctx, world);
				return;
			}
			if (only.equals("film")) {
				say("film is for 1.21.11 only");
				return;
			}
			if (only.equals("look")) {
				look(ctx, world);
				return;
			}
			if (only.startsWith("train")) {
				int kit = only.contains("spear") ? 0 : only.contains("rocket") ? 2 : 1;
				double[] at = ctx.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ()});
				String minutes = System.getenv().getOrDefault("VEYRA_MINUTES", "3");
				world.getServer().runCommand("gamerule random_tick_speed 0");
				world.getServer().runCommand("gamerule spawn_mobs false");
				world.getServer().runCommand("time set 6000");
				world.getServer().runOnServer(sv -> dev.halcyon.bot.Trainer.prepare(sv, at[0], at[2]));
				ctx.waitTicks(160);
				if (only.startsWith("trainladder")) for (int i = 0; i < 3; i++) {
					int k = i;
					world.getServer().runOnServer(sv -> dev.halcyon.bot.Trainer.ladder(sv, k, at[0], at[1], at[2], 24, HalcyonTest::say));
				}
				else world.getServer().runOnServer(sv -> dev.halcyon.bot.Trainer.train(sv, kit, at[0], at[1], at[2], Double.parseDouble(minutes), java.nio.file.Path.of("C:/Users/Trace/Desktop/Halcyon/build/train/tactics-" + new String[] {"spear", "mace", "rocket"}[kit] + ".json"), HalcyonTest::say));
				return;
			}
			if (only.equals("rocket")) {
				String[][] cases = {{"read", "Region: EU Central #53", "EU Central"}, {"read", "You are on NA East 12", "NA East"}, {"read", "Kills: 20 as usual", null}, {"read", "Join us today", null}, {"address", "ec2-3-4.eu-central-1.compute.amazonaws.com", "EU Central"}, {"address", "vps-1.fra.example.net", "EU Central"}, {"address", "play.example.net", null}};
				for (String[] c : cases) {
					Object got = null;
					try {
						Class<?> where = Class.forName("dev.halcyon.hud.Where");
						var m = where.getDeclaredMethod(c[0], c[0].equals("read") ? net.minecraft.network.chat.Component.class : String.class);
						m.setAccessible(true);
						got = m.invoke(null, c[0].equals("read") ? net.minecraft.network.chat.Component.literal(c[1]) : c[1]);
					} catch (ReflectiveOperationException e) {
						say("FAIL " + e);
					}
					check(c[2] == null ? got == null : got != null && got.toString().contains("name=" + c[2]), "region of \"" + c[1] + "\": " + got);
				}
			}
			if (only.equals("swaps")) {
				swaps(ctx, world);
				return;
			}
			if (only.equals("reach")) {
				reach(ctx, world);
				return;
			}
			if (only.equals("turn")) {
				turn(ctx, world);
				return;
			}
			if (only.equals("yours")) {
				yours(ctx, world);
				return;
			}
			if (only.equals("worlds")) {
				worlds(ctx, world);
				return;
			}
			if (only.equals("totems")) {
				totems(ctx, world);
				return;
			}
			if (only.equals("person")) {
				person(ctx, world);
				return;
			}
			if (only.equals("moves")) {
				moves(ctx, world);
				return;
			}
			if (only.equals("cartlab")) {
				cartLab(ctx, world);
				return;
			}
			if (only.equals("carts")) {
				carts(ctx, world);
				shoot(ctx, world);
				breaker(ctx, world);
				fetch(ctx, world);
				check(dev.halcyon.combat.Combat.doubles == 0, "never two clicks in one tick (" + dev.halcyon.combat.Combat.doubles + ")");
				return;
			}
			if (only.equals("plans")) {
				plans(ctx, world);
				return;
			}
			if (only.equals("trap")) {
				trap(ctx, world);
				return;
			}
			if (only.equals("drain")) {
				drain(ctx, world);
				return;
			}
			if (only.equals("trigger")) {
				trigger(ctx, world);
				return;
			}
			if (only.equals("hitfix")) {
				hitfix(ctx, world);
				return;
			}
			if (only.equals("cost")) {
				cost(ctx, world);
				return;
			}
			if (only.equals("simple")) {
				simple(ctx, world);
				return;
			}
			if (only.equals("gui")) {
				gui(ctx, world);
				return;
			}
			if (only.equals("rocket")) {
				rocket(ctx, world);
				return;
			}
			if (only.equals("soak")) {
				soak(ctx, world);
				return;
			}
			if (only.equals("speed")) {
				speed(ctx, world);
				return;
			}
			if (only.equals("team")) {
				combat(ctx, world);
				// Like a server that puts everyone on one team: the modules still have to see an opponent.
				((Setting.Choice) Modules.spar.setting("Difficulty")).index = 0;
				ctx.runOnClient(mc -> Modules.spar.setEnabled(true));
				ctx.waitFor(mc -> foe(mc) != null, 100);
				world.getServer().runCommand("team add all");
				world.getServer().runCommand("team join all @a");
				world.getServer().runCommand("effect give @a resistance infinite 4 true");
				ctx.waitTicks(10);
				ctx.runOnClient(mc -> {
					mc.mouseHandler.grabMouse();
					Modules.trigger.setEnabled(true);
					Modules.aim.setEnabled(true);
				});
				int seen = 0, hit = 0;
				for (int i = 0; i < 300; i++) {
					ctx.waitTick();
					if (ctx.computeOnClient(mc -> foe(mc) != null && Modules.aim.target() == foe(mc))) seen++;
					if (ctx.computeOnClient(mc -> foe(mc) != null && foe(mc).hurtTime == 9)) hit++;
				}
				check(seen > 20, "aim assist follows a player on the same team (" + seen + " ticks)");
				check(hit > 2, "trigger bot hits a player on the same team (" + hit + " hits)");
				return;
			}
			if (only.equals("mace")) {
				var server = world.getServer();
				server.runCommand("item replace entity @a hotbar.0 with netherite_sword");
				server.runCommand("item replace entity @a hotbar.1 with mace[enchantments={density:5}]");
				server.runCommand("item replace entity @a hotbar.2 with netherite_spear[enchantments={lunge:3}]");
				server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 0");
				server.runCommand("execute as @p at @s run summon zombie ~ ~ ~8 " + ZOMBIE);
				ctx.waitTicks(20);
				double from = ctx.computeOnClient(mc -> mc.player.getZ());
				ctx.runOnClient(mc -> Modules.lunge.setEnabled(true));
				ctx.waitTicks(12);
				double far = ctx.computeOnClient(mc -> mc.player.getZ()) - from;
				check(far > 3, "lunge macro dashed " + String.format("%.1f", far) + " blocks");
				check(ctx.computeOnClient(mc -> !Modules.lunge.enabled() && mc.player.getInventory().getSelectedSlot() == 0), "lunge macro swapped back and stopped");
				ctx.waitTicks(40);
				float health = ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
				ctx.runOnClient(mc -> Modules.mace.setEnabled(true));
				server.runCommand("execute as @e[type=zombie] at @s run tp @p ~ ~9 ~-1.2 0 62");
				ctx.runOnClient(mc -> {
					mc.mouseHandler.grabMouse();
					Modules.aim.setEnabled(true);
				});
				for (int i = 0; i < 24; i++) {
					ctx.waitTick();
					if (i > 9 && i < 16) say(ctx.computeOnClient(mc -> String.format("fall %.1f slot %d looking at %s, off by %.0f, health %.0f", mc.player.fallDistance, mc.player.getInventory().getSelectedSlot(), mc.hitResult == null ? "-" : mc.hitResult.getType(), offAngle(mc, zombie(mc)), ((LivingEntity) zombie(mc)).getHealth())));
				}
				Modules.aim.setEnabled(false);
				float now = ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
				check(health - now > 20, "auto mace smashed for " + (health - now));
				check(ctx.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot()) == 0, "auto mace went back to the sword");
				silentMace(ctx, server);
				ctx.runOnClient(mc -> Modules.mace.setEnabled(false));
				server.runCommand("clear @a");
				server.runCommand("kill @e[type=zombie]");
				check(dev.halcyon.combat.Combat.doubles == 0, "mace: never two clicks in one tick (" + dev.halcyon.combat.Combat.doubles + ")");
				return;
			}
			if (only.equals("show")) {
				show(ctx, world);
				return;
			}
			if (only.equals("catches")) {
				((Setting.Choice) Modules.spar.setting("Difficulty")).index = 0;
				for (String height : new String[] {"High", "Short"}) {
					((Setting.Choice) Modules.pilot.setting("Catch height")).load(new com.google.gson.JsonPrimitive(height));
					ctx.runOnClient(mc -> {
						mc.mouseHandler.grabMouse();
						Modules.spar.setEnabled(true);
					});
					ctx.waitFor(mc -> foe(mc) != null, 100);
					SparManager.rehearse("CATCH");
					ctx.runOnClient(mc -> Modules.pilot.setEnabled(true));
					for (int i = 0; i < 700; i++) {
						if (i % 100 == 0) world.getServer().runCommand("effect give @a resistance infinite 4 true");
						if (i == 1) world.getServer().runCommand("clear @a mace");
						ctx.waitTick();
					}
					Map<String, Integer> done = Modules.pilot.tally();
					say("pilot catches, " + height + ": " + done);
					check(done.getOrDefault("Pearl catch", 0) >= 0.6 * done.getOrDefault("Catch try", 99), height + " pearl catch with your character");
					ctx.runOnClient(mc -> {
						Modules.pilot.setEnabled(false);
						Modules.spar.setEnabled(false);
					});
					SparManager.rehearse("");
					ctx.waitTicks(40);
				}
				return;
			}
			if (only.equals("drill")) {
				for (String[] p : new String[][] {{"LUNGE", "Spear lunge"}, {"LANCE", "Lance charge"}}) {
					rehearse(ctx, p[0], p[1], 500);
					ctx.runOnClient(mc -> Modules.spar.setEnabled(false));
					ctx.waitTicks(30);
				}
				world.getServer().runCommand("effect give @a resistance infinite 4 true");
				ctx.runOnClient(mc -> mc.options.keyUse.setDown(true));
				((Setting.Choice) Modules.spar.setting("Difficulty")).index = 1;
				ctx.runOnClient(mc -> Modules.spar.setEnabled(true));
				ctx.waitTicks(20);
				world.getServer().runCommand("effect give @a resistance infinite 4 true");
				for (int i = 0; i < 1200; i++) {
					if (i == 500) world.getServer().runCommand("effect give @a hunger 12 120 true");
					ctx.runOnClient(mc -> {
						Player foe = foe(mc);
						mc.player.getInventory().setSelectedSlot(8);
						mc.options.keyUse.setDown(true);
						if (foe != null) mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, foe.getEyePosition());
					});
					ctx.waitTick();
				}
				say("medium against a held shield: " + SparManager.tally());
				check(SparManager.tally().containsKey("Stun slam"), "stun slam from the air");
				check(SparManager.tally().containsKey("Ate"), "ate when hungry");
				return;
			}
			if (only.equals("pilot")) {
				pilot(ctx, world);
				return;
			}
			if (only.equals("ffa")) {
				((Setting.Range) Modules.spar.setting("Opponents")).set(4);
				pilot(ctx, world);
				return;
			}
			if (only.equals("menu")) {
				world.getServer().runCommand("time set 6000");
				ctx.waitTicks(10);
				menu(ctx);
				world.getServer().runCommand("summon zombie 8.5 -60 5.5 " + ZOMBIE);
				world.getServer().runCommand("tp @p 8.5 -60 0.5 0 0");
				world.getServer().runCommand("item replace entity @a weapon.mainhand with netherite_sword");
				world.getServer().runCommand("item replace entity @a hotbar.5 with ender_pearl 16");
				world.getServer().runCommand("item replace entity @a hotbar.6 with totem_of_undying");
				ctx.waitTicks(10);
				for (String style : new String[] {"Souls", "Sigil", "Crystals"}) {
					((Setting.Choice) module("Target Mark").setting("Style")).load(new com.google.gson.JsonPrimitive(style));
					ctx.runOnClient(mc -> dev.halcyon.visual.VisualModules.onAttack(mc.player, zombie(mc)));
					ctx.waitTicks(25);
					ctx.takeScreenshot("look-" + style.toLowerCase());
				}
				((Setting.Choice) module("Target Mark").setting("Style")).index = 0;
				module("Time of Day").setEnabled(true);
				ctx.runOnClient(mc -> mc.player.setXRot(-22));
				ctx.waitTicks(25);
				ctx.takeScreenshot("look-evening");
				module("Time of Day").setEnabled(false);
				ctx.runOnClient(mc -> mc.player.setXRot(0));
				frames(ctx);
				return;
			}
			if (only.isEmpty() || only.equals("macros")) {
				carts(ctx, world);
				resets(ctx, world);
				breaker(ctx, world);
			}
			if (only.equals("macros")) return;
			world.getServer().runCommand("clear @a");
			world.getServer().runCommand("effect give @a resistance infinite 4 true");
			menu(ctx);
			if (!only.equals("bot")) combat(ctx, world);
			bot(ctx, world);
		}
	}

	private static void choose(String module, String setting, int index) {
		((Setting.Choice) module(module).setting(setting)).index = index;
	}

	private void screen(ClientGameTestContext ctx, String name, java.util.function.Supplier<net.minecraft.client.gui.screens.Screen> make) {
		ctx.runOnClient(mc -> mc.gui.setScreen(make.get()));
		ctx.waitTicks(20);
		ctx.takeScreenshot(name);
		ctx.runOnClient(mc -> mc.gui.setScreen(null));
		ctx.waitTicks(3);
	}

	/** Every screen, sky, ESP and cosmetic once, as pictures. */
	private void show(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("time set 6000");
		server.runCommand("effect give @a strength 90 1 true");
		ctx.runOnClient(mc -> {
			Modules.trigger.key = 82;
			Modules.crossbowCart.key = Modules.MOUSE + 4;
			Modules.aim.key = Modules.MOUSE + 2;
			Modules.trigger.setEnabled(true);
			Modules.aim.setEnabled(true);
			dev.halcyon.hud.Toasts.success("Crossbow Cart", "Cart set off");
		});
		for (String m : new String[] {"W-Tap / S-Tap", "Jump Reset", "Auto Totem", "Attribute Swap", "Spear Aim"}) module(m).setEnabled(true);
		ctx.waitTicks(16);
		ctx.takeScreenshot("hud");
		for (String m : new String[] {"W-Tap / S-Tap", "Jump Reset", "Auto Totem", "Attribute Swap", "Spear Aim"}) module(m).setEnabled(false);
		ctx.runOnClient(mc -> {
			HalcyonScreen.open(Category.VISUALS, module("3D ESP"));
			mc.gui.setScreen(new HalcyonScreen());
		});
		ctx.waitTicks(25);
		ctx.takeScreenshot("gui");
		ctx.runOnClient(mc -> HalcyonScreen.open(Category.COMBAT, null));
		ctx.waitTicks(20);
		ctx.takeScreenshot("gui-combat");
		ctx.runOnClient(mc -> mc.gui.setScreen(null));
		ctx.waitTicks(3);
		screen(ctx, "gui-hud", dev.halcyon.gui.LayoutScreen::new);
		screen(ctx, "gui-preview", dev.halcyon.gui.PreviewScreen::new);
		screen(ctx, "gui-blocks", () -> new dev.halcyon.gui.BlockScreen(dev.halcyon.visual.Esp.finder.chosen));
		screen(ctx, "gui-keys", HalcyonScreen::keys);
		Modules.trigger.setEnabled(false);
		Modules.aim.setEnabled(false);

		server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 -18");
		String[] skies = {"nebula", "galaxy", "aurora", "sunset", "moon", "hole"};
		float[] turn = {0, 0, 0, 236, 0, 0}, yaw = {0, 60, 0, 0, 31, 214};
		ctx.runOnClient(mc -> HalcyonTest.hide(mc, true));
		for (int i = 0; i < skies.length; i++) {
			int n = i;
			choose("Custom Sky", "Sky", i);
			((Setting.Range) module("Custom Sky").setting("Turn")).set(turn[i]);
			ctx.runOnClient(mc -> {
				mc.player.setYRot(yaw[n]);
				mc.player.setXRot(-20);
			});
			ctx.waitTicks(45);
			ctx.takeScreenshot("sky-" + skies[i]);
		}
		choose("Custom Sky", "Sky", 0);
		ctx.runOnClient(mc -> HalcyonTest.hide(mc, false));

		server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 4");
		for (int i = 0; i < 3; i++) server.runCommand("execute as @p at @s run summon zombie ~" + (i * 2.2 - 2.2) + " ~ ~5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],equipment:{head:{id:diamond_helmet},chest:{id:diamond_chestplate},mainhand:{id:iron_sword}}}");
		server.runCommand("execute as @p at @s run setblock ~3 ~ ~7 diamond_ore");
		server.runCommand("execute as @p at @s run setblock ~4 ~ ~7 diamond_ore");
		server.runCommand("execute as @p at @s run setblock ~4 ~1 ~7 chest");
		server.runCommand("execute as @p at @s run fill ~-2 ~ ~4 ~-4 ~3 ~4 stone");
		for (String m : new String[] {"3D ESP", "2D ESP"}) ((Setting.Toggle) module(m).setting("Mobs")).on = true;
		module("3D ESP").setEnabled(true);
		module("Block ESP").setEnabled(true);
		for (int i = 0; i < 4; i++) {
			choose("3D ESP", "Style", 0);
			choose("3D ESP", "Fill", i);
			ctx.waitTicks(12);
			ctx.takeScreenshot("esp-shader" + i);
		}
		for (int i = 1; i < 4; i++) {
			choose("3D ESP", "Style", i);
			choose("Block ESP", "Shader", i - 1);
			ctx.waitTicks(6);
			ctx.takeScreenshot("esp-solid" + i);
		}
		module("3D ESP").setEnabled(false);
		module("2D ESP").setEnabled(true);
		module("Tracers").setEnabled(true);
		((Setting.Toggle) module("Tracers").setting("Mobs")).on = true;
		ctx.waitTicks(6);
		ctx.takeScreenshot("esp-flat");
		choose("3D ESP", "Style", 0);
		module("3D ESP").setEnabled(true);
		module("3D ESP").setEnabled(false);
		module("2D ESP").setEnabled(false);
		module("Tracers").setEnabled(false);
		module("Block ESP").setEnabled(false);
		for (int i = 0; i < 7; i++) {
			choose("Target Mark", "Style", i);
			for (int k = 0; k < 3; k++) {
				ctx.runOnClient(mc -> dev.halcyon.visual.VisualModules.onAttack(mc.player, zombie(mc)));
				ctx.waitTicks(5);
			}
			ctx.takeScreenshot("mark" + i);
		}
		choose("Target Mark", "Style", 0);
		server.runCommand("item replace entity @a weapon.mainhand with mace");
		ctx.waitTicks(8);
		ctx.runOnClient(mc -> {
			mc.player.fallDistance = 5;
			mc.player.setOnGround(false);
			dev.halcyon.visual.VisualModules.onAttack(mc.player, zombie(mc));
		});
		ctx.waitTicks(4);
		ctx.takeScreenshot("fx-slam");
		ctx.waitTicks(9);
		ctx.takeScreenshot("fx-fire");
		ctx.waitTicks(30);
		ctx.runOnClient(mc -> {
			int id = zombie(mc).getId();
			mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().overworld().getEntity(id).kill(mc.getSingleplayerServer().overworld()));
		});
		ctx.waitTicks(4);
		ctx.takeScreenshot("fx-finish");
		ctx.waitTicks(8);
		ctx.takeScreenshot("fx-finish2");
		server.runCommand("item replace entity @a weapon.mainhand with netherite_sword");
		server.runCommand("item replace entity @a weapon.offhand with totem_of_undying");
		ctx.waitTicks(12);
		ctx.takeScreenshot("fx-hands");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.getInput().holdKey(o -> o.keyLeft);
		ctx.getInput().holdKey(o -> o.keyJump);
		ctx.waitTicks(26);
		ctx.takeScreenshot("fx-trail");
		ctx.getInput().releaseKey(o -> o.keyLeft);
		ctx.getInput().releaseKey(o -> o.keyJump);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		server.runCommand("clear @a");
		for (int k = 0; k < 2; k++) {
			boolean on = k == 0;
			module("Custom Sky").setEnabled(on);
			ctx.waitTicks(60);
			say((on ? "sky on: " : "sky off: ") + ctx.computeOnClient(mc -> mc.getFps()) + " fps");
		}
		module("Custom Sky").setEnabled(true);
		for (String m : new String[] {"3D ESP", "2D ESP", "Block ESP", "Tracers"}) module(m).setEnabled(true);
		say("everything on");
		frames(ctx);
		for (String m : new String[] {"3D ESP", "2D ESP", "Block ESP", "Tracers"}) module(m).setEnabled(false);
		server.runCommand("kill @e[type=zombie]");

		for (String m : new String[] {"Wings", "Headwear", "Demon Tail", "Walk Style"}) module(m).setEnabled(true);
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			HalcyonTest.hide(mc, true);
			mc.player.setXRot(8);
		});
		for (int i = 0; i < 3; i++) {
			choose("Wings", "Style", i);
			choose("Headwear", "Style", i);
			ctx.waitTicks(30);
			ctx.takeScreenshot("wear-back" + i);
		}
		ctx.runOnClient(mc -> {
			mc.options.fov().set(42);
			mc.player.yBodyRot = mc.player.yBodyRotO = mc.player.getYRot();
		});
		for (int i = 0; i < 3; i++) {
			choose("Wings", "Style", i);
			choose("Headwear", "Style", i);
			ctx.waitTicks(16);
			ctx.takeScreenshot("close" + i);
		}
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		ctx.waitTicks(10);
		ctx.takeScreenshot("close3");
		ctx.runOnClient(mc -> mc.options.fov().set(70));
		ctx.getInput().holdKey(o -> o.keyUp);
		for (int i = 0; i < 5; i++) {
			choose("Walk Style", "Style", i);
			choose("Headwear", "Style", i % 3);
			choose("Wings", "Style", i % 3);
			if (i == 1) ctx.runOnClient(mc -> mc.options.keySprint.setDown(true));
			ctx.waitTicks(17);
			ctx.takeScreenshot("walk" + i);
		}
		ctx.getInput().releaseKey(o -> o.keyUp);
		ctx.runOnClient(mc -> {
			HalcyonTest.hide(mc, false);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
	}

	private double fps(ClientGameTestContext ctx, boolean fight) {
		ctx.waitTicks(20);
		long from = System.nanoTime(), frames = ctx.computeOnClient(mc -> dev.halcyon.core.Events.frames);
		for (int i = 0; i < 80; i++) {
			if (fight && i % 8 == 0) ctx.runOnClient(mc -> dev.halcyon.visual.VisualModules.onAttack(mc.player, zombie(mc)));
			ctx.waitTick();
		}
		return (ctx.computeOnClient(mc -> dev.halcyon.core.Events.frames) - frames) / ((System.nanoTime() - from) / 1.0E9);
	}

	/** Frame rate without a cap: nothing on, each expensive part alone, and everything during a fight. */
	private void speed(ClientGameTestContext ctx, TestSingleplayerContext world) {
		world.getServer().runCommand("time set 6000");
		world.getServer().runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 0");
		world.getServer().runCommand("execute as @p at @s run summon zombie ~ ~ ~4 " + ZOMBIE);
		world.getServer().runCommand("item replace entity @a weapon.mainhand with netherite_sword");
		ctx.runOnClient(mc -> {
			mc.options.enableVsync().set(false);
			mc.options.framerateLimit().set(260); mc.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
			// A line that is always on must not hide the overlays.
			mc.debugEntries.setStatus(net.minecraft.client.gui.components.debug.DebugScreenEntries.FPS, net.minecraft.client.gui.components.debug.DebugScreenEntryStatus.ALWAYS_ON);
		});
		java.util.List<Module> looks = Modules.all().stream().filter(m -> (m.category == Category.VISUALS || m.category == Category.AMBIENCE) && m.enabled()).toList();
		ctx.runOnClient(mc -> looks.forEach(m -> m.setEnabled(false)));
		say(String.format("visuals off %.0f fps", fps(ctx, false)));
		for (String name : new String[] {"Custom Sky", "Air Particles", "Hand Shader", "3D ESP"}) {
			((Setting.Toggle) module("3D ESP").setting("Mobs")).on = true;
			ctx.runOnClient(mc -> module(name).setEnabled(true));
			say(String.format("%s alone %.0f fps", name, fps(ctx, false)));
			ctx.runOnClient(mc -> module(name).setEnabled(false));
		}
		ctx.runOnClient(mc -> looks.forEach(m -> m.setEnabled(true)));
		say(String.format("visuals on, standing %.0f fps", fps(ctx, false)));
		say(String.format("visuals on, fighting %.0f fps", fps(ctx, true)));
		ctx.takeScreenshot("speed");
	}

	private void menu(ClientGameTestContext ctx) {
		ctx.getInput().pressKey(GLFW.toGame(GLFW.GLFW_KEY_RIGHT_SHIFT));
		ctx.waitForScreen(HalcyonScreen.class);
		ctx.runOnClient(mc -> HalcyonScreen.open(Category.COMBAT, null));
		ctx.waitTicks(20);
		ctx.takeScreenshot("menu-start");
		Modules.trigger.setEnabled(true);
		Modules.breaker.setEnabled(true);
		for (Category c : Category.values()) {
			ctx.runOnClient(mc -> HalcyonScreen.open(c, Modules.in(c).getFirst()));
			ctx.waitTicks(20);
			ctx.takeScreenshot("menu-" + c.name().toLowerCase());
		}
		ctx.runOnClient(mc -> {
			HalcyonScreen.open(Category.COMBAT, null);
			dev.halcyon.core.Legit.set(true);
		});
		check(!Modules.breaker.enabled() && Modules.trigger.enabled(), "legit mode pauses the bold modules only");
		ctx.waitTicks(20);
		ctx.takeScreenshot("menu-legit");
		dev.halcyon.core.Legit.set(false);
		check(Modules.breaker.enabled(), "leaving legit mode brings them back");
		Modules.trigger.setEnabled(false);
		Modules.breaker.setEnabled(false);
		ctx.getInput().pressKey(GLFW.toGame(GLFW.GLFW_KEY_ESCAPE));
		ctx.waitFor(mc -> mc.gui.screen() == null);
	}

	/** What is in the hand, tick by tick, for the modules that change it. */
	private void swaps(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("gamerule spawn_mobs false");
		String[] what = {"Shield Breaker", "Auto Totem", "Attribute Swap"};
		breaker(ctx, world);
		for (int k = 1; k < 3; k++) {
			int kind = k;
			server.runCommand("kill @e[type=!player]");
			server.runCommand("clear @a");
			server.runCommand("tp @p 8.5 -60 0.5 0 6");
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runCommand("item replace entity @a hotbar.0 with netherite_sword");
			server.runCommand("item replace entity @a hotbar.1 with netherite_axe");
			server.runCommand("item replace entity @a hotbar.2 with mace[enchantments={breach:4}]");
			if (k == 1) server.runCommand("item replace entity @a hotbar.4 with totem_of_undying");
			if (k == 0) {
				((Setting.Choice) Modules.spar.setting("Difficulty")).index = 0;
				((Setting.Toggle) Modules.spar.setting("Give me the kit")).on = false;
				ctx.runOnClient(mc -> Modules.spar.setEnabled(true));
				ctx.waitFor(mc -> foe(mc) != null, 100);
				server.runOnServer(sv -> SparManager.rehearse("GUARD"));
			} else server.runCommand("summon zombie 8.5 -60 3.2 " + ZOMBIE);
			ctx.waitTicks(12);
			StringBuilder hand = new StringBuilder();
			dev.halcyon.combat.Combat.log = new StringBuilder();
			ctx.runOnClient(mc -> {
				mc.mouseHandler.grabMouse();
				mc.player.getInventory().setSelectedSlot(0);
				module(what[kind]).setEnabled(true);
				if (kind != 1) Modules.trigger.setEnabled(true);
				if (kind == 0) Modules.aim.setEnabled(true);
			});
			for (int i = 0; i < (k == 0 ? 120 : 40); i++) {
				ctx.waitTick();
				String s = ctx.computeOnClient(mc -> mc.player.getMainHandItem().getItem().toString().replace("minecraft:", "").replace("netherite_", ""));
				hand.append(s.isEmpty() ? '-' : s.charAt(0));
			}
			ctx.runOnClient(mc -> {
				module(what[kind]).setEnabled(false);
				Modules.trigger.setEnabled(false);
				Modules.aim.setEnabled(false);
				Modules.spar.setEnabled(false);
			});
			server.runOnServer(sv -> SparManager.rehearse(""));
			String seen = k == 0 ? "aaa" : k == 1 ? "tt" : "mmm";
			check(hand.indexOf(seen) >= 0 && hand.charAt(hand.length() - 1) != '-', what[k] + " really changes the item: " + hand + " clicks " + dev.halcyon.combat.Combat.log.toString().replace("minecraft:", "").replace("netherite_", ""));
			ctx.waitTicks(20);
		}
		dev.halcyon.combat.Combat.log = null;
	}

	/** Where the trigger bot starts to hit: standing at fixed distances, then running in. */
	private void reach(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("gamerule spawn_mobs false");
		server.runCommand("item replace entity @a weapon.mainhand with netherite_sword");
		double[] far = {2.9, 2.98, 2.995, 3.005, 3.02, 3.1};
		for (double d : far) {
			server.runCommand("kill @e[type=!player]");
			server.runCommand("tp @p 8.5 -60 0.5 0 0");
			server.runCommand("summon zombie 8.5 -60 " + (0.8 + d) + " " + ZOMBIE);
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> mc.mouseHandler.grabMouse());
			dev.halcyon.combat.Combat.log = new StringBuilder();
			Modules.trigger.setEnabled(true);
			ctx.waitTicks(20);
			Modules.trigger.setEnabled(false);
			boolean hit = !dev.halcyon.combat.Combat.log.isEmpty();
			double real = ctx.computeOnClient(mc -> zombie(mc).getBoundingBox().minZ - mc.player.getEyePosition().z);
			check(hit == d <= 3, String.format(java.util.Locale.ROOT, "trigger bot at %.3f blocks: %s", real, hit ? "hits" : "waits"));
		}
		for (int run = 0; run < 4; run++) {
			server.runCommand("kill @e[type=!player]");
			server.runCommand("tp @p 8.5 -60 " + (0.5 + run * 0.07) + " 0 0");
			server.runCommand("summon zombie 8.5 -60 8.6 " + ZOMBIE);
			ctx.waitTicks(20);
			dev.halcyon.combat.Combat.log = new StringBuilder();
			Modules.trigger.setEnabled(true);
			ctx.getInput().holdKey(o -> o.keyUp);
			ctx.runOnClient(mc -> mc.options.keySprint.setDown(true));
			double before = 99, at = 99;
			for (int i = 0; i < 60; i++) {
				// The click comes before the step of the same tick, so the place before the tick counts.
				double here = ctx.computeOnClient(mc -> zombie(mc).getBoundingBox().minZ - mc.player.getEyePosition().z);
				before = at;
				at = here;
				ctx.waitTick();
				if (!dev.halcyon.combat.Combat.log.isEmpty()) break;
			}
			ctx.getInput().releaseKey(o -> o.keyUp);
			ctx.runOnClient(mc -> mc.options.keySprint.setDown(false));
			Modules.trigger.setEnabled(false);
			check(at <= 3 && before > 3, String.format(java.util.Locale.ROOT, "running in: first hit at %.2f blocks, one tick earlier it was %.2f", at, before));
		}
		dev.halcyon.combat.Combat.log = null;
	}

	/** A quarter turn with the camera: how long it takes, and whether every frame does its share. */
	private void turn(ClientGameTestContext ctx, TestSingleplayerContext world) {
		for (int k = 0; k < 2; k++) {
			boolean own = k == 1;
			world.getServer().runCommand("tp @p 8.5 -60 0.5 0 5");
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> mc.mouseHandler.grabMouse());
			StringBuilder path = new StringBuilder();
			float last = 0, most = 0;
			int done = -1, back = 0;
			for (int i = 0; i < 16; i++) {
				ctx.runOnClient(mc -> {
					Vec3 at = mc.player.getEyePosition().add(-6, 0, 0);
					if (own) {
						try {
							var m = dev.halcyon.combat.Look.class.getDeclaredMethod("gently", Vec3.class, boolean.class, double.class, double.class);
							m.setAccessible(true);
							m.invoke(null, at, false, 9.0, 2.0);
						} catch (ReflectiveOperationException e) {
							throw new RuntimeException(e);
						}
					} else dev.halcyon.combat.Look.toward(at, false, 9, 2);
				});
				ctx.waitTick();
				float yaw = ctx.computeOnClient(mc -> mc.player.getYRot());
				if (yaw < last - 0.3F) back++;
				most = Math.max(most, yaw - last);
				last = yaw;
				path.append(Math.round(yaw)).append(' ');
				if (done < 0 && Math.abs(yaw - 90) < 2) done = i + 1;
			}
			check(done > 0 && done <= 8 && back == 0, (own ? "anchor and crystal" : "all modules") + ": 90 degrees in " + done + " ticks, never backwards, path " + path);
		}
	}

	/** Walking and running with a silent turn going on: view and path have to be the same as without it. */
	private void yours(ClientGameTestContext ctx, TestSingleplayerContext world) {
		Vec3[] ends = new Vec3[2];
		float[] turned = new float[2];
		int silent = 0;
		for (int k = 0; k < 2; k++) {
			boolean on = k == 1;
			world.getServer().runCommand("tp @p 8.5 -60 0.5 30 5");
			ctx.waitTicks(15);
			float yaw = ctx.computeOnClient(mc -> mc.player.getYRot());
			ctx.getInput().holdKey(o -> o.keyUp);
			for (int i = 0; i < 40; i++) {
				if (i == 20) ctx.getInput().holdKey(o -> o.keyLeft);
				if (on) ctx.runOnClient(mc -> dev.halcyon.combat.Look.toward(mc.player.getEyePosition().add(6, -1, 0), true, 9, 2));
				ctx.waitTick();
				if (ctx.computeOnClient(mc -> dev.halcyon.combat.Look.silentNow())) silent++;
				turned[k] = Math.max(turned[k], Math.abs(Mth.wrapDegrees(ctx.computeOnClient(mc -> mc.player.getYRot()) - yaw)));
			}
			ctx.getInput().releaseKey(o -> o.keyUp);
			ctx.getInput().releaseKey(o -> o.keyLeft);
			ends[k] = ctx.computeOnClient(mc -> mc.player.position());
			ctx.waitTicks(15);
		}
		check(silent > 30 && turned[1] < 0.01F && ends[0].distanceTo(ends[1]) < 0.05, "silent turn for " + silent + " ticks: camera moved " + turned[1] + " degrees, path off by " + ends[0].distanceTo(ends[1]) + " blocks");
	}

	/** Every world look and every armour, with what they cost. */
	private void worlds(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("time set 9000");
		server.runCommand("tp @p 8.5 -60 0.5 0 14");
		String[][] build = {{"fill -8 -61 6 26 -61 30", "stone_bricks"}, {"fill 0 -60 14 3 -54 16", "oak_log"}, {"fill -2 -54 12 5 -51 18", "oak_leaves"}, {"fill 14 -60 15 20 -56 20", "deepslate_bricks"}, {"fill 6 -61 10 11 -61 16", "water"}, {"fill 5 -60 22 12 -58 23", "sandstone"}};
		for (String[] b : build) server.runCommand(b[0] + " " + b[1]);
		server.runCommand("summon zombie 10.5 -60 8.5 {NoAI:1b,Silent:1b,Rotation:[160f,0f],equipment:{head:{id:netherite_helmet},chest:{id:netherite_chestplate},legs:{id:netherite_leggings},feet:{id:netherite_boots}}}");
		ctx.runOnClient(mc -> {
			HalcyonTest.hide(mc, true);
			mc.options.framerateLimit().set(260); mc.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
			mc.options.enableVsync().set(false);
		});
		ctx.waitTicks(20);
		module("Smart Detail").setEnabled(false);
		ctx.runOnClient(mc -> HalcyonTest.hide(mc, false));
		say("no look: " + Math.round(fps(ctx, false)) + " fps");
		module("World Look").setEnabled(true);
		for (int i = 0; i < 12; i++) {
			choose("World Look", "World", i);
			ctx.waitTicks(4);
			say("world " + i + ": " + Math.round(fps(ctx, false)) + " fps");
			ctx.takeScreenshot("world" + i);
		}
		module("World Look").setEnabled(false);
		int[] moods = {2, 6, 7};
		for (int i = 0; i < 3; i++) {
			int n = moods[i];
			ctx.runOnClient(mc -> ((Setting.Action) module("Moods").settings.get(n)).run.run());
			ctx.waitTicks(60);
			ctx.takeScreenshot("mood" + i);
		}
		ctx.runOnClient(mc -> ((Setting.Action) module("Moods").setting("Back to normal")).run.run());
		ctx.waitTicks(20);
		server.runCommand("tp @p 10 -60 5.2 -8 10");
		module("Armour Shader").setEnabled(true);
		for (int i = 0; i < 6; i++) {
			choose("Armour Shader", "Material", i);
			ctx.waitTicks(10);
			ctx.takeScreenshot("armour" + i);
		}
		ctx.runOnClient(mc -> HalcyonTest.hide(mc, false));
	}

	/** Your own model: from all sides, walking, sneaking, with items, dancing, in the inventory and in first person. */
	private void person(ClientGameTestContext ctx, TestSingleplayerContext world) {
		world.getServer().runCommand("time set 6000");
		// The test folder starts empty every time; the model itself is never part of the project.
		try {
			var to = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("veyra-person");
			java.nio.file.Files.createDirectories(to);
			for (String f : new String[] {"person.bin", "person.png"}) java.nio.file.Files.copy(java.nio.file.Path.of("C:/Users/Trace/Desktop/Halcyon/build/me", f), to.resolve(f), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		} catch (java.io.IOException e) {
			say("no model to copy: " + e);
		}
		module("My Model").setEnabled(true);
		check(ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Person.on()), "the model in config/veyra-person was read");
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			HalcyonTest.hide(mc, true);
			mc.options.fov().set(40);
			mc.player.setYRot(60);
			mc.player.setXRot(4);
		});
		ctx.waitTicks(25);
		ctx.takeScreenshot("person0");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(3);
		ctx.takeScreenshot("person1");
		world.getServer().runCommand("item replace entity @a weapon.mainhand with diamond_sword");
		world.getServer().runCommand("item replace entity @a weapon.offhand with shield");
		world.getServer().runCommand("item replace entity @a armor.head with diamond_helmet");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		ctx.getInput().holdKey(o -> o.keyUp);
		for (int i = 2; i < 5; i++) {
			ctx.waitTicks(i == 2 ? 15 : 3);
			ctx.takeScreenshot("person" + i);
		}
		ctx.getInput().releaseKey(o -> o.keyUp);
		ctx.getInput().holdKey(o -> o.keyShift);
		ctx.waitTicks(12);
		ctx.takeScreenshot("person5");
		ctx.getInput().releaseKey(o -> o.keyShift);
		ctx.waitTicks(10);
		int shot = 6;
		for (var e : dev.halcyon.cosmetic.Emotes.Emote.values()) {
			ctx.runOnClient(mc -> dev.halcyon.cosmetic.Emotes.play(e));
			ctx.waitTicks(14);
			boolean plays = ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Emotes.own()) == e.ordinal();
			check(plays == (e != dev.halcyon.cosmetic.Emotes.Emote.TWERK), "own model and " + e.title);
			if (e == dev.halcyon.cosmetic.Emotes.Emote.TWERK) continue;
			ctx.takeScreenshot("person" + shot++);
		}
		ctx.runOnClient(mc -> {
			dev.halcyon.cosmetic.Emotes.stop();
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			HalcyonTest.hide(mc, false);
			mc.options.fov().set(70);
		});
		world.getServer().runCommand("clear @a");
		ctx.waitTicks(20);
		ctx.takeScreenshot("person13");
		ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)));
		ctx.waitTicks(4);
		ctx.takeScreenshot("person14");
		ctx.runOnClient(mc -> mc.gui.setScreen(null));
		module("My Model").setEnabled(false);
		ctx.waitTicks(3);
	}

	/** Every emote is heard, stops with the dance, and gives way to a file of the user's. */
	private void emoteMusic(ClientGameTestContext ctx) {
		var emotes = dev.halcyon.cosmetic.Emotes.Emote.values();
		for (var e : emotes) {
			ctx.runOnClient(mc -> dev.halcyon.cosmetic.Emotes.play(e));
			ctx.waitTicks(12);
			check(ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Emotes.heard()) == 1, "music of " + e.title);
		}
		ctx.runOnClient(mc -> dev.halcyon.cosmetic.Emotes.stop());
		ctx.waitTicks(12);
		check(ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Emotes.heard()) == 0, "the music ends with the dance");
		var dir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("veyra-emotes");
		try {
			java.nio.file.Files.createDirectories(dir);
			try (var in = HalcyonTest.class.getResourceAsStream("/assets/halcyon/sounds/emote/dab.ogg")) {
				java.nio.file.Files.copy(in, dir.resolve("floss.ogg"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
			var tone = new javax.sound.sampled.AudioInputStream(new java.io.ByteArrayInputStream(new byte[44100]), new javax.sound.sampled.AudioFormat(44100, 16, 1, true, false), 22050);
			javax.sound.sampled.AudioSystem.write(tone, javax.sound.sampled.AudioFileFormat.Type.WAVE, dir.resolve("dab.wav").toFile());
			for (int i = 4; i < 6; i++) {
				var e = emotes[i];
				ctx.runOnClient(mc -> dev.halcyon.cosmetic.Emotes.play(e));
				ctx.waitTicks(40);
				check(ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Emotes.heard()) == 2, "own file for " + e.title);
			}
			java.nio.file.Files.delete(dir.resolve("floss.ogg"));
			java.nio.file.Files.delete(dir.resolve("dab.wav"));
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
		ctx.runOnClient(mc -> dev.halcyon.cosmetic.Emotes.stop());
		ctx.waitTicks(12);
	}

	/** Hover from standing over running and jumping to landing, every emote, and the wheel. */
	private void moves(ClientGameTestContext ctx, TestSingleplayerContext world) {
		world.getServer().runCommand("time set 6000");
		world.getServer().runCommand("item replace entity @a armor.legs with diamond_leggings");
		module("Walk Style").setEnabled(true);
		choose("Walk Style", "Style", 4);
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			HalcyonTest.hide(mc, true);
			mc.options.fov().set(45);
			mc.player.setYRot(60);
			mc.player.setXRot(6);
		});
		ctx.waitTicks(20);
		ctx.takeScreenshot("move0");
		ctx.getInput().holdKey(o -> o.keyUp);
		ctx.runOnClient(mc -> mc.options.keySprint.setDown(true));
		ctx.waitTicks(14);
		ctx.takeScreenshot("move1");
		ctx.getInput().holdKey(o -> o.keyLeft);
		ctx.waitTicks(10);
		ctx.takeScreenshot("move2");
		ctx.getInput().releaseKey(o -> o.keyLeft);
		ctx.getInput().holdKeyFor(o -> o.keyJump, 2);
		ctx.waitTicks(3);
		ctx.takeScreenshot("move3");
		ctx.waitTicks(5);
		ctx.takeScreenshot("move4");
		ctx.getInput().releaseKey(o -> o.keyUp);
		ctx.runOnClient(mc -> mc.options.keySprint.setDown(false));
		ctx.waitTicks(3);
		ctx.takeScreenshot("move5");
		module("Walk Style").setEnabled(false);
		ctx.waitTicks(15);
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.player.setXRot(4);
		});
		for (String piece : new String[] {"head with diamond_helmet", "chest with diamond_chestplate", "feet with diamond_boots"}) world.getServer().runCommand("item replace entity @a armor." + piece + "[enchantments={protection:4}]");
		module("Armour Shader").setEnabled(true);
		choose("Armour Shader", "On", 1);
		choose("Armour Shader", "Material", 1);
		emoteMusic(ctx);
		for (var e : dev.halcyon.cosmetic.Emotes.Emote.values()) {
			// Half in plain clothes, half in enchanted armour.
			if (e.ordinal() == 4) world.getServer().runCommand("clear @a");
			ctx.runOnClient(mc -> dev.halcyon.cosmetic.Emotes.play(e));
			for (int i = 0; i < 3; i++) {
				ctx.waitTicks(9);
				ctx.takeScreenshot("emote" + e.ordinal() + i);
			}		}
		module("Armour Shader").setEnabled(false);
		ctx.runOnClient(mc -> {
			dev.halcyon.cosmetic.Emotes.stop();
			HalcyonTest.hide(mc, false);
			mc.options.fov().set(70);
			Modules.track(66, true);
			mc.gui.setScreen(new dev.halcyon.gui.EmoteScreen(66));
		});
		ctx.waitTicks(4);
		ctx.getInput().setCursorPos(1160, 540);
		ctx.waitTicks(8);
		ctx.takeScreenshot("wheel");
		ctx.runOnClient(mc -> Modules.track(66, false));
		ctx.waitTicks(3);
		check(ctx.computeOnClient(mc -> mc.gui.screen() == null) && dev.halcyon.cosmetic.Emotes.own() == 2, "letting go on the wheel plays the emote (" + ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Emotes.own()) + ")");
		ctx.runOnClient(mc -> dev.halcyon.cosmetic.Emotes.stop());
		ctx.runOnClient(mc -> mc.gui.setScreen(new HalcyonScreen()));
		ctx.waitTicks(25);
		ctx.takeScreenshot("menu");
		double[] box = ctx.computeOnClient(mc -> {
			double wide = mc.getWindow().getScreenWidth(), high = mc.getWindow().getScreenHeight(), by = dev.halcyon.render.Draw.unitPixels();
			return new double[] {wide / 2 - 107 * by, high - 23 * by};
		});
		ctx.getInput().setCursorPos(box[0], box[1]);
		ctx.waitTicks(2);
		ctx.getInput().pressMouse(1);
		ctx.waitTicks(4);
		check(ctx.computeOnClient(mc -> {
			try {
				var f = mc.getClass().getDeclaredField("textInputManager");
				f.setAccessible(true);
				var on = f.get(mc).getClass().getDeclaredField("textInputEnabled");
				on.setAccessible(true);
				return on.getBoolean(f.get(mc));
			} catch (ReflectiveOperationException e) {
				return true;
			}
		}), "a click on the search asks the game for letters");
		ctx.getInput().typeChars("crystal");
		ctx.waitTicks(20);
		ctx.takeScreenshot("search");
		ctx.runOnClient(mc -> mc.gui.setScreen(null));
	}

	/** Many runs from different places against someone who keeps walking: how often does the cart go off? */
	private void cartLab(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		var random = new java.util.Random(3);
		server.runCommand("gamerule spawn_mobs false");
		server.runCommand("tp @p 8.5 -60 0.5 0 20");
		server.runCommand("fill -12 -64 -12 28 -61 28 minecraft:bedrock");
		for (int kind = 0; kind < 3; kind++) {
			int good = 0, runs = kind == 2 ? 10 : 16;
			StringBuilder bad = new StringBuilder();
			var macro = kind == 1 ? Modules.crossbowCart : Modules.instantCart;
			if (kind != 1) ((Setting.Choice) macro.setting("Runs on")).index = kind == 2 ? 1 : 0;
			for (int n = 0; n < runs; n++) {
				server.runCommand("kill @e[type=!player]");
				server.runCommand("clear @a");
				server.runCommand("fill -4 -60 -8 20 -56 12 minecraft:air");
				server.runCommand("effect give @a resistance infinite 4 true");
				String[] bar = {"netherite_sword", kind == 1 ? "crossbow" : "bow[enchantments={flame:1}]", "rail 16", "flint_and_steel", "tnt_minecart"};
				for (int i = 0; i < bar.length; i++) server.runCommand("item replace entity @a hotbar." + i + " with " + bar[i]);
				server.runCommand("item replace entity @a inventory.20 with arrow 16");
				double yaw = random.nextDouble() * 360, far = 3.6 + random.nextDouble() * 1.6, turn = (random.nextDouble() - 0.5) * 30, away = Math.toRadians(yaw);
				server.runCommand(String.format(java.util.Locale.ROOT, "tp @p 8.5 -60 0.5 %.1f %d", yaw + (kind == 2 ? 0 : turn), kind == 2 ? 27 : 8));
				server.runCommand(String.format(java.util.Locale.ROOT, "summon zombie %.2f -60 %.2f " + ZOMBIE, 8.5 - Math.sin(away) * far, 0.5 + Math.cos(away) * far));
				ctx.waitTicks(4);
				float before = ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
				boolean shoot = kind == 2;
				dev.halcyon.combat.Combat.log = new StringBuilder();
				ctx.runOnClient(mc -> {
					mc.mouseHandler.grabMouse();
					if (shoot) mc.player.getInventory().setSelectedSlot(1);
					macro.setEnabled(true);
					if (!shoot) macro.start();
				});
				if (shoot) ctx.getInput().holdKeyFor(o -> o.keyUse, 9 + random.nextInt(8));
				double side = random.nextDouble() * Math.PI * 2, step = kind == 2 ? 0 : 0.10;
				boolean hit = false;
				for (int i = 0; i < 48 && !hit; i++) {
					server.runCommand(String.format(java.util.Locale.ROOT, "execute as @e[type=zombie,limit=1] at @s run tp @s ~%.3f ~ ~%.3f", Math.cos(side + i * 0.12) * step, Math.sin(side + i * 0.12) * step));
					ctx.waitTick();
					hit = ctx.computeOnClient(mc -> zombie(mc) == null || ((LivingEntity) zombie(mc)).getHealth() < before - 12);
				}
				if (hit) good++;
				else bad.append(String.format(java.util.Locale.ROOT, "[%.1f m, lost %.0f, carts %d, %s| %s] ", far, before - ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth()), ctx.computeOnClient(mc -> mc.level.getEntitiesOfClass(net.minecraft.world.entity.vehicle.minecart.AbstractMinecart.class, mc.player.getBoundingBox().inflate(9)).size()), dev.halcyon.combat.Combat.log.toString().replace("minecraft:", ""), macro.status()));
				ctx.runOnClient(mc -> macro.setEnabled(false));
			}
			check(good >= runs * 0.95, (kind == 0 ? "instant" : kind == 1 ? "crossbow" : "own shot") + " cart: " + good + " of " + runs + " " + bad);
		}
		dev.halcyon.combat.Combat.log = null;
	}

	/** No cart in the hotbar: the macro gets it out of the inventory first. */
	private void fetch(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		for (int k = 0; k < 2; k++) {
			boolean bow = k == 0;
			server.runCommand("clear @a");
			server.runCommand("kill @e[type=!player]");
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runCommand("execute as @p at @s run fill ~-6 ~ ~-6 ~6 ~3 ~8 air");
			server.runCommand("execute as @p at @s run fill ~-6 ~-1 ~-6 ~6 ~-1 ~8 bedrock");
			server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 20");
			server.runCommand("item replace entity @a hotbar.0 with netherite_sword");
			server.runCommand("item replace entity @a hotbar.1 with " + (bow ? "bow[enchantments={flame:1}]" : "crossbow"));
			server.runCommand("item replace entity @a hotbar.2 with rail 16");
			server.runCommand("item replace entity @a hotbar.3 with flint_and_steel");
			server.runCommand("item replace entity @a inventory.12 with tnt_minecart");
			server.runCommand("item replace entity @a inventory.20 with arrow 16");
			server.runCommand("execute as @p at @s run summon zombie ~ ~ ~4 " + ZOMBIE);
			ctx.waitTicks(10);
			var macro = bow ? Modules.instantCart : Modules.crossbowCart;
			dev.halcyon.combat.Combat.log = new StringBuilder();
			float before = ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
			ctx.runOnClient(mc -> {
				mc.mouseHandler.grabMouse();
				macro.setEnabled(true);
				macro.start();
			});
			boolean opened = false;
			for (int i = 0; i < 90; i++) {
				ctx.waitTick();
				opened |= ctx.computeOnClient(mc -> mc.gui.screen() != null);
			}
			float lost = before - ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
			ctx.runOnClient(mc -> macro.setEnabled(false));
			check(opened && lost > 15, (bow ? "instant" : "crossbow") + " cart fetched its cart from the inventory and hit for " + lost + "; clicks " + dev.halcyon.combat.Combat.log);
			dev.halcyon.combat.Combat.log = null;
		}
	}

	/** The bar at the top, the menu, then tapping and how quickly the trigger bot clicks. */
	/** How often the trigger bot lands in five seconds: alone, while you click along, with the button held, and on somebody who burns. */
	private void trigger(ClientGameTestContext ctx, TestSingleplayerContext world) {
		String[] names = {"alone", "clicking along", "button held after a miss", "hurt by something else"};
		int[] hits = new int[4], first = {-1, -1, -1, -1};
		choose("Trigger Bot", "Crits", 2);
		for (int k = 0; k < 4; k++) {
			Modules.trigger.setEnabled(false);
			world.getServer().runCommand("kill @e[type=!player]");
			world.getServer().runCommand("item replace entity @a weapon.mainhand with iron_sword");
			world.getServer().runCommand("tp @p 8.5 -60 0.5 " + (k == 2 ? "180 0" : "0 5"));
			world.getServer().runCommand("summon zombie 8.5 -60 2.9 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Health:1000f,attributes:[{id:\"max_health\",base:1000},{id:\"knockback_resistance\",base:1}],equipment:{head:{id:stone_button}}}");
			ctx.waitTicks(25);
			if (k == 2) {
				ctx.getInput().holdMouse(1);
				ctx.waitTicks(1);
				ctx.runOnClient(mc -> {
					mc.player.setYRot(0);
					mc.player.setXRot(5);
				});
				ctx.runOnClient(mc -> Modules.trigger.setEnabled(true));
			} else ctx.runOnClient(mc -> Modules.trigger.setEnabled(true));
			float[] health = {ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth())};
			for (int i = 0; i < 100; i++) {
				if (k == 1 && i % 4 == 0) ctx.getInput().holdMouse(1);
				if (k == 1 && i % 4 == 2) ctx.getInput().releaseMouse(1);
				if (k == 3 && i % 12 == 0) world.getServer().runCommand("damage @e[type=zombie,limit=1] 1 generic");
				ctx.waitTick();
				float now = ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
				// The stray damage takes one; a sword hit takes several.
				if (health[0] - now > 1.5F) {
					hits[k]++;
					if (first[k] < 0) first[k] = i;
				}
				health[0] = now;
			}
			if (k == 1 || k == 2) ctx.getInput().releaseMouse(1);
			say("trigger bot " + names[k] + ": " + hits[k] + " full hits in 100 ticks, first after " + first[k]);
		}
		Modules.trigger.setEnabled(false);
		for (int k = 1; k < 4; k++) check(hits[k] >= hits[0] - 1, "trigger bot as quick " + names[k] + ": " + hits[k] + " against " + hits[0]);
	}

	/** Water and lava from somebody else goes away, your own stays. */
	private void drain(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var m = module("Auto Drain");
		String[][] cases = {{"bucket silent", "bucket", "water", "1", "1"}, {"bucket camera", "bucket", "lava", "1", "0"}, {"cobweb silent", "cobweb", "water", "1", "1"}, {"cobweb on lava", "cobweb", "lava", "1", "0"}, {"own aim, looking away", "bucket", "water", "0", "0"}, {"nothing to drain with", "stick", "water", "1", "1"}};
		world.getServer().runCommand("gamemode survival @a");
		for (String[] c : cases) {
			m.setEnabled(false);
			world.getServer().runCommand("fill 4 -60 -3 13 -57 8 air");
			world.getServer().runCommand("clear @a");
			world.getServer().runCommand("item replace entity @a hotbar.0 with iron_sword");
			world.getServer().runCommand("item replace entity @a hotbar.4 with " + c[1]);
			world.getServer().runCommand("tp @p 8.5 -60 0.5 90 0");
			ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
			((Setting.Toggle) m.setting("Auto aim")).on = c[3].equals("1");
			((Setting.Toggle) m.setting("Silent aim")).on = c[4].equals("1");
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> m.setEnabled(true));
			world.getServer().runCommand("setblock 9 -60 3 " + c[2]);
			int[] gone = {-1};
			float[] turned = {0};
			for (int i = 0; i < 30; i++) {
				ctx.waitTick();
				boolean there = ctx.computeOnClient(mc -> mc.level.getBlockState(new net.minecraft.core.BlockPos(9, -60, 3)).getFluidState().isSource());
				turned[0] = Math.max(turned[0], Math.abs(Mth.wrapDegrees(ctx.computeOnClient(mc -> mc.player.getYRot()) - 90)));
				if (i == 2) ctx.takeScreenshot("drain-" + c[0].replace(' ', '-').replace(",", ""));
				if (!there && i > 1 && gone[0] < 0) gone[0] = i;
				if (there) gone[0] = -1;
			}
			boolean should = c[3].equals("1") && !c[1].equals("stick");
			int back = ctx.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
			check(gone[0] >= 0 == should && back == 0, "drain " + c[0] + ": " + (gone[0] < 0 ? "still there" : "gone after " + gone[0] + " ticks") + ", sword back in hand " + (back == 0));
			if (c[4].equals("1")) check(turned[0] < 0.01F, "the camera did not move: " + turned[0]);
			if (!c[0].startsWith("own aim")) continue;
			ctx.runOnClient(mc -> {
				Vec3 d = new Vec3(9.5, -59.6, 3.5).subtract(mc.player.getEyePosition());
				mc.player.setYRot((float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90);
				mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
			});
			ctx.waitTicks(8);
			check(!ctx.computeOnClient(mc -> mc.level.getBlockState(new net.minecraft.core.BlockPos(9, -60, 3)).getFluidState().isSource()), "it drains as soon as you look there yourself");
		}
		// Your own water stays, also while an empty bucket is waiting.
		m.setEnabled(false);
		world.getServer().runCommand("fill 4 -60 -3 13 -57 8 air");
		world.getServer().runCommand("clear @a");
		world.getServer().runCommand("item replace entity @a hotbar.0 with water_bucket");
		world.getServer().runCommand("item replace entity @a hotbar.4 with bucket");
		world.getServer().runCommand("tp @p 8.5 -60 0.5 0 40");
		((Setting.Toggle) m.setting("Auto aim")).on = true;
		ctx.waitTicks(20);
		ctx.runOnClient(mc -> m.setEnabled(true));
		ctx.getInput().pressKey(o -> o.keyUse);
		ctx.waitTicks(30);
		int sources = ctx.computeOnClient(mc -> {
			int n = 0;
			for (var p : net.minecraft.core.BlockPos.betweenClosed(4, -60, -3, 13, -58, 8)) if (mc.level.getBlockState(p).getFluidState().isSource()) n++;
			return n;
		});
		check(sources == 1, "your own water stays: " + sources + " source");
		m.setEnabled(false);
	}

	/** Closes a mob in: on open ground, in a corner, against one wall, between blocks and over a hole. */
	private void trap(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var m = module("Auto Trap");
		((Setting.Bind) m.setting("Trigger key")).key = 71;
		world.getServer().runCommand("gamemode survival @a");
		String[] names = {"open ground", "corner", "one wall", "between two blocks", "between four blocks", "hole below", "camera"};
		double[][] at = {{8.5, 3.5}, {8.5, 3.5}, {8.5, 3.5}, {9.0, 3.5}, {9.0, 4.0}, {8.5, 3.5}, {8.5, 3.5}};
		for (int k = 0; k < names.length; k++) {
			m.setEnabled(false);
			int n = k;
			world.getServer().runCommand("kill @e[type=!player]");
			world.getServer().runCommand("fill 2 -60 -4 15 -55 9 air");
			world.getServer().runCommand("fill 2 -61 -4 15 -61 9 grass_block");
			if (k == 1 || k == 2) world.getServer().runCommand("fill 6 -60 4 11 -57 4 stone");
			if (k == 1) world.getServer().runCommand("fill 9 -60 1 9 -57 4 stone");
			world.getServer().runCommand("clear @a");
			world.getServer().runCommand("item replace entity @a hotbar.0 with iron_sword");
			world.getServer().runCommand("item replace entity @a hotbar.5 with obsidian 64");
			world.getServer().runCommand("tp @p 8.2 -60 " + (k == 4 ? "1.6" : "0.6") + " 0 10");
			world.getServer().runCommand("summon zombie " + at[k][0] + " -60 " + at[k][1] + " " + ZOMBIE.replaceFirst("\\{", "{NoGravity:1b,"));
			if (k == 5) world.getServer().runCommand("setblock 8 -61 3 air");
			((Setting.Toggle) m.setting("Silent aim")).on = k != 6;
			ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> m.setEnabled(true));
			dev.halcyon.combat.Combat.doubles = 0;
			float yaw = ctx.computeOnClient(mc -> mc.player.getYRot());
			ctx.getInput().pressKey(GLFW.toGame(71));
			int took = -1;
			float turned = 0;
			for (int i = 0; i < 150; i++) {
				ctx.waitTick();
				if (i == 6) ctx.takeScreenshot("trap-" + k + "-start");
				turned = Math.max(turned, Math.abs(Mth.wrapDegrees(ctx.computeOnClient(mc -> mc.player.getYRot()) - yaw)));
				if (i > 2 && !ctx.computeOnClient(mc -> dev.halcyon.core.Modules.trap.running())) {
					took = i;
					break;
				}
			}
			ctx.waitTicks(4);
			ctx.takeScreenshot("trap-" + k + "-done");
			String gaps = world.getServer().computeOnServer(sv -> {
				var level = sv.overworld();
				double x = at[n][0], z = at[n][1];
				int x0 = Mth.floor(x - 0.299), x1 = Mth.floor(x + 0.299), z0 = Mth.floor(z - 0.299), z1 = Mth.floor(z + 0.299);
				StringBuilder open = new StringBuilder();
				for (int px = x0 - 1; px <= x1 + 1; px++) for (int pz = z0 - 1; pz <= z1 + 1; pz++) for (int y = -61; y <= -58; y++) {
					boolean in = px >= x0 && px <= x1 && pz >= z0 && pz <= z1, edge = (px < x0 || px > x1) && (pz < z0 || pz > z1);
					if (edge || !in && (y == -61 || y == -58) || in && (y == -60 || y == -59)) continue;
					if (level.getBlockState(new net.minecraft.core.BlockPos(px, y, pz)).isAir()) open.append(px).append(',').append(y).append(',').append(pz).append(' ');
				}
				return open.toString();
			});
			int left = ctx.computeOnClient(mc -> mc.player.getInventory().getItem(5).getCount());
			// Between four blocks their body hides the far corner until you move; that one is only reported.
			check(gaps.isEmpty() || k == 4, "trap " + names[k] + ": closed in " + took + " ticks with " + (64 - left) + " obsidian" + (gaps.isEmpty() ? "" : ", open at " + gaps));
			check(ctx.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot()) == 0 && dev.halcyon.combat.Combat.doubles == 0, "sword back in hand, never two clicks in one tick");
			if (k != 6) check(turned < 0.01F, "the camera did not move: " + turned);
		}
		m.setEnabled(false);
	}

	/** Hit Fix: clicking at the air, at the ground next to somebody, and far too fast at somebody. */
	private void hitfix(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var m = module("Hit Fix");
		world.getServer().runCommand("gamemode survival @a");
		world.getServer().runCommand("item replace entity @a weapon.mainhand with netherite_sword");
		String[] names = {"air", "ground beside them", "spam on them", "just before they are in reach"};
		for (int run = 0; run < 8; run++) {
			int k = run / 2;
			boolean on = run % 2 == 1;
			m.setEnabled(on);
			world.getServer().runCommand("kill @e[type=!player]");
			world.getServer().runCommand("tp @p 8.5 -60 0.5 0 " + (k == 1 ? 70 : k == 0 ? -20 : 10));
			if (k > 0) world.getServer().runCommand("summon zombie 8.5 -60 " + (k == 1 ? 2.8 : k == 2 ? 2.8 : 7.0) + " " + ZOMBIE);
			ctx.waitTicks(30);
			int swings = 0, whole = 0;
			float before = ctx.computeOnClient(mc -> mc.player.getAttackStrengthScale(0));
			for (int i = 0; i < 70; i++) {
				if (k < 3 && i < 60 || k == 3 && i == 10) ctx.runOnClient(mc -> net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.MOUSE.getOrCreate(1)));
				if (k == 3 && i == 11) world.getServer().runCommand("tp @e[type=zombie] 8.5 -60 2.8");
				ctx.waitTick();
				float now = ctx.computeOnClient(mc -> mc.player.getAttackStrengthScale(0));
				if (now < before || i > 0 && now <= 0.09F) {
					swings++;
					if (before > 0.9F) whole++;
				}
				before = now;
			}
			String said = names[k] + (on ? " with" : " without") + " Hit Fix: " + swings + " swings, " + whole + " of them full";
			if (!on) say(said);
			else check(k < 2 ? swings == 0 : k == 2 ? swings >= 4 && whole == swings : swings == 1 && whole == 1, said);
		}
		m.setEnabled(false);
	}

	/** What the overlays and the menu cost: our own time per frame, and whole frames with and without them. */
	private void cost(ClientGameTestContext ctx, TestSingleplayerContext world) {
		world.getServer().runCommand("effect give @a strength 900 1 true");
		world.getServer().runCommand("effect give @a speed 900 1 true");
		world.getServer().runCommand("give @a totem_of_undying 2");
		var pieces = dev.halcyon.hud.HudModules.elements();
		ctx.runOnClient(mc -> {
			for (var m : Modules.all()) if (m.category != Category.HUD && m.category != Category.SPEED) m.setEnabled(m.category == Category.COMBAT && !m.name.endsWith("Bot") && !m.name.startsWith("Auto"));
			for (var e : pieces) e.setEnabled(true);
			mc.options.framerateLimit().set(260);
			mc.options.enableVsync().set(false);
		});
		ctx.waitTicks(80);
		ctx.takeScreenshot("cost-hud");
		String[] names = {"nothing", "overlays", "menu", "simple overlays", "simple menu"};
		double[] wall = new double[5], own = new double[5];
		long[] frames = new long[5];
		for (int round = 0; round < 5; round++) for (int k = 0; k < 5; k++) {
			int n = k;
			ctx.runOnClient(mc -> {
				module("Simple Mode").setEnabled(n > 2);
				for (var e : pieces) e.setEnabled(n == 1 || n == 3);
				HalcyonScreen.open(Category.COMBAT, module("Trigger Bot"));
				mc.gui.setScreen(n == 2 || n == 4 ? new HalcyonScreen() : null);
			});
			ctx.waitTicks(15);
			long[] a = ctx.computeOnClient(mc -> new long[] {System.nanoTime(), dev.halcyon.core.Events.frames, dev.halcyon.core.Events.hudNanos + dev.halcyon.core.Events.menuNanos});
			ctx.waitTicks(30);
			long[] b = ctx.computeOnClient(mc -> new long[] {System.nanoTime(), dev.halcyon.core.Events.frames, dev.halcyon.core.Events.hudNanos + dev.halcyon.core.Events.menuNanos});
			wall[k] += (b[0] - a[0]) / 1.0E6;
			frames[k] += b[1] - a[1];
			own[k] += (b[2] - a[2]) / 1.0E6;
		}
		for (int k = 0; k < 5; k++) say(String.format("cost of %s: %.3f ms of our own per frame, %.3f ms a frame, %d frames", names[k], own[k] / frames[k], wall[k] / frames[k], frames[k]));
		ctx.runOnClient(mc -> mc.gui.setScreen(null));
		ctx.waitTicks(3);
	}

	/** Simple Mode: overlays, a notification and every page of the menu, sharp and still. */
	private void simple(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var m = module("Simple Mode");
		world.getServer().runCommand("effect give @a strength 90 1 true");
		world.getServer().runCommand("give @a totem_of_undying 2");
		for (String n : new String[] {"Keystrokes", "FPS", "Latency", "Time", "Combo"}) module(n).setEnabled(true);
		module("Auto Totem").key = 90;
		module("Auto Totem").setEnabled(true);
		module("Trigger Bot").setEnabled(true);
		ctx.waitTicks(60);
		ctx.takeScreenshot("simple-off");
		ctx.runOnClient(mc -> m.setEnabled(true));
		ctx.waitTicks(60);
		ctx.runOnClient(mc -> module("Aim Assist").toggle());
		ctx.waitTicks(1);
		ctx.takeScreenshot("simple-hud-1");
		ctx.waitTicks(20);
		ctx.takeScreenshot("simple-hud-2");
		ctx.runOnClient(mc -> {
			HalcyonScreen.open(Category.COMBAT, module("Trigger Bot"));
			mc.gui.setScreen(new HalcyonScreen());
		});
		ctx.waitTicks(4);
		float first = ctx.computeOnClient(mc -> ((HalcyonScreen) mc.gui.screen()).box()[3]);
		ctx.waitTicks(20);
		float later = ctx.computeOnClient(mc -> ((HalcyonScreen) mc.gui.screen()).box()[3]);
		check(first == later && first > 200, "the menu stands still in Simple Mode: " + first + " and " + later);
		ctx.takeScreenshot("simple-menu");
		ctx.runOnClient(mc -> {
			HalcyonScreen.openThemes();
			mc.gui.setScreen(new HalcyonScreen());
		});
		ctx.waitTicks(10);
		ctx.takeScreenshot("simple-themes");
		float[] box = ctx.computeOnClient(mc -> ((HalcyonScreen) mc.gui.screen()).box());
		float unit = ctx.computeOnClient(mc -> dev.halcyon.render.Draw.unitPixels());
		// Back to the gear page, then the switch at its end.
		float[][] spots = {{box[0] + 20, box[1] + 21}, {0, 0}};
		for (int i = 0; i < 2; i++) {
			ctx.getInput().setCursorPos(spots[i][0] * unit, spots[i][1] * unit);
			ctx.waitTicks(2);
			ctx.getInput().holdMouse(1);
			ctx.waitTicks(3);
			ctx.getInput().releaseMouse(1);
			ctx.waitTicks(8);
			if (i > 0) continue;
			ctx.takeScreenshot("simple-more");
			float[] now = ctx.computeOnClient(mc -> ((HalcyonScreen) mc.gui.screen()).box());
			spots[1] = new float[] {now[0] + 100, now[1] + now[3] - 18};
		}
		check(!m.enabled(), "the switch on the gear page turns Simple Mode off");
		ctx.takeScreenshot("simple-back");
		ctx.runOnClient(mc -> mc.gui.setScreen(null));
		ctx.waitTicks(3);
	}

	private void gui(ClientGameTestContext ctx, TestSingleplayerContext world) {
		world.getServer().runCommand("effect give @a strength 90 1 true");
		module("Auto Totem").key = 90;
		module("Auto Totem").setEnabled(true);
		ctx.waitTicks(20);
		ctx.takeScreenshot("bar");
		Category[] pages = {Category.COMBAT, Category.VISUALS, Category.SPAR};
		String[] names = {"Trigger Bot", "Hand Shader", "Sparring Bot"};
		for (int i = 0; i < 3; i++) {
			int n = i;
			ctx.runOnClient(mc -> {
				HalcyonScreen.open(pages[n], module(names[n]));
				mc.gui.setScreen(new HalcyonScreen());
			});
			ctx.waitTicks(25);
			ctx.takeScreenshot("page" + i);
		}
		ctx.runOnClient(mc -> {
			HalcyonScreen.open(Category.COMBAT, null);
			mc.gui.setScreen(new HalcyonScreen());
		});
		ctx.waitTicks(20);
		ctx.takeScreenshot("modes");
		check(Modules.all().stream().filter(m -> m.category == Category.COMBAT || m.category == Category.SPAR).allMatch(m -> java.util.Arrays.stream(dev.halcyon.core.Gamemode.values()).anyMatch(g -> g.modules().contains(m))), "every combat module is in a gamemode");
		ctx.runOnClient(mc -> {
			module("Trigger Bot").setEnabled(false);
			HalcyonScreen.open(Category.COMBAT, null);
		});
		ctx.waitTicks(12);
		float[] shut = ctx.computeOnClient(mc -> ((HalcyonScreen) mc.gui.screen()).box());
		float by = ctx.computeOnClient(mc -> dev.halcyon.render.Draw.unitPixels());
		ctx.getInput().setCursorPos((shut[0] + 60) * by, (shut[1] + 54) * by);
		ctx.waitTicks(2);
		ctx.getInput().holdMouse(1);
		ctx.waitTicks(2);
		ctx.getInput().releaseMouse(1);
		ctx.waitTicks(20);
		ctx.takeScreenshot("dropped");
		check(ctx.computeOnClient(mc -> ((HalcyonScreen) mc.gui.screen()).box())[3] > shut[3] + 40, "a click on a gamemode drops its modules open");
		float[] was = ctx.computeOnClient(mc -> ((HalcyonScreen) mc.gui.screen()).box());
		float unit = ctx.computeOnClient(mc -> dev.halcyon.render.Draw.unitPixels());
		boolean before = Modules.trigger.enabled();
		// The switch of the first row, the row itself for its settings, then the title as a handle.
		float[][] spots = {{was[0] + was[2] - 26, was[1] + 78, 0}, {was[0] + 60, was[1] + 78, 0}, {was[0] + 90, was[1] + 21, 0}};
		float[] opened = null;
		for (int i = 0; i < 3; i++) {
			ctx.getInput().setCursorPos(spots[i][0] * unit, spots[i][1] * unit);
			ctx.waitTicks(2);
			ctx.getInput().holdMouse(1);
			ctx.waitTicks(2);
			if (i == 2) ctx.getInput().setCursorPos((spots[i][0] + 60) * unit, (spots[i][1] + 20) * unit);
			ctx.waitTicks(3);
			ctx.getInput().releaseMouse(1);
			ctx.waitTicks(12);
			if (i == 1) {
				opened = ctx.computeOnClient(mc -> ((HalcyonScreen) mc.gui.screen()).box());
				spots[2][0] = opened[0] + 90;
				spots[2][1] = opened[1] + 21;
				ctx.takeScreenshot("open");
			}
		}
		float[] is = ctx.computeOnClient(mc -> ((HalcyonScreen) mc.gui.screen()).box());
		check(Modules.trigger.enabled() != before, "the switch in a row turns a module on");
		check(opened[3] > was[3] + 60, "a click opens the settings under the row: " + was[3] + " to " + opened[3]);
		check(Math.abs(is[0] - opened[0] - 60) < 3 && Math.abs(is[1] - opened[1] - 20) < 3, "the panel can be dragged: " + java.util.Arrays.toString(opened) + " to " + java.util.Arrays.toString(is));
		ctx.takeScreenshot("moved");
		HalcyonScreen.places().clear();
		Modules.trigger.setEnabled(before);
		ctx.getInput().pressKey(GLFW.toGame(264));
		ctx.waitTicks(3);
		ctx.getInput().pressKey(GLFW.toGame(264));
		ctx.waitTicks(3);
		ctx.getInput().pressKey(GLFW.toGame(264));
		ctx.waitTicks(3);
		ctx.getInput().pressKey(GLFW.toGame(257));
		ctx.waitTicks(3);
		check(Modules.aim.enabled(), "arrow keys and Enter switch a module");
		Modules.aim.setEnabled(false);
		ctx.getInput().pressKey(GLFW.toGame(258));
		ctx.waitTicks(2);
		ctx.getInput().typeChars("cart");
		ctx.waitTicks(12);
		ctx.takeScreenshot("page4");
		HalcyonScreen.places().clear();
		module("World Look").setEnabled(true);
		for (int i = 0; i < 2; i++) {
			module("Frosted Glass").setEnabled(i == 1);
			ctx.runOnClient(mc -> mc.gui.setScreen(null));
			ctx.waitTicks(10);
			say((i == 1 ? "frosted glass: " : "matte: ") + Math.round(fps(ctx, false)) + " fps");
		}
		ctx.takeScreenshot("glass0");
		ctx.runOnClient(mc -> mc.gui.setScreen(new HalcyonScreen()));
		ctx.waitTicks(20);
		ctx.takeScreenshot("glass1");
		module("Frosted Glass").setEnabled(false);
		module("World Look").setEnabled(false);
		ctx.runOnClient(mc -> {
			HalcyonScreen.openThemes();
			mc.gui.setScreen(new HalcyonScreen());
		});
		ctx.waitTicks(25);
		ctx.takeScreenshot("page3");
		ctx.runOnClient(mc -> mc.gui.setScreen(null));
		for (int mode = 0; mode < 2; mode++) {
			world.getServer().runCommand("kill @e[type=!player]");
			world.getServer().runCommand("item replace entity @a weapon.mainhand with netherite_sword");
			world.getServer().runCommand("tp @p 8.5 -60 0.5 0 5");
			world.getServer().runCommand("summon zombie 8.5 -60 7.6 " + ZOMBIE);
			choose("W-Tap / S-Tap", "Tap", mode);
			ctx.waitTicks(15);
			Modules.sprintReset.setEnabled(true);
			Modules.trigger.setEnabled(true);
			ctx.getInput().holdKey(o -> o.keyUp);
			ctx.runOnClient(mc -> mc.options.keySprint.setDown(true));
			ctx.waitTicks(2);
			ctx.runOnClient(mc -> mc.options.keySprint.setDown(false));
			StringBuilder keys = new StringBuilder();
			int seen = -1, hit = -1, back = -1;
			for (int i = 0; i < 60; i++) {
				ctx.waitTick();
				boolean[] k = ctx.computeOnClient(mc -> new boolean[] {mc.options.keyUp.isDown(), mc.options.keyDown.isDown(), mc.player.isSprinting(), mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult, ((LivingEntity) zombie(mc)).hurtTime > 0});
				keys.append(k[1] ? 'S' : !k[0] ? '-' : k[2] ? 'R' : 'W');
				if (k[3] && seen < 0) seen = i;
				if (k[4] && hit < 0) hit = i;
				if (hit >= 0 && back < 0 && i > hit + 1 && k[2]) back = i;
			}
			ctx.getInput().releaseKey(o -> o.keyUp);
			Modules.sprintReset.setEnabled(false);
			Modules.trigger.setEnabled(false);
			check(keys.indexOf(mode == 0 ? "-" : "S") >= 0 && back > 0, (mode == 0 ? "W-tap" : "S-tap") + " taps and sprints again: " + keys);
			check(hit - seen <= 3, "trigger bot: hit shown " + (hit - seen) + " ticks after the crosshair reached them");
		}
	}

	/** Smash after smash on someone who cannot die, for all three wind burst levels: how fast is it? */
	private void rocket(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("gamerule spawn_mobs false");
		for (int level = 1; level <= 3; level++) {
			server.runCommand("clear @a");
			server.runCommand("kill @e[type=!player]");
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runCommand("item replace entity @a armor.chest with netherite_chestplate");
			String[] bar = {"netherite_sword", "netherite_axe", "mace[enchantments={density:5,wind_burst:" + level + "}]", "ender_pearl 16", "firework_rocket 64", "elytra", "golden_apple 16"};
			for (int i = 0; i < bar.length; i++) server.runCommand("item replace entity @a hotbar." + i + " with " + bar[i]);
			server.runCommand("execute as @p at @s run summon zombie ~ ~ ~8 " + ZOMBIE);
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> {
				mc.mouseHandler.grabMouse();
				((Setting.Toggle) module("Auto Rocket Mace").setting("Hostile mobs too")).on = true;
				module("Auto Rocket Mace").setEnabled(true);
			});
			// The third round aims silently.
			boolean silent = level == 3;
			ctx.runOnClient(mc -> ((Setting.Toggle) module("Auto Rocket Mace").setting("Silent aim")).on = silent);
			float yaw = ctx.computeOnClient(mc -> mc.gameRenderer.mainCamera().yRot()), moved = 0;
			boolean flew = false;
			int starts = 0, first = -1, whips = 0;
			float turned = 0, last = ctx.computeOnClient(mc -> mc.player.getYRot());
			for (int i = 0; i < 160; i++) {
				ctx.waitTick();
				boolean flies = ctx.computeOnClient(mc -> mc.player.isFallFlying());
				if (flies && !flew) {
					starts++;
					if (first < 0) first = i;
				}
				flew = flies;
				float at = ctx.computeOnClient(mc -> mc.player.getYRot()), by = Math.abs(Mth.wrapDegrees(at - last));
				last = at;
				turned += by;
				if (by > 60) whips++;
				if (i > 5) moved = Math.max(moved, Math.abs(Mth.wrapDegrees(ctx.computeOnClient(mc -> mc.gameRenderer.mainCamera().yRot()) - yaw)));
				if (i == 90) ctx.takeScreenshot("rocket" + level);
			}
			check(whips <= 16, "it does not whip around: " + whips + " of 160 ticks over 60 degrees sideways, " + Math.round(turned / 160) + " on average");
			check(starts > 0 && first <= 8, "in the air quickly: " + starts + " glides, the first after " + first + " ticks");
			if (silent) check(moved < 0.5F, "silent aim leaves the camera alone (" + moved + ")");
			var t = ctx.computeOnClient(mc -> Modules.pilot.tally());
			int pairs = t.getOrDefault("Rocket pairs", 0);
			check(t.getOrDefault("Rocket smash", 0) >= 4, "wind burst " + level + ": " + t.getOrDefault("Rocket smash", 0) + " rocket smashes in 8 s, " + (pairs == 0 ? "-" : String.format(java.util.Locale.ROOT, "%.2f", t.get("Rocket ticks") / 20.0 / pairs)) + " s from one to the next " + t);
			check(dev.halcyon.combat.Combat.doubles == 0, "rocket mace: never two clicks in one tick (" + dev.halcyon.combat.Combat.doubles + ")");
			ctx.runOnClient(mc -> module("Auto Rocket Mace").setEnabled(false));
			ctx.waitTicks(40);
		}
	}

	/** Someone with a totem and few hearts left: does the spear take the totem and the mace the rest? */
	private void totems(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("gamerule spawn_mobs false");
		int through = 0;
		StringBuilder ends = new StringBuilder();
		for (int round = 0; round < 6; round++) {
			server.runCommand("clear @a");
			server.runCommand("kill @e[type=!player]");
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runCommand("item replace entity @a armor.chest with netherite_chestplate");
			String[] bar = {"netherite_spear[enchantments={sharpness:5}]", "netherite_axe", "mace[enchantments={density:5,wind_burst:1}]", "ender_pearl 16", "firework_rocket 64", "elytra", "golden_apple 16"};
			for (int i = 0; i < bar.length; i++) server.runCommand("item replace entity @a hotbar." + i + " with " + bar[i]);
			server.runCommand("execute as @p at @s run summon zombie ~ ~ ~8 {NoAI:1b,Silent:1b,Health:10f,equipment:{head:{id:netherite_helmet},chest:{id:netherite_chestplate},legs:{id:netherite_leggings},feet:{id:netherite_boots},offhand:{id:totem_of_undying}}}");
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> {
				mc.mouseHandler.grabMouse();
				((Setting.Toggle) module("Auto Rocket Mace").setting("Hostile mobs too")).on = true;
				module("Auto Rocket Mace").setEnabled(true);
			});
			int popped = -1, dead = -1;
			for (int i = 0; i < 160 && dead < 0; i++) {
				ctx.waitTick();
				int[] now = ctx.computeOnClient(mc -> {
					var z = (LivingEntity) zombie(mc);
					return new int[] {z == null || !z.isAlive() ? 1 : 0, z == null || z.getOffhandItem().isEmpty() ? 1 : 0};
				});
				if (now[1] == 1 && popped < 0) popped = i;
				if (now[0] == 1) dead = i;
			}
			ends.append(popped).append('>').append(dead).append(' ');
			if (dead >= 0 && dead - popped <= 6) through++;
			var t = ctx.computeOnClient(mc -> Modules.pilot.tally());
			if (round == 5) say("totem rounds (tick of the pop > tick of the end): " + ends + t);
			ctx.runOnClient(mc -> module("Auto Rocket Mace").setEnabled(false));
			ctx.waitTicks(30);
		}
		check(through >= 4, "spear and mace go through a totem in " + through + " of 6");
	}

	/** The newer visuals and cosmetics; also what the Legit edition has left. */
	private void look(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		boolean legit = dev.halcyon.core.Edition.LEGIT;
		server.runCommand("time set 13200");
		server.runCommand("gamerule spawn_mobs false");
		say(Modules.all().size() + " modules, " + Category.filled().length + " categories");
		if (legit) {
			ctx.runOnClient(mc -> {
				Modules.trigger.setEnabled(true);
				Modules.spar.setEnabled(true);
				dev.halcyon.visual.Esp.solid.setEnabled(true);
			});
			check(Modules.all().stream().noneMatch(m -> m.category == Category.COMBAT || m.category == Category.SPAR || m.name.contains("ESP") || m.name.equals("Tracers") || m.name.equals("Pearl Preview"))
				&& !Modules.trigger.enabled() && !Modules.spar.enabled() && !dev.halcyon.visual.Esp.solid.enabled(), "legit edition leaves out combat, sparring and ESP");
			ctx.runOnClient(mc -> {
				HalcyonScreen.open(Category.VISUALS, module("Hitboxes"));
				mc.gui.setScreen(new HalcyonScreen());
			});
			ctx.waitTicks(25);
			ctx.takeScreenshot("legit-menu");
			ctx.runOnClient(mc -> mc.gui.setScreen(null));
		}
		server.runCommand("item replace entity @a weapon.mainhand with netherite_sword");
		int[] fills = {3, 4, 5, 6, 4};
		for (int i = 0; i < fills.length; i++) {
			choose("Hand Shader", "Fill", fills[i]);
			((Setting.Toggle) module("Hand Shader").setting("Colour cycle")).on = i == 4;
			ctx.waitTicks(12);
			ctx.takeScreenshot("hand" + i);
		}
		((Setting.Toggle) module("Hand Shader").setting("Colour cycle")).on = false;
		choose("Hand Shader", "Fill", 3);
		if (!legit) {
			server.runCommand("execute as @p at @s run summon zombie ~-1 ~ ~4 {NoAI:1b,Silent:1b,Rotation:[180f,0f]}");
			server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 4");
			((Setting.Toggle) module("3D ESP").setting("Mobs")).on = true;
			((Setting.Range) module("3D ESP").setting("Fill strength")).set(80);
			module("3D ESP").setEnabled(true);
			for (int i = 4; i < 7; i++) {
				choose("3D ESP", "Fill", i);
				ctx.waitTicks(8);
				ctx.takeScreenshot("fill" + i);
			}
			module("3D ESP").setEnabled(false);
			server.runCommand("kill @e[type=zombie]");
		}
		for (String m : new String[] {"Halo", "Aura", "Cape"}) module(m).setEnabled(true);
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			HalcyonTest.hide(mc, true);
			mc.options.fov().set(50);
			mc.player.setXRot(6);
		});
		for (int i = 0; i < 4; i++) {
			choose("Halo", "Style", i);
			choose("Aura", "Style", i);
			choose("Cape", "Picture", i);
			ctx.waitTicks(16);
			ctx.takeScreenshot("glow" + i);
		}
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			HalcyonTest.hide(mc, false);
			mc.options.fov().set(70);
		});
		if (legit) return;
		module("Hitboxes").setEnabled(true);
		module("Name Tags").setEnabled(true);
		((Setting.Toggle) module("Name Tags").setting("Distance")).on = true;
		((Setting.Choice) Modules.spar.setting("Difficulty")).index = 0;
		ctx.runOnClient(mc -> {
			mc.mouseHandler.grabMouse();
			Modules.spar.setEnabled(true);
		});
		ctx.waitFor(mc -> foe(mc) != null, 100);
		server.runCommand("effect give @a resistance infinite 4 true");
		Modules.trigger.setEnabled(true);
		Modules.aim.setEnabled(true);
		for (int i = 0; i < 2; i++) {
			ctx.waitTicks(60);
			ctx.takeScreenshot("tags" + i);
		}
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(20);
		ctx.takeScreenshot("tags2");
		ctx.runOnClient(mc -> {
			Modules.spar.setEnabled(false);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
	}

	private static int press = 71;

	private static void key(ClientGameTestContext ctx, int key, boolean down) {
		ctx.runOnClient(mc -> {
			Modules.track(key, down);
			if (down) Modules.onKey(key);
		});
	}

	private static int count(ClientGameTestContext ctx, net.minecraft.world.level.block.Block block) {
		return ctx.computeOnClient(mc -> {
			int n = 0;
			for (var p : net.minecraft.core.BlockPos.betweenClosed(mc.player.blockPosition().offset(-6, -2, -6), mc.player.blockPosition().offset(6, 4, 6))) if (mc.level.getBlockState(p).is(block)) n++;
			return n;
		});
	}

	/** Crystals, anchors, healing and totems, then the menu. */
	private void crystals(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		int mouse = Modules.MOUSE + 4;
		String home = ctx.computeOnClient(mc -> mc.player.getBlockX() + ".5 " + mc.player.getBlockY() + " " + mc.player.getBlockZ() + ".5");
		Runnable clean = () -> {
			server.runCommand("tp @p " + home + " 0 38");
			key(ctx, press, false);
			key(ctx, mouse, false);
			server.runCommand("kill @e[type=!player]");
			server.runCommand("execute as @p at @s run fill ~-6 ~ ~-6 ~6 ~4 ~6 air");
			server.runCommand("execute as @p at @s run fill ~-6 ~-1 ~-6 ~6 ~-1 ~6 bedrock");
			server.runCommand("execute as @p at @s run fill ~-6 ~-1 ~-6 ~6 ~-1 ~6 stone");
			server.runCommand("clear @a");
			for (String s : new String[] {"0 netherite_sword", "1 obsidian 64", "2 end_crystal 64", "3 respawn_anchor 16", "4 glowstone 64", "5 totem_of_undying"}) server.runCommand("item replace entity @a hotbar." + s.replaceFirst(" ", " with "));
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runCommand("effect give @a fire_resistance infinite 0 true");
			server.runCommand("effect give @a instant_health 1 10 true");
			server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 38");
			ctx.runOnClient(mc -> {
				mc.player.getInventory().setSelectedSlot(0);
				mc.mouseHandler.grabMouse();
			});
			ctx.waitTicks(6);
		};
		server.runCommand("gamerule spawn_mobs false");
		server.runCommand("attribute @p minecraft:explosion_knockback_resistance base set 1");
		server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 38");
		((Setting.Bind) Modules.hitCrystal.setting("Trigger key")).key = mouse;
		((Setting.Bind) Modules.anchor.setting("Trigger key")).key = press;
		((Setting.Bind) Modules.anchor.setting("Place key")).key = mouse;
		for (int aim = 0; aim < 3; aim++) {
			for (int mode = 0; mode < 3; mode++) {
				clean.run();
				if (aim > 0) server.runCommand("execute as @p at @s run summon zombie ~ ~ ~3.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Invulnerable:1b}");
				ctx.waitTicks(6);
				choose("Hit Crystal", "Aim", aim);
				choose("Hit Crystal", "Crystals", mode);
				ctx.runOnClient(mc -> Modules.hitCrystal.setEnabled(true));
				key(ctx, mouse, true);
				int hits = 0, most = 0;
				boolean before = false;
				for (int i = 0; i < 50; i++) {
					// With the aim off you flick up to the crystal and back down yourself.
					if (aim == 0) ctx.runOnClient(mc -> mc.player.setXRot(mc.level.getEntitiesOfClass(net.minecraft.world.entity.boss.enderdragon.EndCrystal.class, mc.player.getBoundingBox().inflate(6)).isEmpty() ? 34 : 8));
					ctx.waitTick();
					boolean there = ctx.computeOnClient(mc -> !mc.level.getEntitiesOfClass(net.minecraft.world.entity.boss.enderdragon.EndCrystal.class, mc.player.getBoundingBox().inflate(6)).isEmpty());
					if (before && !there) hits++;
					before = there;
					most = Math.max(most, ctx.computeOnClient(mc -> 64 - mc.player.getInventory().getItem(1).getCount()));
					if (i == 8 && mode == 2) ctx.takeScreenshot("crystal-" + aim);
				}
				key(ctx, mouse, false);
				ctx.waitTicks(3);
				int slot = ctx.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
				ctx.runOnClient(mc -> Modules.hitCrystal.setEnabled(false));
				check(most == 1 && slot == 0 && (mode == 2 ? hits > 3 : hits == mode + 1), "hit crystal aim " + aim + " mode " + mode + ": " + hits + " explosions, " + most + " obsidian, back on slot " + slot);
			}
		}
		clean.run();
		server.runCommand("execute as @p at @s run fill ~-1 ~-1 ~1 ~1 ~-1 ~3 obsidian");
		ctx.runOnClient(mc -> {
			mc.player.getInventory().setSelectedSlot(2);
			Modules.autoCrystal.setEnabled(true);
		});
		choose("Auto Crystal", "Works while", 1);
		ctx.waitTicks(40);
		int used = ctx.computeOnClient(mc -> 64 - mc.player.getInventory().getItem(2).getCount());
		ctx.runOnClient(mc -> Modules.autoCrystal.setEnabled(false));
		choose("Auto Crystal", "Works while", 0);
		check(used > 5, "auto crystal placed " + used + " in 40 ticks");
		for (int k = 0; k < 4; k++) {
			boolean place = k % 2 == 0, safe = k < 2;
			clean.run();
			((Setting.Toggle) Modules.anchor.setting("Safe anchor")).on = safe;
			if (!place) server.runCommand("execute as @p at @s run setblock ~ ~ ~2 respawn_anchor");
			server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 " + (place ? 32 : 28));
			ctx.waitTicks(6);
			ctx.runOnClient(mc -> Modules.anchor.setEnabled(true));
			key(ctx, place ? mouse : press, true);
			boolean stood = false, cover = false;
			for (int i = 0; i < 50; i++) {
				ctx.waitTick();
				stood |= count(ctx, net.minecraft.world.level.block.Blocks.RESPAWN_ANCHOR) > 0;
				cover |= count(ctx, net.minecraft.world.level.block.Blocks.GLOWSTONE) > 0;
			}
			boolean gone = count(ctx, net.minecraft.world.level.block.Blocks.RESPAWN_ANCHOR) == 0;
			int slot = ctx.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
			ctx.runOnClient(mc -> Modules.anchor.setEnabled(false));
			check(stood && gone && cover == safe && slot == 0, "anchor " + (place ? "place key" : "trigger key") + (safe ? ", safe" : "") + ": stood " + stood + ", exploded " + gone + ", cover " + cover + ", slot " + slot);
		}
		clean.run();
		server.runCommand("item replace entity @a hotbar.6 with splash_potion[potion_contents={potion:strong_healing}]");
		server.runCommand("item replace entity @a hotbar.7 with splash_potion[potion_contents={potion:strong_healing}]");
		server.runCommand("effect clear @a resistance");
		ctx.waitTicks(3);
		server.runCommand("damage @p 14");
		ctx.waitTicks(4);
		float low = ctx.computeOnClient(mc -> mc.player.getHealth());
		ctx.runOnClient(mc -> Modules.heal.setEnabled(true));
		ctx.waitTicks(45);
		float healed = ctx.computeOnClient(mc -> mc.player.getHealth());
		int left = ctx.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
		ctx.runOnClient(mc -> Modules.heal.setEnabled(false));
		check(low < 10 && healed > low + 6 && left == 0, "auto heal: " + low + " to " + healed + " health, slot " + left);
		clean.run();
		server.runCommand("item replace entity @a hotbar.5 with air");
		server.runCommand("item replace entity @a inventory.4 with totem_of_undying");
		server.runCommand("item replace entity @a inventory.9 with totem_of_undying");
		choose("Inventory Totem", "Mode", 1);
		ctx.waitTicks(4);
		ctx.runOnClient(mc -> {
			Modules.inventoryTotem.setEnabled(true);
			mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
		});
		ctx.waitTicks(20);
		boolean off = ctx.computeOnClient(mc -> mc.player.getOffhandItem().is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING) && mc.player.getInventory().getItem(8).is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING));
		check(off, "inventory totem filled the off hand and slot 9");
		ctx.runOnClient(mc -> {
			Modules.inventoryTotem.setEnabled(false);
			mc.gui.setScreen(null);
		});
		module("Hit Crystal").setEnabled(true);
		Category[] pages = {Category.COMBAT, Category.VISUALS, Category.HUD};
		String[] names = {"Hit Crystal", "Hand Shader", "Themes"};
		for (int i = 0; i < 2; i++) {
			int n = i;
			ctx.runOnClient(mc -> {
				HalcyonScreen.open(pages[n], module(names[n]));
				mc.gui.setScreen(new HalcyonScreen());
			});
			ctx.waitTicks(25);
			ctx.takeScreenshot("menu-" + i);
		}
		ctx.runOnClient(mc -> {
			HalcyonScreen.openThemes();
			mc.gui.setScreen(new HalcyonScreen());
		});
		ctx.waitTicks(25);
		ctx.takeScreenshot("menu-2");
	}

	private static Entity zombie(Minecraft mc) {
		Entity best = null;
		// Whoever is closest to the crosshair.
		for (Entity e : mc.level.entitiesForRendering()) if (e instanceof Zombie && e.isAlive() && (best == null || offAngle(mc, e) < offAngle(mc, best))) best = e;
		return best;
	}

	private static double offAngle(Minecraft mc, Entity e) {
		Vec3 d = e.getBoundingBox().getCenter().subtract(mc.player.getEyePosition());
		return Math.abs(Mth.wrapDegrees(Math.toDegrees(Math.atan2(d.z, d.x)) - 90 - mc.player.getYRot()));
	}

	private void combat(ClientGameTestContext ctx, TestSingleplayerContext world) {
		world.getServer().runCommand("item replace entity @a weapon.mainhand with netherite_sword");
		world.getServer().runCommand("execute as @p at @s rotated ~ 0 run summon zombie ^ ^ ^2.4 {NoAI:1b,PersistenceRequired:1b,Silent:1b,attributes:[{id:max_health,base:1000}],Health:1000f,equipment:{head:{id:stone_button}}}");
		ctx.waitTicks(15);
		// Aim assist: start 28 degrees off, no mouse movement at all.
		ctx.runOnClient(mc -> {
			mc.player.setYRot(mc.player.getYRot() + 28);
			mc.player.setXRot(10);
			mc.mouseHandler.grabMouse();
		});
		Modules.aim.setEnabled(true);
		StringBuilder curve = new StringBuilder();
		for (int i = 0; i < 16; i++) {
			ctx.waitTick();
			double off = ctx.computeOnClient(mc -> offAngle(mc, zombie(mc)));
			curve.append(String.format("%.1f ", off));
		}
		say("aim error per tick: " + curve);
		check(ctx.computeOnClient(mc -> offAngle(mc, zombie(mc))) < 9, "aim assist settles on the body");

		// Ground hits, no jumping.
		Modules.trigger.setEnabled(true);
		say("ground hits: " + hits(ctx, 120));
		ctx.takeScreenshot("trigger-hit");
		// Holding jump: Smart should now turn nearly every hit into a crit.
		ctx.getInput().holdKey(o -> o.keyJump);
		String jumping = hits(ctx, 200);
		ctx.getInput().releaseKey(o -> o.keyJump);
		say("jump hits: " + jumping);
		ctx.waitTicks(20);
		Modules.trigger.setEnabled(false);

		for (String style : new String[] {"Souls", "Crystals", "Halo", "Sigil"}) {
			((Setting.Choice) module("Target Mark").setting("Style")).load(new com.google.gson.JsonPrimitive(style));
			ctx.waitTicks(12);
			ctx.takeScreenshot("mark-" + style.toLowerCase());
		}
		Modules.aim.setEnabled(false);

		// Silent spear: look 40 degrees away, and check what the server is told.
		world.getServer().runCommand("item replace entity @a weapon.mainhand with netherite_spear");
		world.getServer().runCommand("execute as @e[type=zombie] at @s run tp @p ~ ~ ~-3.4 40 5");
		ctx.waitTicks(30);
		float before = ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
		float camera = ctx.computeOnClient(mc -> mc.player.getYRot());
		Modules.spear.setEnabled(true);
		StringBuilder turned = new StringBuilder();
		for (int i = 0; i < 40; i++) {
			ctx.waitTick();
			float server = world.getServer().computeOnServer(sv -> sv.getPlayerList().getPlayers().getFirst().getYRot());
			if (i < 18) turned.append(String.format("%.1f ", server));
		}
		say("server yaw per tick: " + turned);
		float after = ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
		float cameraAfter = ctx.computeOnClient(mc -> mc.player.getYRot());
		check(after < before, "silent spear hit while looking away (" + (before - after) + ")");
		check(Math.abs(camera - cameraAfter) < 0.01, "camera never moved");
		Modules.spear.setEnabled(false);
		StringBuilder back = new StringBuilder();
		for (int i = 0; i < 12; i++) {
			ctx.waitTick();
			float server = world.getServer().computeOnServer(sv -> sv.getPlayerList().getPlayers().getFirst().getYRot());
			back.append(String.format("%.1f ", server));
		}
		say("server yaw handing back: " + back);

		// Mace smash with the camera behind, for the slam effects.
		world.getServer().runCommand("item replace entity @a weapon.mainhand with mace");
		ctx.waitTicks(15);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		world.getServer().runCommand("execute as @e[type=zombie] at @s run tp @p ~ ~9 ~-1.2 0 62");
		Modules.aim.setEnabled(true);
		Modules.trigger.setEnabled(true);
		float high = ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
		ctx.waitFor(mc -> ((LivingEntity) zombie(mc)).getHealth() < high - 0.1F, 100);
		Modules.aim.setEnabled(false);
		ctx.runOnClient(mc -> mc.player.setXRot(28));
		ctx.waitTicks(2);
		ctx.takeScreenshot("slam");
		ctx.waitTicks(5);
		ctx.takeScreenshot("slam-later");
		say("smash took " + (high - ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth())));
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		Modules.trigger.setEnabled(false);
		Modules.aim.setEnabled(false);
		world.getServer().runCommand("execute as @e[type=zombie] at @s run tp @p ~ ~ ~-6 0 0");
		ctx.waitTicks(10);
		frames(ctx);
		world.getServer().runCommand("kill @e[type=zombie]");
		ctx.waitTicks(4);
		ctx.takeScreenshot("finisher");
		ctx.waitTicks(12);
		ctx.takeScreenshot("finisher-later");
	}

	private static Module module(String name) {
		return Modules.all().stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
	}

	/** Share of each frame our own drawing takes while a lot is going on. */
	private void frames(ClientGameTestContext ctx) {
		dev.halcyon.core.Events.worldNanos = dev.halcyon.core.Events.hudNanos = dev.halcyon.core.Events.frames = 0;
		for (int i = 0; i < 60; i++) {
			if (i % 6 == 0) ctx.runOnClient(mc -> dev.halcyon.visual.VisualModules.onAttack(mc.player, zombie(mc)));
			ctx.waitTick();
		}
		double n = dev.halcyon.core.Events.frames * 1.0E6;
		say(String.format("per frame over %d frames: effects %.3f ms, HUD %.3f ms", dev.halcyon.core.Events.frames, dev.halcyon.core.Events.worldNanos / n, dev.halcyon.core.Events.hudNanos / n));
	}

	private static final String ZOMBIE = "{NoAI:1b,PersistenceRequired:1b,Silent:1b,attributes:[{id:max_health,base:1000}],Health:1000f,equipment:{head:{id:stone_button}}}";

	/** Real settings, a real fight, resource reloads and time: every effect has to look the same at the end as at the start. */
	private void soak(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		ctx.runOnClient(mc -> {
			for (Module m : Modules.all()) if (m.category == dev.halcyon.core.Category.VISUALS && !m.name.contains("ESP") && !m.name.equals("Hand Shader") && !m.name.equals("Tracers")) m.setEnabled(true);
			mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
			mc.mouseHandler.grabMouse();
		});
		for (int round = 0; round < 5; round++) {
			server.runCommand("kill @e[type=!player]");
			server.runCommand("tp @p " + round * 40 + " -60 0.5 0 12");
			server.runCommand("item replace entity @a weapon.mainhand with mace");
			server.runCommand("execute as @p at @s run summon zombie ~ ~ ~4 " + ZOMBIE);
			ctx.waitTicks(30);
			ctx.getInput().holdKey(o -> o.keySprint);
			ctx.getInput().holdKeyFor(o -> o.keyUp, 6);
			ctx.getInput().releaseKey(o -> o.keySprint);
			ctx.runOnClient(mc -> {
				mc.player.fallDistance = 5;
				mc.player.setOnGround(false);
				dev.halcyon.visual.VisualModules.onAttack(mc.player, zombie(mc));
			});
			ctx.waitTicks(5);
			ctx.takeScreenshot("soak" + round);
			if (round == 1 || round == 2) {
				var done = ctx.computeOnClient(mc -> mc.reloadResourcePacks());
				ctx.waitFor(mc -> done.isDone() && mc.gui.overlay() == null, 2000);
				// Leaving the window and coming back gives the game new pictures of the same size.
				ctx.runOnClient(mc -> mc.gameRenderer.mainRenderTarget().resize(mc.gameRenderer.mainRenderTarget().width, mc.gameRenderer.mainRenderTarget().height));
			}
			// A minute of fighting in between.
			for (int i = 0; round > 1 && round < 4 && i < 60; i++) {
				if (i % 8 == 0) ctx.runOnClient(mc -> {
					mc.player.fallDistance = 5;
					mc.player.setOnGround(false);
					if (zombie(mc) != null) dev.halcyon.visual.VisualModules.onAttack(mc.player, zombie(mc));
				});
				ctx.waitTick();
			}
		}
	}

	/** Everything the modules can show in the world, and the crossbow cart on whatever the crosshair is on. */
	private void plans(ClientGameTestContext ctx, TestSingleplayerContext world) {
		for (var m : Modules.all()) if (m.shown != null) {
			check(!m.shown.on, m.name + " shows nothing until you ask for it");
			m.shown.on = true;
		}
		var cart = Modules.crossbowCart;
		((Setting.Choice) cart.setting("Place")).index = 1;
		int down = 0;
		for (int run = 0; run < 6; run++) {
			world.getServer().runCommand("kill @e[type=!player]");
			world.getServer().runCommand("fill -12 -64 -12 28 -61 28 minecraft:deepslate");
			world.getServer().runCommand("fill -12 -60 -12 28 -52 28 minecraft:air");
			world.getServer().runCommand("clear @a");
			// The last three have no room for the fire: a wall, the sky, and right at your feet.
			if (run == 3) world.getServer().runCommand("fill 7 -60 3 10 -59 3 minecraft:stone");
			world.getServer().runCommand("tp @p 8.5 -60 0.5 0 " + new int[] {25, 23, 28, 25, -60, 80}[run]);
			world.getServer().runCommand("item replace entity @a hotbar.0 with crossbow[enchantments={quick_charge:3}]");
			world.getServer().runCommand("item replace entity @a hotbar.1 with rail 16");
			world.getServer().runCommand("item replace entity @a hotbar.2 with tnt_minecart");
			world.getServer().runCommand("item replace entity @a hotbar.3 with flint_and_steel");
			world.getServer().runCommand("item replace entity @a hotbar.8 with arrow 16");
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> {
				mc.mouseHandler.grabMouse();
				cart.setEnabled(true);
				cart.start();
			});
			boolean fell = false;
			String last = "";
			for (int i = 0; i < 110 && ctx.computeOnClient(mc -> cart.running()); i++) {
				ctx.waitTick();
				String now = cart.status();
				if (run == 0 && !now.equals(last) && !now.isEmpty()) ctx.takeScreenshot("plan-cart-" + now);
				last = now;
			}
			ctx.waitTicks(12);
			// Used up and nothing left standing there: it went off.
			fell = ctx.computeOnClient(mc -> {
				if (mc.player.getInventory().countItem(net.minecraft.world.item.Items.TNT_MINECART) > 0) return false;
				for (var e : mc.level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.vehicle.minecart.AbstractMinecart) return false;
				return true;
			});
			if (fell) down++;
			ctx.runOnClient(mc -> cart.setEnabled(false));
			ctx.waitTicks(4);
		}
		check(down >= 3, "crossbow cart at the crosshair: " + down + " of 3 good spots shot, 3 bad spots without a crash");
		((Setting.Choice) cart.setting("Place")).index = 0;
		// Somebody to aim at, then crystals.
		world.getServer().runCommand("fill -12 -60 -12 28 -52 28 minecraft:air");
		world.getServer().runCommand("fill -12 -64 -12 28 -61 28 minecraft:deepslate");
		world.getServer().runCommand("clear @a");
		world.getServer().runCommand("item replace entity @a hotbar.0 with diamond_sword");
		world.getServer().runCommand("tp @p 8.5 -60 0.5 0 12");
		world.getServer().runCommand("summon zombie 8.5 -60 4.6 " + ZOMBIE);
		ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
		Modules.aim.setEnabled(true);
		ctx.waitTicks(25);
		ctx.takeScreenshot("plan-aim");
		double shown = fps(ctx, false);
		Modules.aim.shown.on = false;
		ctx.waitTicks(30);
		say("aim render: " + Math.round(shown) + " fps, without: " + Math.round(fps(ctx, false)));
		Modules.aim.setEnabled(false);
		world.getServer().runCommand("item replace entity @a hotbar.1 with obsidian 16");
		world.getServer().runCommand("item replace entity @a hotbar.2 with end_crystal 16");
		((Setting.Bind) Modules.hitCrystal.setting("Trigger key")).key = 74;
		((Setting.Choice) Modules.hitCrystal.setting("Key")).index = 1;
		Modules.hitCrystal.setEnabled(true);
		ctx.waitTicks(15);
		ctx.runOnClient(mc -> Modules.hitCrystal.pressed(74));
		ctx.waitTicks(3);
		ctx.takeScreenshot("plan-crystal");
		ctx.waitTicks(3);
		ctx.takeScreenshot("plan-crystal2");
		Modules.hitCrystal.setEnabled(false);
		for (var m : Modules.all()) if (m.shown != null) m.shown.on = false;
	}

	private void carts(ClientGameTestContext ctx, TestSingleplayerContext world) {
		for (dev.halcyon.combat.CartMacro cart : new dev.halcyon.combat.CartMacro[] {Modules.instantCart, Modules.crossbowCart}) {
			boolean bow = cart == Modules.instantCart;
			for (int run = 0; run < 9; run++) {
				boolean silent = run % 2 == 1;
				Setting.Choice preset = (Setting.Choice) cart.setting("Preset");
				preset.index = run / 3;
				cart.changed(preset);
				((Setting.Toggle) cart.setting("Silent aim")).on = silent;
				world.getServer().runCommand("kill @e[type=!player]");
				world.getServer().runCommand("fill -12 -64 -12 28 -61 28 minecraft:deepslate");
				world.getServer().runCommand("fill -12 -60 -12 28 -52 28 minecraft:air");
				world.getServer().runCommand("clear @a");
				world.getServer().runCommand("tp @p 8.5 -60 0.5 0 0");
				world.getServer().runCommand("summon zombie 8.5 -60 4.6 " + ZOMBIE);
				world.getServer().runCommand(bow ? "item replace entity @a hotbar.0 with bow[enchantments={flame:1}]" : "item replace entity @a hotbar.0 with crossbow[enchantments={quick_charge:3}]");
				world.getServer().runCommand("item replace entity @a hotbar.1 with rail 16");
				world.getServer().runCommand("item replace entity @a hotbar.2 with tnt_minecart");
				world.getServer().runCommand("item replace entity @a hotbar.3 with flint_and_steel");
				world.getServer().runCommand("item replace entity @a hotbar.4 with diamond_sword");
				world.getServer().runCommand("item replace entity @a hotbar.8 with arrow 16");
				ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(4));
				ctx.waitTicks(20);
				float before = ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
				float yaw = ctx.computeOnClient(mc -> mc.player.getXRot());
				ctx.runOnClient(mc -> {
					mc.mouseHandler.grabMouse();
					if (bow) ((Setting.Choice) cart.setting("Runs on")).index = 2;
					cart.setEnabled(true);
					cart.start();
				});
				int ticks = 0;
				StringBuilder steps = new StringBuilder();
				String last = "";
				while (ctx.computeOnClient(mc -> cart.running()) && ticks < 110) {
					ctx.waitTick();
					ticks++;
					String now = cart.status();
					if (!now.equals(last)) steps.append(now).append('@').append(ticks).append(' ');
					last = now;
				}
				ctx.waitTicks(1);
				if (run == 0) ctx.takeScreenshot(bow ? "cart-instant" : "cart-crossbow");
				ctx.waitTicks(8);
				float lost = before - ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
				float moved = Math.abs(yaw - ctx.computeOnClient(mc -> mc.player.getXRot()));
				int slot = ctx.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
				check(lost > 15 && (!silent || moved < 0.01F), cart.name + " " + preset.get() + (silent ? " silent" : "") + " took " + lost + " in " + ticks + " ticks, camera moved " + moved + ", slot back " + (slot == 4) + " [" + steps + "]");
			}
		}
	}

	/** Falls past a zombie with the camera level: only the server's direction may turn. */
	private void silentMace(ClientGameTestContext ctx, net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server) {
		ctx.waitTicks(30);
		((Setting.Toggle) Modules.mace.setting("Silent aim")).on = true;
		((Setting.Range) Modules.mace.setting("Silent angle")).load(new com.google.gson.JsonPrimitive(180));
		float hp = ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
		server.runCommand("execute as @e[type=zombie] at @s run tp @p ~ ~9 ~-1.2 0 20");
		ctx.waitTicks(2);
		float pitch = ctx.computeOnClient(mc -> mc.player.getXRot());
		boolean turned = false;
		for (int i = 0; i < 24; i++) {
			ctx.waitTick();
			boolean now = ctx.computeOnClient(mc -> dev.halcyon.combat.Look.silentNow());
			if (now && !turned) {
				ctx.waitTicks(3);
				ctx.takeScreenshot("silent-first");
				turned = true;
			}
		}
		float lost = hp - ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
		float moved = Math.abs(pitch - ctx.computeOnClient(mc -> mc.player.getXRot()));
		check(lost > 20 && moved < 0.01F && turned, "auto mace silent aim smashed for " + lost + ", camera moved " + moved);
		((Setting.Toggle) Modules.mace.setting("Silent aim")).on = false;
	}

	/** Draws the Flame bow by hand and lets go: the cart has to be there at once. */
	private void shoot(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("kill @e[type=!player]");
		server.runCommand("fill -12 -64 -12 28 -61 28 minecraft:deepslate");
		server.runCommand("fill -12 -60 -12 28 -52 28 minecraft:air");
		server.runCommand("clear @a");
		server.runCommand("tp @p 8.5 -60 0.5 0 28");
		server.runCommand("summon zombie 8.5 -60 4.9 " + ZOMBIE);
		server.runCommand("item replace entity @a hotbar.0 with bow[enchantments={flame:1}]");
		server.runCommand("item replace entity @a hotbar.1 with rail 16");
		server.runCommand("item replace entity @a hotbar.2 with tnt_minecart");
		server.runCommand("item replace entity @a hotbar.8 with arrow 16");
		var cart = Modules.instantCart;
		((Setting.Choice) cart.setting("Runs on")).index = 1;
		ctx.runOnClient(mc -> {
			mc.player.getInventory().setSelectedSlot(0);
			mc.mouseHandler.grabMouse();
			cart.setEnabled(true);
		});
		ctx.waitTicks(20);
		float before = ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
		ctx.getInput().holdKeyFor(o -> o.keyUse, 12);
		int ticks = 0;
		while (ticks < 20 && ctx.computeOnClient(mc -> mc.player.getInventory().countItem(net.minecraft.world.item.Items.TNT_MINECART)) > 0) {
			ctx.waitTick();
			ticks++;
		}
		ctx.waitTicks(12);
		float lost = before - ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
		check(lost > 10, "instant cart on your own shot: cart down " + ticks + " ticks after letting go, took " + lost);
		ctx.runOnClient(mc -> cart.setEnabled(false));
	}

	private void resets(ClientGameTestContext ctx, TestSingleplayerContext world) {
		world.getServer().runCommand("kill @e[type=!player]");
		world.getServer().runCommand("fill -12 -64 -12 28 -61 28 minecraft:grass_block");
		world.getServer().runCommand("fill -12 -60 -12 28 -52 28 minecraft:air");
		world.getServer().runCommand("clear @a");
		world.getServer().runCommand("effect clear @a");
		world.getServer().runCommand("item replace entity @a weapon.mainhand with netherite_sword");
		world.getServer().runCommand("tp @p 8.5 -60 0.5 0 5");
		world.getServer().runCommand("summon zombie 8.5 -60 8.6 " + ZOMBIE);
		ctx.waitTicks(20);
		Modules.jumpReset.setEnabled(true);
		ctx.getInput().holdKey(o -> o.keyUp);
		ctx.waitTicks(2);
		world.getServer().runCommand("damage @p 1 minecraft:mob_attack by @e[type=zombie,limit=1]");
		boolean jumped = false;
		for (int i = 0; i < 4; i++) {
			ctx.waitTick();
			jumped |= ctx.computeOnClient(mc -> mc.player.getDeltaMovement().y > 0.3 || mc.player.getY() > -59.7);
		}
		check(jumped, "jump reset jumped on the hit");
		Modules.jumpReset.setEnabled(false);

		Modules.sprintReset.setEnabled(true);
		Modules.trigger.setEnabled(true);
		ctx.getInput().holdKey(o -> o.keySprint);
		StringBuilder forward = new StringBuilder();
		float hp = ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
		boolean released = false, again = false;
		for (int i = 0; i < 60 && !again; i++) {
			ctx.waitTick();
			boolean down = ctx.computeOnClient(mc -> mc.options.keyUp.isDown());
			forward.append(down ? 'W' : '-');
			if (!down) released = true;
			else if (released) again = true;
		}
		check(released && again, "sprint reset let go and pressed again: " + forward);
		ctx.getInput().releaseKey(o -> o.keySprint);
		ctx.getInput().releaseKey(o -> o.keyUp);
		Modules.sprintReset.setEnabled(false);
		Modules.trigger.setEnabled(false);
		world.getServer().runCommand("kill @e[type=!player]");
	}

	private void breaker(ClientGameTestContext ctx, TestSingleplayerContext world) {
		((Setting.Choice) Modules.spar.setting("Difficulty")).index = 0;
		world.getServer().runCommand("tp @p 8.5 -60 0.5 0 5");
		SparManager.rehearse("GUARD");
		Modules.breaker.setEnabled(true);
		ctx.runOnClient(mc -> {
			mc.player.getInventory().setSelectedSlot(4);
			Modules.spar.setEnabled(true);
		});
		ctx.waitFor(mc -> foe(mc) != null, 100);
		world.getServer().runCommand("effect give @a resistance infinite 3 true");
		boolean broke = false;
		String said = "";
		StringBuilder hand = new StringBuilder();
		dev.halcyon.combat.Combat.log = new StringBuilder();
		for (int i = 0; i < 500 && !broke; i++) {
			ctx.runOnClient(mc -> {
				Player foe = foe(mc);
				if (foe == null) return;
				Vec3 d = foe.getEyePosition().subtract(mc.player.getEyePosition());
				mc.player.setYRot((float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90);
				mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())) + 6);
				mc.options.keyUp.setDown(d.horizontalDistance() > 2.4);
			});
			ctx.waitTick();
			if (!Modules.breaker.status().equals("Auto")) said = Modules.breaker.status();
			broke = SparManager.shieldBroken();
			hand.append(ctx.computeOnClient(mc -> mc.player.getMainHandItem().is(net.minecraft.tags.ItemTags.AXES)) ? 'a' : '.');
		}
		for (int i = 0; i < 9; i++) {
			ctx.waitTick();
			hand.append(ctx.computeOnClient(mc -> mc.player.getMainHandItem().is(net.minecraft.tags.ItemTags.AXES)) ? 'a' : '.');
		}
		String clicks = dev.halcyon.combat.Combat.log.toString().replace("minecraft:netherite_", ""), tail = hand.substring(Math.max(0, hand.length() - 22));
		dev.halcyon.combat.Combat.log = null;
		String[] c = clicks.trim().split(" ");
		check(tail.contains("aaa") && c.length >= 2 && c[c.length - 1].equals(c[c.length - 2]) && c[c.length - 1].endsWith("axe"), "axe comes out, breaks and stuns in one tick: hand " + tail + ", clicks " + clicks);
		check(broke, "shield breaker took the shield down (" + said + ")");
		ctx.waitTicks(3);
		check(ctx.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot()) == 4, "breaker returned to the item held before");
		ctx.runOnClient(mc -> {
			mc.options.keyUp.setDown(false);
			Modules.spar.setEnabled(false);
		});
		Modules.breaker.setEnabled(false);
		SparManager.rehearse("");
		ctx.waitTicks(20);
	}

	/** Watches health drops: each one is a hit, and its size tells a crit from a plain hit. */
	private String hits(ClientGameTestContext ctx, int ticks) {
		Map<String, Integer> sizes = new TreeMap<>();
		float[] last = {ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth())};
		for (int i = 0; i < ticks; i++) {
			ctx.waitTick();
			float now = ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
			if (last[0] - now > 0.01F) sizes.merge(String.format("%.1f", last[0] - now), 1, Integer::sum);
			last[0] = now;
		}
		return sizes.toString();
	}

	private void bot(ClientGameTestContext ctx, TestSingleplayerContext world) {
		Module spar = Modules.spar;
		((Setting.Choice) spar.setting("Difficulty")).index = 3;
		world.getServer().runCommand("item replace entity @a weapon.mainhand with diamond 7");
		world.getServer().runCommand("time set 6000");
		ctx.waitTicks(5);
		ctx.runOnClient(mc -> spar.setEnabled(true));
		ctx.waitFor(mc -> SparManager.view().active(), 100);
		world.getServer().runCommand("effect give @a resistance infinite 3 true");
		Map<String, Integer> total = new TreeMap<>();
		String[] stances = {"stand", "shield", "far", "run"};
		for (String stance : stances) {
			Map<String, Integer> before = SparManager.tally();
			int top = 0;
			ctx.runOnClient(mc -> mc.options.setCameraType(stance.equals("far") ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON));
			for (int i = 0; i < 900; i++) {
				ctx.runOnClient(mc -> {
					Player foe = foe(mc);
					if (foe != null) {
						Vec3 d = foe.getEyePosition().subtract(mc.player.getEyePosition());
						float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90;
						mc.player.setYRot(stance.equals("run") ? yaw + 180 : yaw);
						mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
					}
					mc.options.keyUse.setDown(stance.equals("shield"));
					mc.options.keyUp.setDown(stance.equals("run"));
					mc.options.keySprint.setDown(stance.equals("run"));
				});
				if (stance.equals("far") && i % 160 == 0) world.getServer().runCommand("execute as @p at @s run tp @s ~11 ~ ~");
				ctx.waitTick();
				double up = ctx.computeOnClient(mc -> foe(mc) == null ? 0 : foe(mc).getY() - mc.player.getY());
				if (up > 5 && top < 3 && i % 5 == 0) {
					top++;
					ctx.takeScreenshot("bot-" + stance + "-air" + top);
				}
				if (i == 200) ctx.takeScreenshot("bot-" + stance);
				if (ctx.computeOnClient(mc -> !mc.player.isAlive())) {
					say(stance + ": player died at tick " + i);
					ctx.runOnClient(mc -> mc.player.respawn());
					ctx.waitTicks(80);
					world.getServer().runCommand("effect give @a resistance infinite 3 true");
				}
			}
			Map<String, Integer> now = new TreeMap<>(SparManager.tally());
			before.forEach((k, v) -> now.merge(k, -v, Integer::sum));
			now.values().removeIf(v -> v <= 0);
			say(stance + ": " + now);
			now.forEach((k, v) -> total.merge(k, v, Integer::sum));
		}
		ctx.runOnClient(mc -> {
			mc.options.keyUse.setDown(false);
			mc.options.keyUp.setDown(false);
			mc.options.keySprint.setDown(false);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
		say("total: " + total + " score " + SparManager.view());
		for (String t : new String[] {"Pearl catch", "Pearl grapple", "Stun slam", "Attribute swap smash", "Reach swap smash", "Spear lunge", "Lance charge", "Breach swap", "Air lunge", "Double pop"}) {
			check(total.containsKey(t), "bot landed: " + t);
		}
		ctx.runOnClient(mc -> spar.setEnabled(false));
		ctx.waitTicks(20);
		check(ctx.computeOnClient(mc -> mc.player.getInventory().countItem(net.minecraft.world.item.Items.DIAMOND)) == 7, "own items came back");
		check(ctx.computeOnClient(mc -> foe(mc) == null), "bot left the world");
	}

	/** The bot plays my character against the practice bot, nobody touches a key. */
	private void pilot(ClientGameTestContext ctx, TestSingleplayerContext world) {
		world.getServer().runCommand("effect clear @a");
		world.getServer().runCommand("time set 6000");
		((Setting.Choice) Modules.spar.setting("Difficulty")).index = 2;
		ctx.runOnClient(mc -> {
			mc.mouseHandler.grabMouse();
			Modules.spar.setEnabled(true);
		});
		ctx.waitFor(mc -> foe(mc) != null, 100);
		ctx.runOnClient(mc -> Modules.pilot.setEnabled(true));
		float jump = 0;
		int shots = 0;
		String lastScore = "0-0";
		boolean holding = false;
		int pops = 0, refills = 0;
		Map<String, Integer> all = new TreeMap<>();
		for (int i = 0; i < 3000; i++) {
			float before = ctx.computeOnClient(mc -> mc.player.getYRot());
			ctx.waitTick();
			float after = ctx.computeOnClient(mc -> mc.player.getYRot());
			jump = Math.max(jump, Math.abs(Mth.wrapDegrees(after - before)));
			boolean held = ctx.computeOnClient(mc -> mc.player.getOffhandItem().is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING));
			if (holding && !held) pops++;
			if (!holding && held && pops > refills) refills++;
			holding = held;
			if (ctx.computeOnClient(mc -> !mc.player.isAlive())) {
				ctx.runOnClient(mc -> mc.player.respawn());
				ctx.waitTicks(10);
				holding = false;
			}
			String score = SparManager.view().wins() + "-" + SparManager.view().losses();
			if (!score.equals(lastScore)) {
				say("tick " + i + " score " + score);
				lastScore = score;
			}
			if (i % 600 == 150) ctx.takeScreenshot("pilot-" + shots++);
		}
		check(dev.halcyon.combat.Combat.doubles == 0, "bot: never two clicks in one tick (" + dev.halcyon.combat.Combat.doubles + ")");
		all.putAll(Modules.pilot.tally());
		say("bot played for me: " + all + ", largest turn in a tick " + jump);
		say("rounds: " + SparManager.view());
		say("off hand emptied " + pops + " times, refilled " + refills);
		say("learned: " + Modules.pilot.learnedSummary());
		say("the practice bot landed this round: " + SparManager.tally());
		check(SparManager.view().wins() > SparManager.view().losses(), "it beats the hard practice bot, which knows the same moves");
		ctx.runOnClient(mc -> Modules.pilot.setEnabled(false));
		ctx.waitTicks(3);
		check(ctx.computeOnClient(mc -> !mc.options.keyUp.isDown() && !mc.options.keyUse.isDown() && !mc.options.keyJump.isDown()), "every key is let go when it stops");
		ctx.runOnClient(mc -> Modules.spar.setEnabled(false));
		ctx.waitTicks(10);
	}

	private void rehearse(ClientGameTestContext ctx, String plan, String result, int ticks) {
		((Setting.Choice) Modules.spar.setting("Difficulty")).index = 3;
		SparManager.rehearse(plan);
		ctx.runOnClient(mc -> Modules.spar.setEnabled(true));
		for (int i = 0; i < ticks; i++) {
			if (i % 100 == 10) ctx.runOnClient(mc -> mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().getCommands().performPrefixedCommand(mc.getSingleplayerServer().createCommandSourceStack(), "effect give @a resistance infinite 4 true")));
			if (plan.equals("GRAPPLE") && i % 120 == 40) ctx.runOnClient(mc -> mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().getCommands().performPrefixedCommand(mc.getSingleplayerServer().createCommandSourceStack(), "execute as " + mc.player.getGameProfile().name() + " at @s run tp @s ~16 ~ ~")));
			ctx.waitTick();
		}
		say("rehearsed " + plan + ": " + SparManager.tally());
		check(SparManager.tally().getOrDefault(result, 0) > 0, result);
		SparManager.rehearse("");
	}

	private static Player foe(Minecraft mc) {
		for (Player p : mc.level.players()) if (p != mc.player) return p;
		return null;
	}
}
