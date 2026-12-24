package dev.halcyon.test;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.cosmetic.Emotes;
import dev.halcyon.gui.Menu;
import dev.halcyon.gui.PanelScreen;
import dev.halcyon.test.mixin.MouseAccessor;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL30;

/** Records the trailer's shots frame by frame at an even sixty a second, with a scripted pointer, and notes when it clicks. */
public final class Trailer {
	private static final int FPS = 60, W = 1920, H = 1080;
	private static final double X = 603, Y = 284;
	private static volatile Take take;
	private final ClientGameTestContext ctx;
	private final TestSingleplayerContext world;
	private final Path dir = Path.of(System.getenv().getOrDefault("VEYRA_FILM", "trailer")).toAbsolutePath();

	Trailer(ClientGameTestContext ctx, TestSingleplayerContext world) {
		this.ctx = ctx;
		this.world = world;
	}

	/** One shot and everything that happens in it. */
	private static final class Take {
		private record Step(double at, Runnable run) {
		}

		private record Move(double at, double time, double x, double y) {
		}

		final String name;
		final double length;
		final List<Step> steps = new ArrayList<>();
		final List<Move> moves = new ArrayList<>();
		final StringBuilder notes = new StringBuilder();
		final ArrayBlockingQueue<byte[]> frames = new ArrayBlockingQueue<>(6);
		DoubleConsumer camera = t -> {
		};
		double x = 1240, y = 760, fromX = x, fromY = y;
		int count, next, move = -1;
		volatile boolean done;

		Take(String name, double length) {
			this.name = name;
			this.length = length;
		}

		void at(double t, Runnable run) {
			steps.add(new Step(t, run));
		}

		void note(double t, String what) {
			notes.append(String.format(java.util.Locale.ROOT, "%.3f %s%n", t, what));
		}

		/** The pointer arrives at this moment and clicks. */
		void click(double t, double time, double x, double y, int button) {
			moves.add(new Move(t - time, time - 0.06, x, y));
			at(t, () -> press(button));
			at(t + 0.08, () -> release(button));
			note(t, button == 0 ? "click" : "open");
		}

		void go(double t, double time, double x, double y) {
			moves.add(new Move(t - time, time, x, y));
		}

		void drag(double t, double x, double y, double... then) {
			moves.add(new Move(t - 0.55, 0.5, x, y));
			at(t, () -> press(0));
			note(t, "click");
			double when = t;
			for (int i = 0; i + 2 < then.length; i += 3) {
				moves.add(new Move(when + 0.03, then[i] - 0.05, then[i + 1], then[i + 2]));
				note(when + 0.05, "slide " + then[i]);
				when += then[i];
			}
			at(when + 0.05, () -> release(0));
		}

		private void press(int button) {
			var s = Minecraft.getInstance().screen;
			if (s != null) s.mouseClicked(new MouseButtonEvent(x / 2, y / 2, new MouseButtonInfo(button, 0)), false);
		}

		private void release(int button) {
			var s = Minecraft.getInstance().screen;
			if (s != null) s.mouseReleased(new MouseButtonEvent(x / 2, y / 2, new MouseButtonInfo(button, 0)));
		}

		void key(double t, int key) {
			at(t, () -> {
				var s = Minecraft.getInstance().screen;
				if (s != null) s.keyPressed(new KeyEvent(key, 0, 0));
			});
			note(t, "key");
		}

		void type(double t, String text, double gap) {
			for (int i = 0; i < text.length(); i++) {
				char c = text.charAt(i);
				at(t + i * gap, () -> {
					var s = Minecraft.getInstance().screen;
					if (s != null) s.charTyped(new CharacterEvent(c, 0));
				});
				note(t + i * gap, "key");
			}
		}

		void scroll(double t, double time, double all) {
			int n = (int) Math.max(1, time * 12);
			for (int i = 0; i < n; i++) at(t + i * time / n, () -> {
				var s = Minecraft.getInstance().screen;
				if (s != null) s.mouseScrolled(x / 2, y / 2, 0, all / n);
			});
		}

		void menu(double t) {
			at(t, () -> Minecraft.getInstance().setScreen(Menu.create()));
			note(t, "menu");
		}

		void shut(double t) {
			at(t, () -> {
				if (Minecraft.getInstance().screen != null) Minecraft.getInstance().screen.onClose();
			});
			note(t, "shut");
		}

		void play(double t) {
			while (next < steps.size() && steps.get(next).at <= t) steps.get(next++).run.run();
			while (move + 1 < moves.size() && moves.get(move + 1).at <= t) {
				move++;
				fromX = x;
				fromY = y;
			}
			if (move >= 0) {
				Move m = moves.get(move);
				double k = Math.max(0, Math.min(1, (t - m.at) / Math.max(0.01, m.time)));
				k = k < 0.5 ? 4 * k * k * k : 1 - Math.pow(2 - 2 * k, 3) / 2;
				x = fromX + (m.x - fromX) * k;
				y = fromY + (m.y - fromY) * k;
			}
			camera.accept(t);
		}
	}

	/** Runs before every frame of the game, on its own thread. */
	public static void frame(Minecraft mc) {
		Take t = take;
		if (t == null || t.done) return;
		if (t.count == 0) {
			turn = 0;
			Clock.hold();
		} else read(mc, t);
		double now = t.count / (double) FPS;
		if (now >= t.length) {
			Clock.release();
			t.done = true;
			return;
		}
		t.play(now);
		mc.getToastManager().clear();
		((MouseAccessor) mc.mouseHandler).glasune$x(t.x);
		((MouseAccessor) mc.mouseHandler).glasune$y(t.y);
		Clock.step(FPS);
		t.count++;
	}

	private void shoot(Take t) {
		String only = System.getenv("VEYRA_SCENES");
		if (only != null && !only.isEmpty() && !List.of(only.split(",")).contains(t.name)) return;
		t.steps.sort(java.util.Comparator.comparingDouble(s -> s.at));
		t.moves.sort(java.util.Comparator.comparingDouble(m -> m.at));
		byte[] end = new byte[0];
		Thread writer = new Thread(() -> {
			try {
				Files.createDirectories(dir);
				Files.writeString(dir.resolve(t.name + ".txt"), t.notes);
				Process p = new ProcessBuilder("ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", W + "x" + H, "-r", "" + FPS, "-i", "-",
					"-vf", "vflip", "-c:v", "h264_qsv", "-global_quality", "14", "-pix_fmt", "nv12", dir.resolve(t.name + ".mp4").toString()).redirectErrorStream(true).redirectOutput(dir.resolve(t.name + ".log").toFile()).start();
				try (OutputStream out = p.getOutputStream()) {
					for (byte[] f = t.frames.take(); f != end; f = t.frames.take()) out.write(f);
				}
				p.waitFor();
			} catch (Exception e) {
				e.printStackTrace();
			}
		});
		writer.start();
		long began = System.nanoTime();
		take = t;
		while (!t.done) ctx.waitTick();
		take = null;
		try {
			t.frames.put(end);
			writer.join(120000);
		} catch (InterruptedException e) {
			throw new RuntimeException(e);
		}
		System.out.printf("[HALCYON-TEST] filmed %s: %d frames at %.0f fps%n", t.name, t.count, t.count / ((System.nanoTime() - began) / 1.0E9));
	}

	// ---- pictures ----

	private static final int[] PACKS = new int[3];
	private static final double[][] WHERE = new double[PACKS.length][];
	private static int buffer, turn;
	private static int[] arrow;
	private static final int AW = 40, AH = 52;

	private static void read(Minecraft mc, Take t) {
		int size = W * H * 4, oldRead = GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), oldPack = GL30.glGetInteger(GL30.GL_PIXEL_PACK_BUFFER_BINDING);
		var target = mc.getMainRenderTarget();
		if (target.width != W || target.height != H) return;
		if (buffer == 0) {
			buffer = GL30.glGenFramebuffers();
			for (int i = 0; i < PACKS.length; i++) {
				PACKS[i] = GL30.glGenBuffers();
				GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, PACKS[i]);
				GL30.glBufferData(GL30.GL_PIXEL_PACK_BUFFER, size, GL30.GL_STREAM_READ);
			}
		}
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, buffer);
		GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL30.GL_TEXTURE_2D, ((com.mojang.blaze3d.opengl.GlTexture) target.getColorTexture()).glId(), 0);
		int at = turn % PACKS.length;
		GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, PACKS[at]);
		if (turn >= PACKS.length) {
			ByteBuffer map = GL30.glMapBufferRange(GL30.GL_PIXEL_PACK_BUFFER, 0, size, GL30.GL_MAP_READ_BIT);
			if (map != null) {
				byte[] raw = new byte[size];
				map.get(raw);
				GL30.glUnmapBuffer(GL30.GL_PIXEL_PACK_BUFFER);
				if (WHERE[at] != null) pointer(raw, WHERE[at][0], WHERE[at][1]);
				try {
					t.frames.put(raw);
				} catch (InterruptedException e) {
					throw new RuntimeException(e);
				}
			}
		}
		GL30.glPixelStorei(GL30.GL_PACK_ROW_LENGTH, 0);
		GL30.glPixelStorei(GL30.GL_PACK_ALIGNMENT, 4);
		GL30.glReadPixels(0, 0, W, H, GL30.GL_RGBA, GL30.GL_UNSIGNED_BYTE, 0L);
		WHERE[at] = mc.screen == null ? null : new double[] {t.x, t.y};
		turn++;
		GL30.glBindBuffer(GL30.GL_PIXEL_PACK_BUFFER, oldPack);
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldRead);
	}

	/** The system's pointer is not part of the picture, so ours is painted on. Rows run from the bottom up. */
	private static void pointer(byte[] raw, double px, double py) {
		if (arrow == null) {
			BufferedImage b = new BufferedImage(AW, AH, BufferedImage.TYPE_INT_ARGB);
			var g = b.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.scale(1.45, 1.45);
			var p = new Path2D.Double();
			double[][] at = {{2, 2}, {2, 21}, {6.6, 16.8}, {9.6, 23.6}, {13, 22.1}, {10.1, 15.5}, {16.4, 15.2}};
			p.moveTo(at[0][0], at[0][1]);
			for (int i = 1; i < at.length; i++) p.lineTo(at[i][0], at[i][1]);
			p.closePath();
			g.setStroke(new BasicStroke(2.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(new Color(255, 255, 255));
			g.draw(p);
			g.setColor(new Color(16, 14, 20));
			g.fill(p);
			g.dispose();
			arrow = b.getRGB(0, 0, AW, AH, null, 0, AW);
		}
		int x0 = (int) Math.round(px) - 3, y0 = (int) Math.round(py) - 3;
		for (int y = 0; y < AH; y++) for (int x = 0; x < AW; x++) {
			int c = arrow[y * AW + x], a = c >>> 24, sx = x0 + x, sy = y0 + y;
			if (a == 0 || sx < 0 || sx >= W || sy < 0 || sy >= H) continue;
			int i = ((H - 1 - sy) * W + sx) * 4;
			for (int k = 0; k < 3; k++) raw[i + k] = (byte) (((raw[i + k] & 255) * (255 - a) + (c >> 16 - k * 8 & 255) * a) / 255);
		}
	}

	// ---- helpers ----

	private static Module module(String name) {
		return Modules.all().stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
	}

	private static void choose(String module, String setting, int index) {
		((Setting.Choice) module(module).setting(setting)).index = index;
	}

	private static void on(boolean on, String... names) {
		for (String n : names) if (module(n).enabled() != on) module(n).setEnabled(on);
	}

	private void run(String command) {
		world.getServer().runCommand(command);
	}

	private static void view(double yaw, double pitch) {
		var p = Minecraft.getInstance().player;
		p.setYRot((float) yaw);
		p.setXRot((float) pitch);
		p.yRotO = (float) yaw;
		p.xRotO = (float) pitch;
	}

	private void stage() {
		String[][] build = {{"fill -40 -61 -40 40 -61 40", "polished_blackstone"}, {"fill -24 -61 -24 24 -61 24", "polished_deepslate"}, {"fill -12 -61 -12 12 -61 12", "deepslate_tiles"}};
		for (String[] b : build) run(b[0] + " " + b[1]);
		for (int i = 0; i < 14; i++) {
			int x = (int) Math.round(Math.cos(i * Math.PI / 7) * 24), z = (int) Math.round(Math.sin(i * Math.PI / 7) * 24), h = 5 + i * 7 % 6;
			run("fill " + x + " -60 " + z + " " + (x + 1) + " " + (-60 + h) + " " + (z + 1) + " polished_basalt");
			run("setblock " + x + " " + (-59 + h) + " " + z + " soul_lantern");
			run("setblock " + (x + 1) + " " + (-59 + h) + " " + (z + 1) + " soul_lantern");
		}
	}

	private void theme(String name, int sky) {
		if (com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) Theme.select(name);
		else ctx.runOnClient(mc -> Theme.select(name));
		choose("Custom Sky", "Sky", sky);
	}

	/** Back to an empty screen with nothing playing. */
	private void clean() {
		ctx.runOnClient(mc -> {
			if (mc.screen != null) mc.setScreen(null);
			mc.gui.getChat().clearMessages(true);
			mc.getToastManager().clear();
		});
		ctx.waitTicks(20);
	}

	void shoot() {
		ctx.runOnClient(mc -> {
			mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
			Clock.install();
			mc.options.framerateLimit().set(260);
			mc.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
			mc.options.enableVsync().set(false);
			mc.options.fov().set(70);
			try {
				var all = Modules.class.getDeclaredField("ALL");
				all.setAccessible(true);
				((List<Module>) all.get(null)).removeIf(m -> m == Modules.pilot || m == Modules.spar || m.name.startsWith("Spar"));
			} catch (ReflectiveOperationException e) {
				throw new RuntimeException(e);
			}
			for (Module m : Modules.all()) if (m.key >= 0 && m.category == Category.COMBAT) m.key = -1;
			Modules.trigger.key = GLFW.GLFW_KEY_R;
			module("Aim Assist").key = GLFW.GLFW_KEY_G;
			module("Hover Totem").key = GLFW.GLFW_KEY_V;
		});
		run("gamerule spawn_mobs false");
		run("gamerule immediate_respawn true");
		run("gamerule send_command_feedback false");
		run("gamerule show_advancement_messages false");
		run("time set 18000");
		run("effect clear @a");
		run("effect give @p night_vision infinite 0 true");
		stage();
		run("tp @p 0.5 -60 -14.5 0 -6");
		on(false, "Smart Detail", "Hitboxes", "Module Renders");
		on(true, "Custom Sky", "Array List", "Hotkeys", "Watermark", "Trigger Bot", "Aim Assist", "Hover Totem", "Jump Reset", "Attribute Swap", "Shield Breaker", "Spear Aim");
		theme("Violet", 0);
		choose("Hand Shader", "Fill", 3);
		run("item replace entity @p weapon.mainhand with mace");
		clean();
		ctx.waitTicks(60);

		Take t = new Take("sky", 12);
		t.at(0, () -> Minecraft.getInstance().options.hideGui = true);
		t.camera = s -> view(-34 + s * 6, -13 - s * 0.8);
		shoot(t);
		ctx.runOnClient(mc -> mc.options.hideGui = false);

		// The panel: cards that unfold, sliders, pages.
		run("tp @p 0.5 -60 -14.5 12 -24");
		theme("Violet", 1);
		ctx.runOnClient(mc -> mc.options.hideGui = true);
		clean();
		PanelScreen.open(Category.COMBAT, null);
		Menu.layout(0);
		t = new Take("panel", 22);
		t.menu(0.5);
		t.go(1.9, 0.9, X + 330, Y + 190);
		t.click(3.0, 0.7, X + 300, Y + 90, 1);
		t.drag(5.2, X + 851, Y + 409, 0.8, X + 780, Y + 409, 0.8, X + 868, Y + 409);
		t.click(8.0, 0.6, X + 800, Y + 159, 0);
		t.go(9.0, 0.6, X + 820, Y + 330);
		t.scroll(9.2, 0.9, -5);
		t.click(11.2, 0.9, X + 50, Y + 135, 0);
		t.click(13.0, 0.8, X + 300, Y + 140, 1);
		t.click(14.9, 0.8, X + 900, Y + 104, 0);
		t.drag(16.6, X + 1090, Y + 150, 0.7, X + 1000, Y + 170, 0.7, X + 1080, Y + 125);
		t.drag(18.8, X + 1030, Y + 235, 1.2, X + 1088, Y + 235);
		t.shut(21.2);
		shoot(t);
		clean();

		theme("Ocean", 2);
		ctx.waitTicks(30);
		t = new Take("search", 9);
		t.menu(0.3);
		t.click(1.7, 0.8, X + 677, Y + 32, 0);
		t.type(2.3, "crystal", 0.11);
		t.key(4.0, GLFW.GLFW_KEY_DOWN);
		t.key(4.5, GLFW.GLFW_KEY_DOWN);
		t.key(5.2, GLFW.GLFW_KEY_ENTER);
		t.shut(8.3);
		shoot(t);
		clean();

		// One theme after the other, all of it follows.
		theme("Violet", 0);
		ctx.waitTicks(30);
		PanelScreen.open(Category.COMBAT, null);
		t = new Take("themes", 13);
		t.menu(0.3);
		t.click(1.8, 0.8, X + 60, Y + 486, 0);
		t.click(3.2, 0.7, X + 200, Y + 685, 0);
		int[] rows = {2, 4, 11, 15, 5, 20};
		for (int i = 0; i < rows.length; i++) t.click(4.6 + i * 1.15, 0.5, 1040, 646 + rows[i] * 19, 0);
		t.shut(12.2);
		shoot(t);
		clean();
		theme("Violet", 0);

		t = new Take("keys", 8);
		t.menu(0.3);
		t.click(1.7, 0.7, X + 300, Y + 90, 1);
		t.click(3.0, 0.6, X + 879, Y + 76, 0);
		t.click(4.3, 0.5, X + 967, Y + 136, 0);
		t.go(5.6, 0.7, X + 330, Y + 205);
		t.shut(7.4);
		shoot(t);
		clean();

		// Two dots on every delay.
		PanelScreen.open(Category.COMBAT, Modules.hitCrystal);
		theme("Rose", 3);
		ctx.waitTicks(30);
		t = new Take("delays", 9);
		t.menu(0.3);
		t.drag(2.2, 1367, 760, 0.8, 1448, 760);
		t.drag(4.2, 1351, 760, 0.7, 1395, 760);
		t.click(6.1, 0.5, 1459, 746, 0);
		t.click(7.1, 0.3, 1459, 746, 0);
		t.shut(8.4);
		shoot(t);
		clean();

		// The dropdown.
		Menu.layout(1);
		theme("Aurora", 2);
		ctx.waitTicks(40);
		t = new Take("dropdown", 15);
		t.menu(0.4);
		t.click(2.2, 0.8, 300, 155, 1);
		t.go(3.9, 0.6, 320, 420);
		t.click(5.2, 0.7, 300, 155, 1);
		t.click(6.4, 0.7, 520, 126, 1);
		t.drag(8.2, 760, 92, 1.0, 880, 560, 0.1, 880, 560);
		t.click(10.6, 0.8, 960, 92, 1);
		t.click(11.6, 0.4, 960, 92, 1);
		t.go(12.8, 0.7, 1010, 1050);
		t.shut(14.2);
		shoot(t);
		clean();
		Menu.layout(0);

		// Overlays on their own.
		ctx.runOnClient(mc -> mc.options.hideGui = false);
		theme("Violet", 2);
		run("effect give @p speed 95 1 true");
		run("effect give @p strength 71 1 true");
		ctx.waitTicks(30);
		t = new Take("overlays", 9);
		t.camera = s -> view(20 - s * 5, -16);
		for (int i = 0; i < 3; i++) {
			String n = new String[] {"W-Tap / S-Tap", "Auto Mace", "Crossbow Cart"}[i];
			t.at(1.5 + i * 1.1, () -> on(true, n));
			t.at(5.4 + i * 0.6, () -> on(false, n));
		}
		shoot(t);
		run("effect clear @p speed");
		run("effect clear @p strength");

		// Hands.
		t = new Take("hands", 9);
		for (int i = 0; i < 4; i++) {
			int n = i;
			t.at(i * 2.25, () -> {
				choose("Hand Shader", "Fill", 3 + n);
				theme(new String[] {"Violet", "Ember", "Ocean", "Aurora"}[n], new int[] {1, 3, 0, 2}[n]);
			});
		}
		t.camera = s -> view(-10 + s * 6, -14);
		shoot(t);
		ctx.runOnClient(mc -> choose("Hand Shader", "Fill", 3));

		// Emotes.
		theme("Rose", 1);
		on(true, "Cape", "Halo", "Aura");
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			mc.options.hideGui = true;
			mc.options.fov().set(50);
		});
		run("clear @p");
		ctx.waitTicks(40);
		t = new Take("emotes", 14);
		var all = Emotes.Emote.values();
		int[] picks = {1, 2, 4, 5};
		for (int i = 0; i < picks.length; i++) {
			int n = picks[i] % all.length;
			t.at(0.1 + i * 3.4, () -> Emotes.play(all[n]));
			System.out.println("[HALCYON-TEST] emote shot " + i + ": " + all[n].title);
		}
		shoot(t);
		ctx.runOnClient(mc -> {
			Emotes.stop();
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.options.hideGui = false;
			mc.options.fov().set(70);
		});
		on(false, "Cape", "Halo", "Aura");

		walks();
		worlds();
		crystals();
	}

	/** Runs a command from inside a shot. */
	private static void order(String command) {
		var server = Minecraft.getInstance().getSingleplayerServer();
		server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command));
	}

	private static void delay(Module m, String setting, double from, double to) {
		var r = (Setting.Range) m.setting(setting);
		r.set(from);
		r.dot(true, to);
	}

	private void bench(String... bar) {
		run("clear @a");
		run("effect clear @a");
		run("effect give @p resistance infinite 4 true");
		run("effect give @p night_vision infinite 0 true");
		run("effect give @p fire_resistance infinite 0 true");
		run("attribute @p minecraft:explosion_knockback_resistance base set 1");
		run("tp @p 0.5 -60 -8.5 0 30");
		for (int i = 0; i < bar.length; i++) run("item replace entity @p hotbar." + i + " with " + bar[i]);
		ctx.runOnClient(mc -> {
			mc.player.getInventory().setSelectedSlot(0);
			mc.mouseHandler.grabMouse();
		});
		ctx.waitTicks(50);
	}

	private void crystals() {
		on(false, "Trigger Bot", "Aim Assist", "Hover Totem", "Jump Reset", "Attribute Swap", "Shield Breaker", "Spear Aim");
		run("time set 18000");
		run("fill -9 -61 -16 10 -61 6 obsidian");
		ctx.runOnClient(mc -> mc.options.particles().set(net.minecraft.server.level.ParticleStatus.MINIMAL));
		theme("Violet", 5);
		bench("end_crystal 64", "end_crystal 64");
		((Setting.Toggle) Modules.autoCrystal.setting("Always")).on = true;
		choose("Auto Crystal", "Aim", 0);
		delay(Modules.autoCrystal, "Place delay", 100, 150);
		delay(Modules.autoCrystal, "Hit delay", 100, 150);
		Take t = new Take("crystals", 13);
		t.at(0, () -> on(true, "Auto Crystal"));
		String[] themes = {"Violet", "Ember", "Ocean", "Rose", "Aurora", "Violet"};
		int[] skies = {5, 1, 0, 3, 2, 5};
		for (int i = 0; i < themes.length; i++) {
			int n = i;
			t.at(i * 60 / 156.0 * 4, () -> {
				theme(themes[n], skies[n]);
				order("kill @e[type=end_crystal]");
				choose("Hand Shader", "Fill", 3 + n % 4);
				if (n == 3) order("item replace entity @p hotbar.0 with end_crystal 64");
			});
		}
		t.camera = s -> {
			view(Math.sin(s * 0.7) * 7, 26);
			// Each blast has the screen until the next crystal stands; its smoke would hide that one.
			for (var e : Minecraft.getInstance().level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal && e.tickCount > 0) {
				Minecraft.getInstance().particleEngine.clearParticles();
				break;
			}
		};
		shoot(t);
		ctx.runOnClient(mc -> on(false, "Auto Crystal"));
		((Setting.Toggle) Modules.autoCrystal.setting("Always")).on = false;

		run("kill @e[type=!player]");
		theme("Ember", 1);
		bench("netherite_sword", "respawn_anchor 16", "glowstone 64");
		choose("Hand Shader", "Fill", 3);
		var safe = Modules.safeAnchor;
		((Setting.Bind) safe.setting("Place key")).key = 481;
		for (String d : new String[] {"Charge delay", "Cover delay", "Explode delay"}) delay(safe, d, 200, 260);
		((Setting.Range) safe.setting("Give up after")).set(5000);
		on(true, "Safe Anchor");
		t = new Take("anchor", 9);
		for (int i = 0; i < 3; i++) {
			t.at(0.5 + i * 2.9, () -> {
				view(0, 28);
				Modules.onKey(481);
			});
			t.at(0.5 + i * 2.9 + 2.4, () -> order("fill -4 -60 -12 5 -58 2 air"));
		}
		shoot(t);
		on(false, "Safe Anchor");

		run("fill -20 -60 -20 20 -58 12 air replace fire");
		theme("Aurora", 2);
		bench("netherite_sword", "golden_apple 16", "ender_pearl 16");
		run("effect clear @p resistance");
		run("item replace entity @p weapon.offhand with totem_of_undying");
		for (int i : new int[] {3, 4, 12, 13, 14}) run("item replace entity @p inventory." + i + " with totem_of_undying");
		var totem = Modules.inventoryTotem;
		for (String n : new String[] {"Auto open inventory", "Auto close"}) ((Setting.Toggle) totem.setting(n)).on = true;
		delay(totem, "Open delay", 100, 150);
		delay(totem, "Re-equip delay", 260, 320);
		delay(totem, "Close delay", 300, 350);
		on(true, "Inventory Totem");
		ctx.waitTicks(30);
		t = new Take("totem", 9);
		t.x = 960;
		t.y = 640;
		t.at(0.9, () -> order("damage @p 60"));
		t.at(4.9, () -> order("damage @p 90"));
		t.camera = s -> {
			if (Minecraft.getInstance().screen == null) view(-6 + s * 1.5, 0);
		};
		shoot(t);
		on(false, "Inventory Totem");
	}

	/** Every way of walking, seen from the front and a little from the side, two seconds each. */
	private void walks() {
		run("clear @p");
		theme("Violet", 0);
		run("item replace entity @p armor.legs with diamond_leggings");
		on(true, "Walk Style", "Wings");
		ctx.runOnClient(mc -> {
			choose("Wings", "Style", 0);
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			mc.options.hideGui = true;
			mc.options.fov().set(45);
		});
		run("tp @p 8 -60 0.5 0 6");
		ctx.waitTicks(40);
		int[] order = {5, 1, 3, 0, 2, 4};
		Take t = new Take("walks", order.length * 2.0);
		for (int i = 0; i < order.length; i++) {
			int n = order[i];
			t.at(i * 2.0, () -> {
				choose("Walk Style", "Style", n);
				var o = Minecraft.getInstance().options;
				o.keyUp.setDown(true);
				o.keySprint.setDown(n != 0 && n != 2);
			});
		}
		// In a wide circle, so nobody runs out of the stage.
		t.camera = s -> view(s * 42, 6);
		shoot(t);
		ctx.runOnClient(mc -> {
			mc.options.keyUp.setDown(false);
			mc.options.keySprint.setDown(false);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.options.hideGui = false;
			mc.options.fov().set(70);
		});
		on(false, "Walk Style", "Wings");
		run("clear @p");
	}

	private void worlds() {
		run("effect clear @a");
		run("time set 9000");
		run("tp @p 108.5 -60 100.5 0 14");
		String[][] build = {{"fill 92 -61 106 126 -61 130", "stone_bricks"}, {"fill 100 -60 114 103 -54 116", "oak_log"}, {"fill 98 -54 112 105 -51 118", "oak_leaves"}, {"fill 114 -60 115 120 -56 120", "deepslate_bricks"}, {"fill 106 -61 110 111 -61 116", "water"}, {"fill 105 -60 122 112 -58 123", "sandstone"}};
		ctx.waitTicks(60);
		for (String[] b : build) run(b[0] + " " + b[1]);
		on(false, "Custom Sky");
		on(true, "World Look");
		run("item replace entity @p weapon.mainhand with netherite_sword");
		for (int i = 0; i < 9; i++) {
			int x = 88 + i * 5, z = 124 + i * 7 % 13, h = 6 + i * 5 % 9;
			run("fill " + x + " -60 " + z + " " + (x + 3) + " " + (-60 + h) + " " + (z + 3) + (i % 2 == 0 ? " deepslate_bricks" : " stone_bricks"));
			run("fill " + (x + 1) + " " + (-58 + h % 3) + " " + z + " " + (x + 2) + " " + (-62 + h) + " " + z + " sea_lantern");
		}
		ctx.runOnClient(mc -> mc.options.hideGui = true);
		ctx.waitTicks(60);
		int[] looks = {0, 1, 8, 9, 6, 3, 7};
		Take t = new Take("worlds", looks.length * 2.0);
		for (int i = 0; i < looks.length; i++) {
			int n = looks[i];
			t.at(i * 2.0, () -> choose("World Look", "World", n));
		}
		t.camera = s -> view(-14 + s * 2.6, 3 + Math.sin(s * 0.6) * 2);
		shoot(t);
		on(false, "World Look");
		on(true, "Custom Sky");
		ctx.runOnClient(mc -> mc.options.hideGui = false);
		run("time set 18000");
	}
}
