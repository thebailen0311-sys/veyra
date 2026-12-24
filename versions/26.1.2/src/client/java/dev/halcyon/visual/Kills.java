package dev.halcyon.visual;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Notices that somebody you fight has fallen. Many servers never let a player die: they heal them, move them away and only
 * write that you won. So three things count: health at zero, the game's sign for a death, and the server's message.
 */
public final class Kills {
	private static final Minecraft mc = Minecraft.getInstance();
	private static final long KEEP = 15000, AGAIN = 2500;
	private static final String DEEDS = "(?:killed|eliminated|slain|slew|defeated|murdered|destroyed|finished|smashed|crushed|obliterated|beat|executed)";
	private static final Map<Integer, Foe> FOES = new HashMap<>();

	private static final class Foe {
		LivingEntity body;
		String name;
		/** Where they last stood before any jump to another place. */
		Vec3 spot;
		long seen, fell;
	}

	private Kills() {
	}

	/** You hit or aim at them. */
	static void fight(LivingEntity e) {
		Foe f = FOES.computeIfAbsent(e.getId(), id -> new Foe());
		if (f.body != e) {
			f.body = e;
			f.name = e.getName().getString();
			f.spot = e.position();
			f.fell = 0;
		}
		f.seen = System.currentTimeMillis();
	}

	static void tick() {
		long now = System.currentTimeMillis();
		FOES.values().removeIf(f -> now - f.seen > KEEP);
		for (Foe f : FOES.values()) {
			if (f.body.isRemoved()) continue;
			// Moved away by the server: the place of the fight stays for as long as a message may take.
			if (f.body.position().distanceToSqr(f.spot) < 36 || now - f.seen > 3000) f.spot = f.body.position();
		}
	}

	static void clear() {
		FOES.clear();
	}

	/** Their health is gone. */
	static void empty(LivingEntity e) {
		Foe f = FOES.get(e.getId());
		if (f != null) fall(f);
	}

	/** The game's own sign; it comes even when the body is taken away in the same moment. */
	public static void sign(Entity e, int event) {
		if (event == 3 && e != null && FOES.containsKey(e.getId())) fall(FOES.get(e.getId()));
	}

	/** A message of the server. */
	public static void hear(String text) {
		if (mc.player == null || FOES.isEmpty()) return;
		String me = mc.player.getScoreboardName();
		for (Foe f : FOES.values()) {
			if (!won(text, me, f.name)) continue;
			fall(f);
			return;
		}
	}

	/** Whether it says that you got them, and not the other way round. */
	public static boolean won(String text, String me, String foe) {
		if (foe.isEmpty() || text.length() > 400) return false;
		String i = "(?<!\\w)(?:you|" + Pattern.quote(me) + ")(?!\\w)", they = "(?<!\\w)" + Pattern.quote(foe) + "(?!\\w)", flat = text.replaceAll("§.", "");
		int how = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
		return Pattern.compile(i + "\\W+(?:\\w+\\W+)?" + DEEDS + "\\W+" + they, how).matcher(flat).find()
			|| Pattern.compile(they + "\\W+(?:[\\w']+\\W+){1,8}?(?:by|escape|fighting)\\W+" + i, how).matcher(flat).find();
	}

	private static void fall(Foe f) {
		long now = System.currentTimeMillis();
		// The signs come together; one of them is enough.
		if (now - f.fell < AGAIN) return;
		f.fell = now;
		VisualModules.fell(f.spot, f.body.getId());
	}
}
