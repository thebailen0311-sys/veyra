package dev.halcyon.bot;

import dev.halcyon.core.Category;
import dev.halcyon.core.Setting;

/** Switch it on in a singleplayer world and someone shows up to fight you. */
public final class SparModule extends FightModule {
	public final Setting.Choice difficulty = choice("Difficulty", "Changes reactions, aim and tricks, never damage", 1, "Easy", "Medium", "Hard", "Insane");
	public final Setting.Range count = range("Opponents", "", 1, 1, 5, 1, "");
	public final Setting.Toggle ffa = when(toggle("Free for all", "They fight each other too", true), () -> count.i() > 1);
	public final Setting.Toggle kit = toggle("Give me the kit", "Your own items come back when you stop", true);
	public final Setting.Toggle rematch = toggle("Rematch", "Starts the next round by itself", true);

	public SparModule() {
		super("Sparring Bot", "A practice opponent for mace and spear", Category.SPAR);
		addTechniques();
	}

	public Skill skill() {
		return Skill.ALL[difficulty.index];
	}

	/** Called from the server thread when a session is over for any reason. */
	void sessionEnded() {
		mc.execute(() -> setEnabled(false));
	}

	@Override
	protected void onEnable() {
		if (!SparManager.start()) setEnabled(false);
	}

	@Override
	protected void onDisable() {
		SparManager.requestStop();
	}
}
