package dev.halcyon.gui;

import java.util.HashMap;
import java.util.Map;

/** Named values that glide toward their target, independent of frame rate. */
public final class Anim {
	private final Map<String, Float> values = new HashMap<>();
	private long last = System.nanoTime();
	private float dt;
	/** Keeps gliding in Simple Mode. */
	public boolean always;

	/** Call once per frame before using {@link #to}. */
	public void frame() {
		long now = System.nanoTime();
		dt = Math.min(0.1F, (now - last) / 1.0E9F);
		last = now;
	}

	public float dt() {
		return dt;
	}

	/** Starts at the target the first time a key is seen, so nothing slides in from zero by accident. */
	public float to(String key, float target, float speed) {
		return from(key, target, target, speed);
	}

	public float from(String key, float start, float target, float speed) {
		float v = speed > 0 && !always && dev.halcyon.hud.Simple.on() ? target : values.getOrDefault(key, start);
		v += (target - v) * (1 - (float) Math.exp(-speed * dt));
		if (Math.abs(target - v) < 0.001F) v = target;
		values.put(key, v);
		return v;
	}

	/** Remembers a measured value for the next frame; read it back with {@code to(key, 0, 0)}. */
	public void set(String key, float value) {
		values.put(key, value);
	}

	public void forget(String key) {
		values.remove(key);
	}
}
