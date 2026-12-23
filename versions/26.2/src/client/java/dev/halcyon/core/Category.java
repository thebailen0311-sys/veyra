package dev.halcyon.core;

public enum Category {
	COMBAT("Combat", "Hit timing and aim"),
	VISUALS("Visuals", "Effects in the world"),
	AMBIENCE("Ambience", "Sky, fog, time and air"),
	COSMETICS("Cosmetics", "Wings, headwear and walks"),
	HUD("Interface", "What sits on your screen"),
	SPEED("Speed", "More frames, less waste"),
	SPAR("Sparring", "Practice bots");

	public final String title;
	public final String blurb;

	/** Those that hold anything in this edition. */
	public static Category[] filled() {
		return java.util.Arrays.stream(values()).filter(c -> !Modules.in(c).isEmpty()).toArray(Category[]::new);
	}

	Category(String title, String blurb) {
		this.title = title;
		this.blurb = blurb;
	}
}
