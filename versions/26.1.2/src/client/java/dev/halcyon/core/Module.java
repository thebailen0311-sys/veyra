package dev.halcyon.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;

public abstract class Module {
	protected static final Minecraft mc = Minecraft.getInstance();

	public final String name;
	public final String description;
	public final Category category;
	public final List<Setting> settings = new ArrayList<>();
	private boolean enabled;
	/** GLFW key code, {@link Modules#MOUSE} plus a mouse button, or -1 when unbound. */
	public int key = -1;

	protected Module(String name, String description, Category category, boolean enabled) {
		this.name = name;
		this.description = description;
		this.category = category;
		this.enabled = enabled;
	}

	public final boolean enabled() {
		return enabled;
	}

	public final void setEnabled(boolean on) {
		if (enabled == on || on && Edition.leavesOut(this) || on && Legit.on() && !calm()) return;
		enabled = on;
		if (on) onEnable();
		else onDisable();
		if (announces() && enabled == on) dev.halcyon.hud.Toasts.toggled(this, on);
	}

	/** Used while loading the config: changes the state without the callbacks. */
	final void restore(boolean on) {
		enabled = on;
	}

	final void switchQuietly(boolean on) {
		if (enabled == on) return;
		enabled = on;
		if (on) onEnable();
		else onDisable();
	}

	private boolean calm = true;

	/** Marks a module as too much for Legit mode. */
	protected final void bold() {
		calm = false;
	}

	/** Whether it stays available in Legit mode. */
	public final boolean calm() {
		return calm;
	}

	/** Whether the on/off state is kept between game starts. */
	public boolean remembered() {
		return true;
	}

	public final void toggle() {
		setEnabled(!enabled);
	}

	protected void onEnable() {
	}

	protected void onDisable() {
	}

	/** Short status text shown next to the name in the module list. */
	public String status() {
		return "";
	}

	protected Setting.Toggle toggle(String name, String hint, boolean on) {
		return add(new Setting.Toggle(name, hint, on));
	}

	protected Setting.Range range(String name, String hint, double value, double min, double max, double step, String unit) {
		return add(new Setting.Range(name, hint, value, min, max, step, unit));
	}

	/** A wait in milliseconds with two dots; every use picks a time between them. */
	protected Setting.Range delay(String name, String hint, double value, double min, double max) {
		return add(new Setting.Range(name, hint, value, min, max, 10, " ms", 50));
	}

	/** A reaction time; it was in milliseconds from the start. */
	protected Setting.Range reaction(String hint) {
		return add(new Setting.Range("Reaction", hint, 0, 0, 300, 10, " ms", 1));
	}

	protected Setting.Choice choice(String name, String hint, int index, String... options) {
		return add(new Setting.Choice(name, hint, index, options));
	}

	protected Setting.Tint tint(String name, String hint, int preset) {
		return add(new Setting.Tint(name, hint, preset));
	}

	protected Setting.Bind bind(String name, String hint) {
		return bind(name, hint, -1);
	}

	protected Setting.Bind bind(String name, String hint, int key) {
		return add(new Setting.Bind(name, hint, key));
	}

	/** A key went down while the module is on. */
	public void pressed(int key) {
	}

	protected Setting.Blocks blocks(String name, String hint, String... start) {
		return add(new Setting.Blocks(name, hint, start));
	}

	/** Whether switching it shows a notification; one-shot macros report their result instead. */
	protected boolean announces() {
		return true;
	}

	protected Setting.Action action(String name, String hint, Supplier<String> label, Runnable run) {
		return add(new Setting.Action(name, hint, label, run));
	}

	protected static <T extends Setting> T when(T setting, BooleanSupplier visible) {
		setting.visibleWhen(visible);
		return setting;
	}

	private <T extends Setting> T add(T setting) {
		settings.add(setting);
		return setting;
	}

	/** Its own switch for what {@link #plan} shows, or null when it has nothing to show. */
	public Setting.Toggle shown;

	public final void showable() {
		shown = toggle("Show in the world", "Draws its target, aim and steps into the world. Colours and parts are in Module Renders", false);
		// Right at the top, where you find it.
		settings.remove(shown);
		settings.add(0, shown);
	}

	/** Fills in what this module is doing right now. */
	public void plan(dev.halcyon.visual.Guide.Plan p) {
	}

	private Setting.Choice preset;
	private double[][] presetValues;
	private Setting.Range[] presetTargets;

	/** Adds a preset picker at the top. Each row fills the given sliders; moving one by hand makes it Custom. */
	protected final void presets(int start, String[] names, double[][] values, Setting.Range... targets) {
		String[] options = java.util.Arrays.copyOf(names, names.length + 1);
		options[names.length] = "Custom";
		preset = new Setting.Choice("Preset", "", start, options);
		presetValues = values;
		presetTargets = targets;
		settings.addFirst(preset);
		changed(preset);
	}

	/** The menu reports every edit here. */
	public final void changed(Setting setting) {
		if (preset == null) return;
		if (setting == preset) {
			if (preset.index < presetValues.length) {
				for (int i = 0; i < presetTargets.length; i++) presetTargets[i].set(presetValues[preset.index][i] * Math.max(1, presetTargets[i].delay));
			}
			return;
		}
		preset.index = presetValues.length;
		for (int p = 0; p < presetValues.length; p++) {
			boolean same = true;
			for (int i = 0; i < presetTargets.length; i++) same &= Math.abs(presetTargets[i].get() - presetValues[p][i] * Math.max(1, presetTargets[i].delay)) < 1.0E-6;
			if (same) preset.index = p;
		}
	}

	public Setting setting(String name) {
		for (Setting s : settings) if (s.name.equals(name)) return s;
		throw new IllegalArgumentException(this.name + " has no setting " + name);
	}
}
