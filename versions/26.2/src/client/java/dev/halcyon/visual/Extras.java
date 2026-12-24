package dev.halcyon.visual;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.HudElement;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Projection;
import dev.halcyon.render.Svg;
import dev.halcyon.render.Type;
import dev.halcyon.render.World3D;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Things you could see anyway, drawn better: hitboxes, name tags and your combo. Nothing here goes through walls. */
public final class Extras {
	private static final Minecraft mc = Minecraft.getInstance();
	private static Hitboxes boxes;
	private static NameTags tags;

	private Extras() {
	}

	public static void register() {
		boxes = Modules.add(new Hitboxes());
		tags = Modules.add(new NameTags());
	}

	private static AABB box(Entity e, float partial) {
		return e.getBoundingBox().move(Mth.lerp(partial, e.xo, e.getX()) - e.getX(), Mth.lerp(partial, e.yo, e.getY()) - e.getY(), Mth.lerp(partial, e.zo, e.getZ()) - e.getZ());
	}

	public static void render(float partial) {
		if (boxes.enabled()) boxes.render(partial);
	}

	public static void overlay(Draw d, float partial) {
		if (tags.enabled()) tags.render(d, partial);
	}

	/** Whether our own tag, or none at all, stands in for the game's. */
	public static boolean hidesTag(int id) {
		return tags != null && tags.enabled() && tags.owned.contains(id);
	}

	// ---- hitboxes ----

	static final class Hitboxes extends Module {
		private final Setting.Choice style = choice("Style", "", 1, "Lit faces", "Lines");
		private final Setting.Tint tint = tint("Colour", "", 1);
		private final Setting.Toggle near = toggle("Show reach", "Another colour once your hit would land", true);
		private final Setting.Tint reach = when(tint("In reach", "", 6), () -> near.on);
		private final Setting.Toggle hits = toggle("Show hits", "Another colour while they flash red", true);
		private final Setting.Tint pain = when(tint("Just hit", "", 13), () -> hits.on);
		private final Setting.Range opacity = range("Opacity", "", 80, 10, 100, 5, "%");
		private final Setting.Range range = range("Range", "", 24, 4, 64, 2, " m");
		private final Setting.Toggle players = toggle("Players", "", true);
		private final Setting.Toggle mobs = toggle("Mobs", "", false);

		Hitboxes() {
			super("Hitboxes", "The real box a hit has to touch, hidden by walls", Category.VISUALS, false);
		}

		void render(float partial) {
			Vec3 eye = mc.player.getEyePosition(partial);
			double can = mc.player.entityInteractionRange();
			for (Entity e : mc.level.entitiesForRendering()) {
				if (!(e instanceof LivingEntity living) || e == mc.player || !e.isAlive() || e.isInvisible() || e.isSpectator()) continue;
				if (e instanceof Player ? !players.on : !mobs.on) continue;
				if (mc.player.distanceToSqr(e) > range.get() * range.get()) continue;
				AABB b = box(e, partial);
				Setting.Tint t = hits.on && living.hurtTime > 0 ? pain : near.on && b.distanceToSqr(eye) <= can * can ? reach : tint;
				float a = opacity.f() / 100;
				World3D.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, Theme.alpha(t.at(0), a), Theme.alpha(t.at(0.5F), a), style.index == 0 ? 0 : 2, false, 63);
			}
		}
	}

	// ---- name tags ----

	static final class NameTags extends Module {
		private final Setting.Range size = range("Size", "", 1, 0.7, 1.6, 0.05, "×");
		private final Setting.Toggle health = toggle("Health", "", true);
		private final Setting.Toggle distance = toggle("Distance", "", false);
		private final Setting.Toggle ping = toggle("Ping", "", false);
		private final Setting.Toggle own = toggle("Your own", "With the Glasune mark, in third person", true);
		private final Setting.Range range = range("Range", "", 48, 8, 64, 4, " m");
		/** Players whose vanilla tag is replaced, and those you can see. */
		private final Set<Integer> owned = new HashSet<>(), clear = new HashSet<>();
		private int checked = -1;

		NameTags() {
			super("Name Tags", "Clean tags with health, and the Glasune mark for others who use it", Category.VISUALS, false);
		}

		@Override
		protected void onDisable() {
			owned.clear();
		}

		private void look() {
			if (checked == mc.player.tickCount) return;
			checked = mc.player.tickCount;
			owned.clear();
			clear.clear();
			for (Player p : mc.level.players()) {
				if (p == mc.player || p.isSpectator()) continue;
				owned.add(p.getId());
				double far = p.isDiscrete() ? Math.min(32, range.get()) : range.get();
				if (p.isAlive() && !p.isInvisible() && mc.player.distanceToSqr(p) < far * far && mc.player.hasLineOfSight(p)) clear.add(p.getId());
			}
		}

		void render(Draw d, float partial) {
			if (mc.gui.hud.isHidden()) return;
			look();
			boolean outside = !mc.options.getCameraType().isFirstPerson();
			for (Player p : mc.level.players()) {
				boolean self = p == mc.player;
				if (self ? !own.on || !outside || p.isInvisible() : !clear.contains(p.getId()) || Esp.flat.hidesTag(p.getId())) continue;
				Vec3 at = new Vec3(Mth.lerp(partial, p.xo, p.getX()), Mth.lerp(partial, p.yo, p.getY()) + p.getBbHeight() + 0.42, Mth.lerp(partial, p.zo, p.getZ()));
				float[] s = Projection.toScreen(at);
				if (s != null) tag(d, p, s[0] / d.scale, s[1] / d.scale, s[2], self || dev.halcyon.misc.Social.uses(p.getUUID()));
			}
		}

		private void tag(Draw d, Player p, float x, float y, float far, boolean self) {
			// Shrinks a little with distance, never below what can be read.
			float k = size.f() * Mth.clamp(1.15F - far / 70, 0.72F, 1), h = 14 * k, before = d.fade();
			Type type = k > 0.9F ? Type.STRONG : Type.SMALL_STRONG;
			String name = p.getName().getString(), hp = health.on ? Integer.toString((int) Math.ceil(p.getHealth() + p.getAbsorptionAmount())) : "";
			String more = distance.on && p != mc.player ? Math.round(mc.player.distanceTo(p)) + " m" : "";
			var info = ping.on && mc.getConnection() != null ? mc.getConnection().getPlayerInfo(p.getUUID()) : null;
			if (info != null) more += (more.isEmpty() ? "" : "  ") + info.getLatency() + " ms";
			float logo = self ? h * 0.62F + 4 : 0, w = 12 + logo + type.width(name) + (hp.isEmpty() ? 0 : 6 + type.width(hp)) + (more.isEmpty() ? 0 : 6 + Type.SMALL.width(more)), left = x - w / 2;
			y -= h;
			d.fade(before * (p.isDiscrete() ? 0.55F : 1));
			d.rect(left, y, w, h, 5, 0xD80C0C0D);
			float share = Mth.clamp(p.getHealth() / Math.max(1, p.getMaxHealth()), 0, 1);
			if (health.on) {
				d.rect(left + 5, y + h - 1.6F, w - 10, 1, 0.5F, 0x30FFFFFF);
				d.rect(left + 5, y + h - 1.6F, (w - 10) * share, 1, 0.5F, (u, v) -> Theme.at(u));
			}
			float cx = left + 6, mid = y + h / 2 - type.cap() / 2 - 0.4F;
			if (self) {
				Svg.draw(d, "logo", cx - 1, y + h * 0.19F, h * 0.62F, 0xFFFFFFFF);
				cx += logo;
			}
			int team = p.getTeamColor() & 0xFFFFFF;
			d.text(type, name, cx, mid, 0xFF000000 | Theme.mix(team, 0xFFFFFF, 0.25F));
			cx += type.width(name) + 6;
			if (!hp.isEmpty()) {
				d.text(type, hp, cx, mid, Theme.mix(0xFFFF6A5E, 0xFFBFEFC4, share));
				cx += type.width(hp) + 6;
			}
			if (!more.isEmpty()) d.text(Type.SMALL, more, cx, y + h / 2 - Type.SMALL.cap() / 2 - 0.4F, 0xFF9C9CA6);
			d.fade(before);
		}
	}

	// ---- combo ----

	private static int hitOn = -1, hitAt, hurtBefore, streak;
	private static long lastLanded;
	private static double reached;

	public static void onAttack(Entity target) {
		if (!(target instanceof LivingEntity living) || mc.player == null) return;
		hitOn = target.getId();
		hitAt = mc.player.tickCount;
		hurtBefore = living.hurtTime;
		reached = Math.sqrt(target.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
	}

	public static void tick() {
		if (hitOn >= 0) {
			Entity e = mc.level.getEntity(hitOn);
			if (!(e instanceof LivingEntity living) || mc.player.tickCount - hitAt > 15) hitOn = -1;
			else if (living.hurtTime > hurtBefore || living.isDeadOrDying()) {
				hitOn = -1;
				streak++;
				lastLanded = System.currentTimeMillis();
			} else hurtBefore = living.hurtTime;
		}
		if (mc.player.hurtTime > 0 && mc.player.hurtTime == mc.player.hurtDuration || System.currentTimeMillis() - lastLanded > 5000) streak = 0;
	}

	public static final class Combo extends HudElement {
		private final Setting.Toggle reach = toggle("Reach", "Distance of your last hit", true);
		private final Setting.Toggle always = toggle("Always show", "", false);
		private int last;

		public Combo() {
			super("Combo", "Hits in a row without being hit, and their reach", true, 0.64, 0.62);
			width = 92;
			height = 28;
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			boolean on = preview || always.on || streak > 0;
			int n = preview ? 4 : streak;
			if (on && n != last) {
				if (n > last) anim.forget("pop");
				last = n;
			}
			float in = anim.from("in", 0, on ? 1 : 0, 14), pop = 1 - anim.from("pop", 0, 1, 9), before = d.fade();
			if (in < 0.02F) return;
			width = reach.on ? 92 : 52;
			d.fade(before * in);
			y += (1 - in) * 6 - pop * 2;
			card(d, x, y, width, height, 7);
			String s = Integer.toString(last);
			d.text(Type.DISPLAY, s, x + 9, y + height / 2 - Type.DISPLAY.cap() / 2, Theme.mix(0xFFFFFFFF, Theme.primary(), 0.4F + 0.6F * pop));
			d.text(Type.SMALL, last == 1 ? "hit" : "hits", x + 13 + Type.DISPLAY.width(s), y + height / 2 - Type.SMALL.cap() / 2, 0xFF9C9CA6);
			if (reach.on) d.textRight(Type.SMALL_STRONG, String.format(Locale.ROOT, "%.2f m", preview ? 2.87 : reached), x + width - 9, y + height / 2 - Type.SMALL_STRONG.cap() / 2, 0xFFE6E6EA);
			d.fade(before);
		}
	}
}
