package dev.halcyon.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.DynamicTexture;

/** All letters and icons share a few big pictures, so the whole interface goes to the graphics card in a handful of pieces. */
final class Sheet {
	/** Where a picture ended up, with the texture coordinates of its corner. */
	record Spot(TextureSetup setup, float u, float v, float one) {
	}

	private static final List<Sheet> ALL = new ArrayList<>();
	private final int side;
	private final NativeImage image;
	private final DynamicTexture texture;
	private final TextureSetup setup;
	private int x, y, shelf;
	private boolean fresh;

	private Sheet(int side) {
		this.side = side;
		image = new NativeImage(side, side, true);
		texture = new DynamicTexture(() -> "Veyra letters and icons", image);
		setup = TextureSetup.singleTexture(texture.getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
	}

	static Spot put(byte[] alpha, int w, int h) {
		for (Sheet s : ALL) {
			Spot at = s.place(alpha, w, h);
			if (at != null) return at;
		}
		int side = 1024;
		while (side <= Math.max(w, h)) side *= 2;
		Sheet s = new Sheet(side);
		ALL.add(s);
		return s.place(alpha, w, h);
	}

	private Spot place(byte[] alpha, int w, int h) {
		int left = x, top = y;
		if (left + w > side) {
			left = 0;
			top = y + shelf + 1;
		}
		if (left + w > side || top + h > side) return null;
		if (top != y) shelf = 0;
		x = left + w + 1;
		y = top;
		shelf = Math.max(shelf, h);
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) image.setPixel(left + i, top + j, (alpha[j * w + i] & 255) << 24 | 0xFFFFFF);
		fresh = true;
		return new Spot(setup, (float) left / side, (float) top / side, 1F / side);
	}

	/** Sends what was added since the last time. */
	static void send() {
		for (Sheet s : ALL) if (s.fresh) {
			s.fresh = false;
			s.texture.upload();
		}
	}
}
