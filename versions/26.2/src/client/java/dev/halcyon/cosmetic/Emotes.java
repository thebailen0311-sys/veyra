package dev.halcyon.cosmetic;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.gui.EmoteScreen;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

/** Dances and gestures. They only move the model on your screen; nothing about them reaches the server. */
public final class Emotes {
	private static final Minecraft mc = Minecraft.getInstance();
	private static final Map<Integer, Playing> NOW = new HashMap<>();
	/** The sound each emote had last. */
	private static final Map<Emote, Integer> LAST = new HashMap<>();
	private static Wheel wheel;
	private static CameraType before;

	/** How far apart the numbers of two sounds of one emote are, for other Glasune players; and how many there can be. */
	public static final int TAKE = 16, TAKES = 4;

	/** @param take which of its sounds, when there are several */
	public record Playing(Emote emote, int take, long since) {
		/** Seconds since it began. */
		float age() {
			return (System.nanoTime() - since) / 1.0E9F;
		}
	}

	public enum Emote {
		TAKE_THE_L("Take the L"), GRIDDY("Get Griddy"), TWERK("Twerk"), SCUBA("Scuba"), FLOSS("Floss"), DAB("Dab"), WAVE("Wave"), SIT("Sit"), SIX_SEVEN("6 7"), BAD_DOG("Bad Dog"), TOILET("Toilet"), GG_EZ("GG EZ");

		public final String title;
		private Dance dance;

		Emote(String title) {
			this.title = title;
		}

		Dance dance() {
			if (dance == null) dance = Dance.load(file());
			return dance;
		}

		String file() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** The key that opens the wheel. */
	static final class Wheel extends Module {
		final Setting.Bind open = bind("Wheel key", "Hold it, point at an emote, let go");
		final Setting.Toggle turn = toggle("Show yourself", "Third person while an emote plays", true);
		final Setting.Range music = range("Music", "0 is silent", 60, 0, 100, 5, "%");
		final Setting.Range others = when(range("Music of others", "", 40, 0, 100, 5, "%"), () -> music.get() > 0);

		final Setting.Toggle mess = toggle("Toilet mess", "The splatter of the Toilet emote, on the ground and on players. Only drawn, no block changes", true);

		Wheel() {
			super("Emotes", "Hold a key for the wheel, let go on an emote to play it", Category.COSMETICS, true);
			open.key = 66;
			action("Clean up", "Takes every splatter off your screen", () -> "Clean", Splatter::clean);
			action("Your own music", "Put take_the_l, griddy, twerk, scuba, floss, dab, wave, sit, six_seven, bad_dog, toilet or gg_ez here as .ogg or .wav; with twerk_2 to twerk_4 beside it one is drawn each time", () -> "Folder", () -> {
				try {
					java.nio.file.Files.createDirectories(EmoteMusic.folder());
					net.minecraft.util.Util.getPlatform().openPath(EmoteMusic.folder());
				} catch (java.io.IOException e) {
					dev.halcyon.Halcyon.LOG.warn("No folder for emote music", e);
				}
			});
		}

		@Override
		public void pressed(int key) {
			if (key == open.key && mc.gui.screen() == null) mc.gui.setScreen(new EmoteScreen(key));
		}
	}

	private Emotes() {
	}

	static void register() {
		wheel = Modules.add(new Wheel());
	}

	static boolean messy() {
		return wheel != null && wheel.mess.on;
	}

	public static boolean playing(int id) {
		return NOW.containsKey(id);
	}

	static Playing of(int id) {
		return NOW.get(id);
	}

	/** Seconds since your own began, -1 for none. */
	public static float age() {
		Playing p = mc.player == null ? null : NOW.get(mc.player.getId());
		return p == null ? -1 : p.age();
	}

	/** Number of the emote you are playing and how long, for other Glasune players; -1 for none. */
	public static int own() {
		Playing p = mc.player == null ? null : NOW.get(mc.player.getId());
		return p == null ? -1 : p.emote.ordinal();
	}

	/** The same with the sound that was drawn: emote + TAKE * sound. */
	public static int told() {
		Playing p = mc.player == null ? null : NOW.get(mc.player.getId());
		return p == null ? -1 : p.emote.ordinal() + TAKE * p.take;
	}

	/** 0 to 1, for the one who dances. */
	static float volume(int dancer) {
		if (wheel == null) return 0;
		float v = wheel.music.f() / 100;
		return mc.player != null && dancer == mc.player.getId() || v == 0 ? v : wheel.others.f() / 100;
	}

	/** One of your own sounds for an emote, or null. */
	public static java.nio.file.Path file(Emote e, int take) {
		return EmoteMusic.own(e, take);
	}

	public static int heard() {
		return EmoteMusic.heard();
	}

	private static void begin(int dancer, Emote e, int take) {
		Playing p = new Playing(e, take, System.nanoTime());
		NOW.put(dancer, p);
		EmoteMusic.start(dancer, p);
	}

	public static void play(Emote e) {
		if (mc.player == null) return;
		if ((e == Emote.TWERK || e == Emote.BAD_DOG) && Person.on()) {
			dev.halcyon.hud.Toasts.fail(e.title, "not with your own model");
			return;
		}
		// With twerk.ogg, twerk_2.ogg and so on it is a different one each time, never the same twice in a row.
		var takes = java.util.stream.IntStream.range(0, TAKES).filter(i -> file(e, i) != null).toArray();
		if (takes.length > 1) takes = java.util.Arrays.stream(takes).filter(i -> i != LAST.getOrDefault(e, -1)).toArray();
		int take = takes.length == 0 ? 0 : takes[java.util.concurrent.ThreadLocalRandom.current().nextInt(takes.length)];
		LAST.put(e, take);
		begin(mc.player.getId(), e, take);
		if (wheel.turn.on && before == null) {
			before = mc.options.getCameraType();
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
		}
	}

	/** Somebody else, as their client told us. */
	public static void show(int entity, int emote) {
		int e = emote % TAKE, take = emote / TAKE;
		if (emote < 0 || e >= Emote.values().length || take >= TAKES) {
			NOW.remove(entity);
			return;
		}
		Playing p = NOW.get(entity);
		if (p == null || p.emote.ordinal() != e || p.take != take) begin(entity, Emote.values()[e], take);
	}

	public static void stop() {
		if (mc.player != null) NOW.remove(mc.player.getId());
		if (before != null) mc.options.setCameraType(before);
		before = null;
	}

	private static Playing burst;

	/** The toilet plays only once, and its end reaches everybody. */
	private static void toilet() {
		for (var e : NOW.entrySet()) {
			if (e.getValue().emote != Emote.TOILET || e.getValue().age() < Toilet.BURST || e.getValue().age() > Toilet.BURST + 1) continue;
			if (mc.level.getEntity(e.getKey()) instanceof net.minecraft.world.entity.player.Player p && SOAKED.put(e.getKey(), e.getValue()) != e.getValue()) Splatter.soak(p, p.getId() * 31);
		}
		Playing p = NOW.get(mc.player.getId());
		if (p == null || p.emote != Emote.TOILET) return;
		if (p.age() >= Toilet.BURST && p != burst) {
			burst = p;
			dev.halcyon.misc.Social.mess(Splatter.world(), mc.player.getX(), mc.player.getY(), mc.player.getZ(), java.util.concurrent.ThreadLocalRandom.current().nextInt());
		}
		if (p.age() >= Toilet.END - 0.05F) stop();
	}

	private static final Map<Integer, Playing> SOAKED = new HashMap<>();

	public static void tick() {
		Motion.tidy();
		Splatter.tick();
		toilet();
		NOW.keySet().removeIf(id -> mc.level.getEntity(id) == null);
		if (own() < 0) {
			if (before != null) stop();
			return;
		}
		if ((own() == Emote.TWERK.ordinal() || own() == Emote.BAD_DOG.ordinal()) && Person.on()) stop();
		// Moving, jumping, hitting or being hit ends it.
		var o = mc.options;
		boolean busy = mc.gui.screen() == null && (o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown() || o.keyJump.isDown() || o.keyAttack.isDown() || o.keyUse.isDown());
		if (busy || mc.player.hurtTime > 0 || mc.player.isDeadOrDying()) stop();
	}
}
