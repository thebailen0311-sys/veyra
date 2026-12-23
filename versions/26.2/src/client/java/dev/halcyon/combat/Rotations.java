package dev.halcyon.combat;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;

/** One place for how every aiming module turns. Off: each module uses its own speed and smoothing. */
public final class Rotations extends Module {
	private final Setting.Choice mode = choice("Rotation mode", "Per module follows each module's own Silent aim switch. Client always turns your camera, Silent never does", 0, "Per module", "Client", "Silent");
	final Setting.Choice smooth = choice("Smooth mode", "Linear is even, Smooth starts and stops softly, Eased is quick then gentle", 1, "Linear", "Smooth", "Eased");
	private final Setting.Toggle one = toggle("One speed for all", "Off: every module turns with its own speed and smoothing", true);
	private final Setting.Range speed = when(range("Speed", "", 14, 1, 20, 0.5, ""), () -> one.on);
	private final Setting.Range soft = when(range("Smoothing", "", 1.5, 1, 10, 0.5, ""), () -> one.on && !smooth.is("Linear"));
	private final Setting.Range threshold = range("Reset threshold", "How close to your camera a turn has to be to let go", 1, 0.5, 10, 0.5, "°");
	private final Setting.Range after = range("Reset after", "Holds the last direction this long before turning back", 2, 0, 20, 1, " ticks");
	private final Setting.Toggle inventory = toggle("Stop in inventory", "Turns back while a screen is open", true);

	private final Setting.Toggle show = toggle("Show silent aim", "A small dot where the server sees you look; in third person your model turns there too", true);

	public Rotations() {
		super("Rotations", "How every aiming module turns", Category.COMBAT, true);
		bold();
	}

	@Override
	public void plan(dev.halcyon.visual.Guide.Plan p) {
		if (mc.player != null && Look.silentNow()) p.aim(Look.pick().getLocation());
	}

	/** What the module asked for, unless one way is set for all of them. */
	boolean silent(boolean asked) {
		return mode.is("Silent") || asked && !mode.is("Client");
	}

	public boolean shows() {
		return show.on;
	}

	/** Whether the modules' own speed and smoothing count. */
	static boolean own() {
		Rotations all = dev.halcyon.core.Modules.rotations;
		return all == null || !all.enabled() || !all.one.on;
	}

	double speed() {
		return speed.get();
	}

	double soft() {
		return soft.get();
	}

	double threshold() {
		return enabled() ? threshold.get() : 0.6;
	}

	int after() {
		return enabled() ? after.i() : 0;
	}

	boolean paused() {
		return enabled() && inventory.on && mc.gui.screen() != null;
	}
}
