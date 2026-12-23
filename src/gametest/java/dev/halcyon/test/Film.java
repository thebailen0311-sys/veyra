package dev.halcyon.test;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.gui.HalcyonScreen;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.DoubleConsumer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL30;

/** Records short scenes of the running game into video files, for the advert. */
final class Film {
	private static final int FPS = 30;
	private final ClientGameTestContext ctx;
	private final TestSingleplayerContext world;
	private final Path dir = Path.of(System.getenv().getOrDefault("VEYRA_FILM", "film")).toAbsolutePath();

	Film(ClientGameTestContext ctx, TestSingleplayerContext world) {
		this.ctx = ctx;
		this.world = world;
	}

	private static Module module(String name) {
		return Modules.all().stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
	}

	private static void choose(String module, String setting, int index) {
		((Setting.Choice) module(module).setting(setting)).index = index;
	}

	private void run(String command) {
		world.getServer().runCommand(command);
	}

	/** Plays for this many ticks, or that many seconds when negative; the camera move runs once per frame with the seconds since the start. */
	private void scene(String name, int ticks, DoubleConsumer move) {
		String only = System.getenv("VEYRA_SCENES");
		if (only != null && !java.util.List.of(only.split(",")).contains(name)) return;
		Minecraft mc = ctx.computeOnClient(c -> c);
		AtomicBoolean on = new AtomicBoolean(true);
		ArrayBlockingQueue<byte[]> frames = new ArrayBlockingQueue<>(60);
		byte[] end = new byte[0];
		Thread writer = new Thread(() -> {
			try {
				Files.createDirectories(dir);
				Process p = new ProcessBuilder("ffmpeg", "-y", "-loglevel", "error", "-use_wallclock_as_timestamps", "1", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", "1920x1080", "-i", "-",
					"-vf", "vflip,fps=" + FPS, "-c:v", "h264_qsv", "-global_quality", "15", "-pix_fmt", "nv12", dir.resolve(name + ".mp4").toString()).redirectErrorStream(true).redirectOutput(dir.resolve(name + ".log").toFile()).start();
				try (OutputStream out = p.getOutputStream()) {
					for (byte[] f = frames.take(); f != end; f = frames.take()) out.write(f);
				}
				p.waitFor();
			} catch (Exception e) {
				e.printStackTrace();
			}
		});
		writer.start();
		Thread clock = new Thread(() -> {
			long start = System.nanoTime();
			java.util.concurrent.atomic.AtomicInteger waiting = new java.util.concurrent.atomic.AtomicInteger();
			for (int i = 0; on.get(); i++) {
				boolean take = i % 2 == 0;
				// Never more asked for than the game keeps up with.
				if (waiting.get() == 0 && waiting.incrementAndGet() > 0) mc.execute(() -> {
					waiting.set(0);
					move.accept((System.nanoTime() - start) / 1.0E9);
					if (take) read(mc, frames);
				});
				long next = start + (i + 1) * 1_000_000_000L / (FPS * 2);
				try {
					Thread.sleep(Math.max(0, (next - System.nanoTime()) / 1_000_000));
				} catch (InterruptedException e) {
					return;
				}
			}
		});
		turn = 0;
		clock.start();
		if (ticks > 0) ctx.waitTicks(ticks);
		else for (long from = System.nanoTime(); System.nanoTime() - from < ticks * -1_000_000_000L; ) ctx.waitTick();
		on.set(false);
		ctx.waitTicks(6);
		try {
			clock.join();
			frames.put(end);
			writer.join(60000);
		} catch (InterruptedException e) {
			throw new RuntimeException(e);
		}
		System.out.println("[HALCYON-TEST] filmed " + name);
	}

	private final int[] packs = new int[4];
	private int buffer, turn;

	/** Copies the finished frame out through a ring of buffers, so the game never waits for the graphics card. */
	private void read(Minecraft mc, ArrayBlockingQueue<byte[]> frames) {
		int size = 1920 * 1080 * 4, oldRead = GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), oldPack = GL30.glGetInteger(GL30.GL_PIXEL_PACK_BUFFER_BINDING);
		var target = mc.getMainRenderTarget();
		if (target.width != 1920 || target.height != 1080) return;
		if (buffer == 0) {
			buffer = GL30.glGenFramebuffers();
			for (int i = 0; i < packs.length; i++) {
				packs[i] = GL30.glGenBuffers();
				GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, packs[i]);
				GL30.glBufferData(GL30.GL_PIXEL_PACK_BUFFER, size, GL30.GL_STREAM_READ);
			}
		}
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, buffer);
		GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL30.GL_TEXTURE_2D, ((com.mojang.blaze3d.opengl.GlTexture) target.getColorTexture()).glId(), 0);
		GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, packs[turn % packs.length]);
		GL30.glPixelStorei(GL30.GL_PACK_ROW_LENGTH, 0);
		GL30.glPixelStorei(GL30.GL_PACK_ALIGNMENT, 4);
		GL30.glReadPixels(0, 0, 1920, 1080, GL30.GL_RGBA, GL30.GL_UNSIGNED_BYTE, 0L);
		turn++;
		if (turn >= packs.length) {
			GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, packs[turn % packs.length]);
			ByteBuffer map = GL30.glMapBufferRange(GL30.GL_PIXEL_PACK_BUFFER, 0, size, GL30.GL_MAP_READ_BIT);
			if (map != null) {
				byte[] raw = new byte[size];
				map.get(raw);
				GL30.glUnmapBuffer(GL30.GL_PIXEL_PACK_BUFFER);
				frames.offer(raw);
			}
		}
		GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, oldPack);
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldRead);
	}

	private static void view(double yaw, double pitch) {
		var p = Minecraft.getInstance().player;
		p.setYRot((float) yaw);
		p.setXRot((float) pitch);
	}

	/** A dark round floor with pillars and lanterns, so the light has something to fall on. */
	private void stage(String at) {
		for (int r = 0; r < 3; r++) {
			String[] b = {"polished_blackstone", "polished_deepslate", "deepslate_tiles"};
			int k = 26 - r * 8;
			run("execute positioned " + at + " run fill ~-" + k + " ~-1 ~-" + k + " ~" + k + " ~-1 ~" + k + " " + b[r]);
		}
		for (int i = 0; i < 12; i++) {
			int x = (int) Math.round(Math.cos(i * Math.PI / 6) * 21), z = (int) Math.round(Math.sin(i * Math.PI / 6) * 21), h = 5 + i * 7 % 5;
			run("execute positioned " + at + " run fill ~" + x + " ~ ~" + z + " ~" + (x + 1) + " ~" + h + " ~" + (z + 1) + " polished_basalt");
			run("execute positioned " + at + " run setblock ~" + x + " ~" + (h + 1) + " ~" + z + " soul_lantern");
			run("execute positioned " + at + " run setblock ~" + (x + 1) + " ~" + (h + 1) + " ~" + (z + 1) + " soul_lantern");
		}
	}

	void shoot() {
		run("gamerule spawn_mobs false");
		run("gamerule send_command_feedback false");
		run("time set 18000");
		String home = ctx.computeOnClient(mc -> mc.player.getBlockX() + ".5 " + mc.player.getBlockY() + " " + mc.player.getBlockZ() + ".5");
		stage(home);
		run("tp @p " + home + " 0 0");
		run("effect give @p night_vision infinite 0 true");
		ctx.runOnClient(mc -> {
			mc.mouseHandler.grabMouse();
			mc.options.hideGui = true;
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			mc.options.fov().set(55);
			mc.options.framerateLimit().set(120);
			mc.options.enableVsync().set(false);
			mc.gui.getChat().clearMessages(true);
			module("Smart Detail").setEnabled(false);
		});
		for (String m : new String[] {"Halo", "Aura", "Cape"}) module(m).setEnabled(true);
		choose("Custom Sky", "Sky", 0);
		ctx.waitTicks(60);

		// You, turning, one outfit after the other.
		int[][] looks = {{0, 0, 0}, {2, 1, 2}, {3, 3, 3}};
		for (int i = 0; i < looks.length; i++) {
			choose("Halo", "Style", looks[i][0]);
			choose("Aura", "Style", looks[i][1]);
			choose("Cape", "Picture", looks[i][2]);
			int n = i;
			if (i == 2) {
				module("Cape").setEnabled(false);
				module("Wings").setEnabled(true);
				choose("Wings", "Style", 0);
			}
			ctx.waitTicks(10);
			scene("wear" + i, -4, t -> view(-35 + t * 26 + n * 60, 4 + 3 * Math.sin(t)));
		}
		module("Wings").setEnabled(false);
		for (String m : new String[] {"Halo", "Aura"}) module(m).setEnabled(false);

		// Skies.
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		choose("Hand Shader", "Fill", 3);
		int[] skies = {5, 1, 2};
		float[] from = {204, 50, -10};
		for (int i = 0; i < skies.length; i++) {
			choose("Custom Sky", "Sky", skies[i]);
			int n = i;
			ctx.waitTicks(45);
			scene("sky" + i, -4, t -> view(from[n] + t * 9, -20 - t * 1.5));
		}
		choose("Custom Sky", "Sky", 0);

		// Hands; hiding the interface would hide them too.
		ctx.runOnClient(mc -> {
			mc.options.fov().set(70);
			mc.options.hideGui = false;
		});
		run("item replace entity @p weapon.mainhand with mace");
		for (int i = 0; i < 3; i++) {
			choose("Hand Shader", "Fill", 4 + i);
			ctx.waitTicks(24);
			scene("hand" + i, -3, t -> view(30 + t * 7, 6));
		}
		choose("Hand Shader", "Fill", 3);
		run("clear @p");

		// The menu.
		ctx.waitTicks(40);
		String[] names = {"Auto Mace", "Target Mark", "Custom Sky", "Halo"};
		Category[] pages = {Category.COMBAT, Category.VISUALS, Category.AMBIENCE, Category.COSMETICS};
		int[] shown = {-1};
		scene("menu", -9, t -> {
			var mc = Minecraft.getInstance();
			int k = (int) (t / 1.15);
			if (k == shown[0] || t < 0.3) return;
			shown[0] = k;
			if (k < 4) HalcyonScreen.open(pages[k], module(names[k]));
			else HalcyonScreen.openThemes();
			if (k == 5) Theme.select("Ocean");
			if (k == 6) Theme.select("Ember");
			if (mc.screen == null) mc.setScreen(new HalcyonScreen());
		});
		ctx.runOnClient(mc -> {
			Theme.select("Mono");
			mc.setScreen(null);
		});

		// A real duel: the spear mace bot against the practice bot.
		((Setting.Choice) Modules.spar.setting("Difficulty")).index = 1;
		module("Name Tags").setEnabled(true);
		module("Hitboxes").setEnabled(true);
		ctx.runOnClient(mc -> Modules.spar.setEnabled(true));
		ctx.waitFor(mc -> mc.level.players().size() > 1, 100);
		ctx.waitTicks(30);
		ctx.runOnClient(mc -> {
			mc.gui.getChat().clearMessages(true);
			mc.getToastManager().clear();
			Modules.pilot.setEnabled(true);
		});
		ctx.waitTicks(20);
		scene("duel", 520, t -> {
			var mc = Minecraft.getInstance();
			mc.gui.getChat().clearMessages(true);
			mc.getToastManager().clear();
		});
	}
}
