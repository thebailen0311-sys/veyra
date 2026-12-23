package dev.halcyon.gui;

import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.HudElement;
import dev.halcyon.hud.Sounds;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Type;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

/** Every block in the game with its picture. Click to have Block ESP look for it. */
public final class BlockScreen extends UiScreen {
	private record Entry(String id, String name, ItemStack icon) {
	}

	private static final float CELL = 34, W = 14 * CELL + 24;
	private static final String[] SETS = {"All", "Chosen", "Ores", "Storage", "Redstone", "Portals"};
	private final Setting.Blocks chosen;
	private final List<Entry> all = new ArrayList<>();
	private int set;
	private float scroll, limit;

	public BlockScreen(Setting.Blocks chosen) {
		super("Blocks", -1);
		this.chosen = chosen;
		for (Block b : BuiltInRegistries.BLOCK) {
			ItemStack icon = new ItemStack(b.asItem());
			if (b.defaultBlockState().isAir() || icon.is(Items.AIR)) continue;
			all.add(new Entry(BuiltInRegistries.BLOCK.getKey(b).toString(), b.getName().getString(), icon));
		}
	}

	private boolean in(Entry e) {
		return switch (SETS[set]) {
			case "Chosen" -> chosen.ids.contains(e.id);
			case "Ores" -> e.id.endsWith("_ore") || e.id.contains("ancient_debris") || e.id.contains("raw_") || e.id.contains("amethyst");
			case "Storage" -> e.id.contains("chest") || e.id.contains("barrel") || e.id.contains("shulker") || e.id.contains("hopper") || e.id.contains("furnace") || e.id.contains("vault") || e.id.contains("shelf");
			case "Redstone" -> e.id.contains("redstone") || e.id.contains("piston") || e.id.contains("repeater") || e.id.contains("comparator") || e.id.contains("observer") || e.id.contains("dispenser") || e.id.contains("dropper") || e.id.contains("rail") || e.id.contains("tnt") || e.id.contains("lever");
			case "Portals" -> e.id.contains("portal") || e.id.contains("spawner") || e.id.contains("obsidian") || e.id.contains("respawn_anchor") || e.id.contains("beacon") || e.id.contains("dragon");
			default -> true;
		};
	}

	@Override
	void draw(Draw d) {
		float h = d.height() - 90, x = Math.round((d.width() - W) / 2), y = 48 + (1 - shown) * 10;
		HudElement.card(d, x, y, W, h, 12);
		float cx = x + 12;
		for (int i = 0; i < SETS.length; i++) {
			float w = Type.BODY.width(SETS[i]) + 14, on = anim.to("set" + i, i == set ? 1 : hover("set" + i, cx, y + 10, w, 18) ? 0.4F : 0, 18);
			d.rect(cx, y + 10, w, 18, 9, Theme.mix(0x17FFFFFF, Theme.primary(), on * (i == set ? 1 : 0.4F)));
			d.text(Type.BODY, SETS[i], cx + 7, mid(y + 19, Type.BODY), i == set && light(Theme.primary()) ? 0xFF111114 : 0xFFFFFFFF);
			if (pressed(cx, y + 10, w, 18)) {
				set = i;
				scroll = 0;
				Sounds.play("click");
			}
			cx += w + 4;
		}
		search(d, x + W - 172, y + 9, 160, "Search blocks");
		List<Entry> list = all.stream().filter(e -> in(e) && matches(e.name + " " + e.id)).toList();
		int columns = 14;
		float top = y + 36, tall = h - 62;
		limit = Math.max(0, (list.size() + columns - 1) / columns * CELL - tall);
		scroll = Math.max(0, Math.min(limit, scroll));
		float off = anim.to("scroll", scroll, 18);
		boolean inside = over(x, top, W, tall);
		Entry named = null;
		d.clip(x, top, W, tall);
		d.graphics().enableScissor((int) (x * d.scale), (int) (top * d.scale), (int) ((x + W) * d.scale), (int) ((top + tall) * d.scale));
		for (int i = 0; i < list.size(); i++) {
			float bx = x + 12 + i % columns * CELL, by = top + i / columns * CELL - off;
			if (by > top + tall || by + CELL < top) continue;
			Entry e = list.get(i);
			boolean hot = inside && hover(e.id, bx, by, CELL - 3, CELL - 3), on = chosen.ids.contains(e.id);
			if (hot) named = e;
			d.rect(bx, by, CELL - 3, CELL - 3, 9, on ? Theme.alpha(Theme.primary(), 0.36F) : hot ? 0x2BFFFFFF : 0x10FFFFFF);
			if (on) d.border(bx, by, CELL - 3, CELL - 3, 9, 1, accent());
			if (shown > 0.6F) {
				var pose = d.graphics().pose();
				pose.pushMatrix();
				pose.scale(d.scale);
				pose.translate(bx + 5.5F, by + 5.5F);
				pose.scale(1.25F);
				d.graphics().renderItem(e.icon, 0, 0);
				pose.popMatrix();
			}
			if (hot && pressed(bx, by, CELL - 3, CELL - 3)) {
				chosen.flip(e.id);
				Sounds.play(chosen.ids.contains(e.id) ? "on" : "off");
			}
		}
		d.graphics().disableScissor();
		d.unclip();
		if (list.isEmpty()) d.textCenter(Type.BODY, "No blocks here", x + W / 2, y + h / 2, Palette.FAINT);
		if (limit > 0) d.rect(x + W - 5, top + (tall - tall * tall / (tall + limit)) * off / limit, 1.5F, tall * tall / (tall + limit), 0.7F, 0x50FFFFFF);
		d.text(Type.BODY, named != null ? named.name : chosen.ids.size() + " blocks chosen", x + 14, y + h - 16, named != null ? 0xFFFFFFFF : Palette.SOFT);
		if (button(d, "clear", "Clear all", x + W - 74, y + h - 22, 62, 16, false)) {
			chosen.ids.clear();
			chosen.version++;
		}
	}

	@Override
	public boolean mouseScrolled(double sx, double sy, double horizontal, double amount) {
		scroll -= (float) amount * 52;
		return true;
	}
}
