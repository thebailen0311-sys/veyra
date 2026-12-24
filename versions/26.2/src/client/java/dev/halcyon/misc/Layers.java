package dev.halcyon.misc;

/**
 * A word between Glasune players without anything in between: the byte that says which layers of your skin are shown has
 * one bit the game does not use, and every server passes it on. That bit says Glasune. While you dance, sleeves and
 * trouser legs that differ from each other, and the cape, say which of the first eight emotes it is.
 */
public final class Layers {
	private static final int CAPE = 1, LEFT_ARM = 4, RIGHT_ARM = 8, LEFT_LEG = 16, RIGHT_LEG = 32, GLASUNE = 128;

	private Layers() {
	}

	public static int write(int real, int emote) {
		int b = real & 127;
		if (emote >= 0 && emote < 8) {
			b &= ~(CAPE | LEFT_ARM | RIGHT_ARM | LEFT_LEG | RIGHT_LEG);
			b |= (emote & 1) != 0 ? LEFT_ARM : RIGHT_ARM;
			b |= (emote & 2) != 0 ? LEFT_LEG : RIGHT_LEG;
			if ((emote & 4) != 0) b |= CAPE;
		} else if (emote(b | GLASUNE) >= 0) b |= LEFT_ARM | RIGHT_ARM;
		return b | GLASUNE;
	}

	public static boolean glasune(int b) {
		return (b & GLASUNE) != 0;
	}

	/** -1 for none. */
	public static int emote(int b) {
		boolean la = (b & LEFT_ARM) != 0, ra = (b & RIGHT_ARM) != 0, ll = (b & LEFT_LEG) != 0, rl = (b & RIGHT_LEG) != 0;
		return !glasune(b) || la == ra || ll == rl ? -1 : (la ? 1 : 0) | (ll ? 2 : 0) | ((b & CAPE) != 0 ? 4 : 0);
	}
}
