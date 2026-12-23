package dev.halcyon.visual;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;

/** Water, grass and leaves in colours of your own. */
public final class Tones extends Module {
	private static Tones self;
	private final Setting.Toggle water = toggle("Water", "", true);
	final Setting.Tint waterTint = when(tint("Water colour", "", 5), () -> water.on);
	private final Setting.Toggle grass = toggle("Grass", "", true);
	final Setting.Tint grassTint = when(tint("Grass colour", "", 6), () -> grass.on);
	private final Setting.Toggle leaves = toggle("Leaves", "", true);
	final Setting.Tint leafTint = when(tint("Leaf colour", "", 9), () -> leaves.on);
	private final Setting.Range strength = range("Strength", "", 85, 10, 100, 5, "%");
	private volatile int[] now = {-1, -1, -1};
	private float much;
	private int wait;

	private Tones() {
		super("World Colours", "Water, grass and leaves in your colours", Category.AMBIENCE, false);
	}

	static void register() {
		self = Modules.add(new Tones());
	}

	private static int blend(int color, int which) {
		int[] n = self == null ? null : self.now;
		return n == null || n[which] == -1 ? color : color & 0xFF000000 | Theme.mix(color, n[which], self.much) & 0xFFFFFF;
	}

	public static int water(int c) {
		return blend(c, 0);
	}

	public static int grass(int c) {
		return blend(c, 1);
	}

	public static int leaves(int c) {
		return blend(c, 2);
	}

	/** The colours are baked into the chunks, so those are built again once a change has settled. */
	public static void tick() {
		if (self == null || self.wait-- > 0) return;
		self.wait = 10;
		boolean on = self.enabled();
		int[] want = {on && self.water.on ? self.waterTint.a() & 0xFFFFFF : -1, on && self.grass.on ? self.grassTint.a() & 0xFFFFFF : -1, on && self.leaves.on ? self.leafTint.a() & 0xFFFFFF : -1};
		float share = self.strength.f() / 100;
		if (java.util.Arrays.equals(want, self.now) && (share == self.much || !on)) return;
		self.now = want;
		self.much = share;
		mc.levelExtractor.allChanged();
	}

	void use(int water, int grass, int leaves) {
		Setting.Tint[] t = {waterTint, grassTint, leafTint};
		int[] c = {water, grass, leaves};
		for (int i = 0; i < 3; i++) {
			t[i].theme = t[i].animate = false;
			t[i].first = t[i].second = c[i];
		}
		setEnabled(true);
	}

	static Tones get() {
		return self;
	}
}
