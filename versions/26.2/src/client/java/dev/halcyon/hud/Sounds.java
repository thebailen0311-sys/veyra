package dev.halcyon.hud;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** The interface's own sounds. Quiet by design, and never two of the same within a few milliseconds. */
public final class Sounds {
	private static final Map<String, Long> LAST = new HashMap<>();

	private Sounds() {
	}

	public static void play(String name) {
		play(name, 1);
	}

	public static void play(String name, float pitch) {
		float volume = Toasts.volume();
		if (volume <= 0.01F) return;
		long now = System.currentTimeMillis();
		if (now - LAST.getOrDefault(name, 0L) < 35) return;
		LAST.put(name, now);
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("halcyon", name)), pitch, volume));
	}
}
