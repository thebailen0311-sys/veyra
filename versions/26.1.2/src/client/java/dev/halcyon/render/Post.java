package dev.halcyon.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.EnumMap;
import java.util.Map;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

/**
 * Full-screen shader passes with their own uniforms. The heavy part of every effect runs at half
 * resolution, and an effect that is off costs nothing at all.
 */
public final class Post {
	public enum Sky { NEBULA, GALAXY, AURORA, SUNSET, MOON, HOLE }

	private static final long START = System.nanoTime();
	private static final Map<Sky, RenderPipeline> SKIES = new EnumMap<>(Sky.class);
	private static final RenderPipeline FINISH = pipeline("sky_finish", "sky", "SkyInfo", "FINISH", false, "InSampler", "BlurSampler");
	private static final RenderPipeline ACROSS = pipeline("esp_across", "esp", "EspInfo", "ACROSS", false, "InSampler");
	private static final RenderPipeline DOWN = pipeline("esp_down", "esp", "EspInfo", "DOWN", false, "InSampler");
	private static final RenderPipeline COMPOSITE = pipeline("esp_composite", "esp", "EspInfo", "COMPOSITE", true, "InSampler", "BlurSampler");
	private static final Target SKY = new Target("sky"), OLD = new Target("sky before");
	/** Entities at half size, hands at a third. */
	private static final Target[] BLUR_A = {new Target("esp a"), new Target("hand a")}, BLUR_B = {new Target("esp b"), new Target("hand b")};
	private static GpuBuffer skyInfo, espInfo;

	static {
		for (Sky s : Sky.values()) SKIES.put(s, pipeline("sky_" + s.name().toLowerCase(), "sky", "SkyInfo", s.name(), false));
	}

	private Post() {
	}

	public static void init() {
	}

	private static RenderPipeline pipeline(String name, String shader, String uniform, String define, boolean blend, String... samplers) {
		RenderPipeline.Builder b = RenderPipeline.builder()
			.withLocation(Identifier.fromNamespaceAndPath("halcyon", "pipeline/" + name))
			.withVertexShader("core/screenquad")
			.withFragmentShader(Identifier.fromNamespaceAndPath("halcyon", "core/" + shader))
			.withShaderDefine(define.equals("HANDS") ? "COMPOSITE" : define)
			.withUniform(uniform, UniformType.UNIFORM_BUFFER)
			.withDepthStencilState(Pipe.ALWAYS)
			.withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES);
		if (define.equals("HANDS")) b.withShaderDefine(define);
		for (String s : samplers) b.withSampler(s);
		if (blend) b.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA));
		return RenderPipelines.register(b.build());
	}

	private static final class Target {
		final String name;
		GpuTexture texture;
		GpuTexture depth;
		GpuTextureView view;
		int w, h;

		Target(String name) {
			this.name = name;
		}

		GpuTextureView at(int width, int height) {
			// The driver remembers which depth buffer a picture was drawn with, by number. After a resize or a trip to
			// the desktop the game has a new one that may carry the old number, so ours has to be new as well.
			GpuTexture now = Minecraft.getInstance().getMainRenderTarget().getDepthTexture();
			if (texture != null && w == width && h == height && depth == now) return view;
			depth = now;
			if (texture != null) {
				view.close();
				texture.close();
			}
			w = width;
			h = height;
			texture = RenderSystem.getDevice().createTexture("Halcyon " + name, GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST, TextureFormat.RGBA8, w, h, 1, 1);
			return view = RenderSystem.getDevice().createTextureView(texture);
		}
	}

	private static final BlendFunction LIT = new BlendFunction(SourceFactor.DST_COLOR, DestFactor.ONE);
	private static final RenderPipeline BLOOM_DOWN = bloom("bloom_down", "DOWN", null, 0), BLOOM_UP = bloom("bloom_up", "UP", BlendFunction.ADDITIVE, 0.80F);
	private static final RenderPipeline[] BLOOM_ADD = {bloom("bloom_add_1", "ADD", BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA, 0.16F), bloom("bloom_add_2", "ADD", BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA, 0.30F), bloom("bloom_add_3", "ADD", BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA, 0.46F), bloom("bloom_add_4", "ADD", BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA, 0.95F)};
	private static final RenderPipeline LIGHTS = bloom("lights", "LIGHTS", LIT, 0);
	private static final Target GLOW = new Target("glow");
	private static final Target[] LEVELS = {new Target("bloom 2"), new Target("bloom 4"), new Target("bloom 8"), new Target("bloom 16"), new Target("bloom 32"), new Target("bloom 64")};
	public static final int MAX_LIGHTS = 24;
	private static final int LIGHT_BYTES = 64 + 16 + MAX_LIGHTS * 32;
	private static GpuBuffer lightInfo;

	private static RenderPipeline bloom(String name, String define, BlendFunction blend, float gain) {
		RenderPipeline.Builder b = RenderPipeline.builder()
			.withLocation(Identifier.fromNamespaceAndPath("halcyon", "pipeline/" + name))
			.withVertexShader("core/screenquad")
			.withFragmentShader(Identifier.fromNamespaceAndPath("halcyon", "core/bloom"))
			.withShaderDefine(define)
			.withSampler("InSampler")
			.withDepthStencilState(Pipe.ALWAYS)
			.withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES);
		if (define.equals("UP") || define.equals("ADD")) b.withShaderDefine("GAIN", gain);
		if (define.equals("ADD")) b.withSampler("BlurSampler");
		if (define.equals("LIGHTS")) b.withUniform("LightInfo", UniformType.UNIFORM_BUFFER);
		if (blend != null) b.withColorTargetState(new ColorTargetState(blend));
		return RenderPipelines.register(b.build());
	}

	/** Everything drawn between this and {@link #endGlow} lands on its own picture, hidden by the world as usual. */
	static void beginGlow() {
		var main = Minecraft.getInstance().getMainRenderTarget();
		GpuTextureView view = GLOW.at(main.width, main.height);
		RenderSystem.getDevice().createCommandEncoder().clearColorTexture(GLOW.texture, 0);
		RenderSystem.outputColorTextureOverride = view;
		RenderSystem.outputDepthTextureOverride = main.getDepthTextureView();
	}

	/** Spreads the glow from a few pixels up to a good part of the screen and adds it to the main picture. */
	static void endGlow(int strength, int levels) {
		RenderSystem.outputColorTextureOverride = null;
		RenderSystem.outputDepthTextureOverride = null;
		var main = Minecraft.getInstance().getMainRenderTarget();
		GpuTextureView from = GLOW.view;
		GpuTextureView[] views = new GpuTextureView[levels];
		for (int i = 0; i < levels; i++) {
			views[i] = LEVELS[i].at(Math.max(1, main.width >> i + 1), Math.max(1, main.height >> i + 1));
			pass(BLOOM_DOWN, views[i], from);
			from = views[i];
		}
		for (int i = levels - 1; i > 0; i--) pass(BLOOM_UP, views[i - 1], views[i]);
		pass(BLOOM_ADD[strength], main.getColorTextureView(), views[0], GLOW.view);
	}

	private static void pass(RenderPipeline pipeline, GpuTextureView to, GpuTextureView... from) {
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Halcyon bloom", to, OptionalInt.empty())) {
			pass.setPipeline(pipeline);
			for (int i = 0; i < from.length; i++) pass.bindTexture(i == 0 ? "InSampler" : "BlurSampler", from[i], RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
			pass.draw(0, 3);
		}
	}

	/** Lights up the ground, walls and bodies near the given points; eight numbers each: place, reach, colour, power. */
	static void lights(float[] data, int count, int[] area) {
		var main = Minecraft.getInstance().getMainRenderTarget();
		var device = RenderSystem.getDevice();
		if (lightInfo == null) lightInfo = device.createBuffer(() -> "Halcyon lights", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, LIGHT_BYTES);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			Std140Builder b = Std140Builder.onStack(stack, LIGHT_BYTES).putMat4f(Projection.inverse()).putVec4(count, 0, 0, 0);
			for (int half = 0; half < 2; half++) {
				for (int i = 0; i < MAX_LIGHTS; i++) {
					int k = i * 8 + half * 4;
					if (i < count) b.putVec4(data[k], data[k + 1], data[k + 2], data[k + 3]);
					else b.putVec4(0, 0, 0, 0);
				}
			}
			device.createCommandEncoder().writeToBuffer(lightInfo.slice(), b.get());
		}
		try (RenderPass pass = device.createCommandEncoder().createRenderPass(() -> "Halcyon lights", main.getColorTextureView(), OptionalInt.empty())) {
			pass.setPipeline(LIGHTS);
			pass.setUniform("LightInfo", lightInfo);
			pass.enableScissor(area[0], area[1], area[2], area[3]);
			pass.bindTexture("InSampler", main.getDepthTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			pass.draw(0, 3);
		}
	}

	private static final String[] WORLDS = {"DEEP", "ALIEN", "CHROME", "PRISM", "CORE", "ICE", "SPACE", "VOID", "ECLIPSE", "PAINT", "HOLO"};
	/** Looks are worked out on a small picture and brought back to full size along the edges of things. */
	private static final RenderPipeline UP = pipeline("world_up", "world", "WorldInfo", "UP", true, "InSampler", "BlurSampler");
	private static final Target[] SMALL = {new Target("world a"), new Target("world b"), new Target("world c")};
	private static final RenderPipeline[] WORLD = new RenderPipeline[WORLDS.length];
	private static final RenderPipeline COPY = pipeline("world_copy", "world", "WorldInfo", "COPY", false, "InSampler");
	private static final Target SCENE = new Target("scene");
	private static final RenderPipeline BEND = pipeline("world_bend", "world", "WorldInfo", "BEND", false, "InSampler");
	/** The look, the one it replaces, the domain, and the bending: each keeps its own numbers for the frame. */
	private static final GpuBuffer[] INFOS = new GpuBuffer[4];
	private static double moved;
	private static long movedAt;

	static {
		for (int i = 0; i < WORLDS.length; i++) WORLD[i] = pipeline("world_" + WORLDS[i].toLowerCase(), "world", "WorldInfo", WORLDS[i], false, "InSampler", "BlurSampler");
	}

	private static GpuBuffer info(int slot) {
		if (INFOS[slot] == null) INFOS[slot] = RenderSystem.getDevice().createBuffer(() -> "Halcyon world", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 192);
		return INFOS[slot];
	}

	/** Bends the finished picture; what the 24 numbers mean stands in the shader. */
	public static void bend(float[] v) {
		var main = Minecraft.getInstance().getMainRenderTarget();
		GpuBuffer info = info(3);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			Std140Builder b = Std140Builder.onStack(stack, 192).putMat4f(Projection.inverse());
			for (int i = 0; i < 24; i += 4) b.putVec4(v[i], v[i + 1], v[i + 2], v[i + 3]);
			b.putVec4(0, 0, 0, 0).putVec4(0, 0, 0, 0);
			RenderSystem.getDevice().createCommandEncoder().writeToBuffer(info.slice(), b.get());
		}
		GpuTextureView scene = SCENE.at(main.width, main.height);
		run(COPY, "WorldInfo", info, scene, main.getColorTextureView());
		run(BEND, "WorldInfo", info, main.getColorTextureView(), scene);
	}

	/** Redraws the finished world through one of the looks, everywhere or inside a sphere. */
	public static void world(int slot, int style, int divide, int first, int second, float strength, float clear, float sky, float pace, double x, double y, double z, float[] wave, int shellA, int shellB) {
		var main = Minecraft.getInstance().getMainRenderTarget();
		var device = RenderSystem.getDevice();
		long now = System.nanoTime();
		moved = (moved + Math.min(0.2, (now - movedAt) / 1.0E9) * pace) % 3600;
		movedAt = now;
		GpuBuffer worldInfo = info(slot);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			Std140Builder b = Std140Builder.onStack(stack, 192).putMat4f(Projection.inverse());
			// Wrapped so the patterns stay sharp far out in the world.
			color(color(b, first), second).putVec4((float) moved, strength, clear, sky).putVec4((float) Math.IEEEremainder(x, 512), (float) Math.IEEEremainder(y, 512), (float) Math.IEEEremainder(z, 512), 0);
			color(color(b.putVec4(wave[0], wave[1], wave[2], wave[3]).putVec4(wave[4], wave[5], wave[6], wave[7]), shellA), shellB);
			device.createCommandEncoder().writeToBuffer(worldInfo.slice(), b.get());
		}
		GpuTextureView small = SMALL[slot].at(Math.max(1, main.width / divide), Math.max(1, main.height / divide));
		for (int step = 0; step < 2; step++) {
			try (RenderPass pass = device.createCommandEncoder().createRenderPass(() -> "Halcyon world", step == 0 ? small : main.getColorTextureView(), OptionalInt.empty())) {
				pass.setPipeline(step == 0 ? WORLD[style] : UP);
				pass.setUniform("WorldInfo", worldInfo);
				pass.bindTexture("InSampler", step == 0 ? main.getColorTextureView() : small, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
				pass.bindTexture("BlurSampler", main.getDepthTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
				pass.draw(0, 3);
			}
		}
	}

	private static final Target[] FROST = {new Target("frost 1"), new Target("frost 2"), new Target("frost 3"), new Target("frost 4"), new Target("frost 5"), new Target("frost 6")};
	private static net.minecraft.client.gui.render.TextureSetup frosted;
	private static GpuTextureView frostedView;

	/** The blurred world for panels to show, or null when nobody asked for it. */
	static net.minecraft.client.gui.render.TextureSetup frosted() {
		return frosted;
	}

	/** Blurs what is on screen now: down to a sixteenth and back up to a quarter, which costs next to nothing. */
	public static void frost(boolean wanted) {
		if (!wanted) {
			frosted = null;
			frostedView = null;
			return;
		}
		var main = Minecraft.getInstance().getMainRenderTarget();
		GpuTextureView from = main.getColorTextureView();
		int[] by = {2, 4, 8, 16, 8, 4};
		for (int i = 0; i < by.length; i++) {
			GpuTextureView to = FROST[i].at(Math.max(1, main.width / by[i]), Math.max(1, main.height / by[i]));
			pass(BLOOM_DOWN, to, from);
			from = to;
		}
		if (from != frostedView) {
			frostedView = from;
			frosted = net.minecraft.client.gui.render.TextureSetup.singleTexture(from, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
		}
	}

	private static float seconds() {
		return (System.nanoTime() - START) / 1.0E9F;
	}

	private static Std140Builder color(Std140Builder b, int c) {
		return b.putVec4((c >> 16 & 255) / 255F, (c >> 8 & 255) / 255F, (c & 255) / 255F, (c >>> 24) / 255F);
	}

	private static void run(RenderPipeline pipeline, String uniform, GpuBuffer info, GpuTextureView to, GpuTextureView... from) {
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Halcyon post", to, OptionalInt.empty())) {
			pass.setPipeline(pipeline);
			pass.setUniform(uniform, info);
			for (int i = 0; i < from.length; i++) pass.bindTexture(i == 0 ? "InSampler" : "BlurSampler", from[i], RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
			pass.draw(0, 3);
		}
	}

	private static GpuBuffer oldInfo;
	private static Sky now, before;
	private static int[] nowColors, beforeColors;
	private static long changed;

	private static GpuBuffer skyInfo(GpuBuffer to, int first, int second, float time, float brightness, float stars, float turn, int haze, float fade) {
		var device = RenderSystem.getDevice();
		if (to == null) to = device.createBuffer(() -> "Halcyon sky", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 128);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			Std140Builder b = Std140Builder.onStack(stack, 128).putMat4f(Projection.inverse());
			color(color(b, first), second).putVec4(time, brightness, stars, turn).putVec4((haze >> 16 & 255) / 255F, (haze >> 8 & 255) / 255F, (haze & 255) / 255F, fade);
			device.createCommandEncoder().writeToBuffer(to.slice(), b.get());
		}
		return to;
	}

	/** Replaces the vanilla sky; called where the game would draw its own. Switching skies crossfades. */
	public static void sky(Sky style, int first, int second, float brightness, float stars, float turn, float speed, int detail, int haze) {
		var main = Minecraft.getInstance().getMainRenderTarget();
		if (style != now) {
			before = now;
			beforeColors = nowColors;
			now = style;
			changed = System.nanoTime();
		}
		nowColors = new int[] {first, second};
		float time = seconds() * speed, fade = before == null ? 0 : Math.max(0, 1 - (System.nanoTime() - changed) / 1.6E9F);
		fade = fade * fade * (3 - 2 * fade);
		turn += time * 0.0045F;
		int w = Math.max(1, main.width / detail), h = Math.max(1, main.height / detail);
		GpuTextureView view = SKY.at(w, h), old = view;
		skyInfo = skyInfo(skyInfo, first, second, time, brightness, stars, turn, haze, fade);
		run(SKIES.get(style), "SkyInfo", skyInfo, view);
		if (fade > 0.001F) {
			old = OLD.at(w, h);
			oldInfo = skyInfo(oldInfo, beforeColors[0], beforeColors[1], time, brightness, stars, turn, haze, 0);
			run(SKIES.get(before), "SkyInfo", oldInfo, old);
		}
		run(FINISH, "SkyInfo", skyInfo, main.getColorTextureView(), view, old);
	}

	private static final RenderPipeline HANDS = pipeline("esp_hands", "esp", "EspInfo", "HANDS", true, "InSampler", "BlurSampler");
	private static final Target HAND = new Target("hands");
	private static GpuBuffer handInfo;

	static void redirect(GpuTextureView color, GpuTextureView depth) {
		RenderSystem.outputColorTextureOverride = color;
		RenderSystem.outputDepthTextureOverride = depth;
	}

	public static void beginHands() {
		var main = Minecraft.getInstance().getMainRenderTarget();
		GpuTextureView view = HAND.at(main.width, main.height);
		RenderSystem.getDevice().createCommandEncoder().clearColorTexture(HAND.texture, 0);
		redirect(view, main.getDepthTextureView());
	}

	public static void endHands(int first, int second, float width, float glow, float fill, int style, float speed, float keep, float wild) {
		redirect(null, null);
		handInfo = info(handInfo, first, second, width, glow, fill, style, speed, 1, wild, keep);
		finish(HANDS, handInfo, HAND.view, 3);
	}

	/** Turns the silhouettes the game drew into outline, glow and fill on the main picture. */
	public static void esp(GpuTextureView mask, int first, int second, float width, float glow, float fill, int style, float speed, float bands, float wild) {
		espInfo = info(espInfo, first, second, width, glow, fill, style, speed, bands, wild, 1);
		finish(COMPOSITE, espInfo, mask, 2);
	}

	private static GpuBuffer info(GpuBuffer to, int first, int second, float width, float glow, float fill, int style, float speed, float bands, float wild, float keep) {
		var device = RenderSystem.getDevice();
		if (to == null) to = device.createBuffer(() -> "Halcyon esp", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 80);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			Std140Builder b = Std140Builder.onStack(stack, 80);
			color(color(b, first), second).putVec4(width, glow, fill, style).putVec4(seconds() % 3600, speed, bands, wild).putVec4(keep, 0, 0, 0);
			device.createCommandEncoder().writeToBuffer(to.slice(), b.get());
		}
		return to;
	}

	private static void finish(RenderPipeline last, GpuBuffer info, GpuTextureView mask, int divide) {
		var main = Minecraft.getInstance().getMainRenderTarget();
		int w = Math.max(1, main.width / divide), h = Math.max(1, main.height / divide), k = divide - 2;
		GpuTextureView a = BLUR_A[k].at(w, h), b = BLUR_B[k].at(w, h);
		run(ACROSS, "EspInfo", info, a, mask);
		run(DOWN, "EspInfo", info, b, a);
		run(last, "EspInfo", info, main.getColorTextureView(), mask, b);
	}
}
