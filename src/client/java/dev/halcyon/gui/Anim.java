package dev.halcyon.gui;

import java.util.HashMap;
import java.util.Map;

/** Named values that glide toward their target, independent of frame rate. */
public final class Anim {
	private final Map<String, float[]> values = new HashMap<>();
	private long last = System.nanoTime();
	private float dt;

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
		float[] at = values.get(key);
		if (at == null) values.put(key, at = new float[] {start});
		float v = at[0];
		// Most things stand still most of the time.
		if (v == target) return v;
		v += (target - v) * (1 - (float) Math.exp(-speed * dt));
		return at[0] = Math.abs(target - v) < 0.001F ? target : v;
	}

	/** Where it is now, or 0 when it never moved. */
	public float now(String key) {
		float[] at = values.get(key);
		return at == null ? 0 : at[0];
	}

	/** Remembers a measured value for the next frame; read it back with {@code to(key, 0, 0)}. */
	public void set(String key, float value) {
		values.put(key, new float[] {value});
	}

	public void forget(String key) {
		values.remove(key);
	}
}
