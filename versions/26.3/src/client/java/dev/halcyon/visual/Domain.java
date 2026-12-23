package dev.halcyon.visual;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.render.Post;
import dev.halcyon.render.World3D;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** A sphere that opens around you; everything inside it is another world. Only on your screen. */
public final class Domain extends Module {
	private static Domain self;
	private final Setting.Choice world = choice("World inside", "", 6, WorldLook.NAMES);
	private final Setting.Tint tint = tint("Shell colour", "", 2);
	private final Setting.Range radius = range("Radius", "", 16, 5, 48, 1, " m");
	private final Setting.Range wall = range("Wall", "How much the shell hides what is outside", 70, 0, 100, 5, "%");
	private final Setting.Range stay = range("Lasts", "0 stays until you switch it off", 0, 0, 60, 1, " s");
	private final Setting.Choice opens = choice("Opens on", "Besides its key", 0, "Key only", "Mace smash", "Kill");
	private Vec3 at;
	private long opened, closed;

	private Domain() {
		super("Domain", "Bind a key: a dome opens around you with another world inside", Category.VISUALS, false);
		bold();
		self = this;
	}

	static void register() {
		Modules.add(new Domain());
	}

	@Override
	public boolean remembered() {
		return false;
	}

	@Override
	protected void onEnable() {
		if (mc.player != null) open(mc.player.position());
	}

	@Override
	protected void onDisable() {
		closed = System.nanoTime();
	}

	private void open(Vec3 here) {
		at = here;
		opened = System.nanoTime();
		closed = 0;
		Impact.ring(here.add(0, 1, 0), 1.2);
	}

	/** A smash or a kill happened here. */
	static void event(boolean kill, Vec3 here) {
		Domain d = self;
		if (d == null || d.enabled() || d.opens.index != (kill ? 2 : 1)) return;
		d.setEnabled(true);
		d.at = here;
	}

	private double size() {
		if (at == null) return 0;
		double in = Mth.clamp((System.nanoTime() - opened) / 0.85E9, 0, 1), r = 1 - Math.pow(1 - in, 4);
		if (closed > 0) r *= 1 - Math.pow(Mth.clamp((System.nanoTime() - closed) / 0.55E9, 0, 1), 2);
		return r * radius.get();
	}

	static void apply() {
		Domain d = self;
		if (d == null || d.at == null) return;
		if (d.enabled() && d.stay.get() > 0 && System.nanoTime() - d.opened > d.stay.get() * 1.0E9) d.setEnabled(false);
		double r = d.size();
		if (r <= 0.05 || mc.player == null || mc.player.position().distanceTo(d.at) > 200) {
			if (!d.enabled()) d.at = null;
			return;
		}
		int i = d.world.index;
		Post.world(2, i, WorldLook.divide(), WorldLook.PALETTE[i][0], WorldLook.PALETTE[i][1], 0.95F, 2, 1, 1, World3D.eyeX(), World3D.eyeY(), World3D.eyeZ(),
			new float[] {(float) r, 0, d.wall.f() / 100, 1, (float) (d.at.x - World3D.eyeX()), (float) (d.at.y - World3D.eyeY()), (float) (d.at.z - World3D.eyeZ()), 0}, d.tint.a(), d.tint.b());
	}

	static void render() {
		Domain d = self;
		if (d == null || d.at == null) return;
		double r = d.size(), k = r / d.radius.get(), t = System.nanoTime() / 1.0E9 % 3600;
		if (r <= 0.05) return;
		Vec3 c = d.at;
		World3D.sigil(c.x, c.y + 0.05, c.z, Math.min(r, 5), t * 0.25, Theme.alpha(d.tint.a(), (float) (0.75 * k)));
		World3D.sigil(c.x, c.y + 0.04, c.z, r * 0.97, -t * 0.08, Theme.alpha(d.tint.b(), (float) (0.45 * k)));
		World3D.light(c.x, c.y + 2, c.z, 12, d.tint.a(), 1.2 * k);
	}
}
