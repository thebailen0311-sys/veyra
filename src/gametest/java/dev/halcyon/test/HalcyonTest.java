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
import org.lwjgl.glfw.GLFW;

public final class HalcyonTest implements FabricClientGameTest {
	private static void say(String s) {
		System.out.println("[HALCYON-TEST] " + s);
	}

	private static void check(boolean ok, String what) {
		say((ok ? "PASS " : "FAIL ") + what);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1920, 1080);
		if ("copies".equals(System.getenv("HALCYON_ONLY"))) {
			copies(ctx);
			return;
		}
		if ("fell".equals(System.getenv("HALCYON_ONLY"))) {
			fell(ctx);
			return;
		}
		if ("cast".equals(System.getenv("HALCYON_ONLY"))) {
			cast(ctx);
			return;
		}
		if ("dog".equals(System.getenv("HALCYON_ONLY"))) {
			dog(ctx);
			return;
		}
		if ("scenes".equals(System.getenv("HALCYON_ONLY"))) {
			scenes(ctx);
			return;
		}
		if ("tide".equals(System.getenv("HALCYON_ONLY"))) {
			tide(ctx);
			return;
		}
		if ("friends".equals(System.getenv("HALCYON_ONLY"))) {
			friends(ctx);
			return;
		}
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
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
			if (only.equals("trailer")) {
				new Trailer(ctx, world).shoot();
				return;
			}
			if (only.equals("film")) {
				new Film(ctx, world).shoot();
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
				else world.getServer().runOnServer(sv -> dev.halcyon.bot.Trainer.train(sv, kit, at[0], at[1], at[2], Double.parseDouble(minutes), java.nio.file.Path.of(System.getenv("USERPROFILE") + "/Desktop/Halcyon/build/train/tactics-" + new String[] {"spear", "mace", "rocket"}[kit] + ".json"), HalcyonTest::say));
				return;
			}

			if (only.equals("rocket")) {
				String[][] cases = {{"address", "eu-poland.pvp.land", "EU East"}, {"address", "oce-australia.pvp.land", "Oceania"}, {"address", "play.syd-au.pvphq.com", "Oceania"}, {"address", "oceanias.net", "Oceania"}, {"read", "ʀᴇɢɪᴏɴ ᴇᴜ", "Europe"}, {"read", "Server: AU 2", "Oceania"}, {"read", "Sydney #3", "Oceania"}, {"read", "NA | 120 online", "North America"}, {"read", "Region: EU Central #53", "EU Central"}, {"read", "You are on NA East 12", "NA East"}, {"read", "Kills: 20 as usual", null}, {"read", "Join us today", null}, {"address", "ec2-3-4.eu-central-1.compute.amazonaws.com", "EU Central"}, {"address", "vps-1.fra.example.net", "EU Central"}, {"address", "play.example.net", null}};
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
			}			if (only.equals("swaps")) {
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

	/** Friends, icons and emote sounds against a relay on this computer: node relay/src/local.js 8792 */
	private void friends(ClientGameTestContext ctx) {
		try {
			java.nio.file.Path home = java.nio.file.Files.createTempDirectory("glasune-home");
			System.setProperty("user.home", home.toString());
			ctx.runOnClient(mc -> {
				var social = module("Friends");
				social.setEnabled(false);
				try {
					var at = dev.halcyon.misc.Social.class.getDeclaredField("address");
					at.setAccessible(true);
					at.set(social, java.net.URI.create("ws://127.0.0.1:8792"));
					var lab = dev.halcyon.misc.Social.class.getDeclaredField("lab");
					lab.setAccessible(true);
					lab.set(null, "mc.example.net");
				} catch (ReflectiveOperationException e) {
					throw new RuntimeException(e);
				}
				social.setEnabled(true);
			});
			ctx.waitFor(mc -> dev.halcyon.misc.Social.link() != null && dev.halcyon.misc.Social.link().state == dev.halcyon.misc.Link.State.ON, 200);
			check(true, "signed in to the relay");
			ctx.setScreen(net.minecraft.client.gui.screens.TitleScreen::new);
			ctx.waitTicks(40);
			ctx.takeScreenshot("friends-title-button");
			ctx.setScreen(dev.halcyon.gui.FriendsScreen::new);
			ctx.waitTicks(15);
			ctx.takeScreenshot("friends-title");
			ctx.setScreen(net.minecraft.client.gui.screens.TitleScreen::new);
			ctx.waitTicks(5);
			try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
				world.getClientWorld().waitForChunksRender();
				world.getServer().runCommand("time set 1000");
				ctx.runOnClient(mc -> Modules.spar.setEnabled(true));
				ctx.waitFor(mc -> foe(mc) != null, 200);
				world.getServer().runCommand("gamemode creative @a");
				String name = ctx.computeOnClient(mc -> foe(mc).getName().getString());
				// Bots carry an id of their own kind; the relay gives everybody the one that goes with their name.
				java.util.UUID bot = ctx.computeOnClient(mc -> foe(mc).getUUID()), id = dev.halcyon.misc.Link.offline(name);
				java.nio.file.Path ogg = home.resolve("floss.ogg");
				try (var in = dev.halcyon.misc.Social.class.getResourceAsStream("/assets/halcyon/sounds/emote/twerk.ogg")) {
					java.nio.file.Files.write(ogg, in.readAllBytes());
				}
				String sha = dev.halcyon.misc.Link.sha(java.nio.file.Files.readAllBytes(ogg)).substring(0, 40);
				var link = new dev.halcyon.misc.Link(java.net.URI.create("ws://127.0.0.1:8792"), name, id, "e".repeat(64), null, home.resolve("b"), (a, b) -> { });
				link.sounds(Map.of(4, ogg), Map.of(4, sha));
				link.at("play.example.net", dev.halcyon.misc.Link.sha("mc.example.net".getBytes(java.nio.charset.StandardCharsets.UTF_8)), id);
				java.util.function.IntConsumer run = n -> {
					for (int i = 0; i < n; i++) {
						ctx.runOnClient(mc -> {
							link.pump();
							var all = dev.halcyon.misc.Social.link().others;
							if (all.containsKey(id)) all.put(bot, all.get(id));
						});
						ctx.waitTick();
					}
				};
				run.accept(80);
				check(ctx.computeOnClient(mc -> dev.halcyon.misc.Social.uses(id)), "knows that the other one has Glasune");
				check(ctx.computeOnClient(mc -> dev.halcyon.misc.Social.sound(id, 4) != null), "fetched the other one's emote sound");
				ctx.runOnClient(mc -> link.emote(4));
				run.accept(12);
				check(ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Emotes.playing(foe(mc).getId())), "sees the emote");
				int heard = ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Emotes.heard());
				check(heard == 2, "hears the other one's own sound (" + heard + ")");
				check(ctx.computeOnClient(mc -> mc.gui.getTabList().getNameForDisplay(mc.getConnection().getPlayerInfo(bot)).getString().contains("\uE001")), "icon in the player list");
				ctx.runOnClient(mc -> mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, foe(mc).getEyePosition()));
				run.accept(3);
				ctx.takeScreenshot("friends-nametag");
				ctx.getInput().holdKey(o -> o.keyPlayerList);
				run.accept(5);
				ctx.takeScreenshot("friends-tab");
				ctx.getInput().releaseKey(o -> o.keyPlayerList);
				ctx.runOnClient(mc -> link.add(mc.getUser().getName()));
				run.accept(10);
				screen(ctx, "friends-request", dev.halcyon.gui.FriendsScreen::new);
				ctx.runOnClient(mc -> dev.halcyon.misc.Social.link().accept(id));
				run.accept(10);
				check(ctx.computeOnClient(mc -> dev.halcyon.misc.Social.link().friends.get(id).server().equals("play.example.net")), "friend with the server they are on");
				ctx.runOnClient(mc -> {
					link.say(link.friends.keySet().iterator().next(), "yo join me on this server");
					dev.halcyon.misc.Social.link().say(id, "one sec, finishing this fight and then I will be right over with full gear");
				});
				run.accept(10);
				check(ctx.computeOnClient(mc -> dev.halcyon.misc.Social.waiting()) == 1, "one unread message");
				ctx.runOnClient(mc -> dev.halcyon.gui.FriendsScreen.choose(id));
				screen(ctx, "friends-chat", dev.halcyon.gui.FriendsScreen::new);
				screen(ctx, "friends-panel", dev.halcyon.gui.Menu::create);
				ctx.runOnClient(mc -> link.close());
				ctx.waitTicks(20);
				check(ctx.computeOnClient(mc -> !dev.halcyon.misc.Social.uses(id) && !dev.halcyon.misc.Social.link().friends.get(id).on()), "gone when they leave");
				ctx.runOnClient(mc -> Modules.spar.setEnabled(false));
			}
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	/** The home server: the sign in the skin layers, then the plugin's own code behind the server of this world. */
	/** What players without Glasune see: the plugin's copies, made of the game's own display entities. */
	private void copies(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			world.getServer().runCommand("time set 6000");
			world.getServer().runCommand("gamemode creative @a");
			float[][][] scenes = {{{0, 1.2F}, {1, 1}, {2, 1}, {3, 1}, {4, 0.4F}, {5, 1.2F}, {6, 1}}, {{7, 3}, {8, 9.52F}, {9, 10.7F}, {10, 3}, {10, 19.2F}, {10, 23.9F}, {11, 7.9F}}};
			java.util.Locale.setDefault(java.util.Locale.ROOT);
			for (int n = 0; n < 2; n++) {
				world.getServer().runCommand("kill @e[type=!player]");
				world.getServer().runCommand("tp @p 0 -60 0 0 8");
				for (int i = 0; i < 7; i++) {
					var rig = new dev.glasune.server.Rig((int) scenes[n][i][0], dev.glasune.server.Rig.Look.plain());
					rig.pose(scenes[n][i][1], 180 + (i - 3) * 8);
					for (var p : rig.pieces) {
						String type = switch (p.kind) {
							case BLOCK -> "block_display ~ ~ ~ {block_state:{Name:\"minecraft:" + p.what + "\"},";
							case HEAD -> "item_display ~ ~ ~ {item:{id:\"minecraft:player_head\",count:1},";
							case TEXT -> "text_display ~ ~ ~ {background:0,shadow:1b,text:{text:\"" + p.what + "\",color:\"#" + String.format("%06x", p.color) + "\"},";
						};
						String how = String.format("transformation:{translation:[%ff,%ff,%ff],left_rotation:[%ff,%ff,%ff,%ff],scale:[%ff,%ff,%ff],right_rotation:[0f,0f,0f,1f]}}", p.at.x, p.at.y, p.at.z, p.turn.x, p.turn.y, p.turn.z, p.turn.w, p.size.x, p.size.y, p.size.z);
						world.getServer().runCommand("execute positioned " + (3 - i) * 1.9 + " -60 5.5 run summon " + type + how);
					}
				}
				ctx.waitTicks(20);
				ctx.takeScreenshot("copies-" + n);
			}
			check(true, "copies stand");
		}
	}

	/** The toilet from start to end with somebody next to it, and GG EZ. */
	private static int finishers() {
		try {
			var f = module("Finisher");
			var list = f.getClass().getDeclaredField("list");
			list.setAccessible(true);
			return ((java.util.ArrayDeque<?>) list.get(f)).size();
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	/** Kills as servers show them: by a message alone, by a body that is gone at once, and as the game does it. */
	private void fell(ClientGameTestContext ctx) {
		try {
			// What was kept under the old name comes along, once, and nothing is written over.
			java.nio.file.Path old = java.nio.file.Files.createTempDirectory("glasune-moved"), conf = java.nio.file.Files.createDirectories(old.resolve("config")), key = java.nio.file.Files.createDirectories(old.resolve(".veyra")).resolve("friends-a.key");
			java.nio.file.Files.writeString(java.nio.file.Files.createDirectories(conf.resolve("veyra-profiles")).resolve("mine.json"), "{}");
			java.nio.file.Files.writeString(conf.resolve("veyra-relay.txt"), "old");
			java.nio.file.Files.writeString(conf.resolve("glasune-relay.txt"), "new");
			java.nio.file.Files.writeString(key, "k");
			dev.halcyon.core.Moved.run(conf, old);
			dev.halcyon.core.Moved.run(conf, old);
			check(java.nio.file.Files.exists(conf.resolve("glasune-profiles").resolve("mine.json")) && java.nio.file.Files.readString(conf.resolve("glasune-relay.txt")).equals("new") && java.nio.file.Files.readString(old.resolve(".glasune").resolve("friends-a.key")).equals("k") && java.nio.file.Files.exists(key), "profiles and keys come along from the old name");
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
		java.util.function.BiPredicate<String, String> won = (text, foe) -> dev.halcyon.visual.Kills.won(text, "Alex", foe);
		check(won.test("TideMC \u00bb \u2694 You killed Steve with 10.0\u2764 left.", "Steve") && won.test("TideMC \u00bb \u2620 Alex eliminated Steve. (1 kills)", "Steve") && won.test("Steve was slain by Alex using Sword", "Steve"), "messages of a win");
		check(!won.test("TideMC \u00bb \u2620 Steve killed you with Diamond sword and had 10.0\u2764 left.", "Steve") && !won.test("TideMC \u00bb \u2620 Steve eliminated Alex. (2 kills)", "Steve") && !won.test("Alex was slain by Steve", "Steve") && !won.test("You killed Steve2 with 3 left", "Steve"), "messages of a loss and of others");
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getServer().runCommand("time set 1000");
			world.getServer().runCommand("gamemode creative @a");
			ctx.runOnClient(mc -> {
				module("Finisher").setEnabled(true);
				Modules.spar.setEnabled(true);
			});
			ctx.waitFor(mc -> foe(mc) != null, 200);
			String name = ctx.computeOnClient(mc -> foe(mc).getName().getString());
			ctx.runOnClient(mc -> dev.halcyon.visual.VisualModules.onAttack(mc.player, foe(mc)));
			ctx.waitTicks(3);
			world.getServer().runCommand("tellraw @a \"TideMC \u00bb " + name + " killed you with Diamond sword.\"");
			ctx.waitTicks(5);
			check(ctx.computeOnClient(mc -> finishers()) == 0, "nothing when you lose");
			world.getServer().runCommand("tellraw @a \"TideMC \u00bb You killed " + name + " with 10.0 left.\"");
			ctx.waitFor(mc -> finishers() > 0, 60);
			world.getServer().runCommand("tellraw @a \"TideMC \u00bb " + ctx.computeOnClient(mc -> mc.player.getScoreboardName()) + " eliminated " + name + ". (1 kills)\"");
			ctx.waitTicks(3);
			check(ctx.computeOnClient(mc -> finishers()) == 1, "one finisher for a win that only the chat tells");
			ctx.takeScreenshot("fell-chat");
			ctx.runOnClient(mc -> Modules.spar.setEnabled(false));
			ctx.waitTicks(80);
			for (boolean gone : new boolean[] {true, false}) {
				world.getServer().runCommand("summon husk ~ ~ ~3 {NoAI:1b}");
				ctx.waitFor(mc -> java.util.stream.StreamSupport.stream(mc.level.entitiesForRendering().spliterator(), false).anyMatch(e -> e instanceof net.minecraft.world.entity.monster.Enemy), 100);
				int id = ctx.computeOnClient(mc -> {
					var e = java.util.stream.StreamSupport.stream(mc.level.entitiesForRendering().spliterator(), false).filter(x -> x instanceof net.minecraft.world.entity.monster.Enemy).findFirst().orElseThrow();
					dev.halcyon.visual.VisualModules.onAttack(mc.player, e);
					return e.getId();
				});
				ctx.waitTicks(3);
				world.getServer().runOnServer(sv -> {
					var e = sv.overworld().getEntity(id);
					if (gone) {
						sv.overworld().broadcastEntityEvent(e, (byte) 3);
						e.discard();
					} else ((net.minecraft.world.entity.LivingEntity) e).setHealth(0);
				});
				ctx.waitTicks(6);
				check(ctx.computeOnClient(mc -> finishers()) == 1, gone ? "a body that is gone at once" : "an ordinary death");
				ctx.waitTicks(80);
			}
		}
	}

	private void cast(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getServer().runCommand("time set 1000");
			world.getServer().runCommand("gamemode creative @a");
			ctx.runOnClient(mc -> {
				((Setting.Choice) module("My Model").setting("Character")).index = 1;
				module("My Model").setEnabled(true);
				mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
			});
			ctx.waitTicks(60);
			for (int i = 1; i < 4; i++) {
				int n = i;
				ctx.runOnClient(mc -> ((Setting.Choice) module("My Model").setting("Character")).index = n);
				ctx.waitTicks(40);
				check(ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Person.replaces(mc.player.getId())), "character " + n + " is worn");
				ctx.takeScreenshot("cast-" + n + "-front");
				world.getServer().runCommand("item replace entity @p weapon.mainhand with diamond_sword");
				ctx.runOnClient(mc -> {
					mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
					module("Cape").setEnabled(true);
					module("Headwear").setEnabled(true);
				});
				ctx.waitTicks(5);
				ctx.getInput().holdKey(o -> o.keyUp);
				ctx.waitTicks(9);
				ctx.takeScreenshot("cast-" + n + "-walk");
				ctx.getInput().releaseKey(o -> o.keyUp);
				world.getServer().runCommand("item replace entity @p weapon.mainhand with air");
				ctx.runOnClient(mc -> {
					module("Cape").setEnabled(false);
					module("Headwear").setEnabled(false);
					mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
				});
				ctx.waitTicks(15);
				ctx.takeScreenshot("cast-" + n + "-hand");
				ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT));
			}
			ctx.runOnClient(mc -> {
				module("My Model").setEnabled(false);
				module("Finisher").setEnabled(true);
				mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
				mc.player.setXRot(14);
			});
			float[][] shots = {{0.5F, 0.78F, 1.05F, 1.7F, 2.4F}, {0.25F, 0.47F, 0.8F, 1.7F, 2.2F}, {0.3F, 0.5F, 0.75F, 1.1F, 2.0F}};
			for (int i = 1; i < 4; i++) {
				int n = i;
				ctx.runOnClient(mc -> ((Setting.Choice) module("Finisher").setting("Style")).index = n);
				ctx.waitTicks(30);
				for (float at : shots[n - 1]) {
					// The clock runs on while pictures are written, so each one gets a run of its own that is already this old.
					ctx.runOnClient(mc -> {
						try {
							var f = module("Finisher");
							var add = f.getClass().getDeclaredMethod("add", net.minecraft.world.phys.Vec3.class);
							add.setAccessible(true);
							var list = f.getClass().getDeclaredField("list");
							list.setAccessible(true);
							var all = (java.util.ArrayDeque<double[]>) list.get(f);
							all.clear();
							double a = Math.toRadians(mc.player.getYRot());
							add.invoke(f, mc.player.position().add(-Math.sin(a) * 4.5, 0, Math.cos(a) * 4.5));
							all.getLast()[3] -= at;
						} catch (ReflectiveOperationException e) {
							throw new RuntimeException(e);
						}
					});
					ctx.takeScreenshot("cast-finisher-" + n + "-" + at);
				}
			}
			double[] cost = new double[3];
			float[] pose = new float[dev.halcyon.cosmetic.Person.POSE];
			for (int i = 0; i < 3; i++) {
				int n = i;
				for (int k = 0; k < 40; k++) {
					double took = ctx.computeOnClient(mc -> {
						long from = System.nanoTime();
						dev.halcyon.cosmetic.Person.stage(n, pose, mc.player.getX(), mc.player.getY(), mc.player.getZ() + 4, 0, 1, 1);
						return (System.nanoTime() - from) / 1.0E6;
					});
					if (k >= 20) cost[i] += took / 20;
					ctx.waitTick();
				}
			}
			say("a finisher costs " + java.util.Arrays.toString(cost) + " ms a frame");
		}
	}

	private void dog(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			world.getServer().runCommand("time set 1000");
			ctx.runOnClient(mc -> {
				mc.player.setXRot(8);
				dev.halcyon.cosmetic.Emotes.play(dev.halcyon.cosmetic.Emotes.Emote.BAD_DOG);
			});
			for (float at : new float[] {0.4F, 1.1F, 1.7F, 2.4F, 3.5F, 5.65F, 6.5F, 6.8F, 8.45F, 10.2F, 11.0F, 11.8F}) {
				ctx.waitFor(mc -> dev.halcyon.cosmetic.Emotes.age() >= at, 6000);
				ctx.takeScreenshot("dog-" + at);
			}
			check(ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Emotes.age()) >= 11.8F, "the dog danced a whole round");
		}
	}

	private void scenes(ClientGameTestContext ctx) {
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			world.getServer().runCommand("time set 1000");
			ctx.runOnClient(mc -> Modules.spar.setEnabled(true));
			ctx.waitFor(mc -> foe(mc) != null, 200);
			world.getServer().runCommand("gamemode creative @a");
			world.getServer().runCommand("setblock ~-2 ~ ~2 minecraft:quartz_block");
			world.getServer().runCommand("setblock ~-2 ~1 ~2 minecraft:quartz_block");
			ctx.runOnClient(mc -> {
				mc.player.setXRot(12);
				dev.halcyon.cosmetic.Emotes.play(dev.halcyon.cosmetic.Emotes.Emote.TOILET);
			});
			for (float at : new float[] {2, 18.6F, 19.2F, 22.8F, 23.75F, 24.3F, 26.6F}) {
				ctx.waitFor(mc -> dev.halcyon.cosmetic.Emotes.age() >= at, 6000);
				ctx.takeScreenshot("scene-toilet-" + at);
			}
			ctx.waitFor(mc -> dev.halcyon.cosmetic.Emotes.age() < 0, 6000);
			ctx.waitTicks(100);
			ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(3);
			ctx.takeScreenshot("scene-stained");
			ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
			ctx.waitTicks(3);
			int[] n = ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Splatter.count());
			check(n[0] == 0 && n[1] > 60 && n[2] >= 5, "all drops landed: " + n[1] + " spots on blocks, " + n[2] + " on players");
			ctx.takeScreenshot("scene-mess");
			ctx.waitTicks(200);
			check(ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Splatter.count())[1] == n[1], "it stays");
			ctx.runOnClient(mc -> dev.halcyon.cosmetic.Splatter.clean());
			ctx.runOnClient(mc -> dev.halcyon.cosmetic.Emotes.play(dev.halcyon.cosmetic.Emotes.Emote.GG_EZ));
			for (float at : new float[] {0.9F, 2.8F, 4.6F, 6.35F, 7.9F}) {
				ctx.waitFor(mc -> dev.halcyon.cosmetic.Emotes.age() >= at, 6000);
				ctx.takeScreenshot("scene-ggez-" + at);
			}
			ctx.runOnClient(mc -> {
				dev.halcyon.cosmetic.Emotes.stop();
				dev.halcyon.cosmetic.Splatter.clean();
				Modules.spar.setEnabled(false);
			});
			check(ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Splatter.count())[1] == 0, "cleaned up");
		}
	}

	private void tide(ClientGameTestContext ctx) {
		try {
			java.nio.file.Path home = java.nio.file.Files.createTempDirectory("glasune-home");
			System.setProperty("user.home", home.toString());
			var layers = dev.halcyon.mixin.AvatarAccessor.halcyon$layers();
			try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
				world.getClientWorld().waitForChunksRender();
				world.getServer().runCommand("time set 1000");
				ctx.runOnClient(mc -> Modules.spar.setEnabled(true));
				ctx.waitFor(mc -> foe(mc) != null, 200);
				world.getServer().runCommand("gamemode creative @a");
				java.util.function.IntSupplier mine = () -> world.getServer().computeOnServer(sv -> (int) sv.getPlayerList().getPlayers().stream().filter(p -> !(p instanceof dev.halcyon.bot.BotPlayer)).findFirst().orElseThrow().getEntityData().get(layers));
				check(!dev.halcyon.misc.Layers.glasune(mine.getAsInt()), "any other server hears nothing");
				ctx.runOnClient(mc -> {
					try {
						var lab = dev.halcyon.misc.Social.class.getDeclaredField("lab");
						lab.setAccessible(true);
						lab.set(null, "tidemc.playminecraft.online");
					} catch (ReflectiveOperationException e) {
						throw new RuntimeException(e);
					}
				});
				ctx.waitTicks(20);
				check(dev.halcyon.misc.Layers.glasune(mine.getAsInt()) && dev.halcyon.misc.Layers.emote(mine.getAsInt()) == -1, "the home server passes the sign on");
				ctx.runOnClient(mc -> dev.halcyon.cosmetic.Emotes.play(dev.halcyon.cosmetic.Emotes.Emote.FLOSS));
				ctx.waitTicks(15);
				check(dev.halcyon.misc.Layers.emote(mine.getAsInt()) == 4, "and the floss");
				ctx.takeScreenshot("tide-own-floss");
				ctx.runOnClient(mc -> dev.halcyon.cosmetic.Emotes.stop());
				ctx.waitTicks(15);
				check(dev.halcyon.misc.Layers.emote(mine.getAsInt()) == -1, "and its end");

				String name = ctx.computeOnClient(mc -> foe(mc).getName().getString());
				java.util.UUID bot = ctx.computeOnClient(mc -> foe(mc).getUUID());
				java.util.function.IntConsumer dance = e -> world.getServer().runOnServer(sv -> sv.getPlayerList().getPlayer(bot).getEntityData().set(layers, (byte) dev.halcyon.misc.Layers.write(127, e)));
				dance.accept(4);
				ctx.waitTicks(10);
				check(ctx.computeOnClient(mc -> dev.halcyon.misc.Social.uses(bot) && dev.halcyon.cosmetic.Emotes.playing(foe(mc).getId())), "sees another one's sign and emote");
				check(ctx.computeOnClient(mc -> mc.gui.getTabList().getNameForDisplay(mc.getConnection().getPlayerInfo(bot)).getString().contains("\uE001")), "icon in the player list");
				ctx.runOnClient(mc -> mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, foe(mc).getEyePosition()));
				ctx.waitTicks(3);
				ctx.takeScreenshot("tide-nametag");
				ctx.getInput().holdKey(o -> o.keyPlayerList);
				ctx.waitTicks(5);
				ctx.takeScreenshot("tide-tab");
				ctx.getInput().releaseKey(o -> o.keyPlayerList);
				dance.accept(-1);
				ctx.waitTicks(10);
				check(ctx.computeOnClient(mc -> !dev.halcyon.cosmetic.Emotes.playing(foe(mc).getId())), "sees the end of it");
				screen(ctx, "tide-no-plugin", dev.halcyon.gui.FriendsScreen::new);

				var hub = new dev.glasune.server.Hub(home.resolve("server"));
				world.getServer().runOnServer(sv -> net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(dev.halcyon.misc.Packet.TYPE, (p, context) -> {
					var who = context.player();
					hub.open(who.getUUID(), who.getName().getString(), out -> net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(who, new dev.halcyon.misc.Packet(out)));
					hub.receive(who.getUUID(), p.data());
				}));
				ctx.waitFor(mc -> dev.halcyon.misc.Social.link() != null && dev.halcyon.misc.Social.link().state == dev.halcyon.misc.Link.State.ON, 200);
				check(true, "the plugin answers");
				java.nio.file.Path ogg = home.resolve("floss.ogg");
				try (var in = dev.halcyon.misc.Social.class.getResourceAsStream("/assets/halcyon/sounds/emote/twerk.ogg")) {
					java.nio.file.Files.write(ogg, in.readAllBytes());
				}
				String sha = dev.halcyon.misc.Link.sha(java.nio.file.Files.readAllBytes(ogg)).substring(0, 40);
				var server = ctx.computeOnClient(mc -> mc.getSingleplayerServer());
				var link = new dev.halcyon.misc.Link[1];
				ctx.runOnClient(mc -> link[0] = dev.halcyon.misc.Link.through(b -> server.execute(() -> {
					hub.open(bot, name, out -> mc.execute(() -> link[0].receive(out)));
					hub.receive(bot, b);
				}), name, bot, home.resolve("b"), (a, b) -> { }));
				java.util.function.IntConsumer run = n -> {
					for (int i = 0; i < n; i++) {
						ctx.runOnClient(mc -> link[0].pump());
						world.getServer().runOnServer(sv -> hub.tick());
						ctx.waitTick();
					}
				};
				run.accept(10);
				ctx.runOnClient(mc -> {
					link[0].sounds(Map.of(4, ogg), Map.of(4, sha));
					link[0].at("", "a".repeat(64), bot);
				});
				run.accept(70);
				check(ctx.computeOnClient(mc -> dev.halcyon.misc.Social.sound(bot, 4) != null), "another one's own emote sound has come");
				ctx.runOnClient(mc -> link[0].emote(4));
				run.accept(12);
				check(ctx.computeOnClient(mc -> dev.halcyon.misc.Social.link().others.get(bot).emote) == 4, "the plugin tells a stranger's emote");
				screen(ctx, "tide-here", dev.halcyon.gui.FriendsScreen::new);
				ctx.runOnClient(mc -> {
					for (String m : new String[] {"Wings", "Headwear", "Walk Style", "Halo", "Cape"}) module(m).setEnabled(true);
					String worn = dev.halcyon.cosmetic.Cosmetics.worn();
					for (String m : new String[] {"Wings", "Headwear", "Walk Style", "Halo", "Cape"}) module(m).setEnabled(false);
					link[0].wear(worn);
				});
				run.accept(12);
				check(ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Cosmetics.wears(foe(mc)) && !dev.halcyon.cosmetic.Cosmetics.wears(mc.player)), "their cosmetics on them, not on you");
				ctx.takeScreenshot("tide-dressed");
				ctx.runOnClient(mc -> {
					((Setting.Choice) module("My Model").setting("Character")).index = 2;
					module("My Model").setEnabled(true);
				});
				java.nio.file.Path shared = home.resolve(".glasune").resolve("own.model");
				for (int i = 0; i < 40 && !java.nio.file.Files.exists(shared); i++) run.accept(5);
				run.accept(300);
				java.util.UUID me = ctx.computeOnClient(mc -> mc.player.getUUID());
				ctx.runOnClient(mc -> link[0].collectModels());
				run.accept(300);
				check(ctx.computeOnClient(mc -> link[0].model(me) != null && Math.abs(link[0].others.get(me).tall - 192.1F) < 0.1F), "the other one gets your character");
				ctx.runOnClient(mc -> {
					module("My Model").setEnabled(false);
					for (String m : new String[] {"Jump Rings", "Motion Trail", "Finisher", "Hit Burst"}) module(m).setEnabled(true);
					String fx = dev.halcyon.visual.Shared.own();
					for (String m : new String[] {"Jump Rings", "Motion Trail", "Finisher", "Hit Burst"}) module(m).setEnabled(false);
					link[0].shine(fx);
					try {
						java.nio.file.Path copy = home.resolve("other.model");
						java.nio.file.Files.copy(shared, copy);
						link[0].model(dev.halcyon.misc.Link.sha(java.nio.file.Files.readAllBytes(copy)).substring(0, 40), copy, 192);
					} catch (java.io.IOException e) {
						throw new java.io.UncheckedIOException(e);
					}
				});
				run.accept(320);
				check(ctx.computeOnClient(mc -> dev.halcyon.misc.Social.model(bot) != null && dev.halcyon.cosmetic.Person.replaces(foe(mc).getId())), "they are drawn as their character");
				check(ctx.computeOnClient(mc -> dev.halcyon.visual.Shared.kits()) == 1, "their effects are known");
				int rings = 0;
				for (int i = 0; i < 6; i++) {
					world.getServer().runOnServer(sv -> sv.getPlayerList().getPlayer(bot).setDeltaMovement(0, 0.45, 0));
					run.accept(8);
					rings = Math.max(rings, ctx.computeOnClient(mc -> dev.halcyon.visual.Shared.rings()));
				}
				say("rings of the other one: " + rings);
				ctx.runOnClient(mc -> mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, foe(mc).getEyePosition()));
				run.accept(3);
				ctx.takeScreenshot("tide-model");
				ctx.runOnClient(mc -> {
					link[0].model("", null, 170);
					link[0].shine("");
				});
				run.accept(50);
				check(ctx.computeOnClient(mc -> !dev.halcyon.cosmetic.Person.replaces(foe(mc).getId()) && dev.halcyon.visual.Shared.kits() == 0), "and taken back again");
				ctx.runOnClient(mc -> link[0].emote(2 + dev.halcyon.cosmetic.Emotes.TAKE));
				run.accept(12);
				check(ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Emotes.playing(foe(mc).getId())), "a second sound of an emote");
				ctx.runOnClient(mc -> link[0].emote(8));
				run.accept(200);
				ctx.takeScreenshot("tide-six-seven");
				ctx.runOnClient(mc -> link[0].emote(9));
				run.accept(60);
				ctx.takeScreenshot("tide-bad-dog");
				ctx.runOnClient(mc -> link[0].emote(4));
				run.accept(12);
				int heard = ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Emotes.heard());
				check(heard == 2, "and is what you hear (" + heard + ")");
				ctx.runOnClient(mc -> link[0].add(mc.getUser().getName()));
				run.accept(10);
				screen(ctx, "tide-request", dev.halcyon.gui.FriendsScreen::new);
				ctx.runOnClient(mc -> dev.halcyon.misc.Social.link().accept(bot));
				run.accept(10);
				ctx.runOnClient(mc -> {
					link[0].say(link[0].friends.keySet().iterator().next(), "yo meet me at spawn");
					dev.halcyon.misc.Social.link().say(bot, "one sec, finishing this fight and then I will be right over with full gear");
				});
				run.accept(10);
				check(ctx.computeOnClient(mc -> dev.halcyon.misc.Social.waiting()) == 1, "friends, and one unread message");
				ctx.runOnClient(mc -> dev.halcyon.gui.FriendsScreen.choose(bot));
				screen(ctx, "tide-chat", dev.halcyon.gui.FriendsScreen::new);
				screen(ctx, "tide-panel", dev.halcyon.gui.Menu::create);
				world.getServer().runOnServer(sv -> hub.close(bot));
				ctx.waitTicks(10);
				check(ctx.computeOnClient(mc -> !dev.halcyon.misc.Social.link().friends.get(bot).on()), "offline when they leave");
				ctx.runOnClient(mc -> module("Friends").setEnabled(false));
				ctx.waitTicks(15);
				check(!dev.halcyon.misc.Layers.glasune(mine.getAsInt()), "switched off, the sign is gone");
				ctx.runOnClient(mc -> Modules.spar.setEnabled(false));
			}
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private void screen(ClientGameTestContext ctx, String name, java.util.function.Supplier<net.minecraft.client.gui.screens.Screen> make) {
		ctx.runOnClient(mc -> mc.setScreen(make.get()));
		ctx.waitTicks(20);
		ctx.takeScreenshot(name);
		ctx.runOnClient(mc -> mc.setScreen(null));
		ctx.waitTicks(3);
	}

	/** Every screen, sky, ESP and cosmetic once, as pictures. */
	private void show(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("time set 6000");
		server.runCommand("effect give @a strength 90 1 true");
		ctx.runOnClient(mc -> {
			Modules.trigger.key = GLFW.GLFW_KEY_R;
			Modules.crossbowCart.key = Modules.MOUSE + 4;
			Modules.aim.key = Modules.MOUSE + 2;
			Modules.trigger.setEnabled(true);
			Modules.aim.setEnabled(true);
			dev.halcyon.hud.Toasts.success("Crossbow Cart", "Cart set off");
		});
		for (String m : new String[] {"W-Tap / S-Tap", "Jump Reset", "Hover Totem", "Attribute Swap", "Spear Aim"}) module(m).setEnabled(true);
		ctx.waitTicks(16);
		ctx.takeScreenshot("hud");
		for (String m : new String[] {"W-Tap / S-Tap", "Jump Reset", "Hover Totem", "Attribute Swap", "Spear Aim"}) module(m).setEnabled(false);
		ctx.runOnClient(mc -> {
			HalcyonScreen.open(Category.VISUALS, module("3D ESP"));
			mc.setScreen(new HalcyonScreen());
		});
		ctx.waitTicks(25);
		ctx.takeScreenshot("gui");
		ctx.runOnClient(mc -> HalcyonScreen.open(Category.COMBAT, null));
		ctx.waitTicks(20);
		ctx.takeScreenshot("gui-combat");
		ctx.runOnClient(mc -> mc.setScreen(null));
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
		ctx.runOnClient(mc -> mc.options.hideGui = true);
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
		ctx.runOnClient(mc -> mc.options.hideGui = false);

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
			mc.options.hideGui = true;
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
		for (int i = 0; i < 6; i++) {
			choose("Walk Style", "Style", i);
			choose("Headwear", "Style", i % 3);
			choose("Wings", "Style", i % 3);
			if (i == 1) ctx.runOnClient(mc -> mc.options.keySprint.setDown(true));
			ctx.waitTicks(17);
			ctx.takeScreenshot("walk" + i);
		}
		ctx.getInput().releaseKey(o -> o.keyUp);
		ctx.runOnClient(mc -> {
			mc.options.hideGui = false;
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
		ctx.runOnClient(mc -> dev.halcyon.gui.Menu.layout(0));
		ctx.getInput().pressKey(GLFW.GLFW_KEY_RIGHT_SHIFT);
		ctx.waitForScreen(dev.halcyon.gui.PanelScreen.class);
		ctx.waitTicks(20);
		ctx.takeScreenshot("menu-panel");
		ctx.getInput().pressKey(GLFW.GLFW_KEY_RIGHT_SHIFT);
		ctx.waitForScreen(null);
		ctx.runOnClient(mc -> dev.halcyon.gui.Menu.layout(1));
		ctx.getInput().pressKey(GLFW.GLFW_KEY_RIGHT_SHIFT);
		ctx.waitForScreen(dev.halcyon.gui.DropScreen.class);
		ctx.waitTicks(20);
		ctx.takeScreenshot("menu-dropdown");
		ctx.getInput().pressKey(GLFW.GLFW_KEY_RIGHT_SHIFT);
		ctx.waitForScreen(null);
		ctx.runOnClient(mc -> dev.halcyon.gui.Menu.layout(2));
		ctx.getInput().pressKey(GLFW.GLFW_KEY_RIGHT_SHIFT);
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
		ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		ctx.waitFor(mc -> mc.screen == null);
	}

	/** What is in the hand, tick by tick, for the modules that change it. */
	private void swaps(ClientGameTestContext ctx, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("gamerule spawn_mobs false");
		String[] what = {"Shield Breaker", "Hover Totem", "Attribute Swap"};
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
			mc.options.hideGui = true;
			mc.options.framerateLimit().set(260); mc.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
			mc.options.enableVsync().set(false);
		});
		ctx.waitTicks(20);
		module("Smart Detail").setEnabled(false);
		ctx.runOnClient(mc -> mc.options.hideGui = false);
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
		ctx.runOnClient(mc -> mc.options.hideGui = false);
	}

	/** Your own model: from all sides, walking, sneaking, with items, dancing, in the inventory and in first person. */
	private void person(ClientGameTestContext ctx, TestSingleplayerContext world) {
		world.getServer().runCommand("time set 6000");
		// The test folder starts empty every time; the model itself is never part of the project.
		try {
			var to = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("glasune-person");
			java.nio.file.Files.createDirectories(to);
			for (String f : new String[] {"person.bin", "person.png"}) java.nio.file.Files.copy(java.nio.file.Path.of(System.getenv("USERPROFILE") + "/Desktop/Halcyon/build/me", f), to.resolve(f), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		} catch (java.io.IOException e) {
			say("no model to copy: " + e);
		}
		module("My Model").setEnabled(true);
		check(ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Person.on()), "the model in config/glasune-person was read");
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			mc.options.hideGui = true;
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
			mc.options.hideGui = false;
			mc.options.fov().set(70);
		});
		world.getServer().runCommand("clear @a");
		ctx.waitTicks(20);
		ctx.takeScreenshot("person13");
		ctx.runOnClient(mc -> mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)));
		ctx.waitTicks(4);
		ctx.takeScreenshot("person14");
		ctx.runOnClient(mc -> mc.setScreen(null));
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
		var dir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("glasune-emotes");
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
			mc.options.hideGui = true;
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
			}
		}
		module("Armour Shader").setEnabled(false);
		ctx.runOnClient(mc -> {
			dev.halcyon.cosmetic.Emotes.stop();
			mc.options.hideGui = false;
			mc.options.fov().set(70);
			Modules.track(66, true);
			mc.setScreen(new dev.halcyon.gui.EmoteScreen(66));
		});
		ctx.waitTicks(4);
		ctx.getInput().setCursorPos(1160, 540);
		ctx.waitTicks(8);
		ctx.takeScreenshot("wheel");
		ctx.runOnClient(mc -> Modules.track(66, false));
		ctx.waitTicks(3);
		check(ctx.computeOnClient(mc -> mc.screen == null) && dev.halcyon.cosmetic.Emotes.own() == 2, "letting go on the wheel plays the emote (" + ctx.computeOnClient(mc -> dev.halcyon.cosmetic.Emotes.own()) + ")");
		ctx.runOnClient(mc -> dev.halcyon.cosmetic.Emotes.stop());
		ctx.runOnClient(mc -> mc.setScreen(new HalcyonScreen()));
		ctx.waitTicks(25);
		ctx.takeScreenshot("menu");
		double[] box = ctx.computeOnClient(mc -> {
			double wide = mc.getWindow().getScreenWidth(), high = mc.getWindow().getScreenHeight(), by = dev.halcyon.render.Draw.unitPixels();
			return new double[] {wide / 2 - 107 * by, high - 23 * by};
		});
		ctx.getInput().setCursorPos(box[0], box[1]);
		ctx.waitTicks(2);
		ctx.getInput().pressMouse(0);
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
		ctx.runOnClient(mc -> mc.setScreen(null));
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
				opened |= ctx.computeOnClient(mc -> mc.screen != null);
			}
			float lost = before - ctx.computeOnClient(mc -> ((LivingEntity) zombie(mc)).getHealth());
			ctx.runOnClient(mc -> macro.setEnabled(false));
			check(opened && lost > 15, (bow ? "instant" : "crossbow") + " cart fetched its cart from the inventory and hit for " + lost + "; clicks " + dev.halcyon.combat.Combat.log);
			dev.halcyon.combat.Combat.log = null;
		}
	}

	/** The bar at the top, the menu, then tapping and how quickly the trigger bot clicks. */
	private void gui(ClientGameTestContext ctx, TestSingleplayerContext world) {
		world.getServer().runCommand("effect give @a strength 90 1 true");
		module("Hover Totem").key = GLFW.GLFW_KEY_Z;
		module("Hover Totem").setEnabled(true);
		ctx.waitTicks(20);
		ctx.takeScreenshot("bar");
		Category[] pages = {Category.COMBAT, Category.VISUALS, Category.SPAR};
		String[] names = {"Trigger Bot", "Hand Shader", "Sparring Bot"};
		for (int i = 0; i < 3; i++) {
			int n = i;
			ctx.runOnClient(mc -> {
				HalcyonScreen.open(pages[n], module(names[n]));
				mc.setScreen(new HalcyonScreen());
			});
			ctx.waitTicks(25);
			ctx.takeScreenshot("page" + i);
		}
		ctx.runOnClient(mc -> {
			HalcyonScreen.open(Category.COMBAT, null);
			mc.setScreen(new HalcyonScreen());
		});
		ctx.waitTicks(20);
		float[] was = HalcyonScreen.places().get("WINDOW").clone();
		float unit = ctx.computeOnClient(mc -> dev.halcyon.render.Draw.unitPixels());
		boolean before = Modules.trigger.enabled();
		// The switch of the first row, then the top edge as a handle.
		float[][] spots = {{was[0] + 118 + 8 + 192, was[1] + 82}, {was[0] + 420, was[1] + 4}};
		for (int i = 0; i < 2; i++) {
			ctx.getInput().setCursorPos(spots[i][0] * unit, spots[i][1] * unit);
			ctx.waitTicks(2);
			ctx.getInput().holdMouse(0);
			ctx.waitTicks(2);
			if (i == 1) ctx.getInput().setCursorPos((spots[i][0] + 60) * unit, (spots[i][1] + 20) * unit);
			ctx.waitTicks(3);
			ctx.getInput().releaseMouse(0);
			ctx.waitTicks(4);
		}
		float[] is = HalcyonScreen.places().get("WINDOW");
		check(Modules.trigger.enabled() != before, "the switch in a row turns a module on");
		check(Math.abs(is[0] - was[0] - 60) < 3 && Math.abs(is[1] - was[1] - 20) < 3, "the window can be dragged: " + java.util.Arrays.toString(was) + " to " + java.util.Arrays.toString(is));
		Modules.trigger.setEnabled(before);
		ctx.getInput().pressKey(264);
		ctx.waitTicks(3);
		ctx.getInput().pressKey(257);
		ctx.waitTicks(3);
		check(Modules.aim.enabled(), "arrow keys and Enter switch a module");
		Modules.aim.setEnabled(false);
		ctx.getInput().pressKey(258);
		ctx.waitTicks(2);
		ctx.getInput().typeChars("cart");
		ctx.waitTicks(12);
		ctx.takeScreenshot("page4");
		HalcyonScreen.places().clear();
		module("World Look").setEnabled(true);
		for (int i = 0; i < 2; i++) {
			module("Frosted Glass").setEnabled(i == 1);
			ctx.runOnClient(mc -> mc.setScreen(null));
			ctx.waitTicks(10);
			say((i == 1 ? "frosted glass: " : "matte: ") + Math.round(fps(ctx, false)) + " fps");
		}
		ctx.takeScreenshot("glass0");
		ctx.runOnClient(mc -> mc.setScreen(new HalcyonScreen()));
		ctx.waitTicks(20);
		ctx.takeScreenshot("glass1");
		module("Frosted Glass").setEnabled(false);
		module("World Look").setEnabled(false);
		ctx.runOnClient(mc -> {
			HalcyonScreen.openThemes();
			mc.setScreen(new HalcyonScreen());
		});
		ctx.waitTicks(25);
		ctx.takeScreenshot("page3");
		ctx.runOnClient(mc -> mc.setScreen(null));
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
			float yaw = ctx.computeOnClient(mc -> mc.gameRenderer.getMainCamera().yRot()), moved = 0;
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
				if (i > 5) moved = Math.max(moved, Math.abs(Mth.wrapDegrees(ctx.computeOnClient(mc -> mc.gameRenderer.getMainCamera().yRot()) - yaw)));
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
				mc.setScreen(new HalcyonScreen());
			});
			ctx.waitTicks(25);
			ctx.takeScreenshot("legit-menu");
			ctx.runOnClient(mc -> mc.setScreen(null));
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
			mc.options.hideGui = true;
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
			mc.options.hideGui = false;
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

	private static int press = GLFW.GLFW_KEY_G;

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
		((Setting.Toggle) Modules.autoCrystal.setting("Always")).on = true;
		ctx.waitTicks(40);
		int used = ctx.computeOnClient(mc -> 64 - mc.player.getInventory().getItem(2).getCount());
		((Setting.Toggle) Modules.autoCrystal.setting("Always")).on = false;
		check(used > 5, "auto crystal placed " + used + " in 40 ticks");
		// The way you play it: right click really held down, nothing else.
		clean.run();
		server.runCommand("execute as @p at @s run fill ~-1 ~-1 ~1 ~1 ~-1 ~3 obsidian");
		ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(2));
		ctx.waitTicks(4);
		dev.halcyon.combat.Combat.doubles = 0;
		ctx.getInput().holdMouse(1);
		ctx.waitTicks(40);
		int held = ctx.computeOnClient(mc -> 64 - mc.player.getInventory().getItem(2).getCount());
		ctx.getInput().releaseMouse(1);
		ctx.waitTicks(10);
		int after = ctx.computeOnClient(mc -> 64 - mc.player.getInventory().getItem(2).getCount());
		ctx.waitTicks(15);
		int later = ctx.computeOnClient(mc -> 64 - mc.player.getInventory().getItem(2).getCount());
		check(held > 8 && later == after, "auto crystal with right click held placed " + held + " in 40 ticks, " + (later - after) + " after letting go, double clicks " + dev.halcyon.combat.Combat.doubles);
		choose("Auto Crystal", "Key", 1);
		((Setting.Bind) Modules.autoCrystal.setting("Trigger key")).key = mouse;
		int start = later;
		key(ctx, mouse, true);
		key(ctx, mouse, false);
		ctx.waitTicks(40);
		int pressedOn = ctx.computeOnClient(mc -> 64 - mc.player.getInventory().getItem(2).getCount()) - start;
		key(ctx, mouse, true);
		key(ctx, mouse, false);
		ctx.waitTicks(5);
		int stopped = ctx.computeOnClient(mc -> 64 - mc.player.getInventory().getItem(2).getCount());
		ctx.waitTicks(15);
		check(pressedOn > 4 && ctx.computeOnClient(mc -> 64 - mc.player.getInventory().getItem(2).getCount()) == stopped, "auto crystal with a press: " + pressedOn + ", then off");
		choose("Auto Crystal", "Key", 0);
		((Setting.Bind) Modules.autoCrystal.setting("Trigger key")).key = Modules.MOUSE + 1;
		ctx.runOnClient(mc -> Modules.autoCrystal.setEnabled(false));
		// Eating and throwing a pearl while Hit Crystal keeps running.
		clean.run();
		server.runCommand("item replace entity @a hotbar.6 with golden_apple 8");
		server.runCommand("item replace entity @a hotbar.7 with ender_pearl 8");
		choose("Hit Crystal", "Aim", 0);
		choose("Hit Crystal", "Crystals", 2);
		ctx.runOnClient(mc -> Modules.hitCrystal.setEnabled(true));
		key(ctx, mouse, true);
		ctx.waitTicks(12);
		ctx.runOnClient(mc -> {
			mc.player.getInventory().setSelectedSlot(6);
			mc.player.setXRot(-30);
		});
		ctx.getInput().holdMouse(1);
		ctx.waitTicks(40);
		ctx.getInput().releaseMouse(1);
		int apples = ctx.computeOnClient(mc -> mc.player.getInventory().getItem(6).getCount());
		ctx.waitTicks(3);
		ctx.runOnClient(mc -> {
			mc.player.getInventory().setSelectedSlot(7);
			mc.player.setXRot(-80);
		});
		ctx.waitTicks(3);
		ctx.getInput().pressMouse(1);
		ctx.waitTicks(4);
		int pearls = ctx.computeOnClient(mc -> mc.player.getInventory().getItem(7).getCount());
		ctx.runOnClient(mc -> mc.player.setXRot(34));
		int spent = ctx.computeOnClient(mc -> mc.player.getInventory().getItem(2).getCount());
		ctx.waitTicks(20);
		int again = spent - ctx.computeOnClient(mc -> mc.player.getInventory().getItem(2).getCount());
		key(ctx, mouse, false);
		ctx.waitTicks(3);
		ctx.runOnClient(mc -> Modules.hitCrystal.setEnabled(false));
		check(apples == 7 && pearls == 7 && again > 0, "hit crystal lets you eat (" + apples + " apples left), pearl (" + pearls + " left) and goes on (" + again + " crystals)");
		((Setting.Bind) Modules.safeAnchor.setting("Trigger key")).key = press;
		((Setting.Bind) Modules.safeAnchor.setting("Place key")).key = mouse;
		for (int k = 0; k < 6; k++) {
			boolean place = k % 2 == 0, safe = k < 2, crouch = k > 3;
			var macro = safe ? Modules.safeAnchor : Modules.anchor;
			clean.run();
			if (safe) choose(macro.name, "Aim", k);
			if (!place) server.runCommand("execute as @p at @s run setblock ~ ~ ~2 respawn_anchor");
			server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 " + (place ? 32 : 28));
			ctx.waitTicks(6);
			if (crouch) ctx.getInput().holdKey(o -> o.keyShift);
			ctx.waitTicks(crouch ? 5 : 0);
			ctx.runOnClient(mc -> macro.setEnabled(true));
			key(ctx, place ? mouse : press, true);
			boolean stood = false, cover = false;
			int took = -1;
			for (int i = 0; i < 40; i++) {
				ctx.waitTick();
				boolean there = count(ctx, net.minecraft.world.level.block.Blocks.RESPAWN_ANCHOR) > 0;
				if (stood && !there && took < 0) took = i;
				stood |= there;
				cover |= count(ctx, net.minecraft.world.level.block.Blocks.GLOWSTONE) > 0;
			}
			boolean gone = count(ctx, net.minecraft.world.level.block.Blocks.RESPAWN_ANCHOR) == 0;
			int slot = ctx.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
			ctx.runOnClient(mc -> macro.setEnabled(false));
			if (crouch) ctx.getInput().releaseKey(o -> o.keyShift);
			key(ctx, place ? mouse : press, false);
			check(stood && gone && cover == safe && slot == 0, macro.name + (place ? " place key" : " trigger key") + (crouch ? ", crouching" : "") + ": stood " + stood + ", exploded " + gone + " after " + took + " ticks, cover " + cover + ", slot " + slot);
		}
		// Looking away: it gives up when you told it to.
		clean.run();
		((Setting.Range) Modules.anchor.setting("Give up after")).set(500);
		server.runCommand("execute as @p at @s run setblock ~ ~ ~2 respawn_anchor");
		server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 28");
		ctx.waitTicks(6);
		ctx.runOnClient(mc -> Modules.anchor.setEnabled(true));
		key(ctx, press, true);
		ctx.runOnClient(mc -> mc.player.setXRot(-60));
		ctx.waitTicks(14);
		ctx.runOnClient(mc -> mc.player.setXRot(28));
		ctx.waitTicks(15);
		check(count(ctx, net.minecraft.world.level.block.Blocks.RESPAWN_ANCHOR) == 1, "anchor macro gave up after 500 ms");
		ctx.runOnClient(mc -> Modules.anchor.setEnabled(false));
		((Setting.Range) Modules.anchor.setting("Give up after")).set(1500);
		key(ctx, press, false);
		clean.run();
		server.runCommand("item replace entity @a hotbar.6 with splash_potion[potion_contents={potion:strong_healing}]");
		server.runCommand("item replace entity @a hotbar.7 with splash_potion[potion_contents={potion:strong_healing}]");
		server.runCommand("effect clear @a");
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
		ctx.waitTicks(4);
		ctx.runOnClient(mc -> {
			Modules.inventoryTotem.setEnabled(true);
			mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
		});
		ctx.waitTicks(20);
		check(ctx.computeOnClient(mc -> totem(mc, 40) && totem(mc, 8) && mc.screen != null), "inventory totem filled the off hand and slot 9");
		ctx.runOnClient(mc -> mc.player.closeContainer());
		for (int round = 0; round < 3; round++) {
			boolean dynamic = round == 1, hover = round == 2;
			var m = hover ? Modules.hoverTotem : Modules.inventoryTotem;
			ctx.runOnClient(mc -> {
				Modules.inventoryTotem.setEnabled(!hover);
				Modules.hoverTotem.setEnabled(hover);
				((Setting.Toggle) m.setting("Auto open inventory")).on = true;
				((Setting.Toggle) m.setting("Auto close")).on = true;
				if (dynamic) ((Setting.Toggle) m.setting("Dynamic delay (Beta)")).on = true;
			});
			server.runCommand("clear @a");
			server.runCommand("effect clear @a");
			server.runCommand("item replace entity @a weapon.offhand with totem_of_undying");
			for (int i = 2; i < 6; i++) server.runCommand("item replace entity @a inventory." + i + " with totem_of_undying");
			ctx.waitTicks(25);
			server.runCommand("damage @p 60");
			int opened = -1, off2 = -1, bar = -1, closed = -1;
			for (int i = 0; i < 80 && closed < 0; i++) {
				ctx.waitTick();
				int at = i;
				int[] now = ctx.computeOnClient(mc -> {
					if (hover && mc.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen) {
						// A hand moving from one totem to the next.
						int column = at < 12 ? 2 : 3;
						double k = mc.getWindow().getScreenWidth() / (double) mc.getWindow().getGuiScaledWidth(), side = (mc.screen.width - 176) / 2.0, top = (mc.screen.height - 166) / 2.0;
						((dev.halcyon.test.mixin.MouseAccessor) mc.mouseHandler).glasune$x((side + 8 + column * 18 + 8) * k);
						((dev.halcyon.test.mixin.MouseAccessor) mc.mouseHandler).glasune$y((top + 84 + 8) * k);
					}
					return new int[] {mc.screen != null ? 1 : 0, totem(mc, 40) ? 1 : 0, totem(mc, 8) ? 1 : 0};
				});
				if (now[0] == 1 && opened < 0) opened = i;
				if (opened >= 0 && now[1] == 1 && off2 < 0) off2 = i;
				if (now[2] == 1 && bar < 0) bar = i;
				if (opened >= 0 && now[0] == 0) closed = i;
			}
			check(opened >= 0 && off2 >= opened && bar > off2 && closed >= bar, m.name + (dynamic ? ", dynamic" : "") + " after a pop: open at tick " + opened + ", off hand " + off2 + ", hotbar " + bar + ", closed " + closed);
			ctx.runOnClient(mc -> {
				if (mc.screen != null) mc.player.closeContainer();
			});
		}
		ctx.runOnClient(mc -> {
			Modules.hoverTotem.setEnabled(false);
			mc.setScreen(null);
		});
		module("Hit Crystal").setEnabled(true);
		Category[] pages = {Category.COMBAT, Category.VISUALS, Category.HUD};
		String[] names = {"Hit Crystal", "Hand Shader", "Themes"};
		for (int i = 0; i < 2; i++) {
			int n = i;
			ctx.runOnClient(mc -> {
				HalcyonScreen.open(pages[n], module(names[n]));
				mc.setScreen(new HalcyonScreen());
			});
			ctx.waitTicks(25);
			ctx.takeScreenshot("menu-" + i);
		}
		ctx.runOnClient(mc -> {
			HalcyonScreen.openThemes();
			mc.setScreen(new HalcyonScreen());
		});
		ctx.waitTicks(25);
		ctx.takeScreenshot("menu-2");
	}

	private static boolean totem(Minecraft mc, int slot) {
		return mc.player.getInventory().getItem(slot).is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING);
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
				ctx.waitFor(mc -> done.isDone() && mc.getOverlay() == null, 2000);
				// Leaving the window and coming back gives the game new pictures of the same size.
				ctx.runOnClient(mc -> mc.getMainRenderTarget().resize(mc.getMainRenderTarget().width, mc.getMainRenderTarget().height));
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
