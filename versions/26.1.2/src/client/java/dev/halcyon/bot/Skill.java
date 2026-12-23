package dev.halcyon.bot;

/**
 * What separates a beginner from a monster. No level gets extra reach, damage or hidden information:
 * they only see later, aim worse and know fewer tricks.
 *
 * @param reaction  ticks between something happening and the bot knowing about it
 * @param turn      most degrees it can turn in one tick
 * @param error     typical aim error in degrees
 * @param technique chance that it goes for a technique when one is on
 * @param totems    spare totems it carries
 */
public record Skill(String name, String bot, int reaction, float turn, float error, float technique, int totems) {
	public static final Skill[] ALL = {
		new Skill("Easy", "Wren", 8, 17, 4.2F, 0.25F, 0),
		new Skill("Medium", "Kestrel", 5, 30, 2.0F, 0.7F, 1),
		new Skill("Hard", "Merlin", 3, 48, 0.9F, 0.8F, 3),
		new Skill("Insane", "Peregrine", 1, 80, 0.3F, 1.0F, 6),
		new Skill("Unbeatable", "Apex", 0, 140, 0.04F, 1.0F, 8)
	};
}
