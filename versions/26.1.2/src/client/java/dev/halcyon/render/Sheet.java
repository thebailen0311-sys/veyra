package dev.halcyon.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.DynamicTexture;

/** One big picture that every letter and icon lives on, so a whole interface goes out in a single draw. */
final class Sheet {
	/** A place on a sheet, in pixels. */
	record Spot(Sheet sheet, int x, int y) {
	}

	private static Sheet current;

	final int size;
	private final DynamicTexture texture;
	final TextureSetup setup;
	private TextureSetup behind, both;
	private int x, y, tall;

	private Sheet(int size) {
		this.size = size;
		texture = new DynamicTexture(() -> "Halcyon sheet", new NativeImage(size, size, true));
		setup = TextureSetup.singleTexture(texture.getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
	}

	static Sheet current() {
		return current == null ? current = new Sheet(Draw.unitPixels() > 2.5F ? 2048 : 1024) : current;
	}

	/** Together with the blurred world, for batches that hold frosted glass. */
	TextureSetup with(TextureSetup frosted) {
		if (frosted != behind) {
			behind = frosted;
			both = TextureSetup.doubleTexture(setup.texure0(), setup.sampler0(), frosted.texure0(), frosted.sampler0());
		}
		return both;
	}

	/** Puts a picture on the sheet, or on a fresh one when this is full. Rows as tall as their tallest picture. */
	static Spot place(NativeImage image, int w, int h) {
		Sheet s = current();
		if (!s.fits(w, h)) {
			current = s = new Sheet(Math.max(s.size, Integer.highestOneBit(Math.max(w, h)) * 2));
			s.fits(w, h);
		}
		Spot spot = new Spot(s, s.x, s.y);
		RenderSystem.getDevice().createCommandEncoder().writeToTexture(s.texture.getTexture(), image, 0, 0, spot.x, spot.y, w, h, 0, 0);
		s.x += w + 1;
		s.tall = Math.max(s.tall, h);
		return spot;
	}

	private boolean fits(int w, int h) {
		if (x + w > size) {
			x = 0;
			y += tall + 1;
			tall = 0;
		}
		return w <= size && y + h <= size;
	}
}
