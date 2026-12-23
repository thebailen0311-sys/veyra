package dev.halcyon.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.function.BooleanSupplier;

/** A single user-editable value. Each subclass knows how to store itself. */
public abstract class Setting {
	public final String name;
	public final String hint;
	private BooleanSupplier visible = () -> true;

	protected Setting(String name, String hint) {
		this.name = name;
		this.hint = hint;
	}

	public boolean visible() {
		return visible.getAsBoolean();
	}

	void visibleWhen(BooleanSupplier when) {
		this.visible = when;
	}

	public abstract JsonElement save();

	public abstract void load(JsonElement json);

	public static final class Toggle extends Setting {
		public boolean on;

		public Toggle(String name, String hint, boolean on) {
			super(name, hint);
			this.on = on;
		}

		@Override
		public JsonElement save() {
			return new JsonPrimitive(on);
		}

		@Override
		public void load(JsonElement json) {
			on = json.getAsBoolean();
		}
	}

	/** A number. A delay has a second dot: with it on, every use waits a random time between the two. */
	public static final class Range extends Setting {
		public final double min, max, step;
		public final String unit;
		private double value, high;
		/** What one unit was in older configs and presets, in milliseconds; 0 for everything that is no delay. */
		public final int delay;
		public boolean random;
		/** What the mouse holds while it drags the second dot. */
		public final Object upper = new Object();

		Range(String name, String hint, double value, double min, double max, double step, String unit) {
			this(name, hint, value, min, max, step, unit, 0);
		}

		Range(String name, String hint, double value, double min, double max, double step, String unit, int delay) {
			super(name, hint);
			this.delay = delay;
			random = delay > 0;
			this.min = min;
			this.max = max;
			this.step = step;
			this.unit = unit;
			set(value);
			high = Math.min(max, this.value + 50);
		}

		public double get() {
			return value;
		}

		public float f() {
			return (float) value;
		}

		/** For a delay: how many ticks to wait this time. */
		public int i() {
			if (delay == 0) return (int) Math.round(value);
			double ticks = roll() / 50;
			return !spread() ? (int) Math.round(ticks) : (int) (ticks + java.util.concurrent.ThreadLocalRandom.current().nextDouble());
		}

		public double high() {
			return high;
		}

		public boolean spread() {
			return delay > 0 && random && high > value;
		}

		/** One wait in milliseconds. */
		public double roll() {
			return spread() ? java.util.concurrent.ThreadLocalRandom.current().nextDouble(value, high) : value;
		}

		private long token = Long.MIN_VALUE;
		private double rolled;

		/** The same wait for as long as it is asked about the same thing. */
		public double roll(long about) {
			if (about != token) {
				token = about;
				rolled = roll();
			}
			return rolled;
		}

		private double snap(double v) {
			return Math.max(min, Math.min(max, min + Math.round((v - min) / step) * step));
		}

		/** Moves one dot; it cannot pass the other. */
		public void dot(boolean second, double v) {
			if (second) high = Math.max(value, snap(v));
			else value = spreadable() ? Math.min(high, snap(v)) : snap(v);
			if (high < value) high = value;
		}

		private boolean spreadable() {
			return delay > 0 && random;
		}

		public void set(double v) {
			double width = Math.max(0, high - value);
			value = snap(v);
			if (delay > 0) high = Math.min(max, value + width);
		}

		public double fraction() {
			return (value - min) / (max - min);
		}

		public double fraction(boolean second) {
			return ((second ? high : value) - min) / (max - min);
		}

		public String text() {
			if (spread()) return i(value) + "–" + i(high) + unit;
			String s = step >= 1 ? Integer.toString(i()) : String.format(java.util.Locale.ROOT, step >= 0.1 ? "%.1f" : "%.2f", value);
			return unit.isEmpty() ? s : s.equals("1") && unit.equals(" ticks") ? "1 tick" : s + unit;
		}

		private static int i(double v) {
			return (int) Math.round(v);
		}

		@Override
		public JsonElement save() {
			if (delay == 0) return new JsonPrimitive(value);
			var o = new com.google.gson.JsonObject();
			o.addProperty("from", value);
			o.addProperty("to", high);
			o.addProperty("random", random);
			return o;
		}

		@Override
		public void load(JsonElement json) {
			if (delay > 0 && json.isJsonObject()) {
				var o = json.getAsJsonObject();
				value = snap(o.get("from").getAsDouble());
				high = Math.max(value, snap(o.get("to").getAsDouble()));
				random = o.get("random").getAsBoolean();
				return;
			}
			// At first a delay was a plain number, mostly of ticks.
			set(json.getAsDouble() * Math.max(1, delay));
		}
	}

	public static final class Choice extends Setting {
		public final String[] options;
		public int index;

		public Choice(String name, String hint, int index, String... options) {
			super(name, hint);
			this.options = options;
			this.index = index;
		}

		public String get() {
			return options[index];
		}

		public boolean is(String option) {
			return get().equals(option);
		}

		@Override
		public JsonElement save() {
			return new JsonPrimitive(get());
		}

		@Override
		public void load(JsonElement json) {
			for (int i = 0; i < options.length; i++) {
				if (options[i].equals(json.getAsString())) index = i;
			}
		}
	}

	/** A colour, or a gradient between two that can move. */
	public static final class Tint extends Setting {
		public static final String[] NAMES = {"Theme", "White", "Electric", "Original", "Sunset", "Ocean", "Mint", "Ember", "Gold", "Rose", "Ice", "Venom", "Mono", "Blood"};
		public static final int[][] PRESETS = {{0, 0}, {0xFFFFFFFF, 0xFFFFFFFF}, {0xFF2F86FF, 0xFFA8E4FF}, {0xFF8E5BFF, 0xFFF06BFF}, {0xFFFF7A59, 0xFFC04BD8}, {0xFF2F6BFF, 0xFF45E0E8}, {0xFF3FD6A0, 0xFFC5F5B0}, {0xFFE8412F, 0xFFFFB443},
			{0xFFB57A1E, 0xFFFFE19A}, {0xFFE0457B, 0xFFFFB3C7}, {0xFF7FB6FF, 0xFFF1F8FF}, {0xFF6FBF1F, 0xFFE2F25A}, {0xFF6E6E78, 0xFFFFFFFF}, {0xFF6E0C1C, 0xFFF0384B}};
		public int first, second;
		/** Follows the theme until a colour is picked. */
		public boolean theme = true, animate = true;
		public float speed = 1;

		Tint(String name, String hint, int preset) {
			super(name, hint);
			use(preset);
		}

		public void use(int preset) {
			theme = preset == 0;
			first = theme ? 0xFFFFFFFF : PRESETS[preset][0];
			second = theme ? 0xFFFFFFFF : PRESETS[preset][1];
		}

		public int a() {
			return theme ? Theme.primary() : first;
		}

		public int b() {
			return theme ? Theme.secondary() : second;
		}

		/** Colour at a place along the gradient; it travels when animated. */
		public int at(float t) {
			double phase = animate ? t - System.currentTimeMillis() % 600000 / 2600.0 * speed : t;
			return Theme.mix(a(), b(), (float) (0.5 - 0.5 * Math.cos(phase * Math.PI * 2 * (animate ? 1 : 0.5))));
		}

		@Override
		public JsonElement save() {
			com.google.gson.JsonObject o = new com.google.gson.JsonObject();
			o.addProperty("theme", theme);
			o.addProperty("first", first);
			o.addProperty("second", second);
			o.addProperty("animate", animate);
			o.addProperty("speed", speed);
			return o;
		}

		@Override
		public void load(JsonElement json) {
			var o = json.getAsJsonObject();
			theme = o.get("theme").getAsBoolean();
			first = o.get("first").getAsInt();
			second = o.get("second").getAsInt();
			animate = o.get("animate").getAsBoolean();
			speed = o.get("speed").getAsFloat();
		}
	}

	/** A key or mouse button of its own, separate from the one that switches the module. */
	public static final class Bind extends Setting {
		public int key;

		Bind(String name, String hint, int key) {
			super(name, hint);
			this.key = key;
		}

		@Override
		public JsonElement save() {
			return new JsonPrimitive(key);
		}

		@Override
		public void load(JsonElement json) {
			key = json.getAsInt();
		}
	}

	/** A set of block ids. */
	public static final class Blocks extends Setting {
		public final java.util.Set<String> ids = new java.util.TreeSet<>();
		public int version;

		Blocks(String name, String hint, String... start) {
			super(name, hint);
			ids.addAll(java.util.List.of(start));
		}

		public void flip(String id) {
			if (!ids.remove(id)) ids.add(id);
			version++;
		}

		@Override
		public JsonElement save() {
			var a = new com.google.gson.JsonArray();
			ids.forEach(a::add);
			return a;
		}

		@Override
		public void load(JsonElement json) {
			ids.clear();
			json.getAsJsonArray().forEach(e -> ids.add(e.getAsString()));
			version++;
		}
	}

	/** A button. Nothing to store. */
	public static final class Action extends Setting {
		public final java.util.function.Supplier<String> label;
		public final Runnable run;

		Action(String name, String hint, java.util.function.Supplier<String> label, Runnable run) {
			super(name, hint);
			this.label = label;
			this.run = run;
		}

		@Override
		public JsonElement save() {
			return null;
		}

		@Override
		public void load(JsonElement json) {
		}
	}
}
