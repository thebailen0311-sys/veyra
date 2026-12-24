package dev.halcyon.cosmetic;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.halcyon.Halcyon;
import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.hud.Toasts;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.IntStream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A model of a real person in place of the block figure. It is read from config/glasune-person and stays on this
 * computer unless you choose to share it. Eleven bones follow the game's six parts; the skin is bent with dual quaternions, which keep their
 * length, so no joint pinches or stretches. The model counts in centimetres: x to its left, y up, z forward.
 */
public final class Person extends Module {
	private static final int HIPS = 0, CHEST = 1, HEAD = 2, ARM_R = 3, ARM_L = 5, LEG_R = 7, LEG_L = 9, BONES = 11, LEVELS = 4;
	private static final int[] PARENT = {-1, 0, 1, 1, 3, 1, 5, 0, 7, 0, 9};
	/** The arms were modelled this far away from the body. */
	private static final float OUT = 35 * Mth.DEG_TO_RAD;
	/** Centimetres to the units of the player model, which is drawn at 15/16. */
	private static final float UNIT = 1 / 93.75F;

	private static Person self;
	/** The one that is being worked with, and your own. */
	private static Mesh mesh, own;
	private static boolean tried;

	/** Made up, by tools/characters.py; files and how large they are beside a person of 170 cm. */
	public static final int TUNG = 0, TITAN = 1, CHEF = 2;
	private static final String[] CAST = {"tung", "titan", "chef"};
	private static final float[] SIZE = {1.04F, 1.13F, 1.03F};
	private static final Mesh[] cast = new Mesh[3];
	private static final boolean[] called = new boolean[3];
	private final Setting.Choice who = choice("Character", "Yourself needs your own files; the others come with Glasune", 0, "Yourself", "Tung Tung Tung Sahur", "Big Guy", "Fat Guy");

	private final Setting.Range tall = range("Height", "170 cm is the usual one", 170, 150, 190, 1, " cm");
	private final Setting.Toggle hand = toggle("Arm in first person", "Your own arm instead of the block one", true);

	private final Setting.Toggle shared = toggle("Others see it", "For Yourself: sends your model, face included, to everyone with Glasune on Tide MC, and they could keep a copy. Everyone else there sees a figure of blocks in its colours. The characters are always seen", false);

	private Person() {
		super("My Model", "Turns you into a 3D model: your own, or one of the characters", Category.COSMETICS, false);
		action("Files", "person.bin and person.png in glasune-person. They stay on this computer unless you turn on Others see it", () -> "Folder", () -> {
			try {
				Files.createDirectories(folder());
				com.mojang.blaze3d.Blaze3D.openPath(folder());
			} catch (IOException e) {
				Halcyon.LOG.warn("No folder for the model", e);
			}
		});
	}

	static void register() {
		self = Modules.add(new Person());
	}

	private static Path folder() {
		return FabricLoader.getInstance().getConfigDir().resolve("glasune-person");
	}

	@Override
	protected void onEnable() {
		if (own == null) tried = false;
	}

	/** Switched on, and the model could be read. */
	public static boolean on() {
		if (self == null || !self.enabled()) return false;
		if (self.who.index > 0) return cast(self.who.index - 1) != null;
		if (!tried) {
			tried = true;
			try {
				own = Mesh.read(folder());
				own.ready("");
			} catch (Exception e) {
				Halcyon.LOG.warn("The model in {} could not be read", folder(), e);
				Toasts.fail(self.name, "no model in config/glasune-person");
			}
		}
		return own != null;
	}

	/** What you are drawn as; only after on(). */
	private static Mesh mine() {
		return self.who.index > 0 ? cast[self.who.index - 1] : own;
	}

	private static float height() {
		return self.tall.f() * (self.who.index > 0 ? SIZE[self.who.index - 1] : 1);
	}

	/** One of the characters, or null while it is still being read. */
	static Mesh cast(int which) {
		if (cast[which] != null || called[which]) return cast[which];
		called[which] = true;
		java.util.concurrent.CompletableFuture.supplyAsync(() -> {
			try (var picture = Person.class.getResourceAsStream("/assets/halcyon/person/" + CAST[which] + ".png")) {
				return Mesh.of(bytes(which, ".bin"), picture, 60000);
			} catch (IOException | RuntimeException e) {
				Halcyon.LOG.warn("The character {} could not be read", CAST[which], e);
				return null;
			}
		}).thenAcceptAsync(m -> {
			if (m == null) return;
			m.coarse = 2;
			m.paint();
			m.ready(CAST[which] + "_");
			cast[which] = m;
		}, Minecraft.getInstance());
		return null;
	}

	public static boolean prepare(int which) {
		return cast(which) != null;
	}

	private static byte[] bytes(int which, String end) throws IOException {
		try (var in = Person.class.getResourceAsStream("/assets/halcyon/person/" + CAST[which] + end)) {
			if (in == null) throw new IOException("missing");
			return in.readAllBytes();
		}
	}

	public static boolean replaces(int entity) {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && which(entity) != null;
	}

	/** The model this player is drawn as, or null. */
	private static Mesh which(int entity) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return null;
		if (entity == mc.player.getId()) {
			if (!on()) return null;
			Mesh m = mine();
			m.tall = height();
			return m;
		}
		if (!(mc.level.getEntity(entity) instanceof net.minecraft.world.entity.player.Player p)) return null;
		Path file = dev.halcyon.misc.Social.model(p.getUUID());
		if (file == null) return null;
		// These two are not for a real person, here as with your own.
		if (Emotes.of(entity) != null && (Emotes.of(entity).emote() == Emotes.Emote.TWERK || Emotes.of(entity).emote() == Emotes.Emote.BAD_DOG)) return null;
		Mesh m = other(file);
		if (m != null) m.tall = dev.halcyon.misc.Social.tall(p.getUUID());
		return m;
	}

	private static boolean use(AvatarRenderState s) {
		Mesh m = which(s.id);
		if (m != null) mesh = m;
		return m != null;
	}

	// ---- shared ones ----

	private static final int SHARED = 0x564D4431, AT_ONCE = 6;
	/** By their file, the one not seen for longest first. */
	private static final java.util.LinkedHashMap<Path, Mesh> OTHERS = new java.util.LinkedHashMap<>(8, 0.75F, true);
	private static final java.util.Set<Path> LOADING = new java.util.HashSet<>(), BROKEN = new java.util.HashSet<>();

	private static Mesh other(Path file) {
		Mesh have = OTHERS.get(file);
		if (have != null || BROKEN.contains(file) || LOADING.size() > 1 || !LOADING.add(file)) return have;
		java.util.concurrent.CompletableFuture.supplyAsync(() -> {
			try {
				return Mesh.unpack(Files.readAllBytes(file));
			} catch (IOException | RuntimeException e) {
				Halcyon.LOG.warn("A shared model could not be read: {}", e.toString());
				return null;
			}
		}).thenAcceptAsync(m -> {
			LOADING.remove(file);
			if (m == null) {
				BROKEN.add(file);
				return;
			}
			m.ready(file.getFileName().toString().substring(0, 16) + "_");
			OTHERS.put(file, m);
			// Not while the game may still draw it: only what nobody has asked for in a while goes.
			for (var i = OTHERS.values().iterator(); OTHERS.size() > AT_ONCE && i.hasNext(); ) {
				Mesh old = i.next();
				if (System.nanoTime() - old.asked < 5_000_000_000L) break;
				i.remove();
				old.release();
			}
		}, Minecraft.getInstance());
		return null;
	}

	private static String packed = "", packedName = "";
	private static Path packedFile;
	private static volatile boolean packing;

	/** Tells the others about your model, or that there is none (any more). */
	public static void share(dev.halcyon.misc.Link link) {
		if (self == null || packing) return;
		int who = self.who.index;
		if (!self.enabled() || who == 0 && !self.shared.on || !on()) {
			link.model("", null, 170);
			return;
		}
		packing = true;
		float tall = height();
		java.util.concurrent.CompletableFuture.runAsync(() -> {
			try {
				Path bin = folder().resolve("person.bin"), png = folder().resolve("person.png");
				String now = who > 0 ? CAST[who - 1] : Files.getLastModifiedTime(bin) + " " + Files.size(bin) + " " + Files.getLastModifiedTime(png) + " " + Files.size(png);
				if (!now.equals(packed)) {
					byte[] all = who > 0 ? pack(bytes(who - 1, ".bin"), bytes(who - 1, ".png")) : pack(Files.readAllBytes(bin), Files.readAllBytes(png));
					if (all.length > dev.halcyon.misc.Link.MOST_MODEL) throw new IOException("too large to share");
					Path to = Path.of(System.getProperty("user.home"), ".glasune", "own.model");
					Files.createDirectories(to.getParent());
					Files.write(to, all);
					packedFile = to;
					packedName = dev.halcyon.misc.Link.sha(all).substring(0, 40);
					packed = now;
				}
				Minecraft.getInstance().execute(() -> {
					if (self.enabled() && self.who.index == who && (who > 0 || self.shared.on)) link.model(packedName, packedFile, tall);
				});
			} catch (IOException | RuntimeException e) {
				Halcyon.LOG.warn("Your model could not be shared: {}", e.toString());
			} finally {
				packing = false;
			}
		});
	}

	/** The model as it is, the picture at half its size: enough for everybody who does not look out of its eyes. */
	private static byte[] pack(byte[] bin, byte[] png) throws IOException {
		var model = new java.io.ByteArrayOutputStream();
		try (var zip = new java.util.zip.GZIPOutputStream(model)) {
			zip.write(bin);
		}
		Path half = Files.createTempFile("glasune", ".png");
		try (var in = new java.io.ByteArrayInputStream(png); NativeImage whole = NativeImage.read(in)) {
			if (whole.getWidth() > 1024) try (NativeImage small = Mesh.half(whole)) {
				small.writeToFile(half);
			}
			else whole.writeToFile(half);
			byte[] picture = Files.readAllBytes(half);
			return ByteBuffer.allocate(8 + model.size() + picture.length).putInt(SHARED).putInt(model.size()).put(model.toByteArray()).put(picture).array();
		} finally {
			Files.deleteIfExists(half);
		}
	}

	// ---- the model ----

	private static final class Mesh {
		int count, quads;
		float tall = 170;
		/** 1 when its largest picture is half the size of your own. */
		int coarse;
		/** How far its back is behind the middle, in centimetres. */
		float deep;
		/** Everything but what it carries in its right hand; null when it carries nothing. */
		int[] bare;
		/** Its colours with the picture worked in, for where it is drawn without one. */
		int[] painted;
		long asked;
		final NativeImage[] image = new NativeImage[LEVELS];
		/** Several, because the game draws later than it asks, and the inventory shows you a second time. */
		final float[][] bent = new float[4][];
		int turn;
		float[] at, normal, weight, uv;
		int[] color, corner, limb;
		byte[] bone, part;
		final Vector3f[] joint = new Vector3f[BONES];
		final Vector3f palm = new Vector3f();
		final Identifier[] picture = new Identifier[LEVELS];
		final RenderType[] type = new RenderType[LEVELS];
		/** Quads of the left and the right arm with its sleeve, for first person. */
		final int[][] arm = new int[2][];

		static Mesh read(Path folder) throws IOException {
			try (var file = Files.newInputStream(folder.resolve("person.png"))) {
				return of(Files.readAllBytes(folder.resolve("person.bin")), file, 200000);
			}
		}

		/** Somebody else's: nothing in it is believed. */
		static Mesh unpack(byte[] all) throws IOException {
			ByteBuffer in = ByteBuffer.wrap(all);
			if (all.length < 64 || in.getInt() != SHARED) throw new IOException("not a shared model");
			int size = in.getInt(), from = 8 + size;
			if (size < 16 || size > all.length - 48) throw new IOException("the model is damaged");
			byte[] raw;
			try (var zip = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(all, 8, size))) {
				raw = zip.readNBytes(16 << 20);
			}
			in.order(ByteOrder.BIG_ENDIAN);
			int wide = in.getInt(from + 16), high = in.getInt(from + 20);
			if (in.getLong(from) != 0x89504E470D0A1A0AL || wide < 64 || high < 64 || wide > 2048 || high > 2048) throw new IOException("not a picture for a model");
			Mesh m = of(raw, new java.io.ByteArrayInputStream(all, from, all.length - from), 60000);
			m.coarse = wide <= 512 ? 2 : wide <= 1024 ? 1 : 0;
			return m;
		}

		private static Mesh of(byte[] raw, java.io.InputStream picture, int most) throws IOException {
			if (raw.length < 12) throw new IOException("not a model file");
			ByteBuffer in = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
			if (in.getInt() != 0x314D5056) throw new IOException("not a model file");
			Mesh m = new Mesh();
			m.count = in.getInt();
			m.quads = in.getInt();
			if (m.count < 1 || m.count > most || m.quads < 1 || m.quads > most || in.remaining() != (BONES + 1) * 12 + m.count * 49 + m.quads * 48) throw new IOException("the model file is damaged");
			for (int i = 0; i < BONES; i++) m.joint[i] = new Vector3f(in.getFloat(), in.getFloat(), in.getFloat());
			m.palm.set(in.getFloat(), in.getFloat(), in.getFloat());
			m.at = floats(in, m.count * 3);
			m.normal = floats(in, m.count * 3);
			m.color = ints(in, m.count);
			in.get(m.bone = new byte[m.count * 4]);
			m.weight = floats(in, m.count * 4);
			in.get(m.part = new byte[m.count]);
			m.corner = ints(in, m.quads * 4);
			m.uv = floats(in, m.quads * 8);
			// A spot nowhere would be a hole in the whole picture.
			for (float[] some : new float[][] {m.at, m.normal, m.weight, m.uv}) for (float f : some) if (!(Math.abs(f) < 1000)) throw new IOException("the model is damaged");
			for (Vector3f j : m.joint) if (!(j.length() < 1000)) throw new IOException("the model is damaged");
			if (!(m.palm.length() < 1000)) throw new IOException("the model is damaged");
			for (int v = 0; v < m.count; v++) {
				float w = 0;
				for (int k = 0; k < 4; k++) {
					if (m.weight[v * 4 + k] < 0) throw new IOException("the model is damaged");
					w += m.weight[v * 4 + k];
				}
				if (w < 0.5F || w > 1.5F) throw new IOException("the model is damaged");
			}
			for (byte b : m.bone) if (b < 0 || b >= BONES) throw new IOException("unknown bone");
			for (int c : m.corner) if (c < 0 || c >= m.count) throw new IOException("unknown vertex");
			for (int side = 0; side < 2; side++) {
				int want = side + 1, upper = side == 0 ? ARM_L : ARM_R;
				m.arm[side] = IntStream.range(0, m.quads).filter(q -> {
					for (int k = 0; k < 4; k++) if (!m.belongs(m.corner[q * 4 + k], want, upper)) return false;
					return true;
				}).toArray();
			}
			int[] bare = IntStream.range(0, m.quads).filter(q -> {
				int v = m.corner[q * 4];
				return m.part[v] != 2 || Math.abs(m.at[v * 3 + 2]) < 10;
			}).toArray();
			// A little is only a sleeve that stands out.
			if (m.quads - bare.length > 200) m.bare = bare;
			for (int v = 0; v < m.count; v++) if (m.part[v] == 3 && m.at[v * 3 + 1] > 110 && m.at[v * 3 + 1] < 140 && Math.abs(m.at[v * 3]) < 8) m.deep = Math.max(m.deep, -m.at[v * 3 + 2]);
			m.image[0] = NativeImage.read(picture);
			for (int i = 1; i < LEVELS; i++) m.image[i] = half(m.image[i - 1]);
			return m;
		}

		void paint() {
			painted = color.clone();
			NativeImage p = image[1];
			for (int i = 0; i < corner.length; i++) {
				int v = corner[i], t = p.getPixel(Mth.floor(uv[i * 2] * p.getWidth()) & p.getWidth() - 1, Mth.floor(uv[i * 2 + 1] * p.getHeight()) & p.getHeight() - 1) & 255, c = color[v];
				painted[v] = 0xFF000000 | (c >> 16 & 255) * t / 255 << 16 | (c >> 8 & 255) * t / 255 << 8 | (c & 255) * t / 255;
			}
		}

		/** Gives the pictures to the game, on its own thread. */
		void ready(String name) {
			for (int i = 0; i < LEVELS; i++) {
				NativeImage now = image[i];
				Identifier id = Identifier.fromNamespaceAndPath("halcyon", "person_" + name + i);
				Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "Glasune person", now));
				picture[i] = id;
				type[i] = Cosmetics.person(id);
				image[i] = null;
			}
		}

		void release() {
			for (Identifier id : picture) Minecraft.getInstance().getTextureManager().release(id);
		}

		private boolean belongs(int v, int want, int upper) {
			if (part[v] == want) return true;
			if (part[v] != 3) return false;
			float w = 0;
			for (int k = 0; k < 4; k++) if (bone[v * 4 + k] == upper) w += weight[v * 4 + k];
			return w > 0.55F;
		}

		private static float[] floats(ByteBuffer in, int n) {
			float[] out = new float[n];
			in.asFloatBuffer().get(out);
			in.position(in.position() + n * 4);
			return out;
		}

		private static int[] ints(ByteBuffer in, int n) {
			int[] out = new int[n];
			in.asIntBuffer().get(out);
			in.position(in.position() + n * 4);
			return out;
		}

		/** Smaller pictures for further away, or hair would flicker. */
		private static NativeImage half(NativeImage p) {
			int w = p.getWidth() / 2, h = p.getHeight() / 2;
			NativeImage out = new NativeImage(w, h, false);
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					int a = p.getPixel(x * 2, y * 2), b = p.getPixel(x * 2 + 1, y * 2), c = p.getPixel(x * 2, y * 2 + 1), d = p.getPixel(x * 2 + 1, y * 2 + 1), v = 0;
					for (int s = 0; s < 32; s += 8) v |= ((a >>> s & 255) + (b >>> s & 255) + (c >>> s & 255) + (d >>> s & 255) + 2 >> 2) << s;
					out.setPixel(x, y, v);
				}
			}
			return out;
		}
	}

	// ---- the bones ----

	private static final Quaternionf[] TURN = new Quaternionf[BONES];
	private static final Vector3f[] PLACE = new Vector3f[BONES];

	static {
		for (int i = 0; i < BONES; i++) {
			TURN[i] = new Quaternionf();
			PLACE[i] = new Vector3f();
		}
	}

	/** From the game's axes (y down, z back) to the model's, and the other way round. */
	private static Quaternionf flip(Quaternionf q) {
		return q.set(q.x, -q.y, -q.z, q.w);
	}

	private static Quaternionf turn(ModelPart p) {
		return flip(new Quaternionf().rotationZYX(p.zRot, p.yRot, p.xRot));
	}

	private static Quaternionf bend(ModelPart p) {
		Quaternionf q = ((Limb) (Object) p).halcyon$turn();
		return q == null ? new Quaternionf() : flip(new Quaternionf(q));
	}

	private static Vector3f from(int bone, int parent, Vector3f out) {
		return TURN[parent].transform(out.set(mesh.joint[bone]).sub(mesh.joint[parent])).add(PLACE[parent]);
	}

	private static void place() {
		for (int b = 1; b < BONES; b++) from(b, PARENT[b], PLACE[b]);
	}

	/** Takes over the pose the game (or an emote) has given the block figure. */
	private static void bones(HumanoidModel<?> m, AvatarRenderState s) {
		boolean dancing = Limb.bent(m.body), lying = s.isFallFlying || s.isVisuallySwimming;
		Quaternionf head = turn(m.head), body = turn(m.body), hips = new Quaternionf(body).mul(bend(m.body));
		ModelPart[] arms = {m.rightArm, m.leftArm}, legs = {m.rightLeg, m.leftLeg};
		TURN[HIPS].set(hips);
		TURN[CHEST].set(body);
		TURN[HEAD].set(head);
		float stride = Math.min(1, s.walkAnimationSpeed), phase = s.walkAnimationPos * 0.6662F;
		boolean busy = s.currentSwing != null && s.swingAnimation > 0 || s.isUsingItem;
		for (int i = 0; i < 2; i++) {
			// The block arms hang straight down; these hang a little away from the body.
			float side = i == 0 ? 1 : -1;
			Quaternionf arm = turn(arms[i]), fore = new Quaternionf(arm), rest = new Quaternionf().rotationZ(side * (OUT - 0.10F));
			if (dancing) fore.mul(bend(arms[i]));
			else fore.rotateX(-(0.18F + (busy ? 0 : 0.40F * stride)));
			TURN[ARM_R + i * 2].set(arm).mul(rest);
			TURN[ARM_R + i * 2 + 1].set(fore).mul(rest);
			// The block legs swing almost into the splits; a person's do not.
			float swing = legs[i].xRot;
			if (!dancing && !lying && !s.isPassenger) legs[i].xRot *= 0.62F;
			Quaternionf thigh = turn(legs[i]), shin;
			legs[i].xRot = swing;
			if (dancing) shin = new Quaternionf(thigh).mul(bend(legs[i]));
			else {
				// Knees: the foot that swings forward is lifted, a sneaking or sitting body bends both.
				float knee = lying ? 0.10F : s.isPassenger ? 1.25F : stride * Math.max(0, Mth.sin(phase + 0.6F + i * Mth.PI)) * 1.05F + 0.05F;
				if (!lying && !s.isPassenger) thigh.rotateX(-0.30F * knee);
				if (s.isCrouching) {
					thigh.rotateX(-0.52F);
					knee += 1.24F;
				}
				shin = new Quaternionf(thigh).rotateX(knee);
			}
			TURN[LEG_R + i * 2].set(thigh);
			TURN[LEG_R + i * 2 + 1].set(shin);
		}
		float x = (m.rightLeg.x + m.leftLeg.x) / 2, y = (m.rightLeg.y + m.leftLeg.y) / 2 - 12, z = (m.rightLeg.z + m.leftLeg.z) / 2;
		if (s.isCrouching && !dancing) z *= 0.4F;
		PLACE[HIPS].set(mesh.joint[HIPS]).add(x * 5.6F, -y * 7.33F, -z * 5.6F);
		place();
		if (!lying && !s.isPassenger && y < 5.5F) {
			// Whichever foot is lower stands as high as the block figure's lower foot does.
			float lift = 0;
			if (dancing) {
				float low = -99;
				for (ModelPart leg : legs) {
					Vector3f foot = new Quaternionf().rotationZYX(leg.zRot, leg.yRot, leg.xRot).mul(((Limb) (Object) leg).halcyon$turn() == null ? new Quaternionf() : ((Limb) (Object) leg).halcyon$turn()).transform(new Vector3f(0, 6, 0));
					foot.add(new Quaternionf().rotationZYX(leg.zRot, leg.yRot, leg.xRot).transform(new Vector3f(0, 6, 0)));
					low = Math.max(low, leg.y + foot.y);
				}
				lift = Math.max(0, 24 - low) * 5.6F;
			}
			float ankle = 8.5F, low = Math.min(foot(LEG_R + 1), foot(LEG_L + 1));
			PLACE[HIPS].y += ankle + lift - low;
			place();
		}
		if (dancing) for (int i = 0; i < 2; i++) reach(m, arms[i], ARM_R + i * 2, i == 0 ? -1 : 1);
		place();
	}

	private static float foot(int shin) {
		return TURN[shin].transform(new Vector3f(0.2F, -39, -1.8F)).y + PLACE[shin].y;
	}

	/** A hand the dance holds to the block head goes to the same spot on this one: two bones, the elbow stays on its side. */
	private static void reach(HumanoidModel<?> m, ModelPart arm, int upper, float side) {
		Quaternionf q = turn(arm), low = new Quaternionf(q).mul(bend(arm));
		Vector3f hand = new Vector3f(arm.x - m.head.x, -(arm.y - m.head.y), -(arm.z - m.head.z)).add(q.transform(new Vector3f(0, -4, 0))).add(low.transform(new Vector3f(0, -6, 0)));
		turn(m.head).conjugate().transform(hand).sub(0, 4, 0);
		float w = Mth.clamp((10 - hand.length()) / 3.5F, 0, 1);
		if (w <= 0) return;
		w *= w * (3 - 2 * w);
		Vector3f goal = TURN[HEAD].transform(new Vector3f(hand.x * 2.0F, hand.y * 2.6F + 15.5F, hand.z * 2.5F + 2.4F)).add(PLACE[HEAD]);
		Vector3f bone = new Vector3f(mesh.joint[upper + 1]).sub(mesh.joint[upper]), shoulder = PLACE[upper];
		float one = bone.length(), two = 31;
		Vector3f elbow = TURN[upper].transform(new Vector3f(bone)).add(shoulder), wrist = TURN[upper + 1].transform(new Vector3f(bone).mul(two / one)).add(elbow);
		Vector3f pole = new Vector3f(shoulder).add(wrist).mul(-0.5F).add(elbow).add(side * 0.75F, -1.5F, 0);
		Vector3f way = goal.sub(wrist).mul(w).add(wrist).sub(shoulder);
		float far = Mth.clamp(way.length(), Math.abs(one - two) + 0.5F, one + two - 0.5F);
		way.normalize();
		pole.sub(new Vector3f(way).mul(pole.dot(way))).normalize();
		float along = (one * one - two * two + far * far) / (2 * far);
		Vector3f bent = new Vector3f(way).mul(along).add(pole.mul((float) Math.sqrt(Math.max(0, one * one - along * along)))).add(shoulder);
		TURN[upper].premul(new Quaternionf().rotationTo(elbow.sub(shoulder), new Vector3f(bent).sub(shoulder)));
		TURN[upper + 1].premul(new Quaternionf().rotationTo(TURN[upper + 1].transform(new Vector3f(bone)), way.mul(far).add(shoulder).sub(bent)));
	}

	// ---- the skin ----

	private static float[] skin() {
		Mesh m = mesh;
		m.turn = (m.turn + 1) % m.bent.length;
		m.asked = System.nanoTime();
		if (m.bent[m.turn] == null) m.bent[m.turn] = new float[m.count * 6];
		return skin(m, m.bent[m.turn]);
	}

	private static float[] skin(Mesh m, float[] out) {
		float[] real = new float[BONES * 4], dual = new float[BONES * 4];
		for (int b = 0; b < BONES; b++) {
			Quaternionf q = TURN[b];
			Vector3f t = q.transform(new Vector3f(m.joint[b])).negate().add(PLACE[b]);
			int i = b * 4;
			real[i] = q.x;
			real[i + 1] = q.y;
			real[i + 2] = q.z;
			real[i + 3] = q.w;
			dual[i] = 0.5F * (t.x * q.w + t.y * q.z - t.z * q.y);
			dual[i + 1] = 0.5F * (t.y * q.w + t.z * q.x - t.x * q.z);
			dual[i + 2] = 0.5F * (t.z * q.w + t.x * q.y - t.y * q.x);
			dual[i + 3] = -0.5F * (t.x * q.x + t.y * q.y + t.z * q.z);
		}
		int pieces = 8;
		IntStream.range(0, pieces).parallel().forEach(p -> skin(m, real, dual, out, (int) ((long) m.count * p / pieces), (int) ((long) m.count * (p + 1) / pieces)));
		return out;
	}

	private static void skin(Mesh m, float[] real, float[] dual, float[] out, int from, int to) {
		for (int v = from; v < to; v++) {
			int a = m.bone[v * 4] * 4;
			float ax = real[a], ay = real[a + 1], az = real[a + 2], aw = real[a + 3], x = 0, y = 0, z = 0, w = 0, dx = 0, dy = 0, dz = 0, dw = 0;
			for (int k = 0; k < 4; k++) {
				float f = m.weight[v * 4 + k];
				if (f == 0) continue;
				int b = m.bone[v * 4 + k] * 4;
				// The short way round.
				if (ax * real[b] + ay * real[b + 1] + az * real[b + 2] + aw * real[b + 3] < 0) f = -f;
				x += f * real[b];
				y += f * real[b + 1];
				z += f * real[b + 2];
				w += f * real[b + 3];
				dx += f * dual[b];
				dy += f * dual[b + 1];
				dz += f * dual[b + 2];
				dw += f * dual[b + 3];
			}
			float n = 1 / (float) Math.sqrt(x * x + y * y + z * z + w * w);
			x *= n;
			y *= n;
			z *= n;
			w *= n;
			dx *= n;
			dy *= n;
			dz *= n;
			dw *= n;
			float px = m.at[v * 3], py = m.at[v * 3 + 1], pz = m.at[v * 3 + 2], nx = m.normal[v * 3], ny = m.normal[v * 3 + 1], nz = m.normal[v * 3 + 2];
			float cx = y * pz - z * py + w * px, cy = z * px - x * pz + w * py, cz = x * py - y * px + w * pz;
			int o = v * 6;
			out[o] = px + 2 * (y * cz - z * cy + w * dx - dw * x + y * dz - z * dy);
			out[o + 1] = py + 2 * (z * cx - x * cz + w * dy - dw * y + z * dx - x * dz);
			out[o + 2] = pz + 2 * (x * cy - y * cx + w * dz - dw * z + x * dy - y * dx);
			cx = y * nz - z * ny + w * nx;
			cy = z * nx - x * nz + w * ny;
			cz = x * ny - y * nx + w * nz;
			out[o + 3] = nx + 2 * (y * cz - z * cy);
			out[o + 4] = ny + 2 * (z * cx - x * cz);
			out[o + 5] = nz + 2 * (x * cy - y * cx);
		}
	}

	private static float unit() {
		return UNIT * mesh.tall / 170;
	}

	private static void draw(Mesh m, float[] at, int[] quads, float unit, float up, PoseStack.Pose pose, VertexConsumer out, int light, boolean hurt) {
		Vector3f p = new Vector3f(), n = new Vector3f();
		int total = quads == null ? m.quads : quads.length;
		for (int i = 0; i < total; i++) {
			int q = quads == null ? i : quads[i];
			for (int k = 0; k < 4; k++) {
				int v = m.corner[q * 4 + k], o = v * 6, c = m.color[v], t = q * 8 + k * 2;
				if (hurt) c = c & 0xFFFF0000 | (c >> 8 & 255) * 5 / 9 << 8 | (c & 255) * 5 / 9;
				pose.pose().transformPosition(p.set(at[o] * unit, up - at[o + 1] * unit, -at[o + 2] * unit));
				pose.transformNormal(n.set(at[o + 3], -at[o + 4], -at[o + 5]), n);
				out.addVertex(p.x, p.y, p.z, c, m.uv[t], m.uv[t + 1], OverlayTexture.NO_OVERLAY, light, n.x, n.y, n.z);
			}
		}
	}

	static void submit(HumanoidModel<?> model, PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState s) {
		if (!use(s)) return;
		Mesh m = mesh;
		bones(model, s);
		float[] at = skin();
		float unit = unit(), far = (float) Math.sqrt(s.distanceToCameraSq);
		int level = Mth.clamp((int) (Math.log(Math.max(1, far * 2.3F)) / Math.log(2)) - m.coarse, 0, LEVELS - 1);
		boolean hurt = s.hasRedOverlay;
		int[] quads = s.rightHandItemState.isEmpty() ? null : m.bare;
		pose.pushPose();
		model.root().translateAndRotate(pose);
		out.submitCustomGeometry(pose, m.type[level], (where, vertices) -> draw(m, at, quads, unit, 1.5F, where, vertices, light, hurt));
		pose.popPose();
	}

	/** Puts things that are made for a part of the block figure on this body: a bone, and a spot on it at rest. */
	private static void frame(PoseStack pose, int bone, Quaternionf rest, float x, float y, float z) {
		Vector3f at = TURN[bone].transform(new Vector3f(x, y, z).sub(mesh.joint[bone])).add(PLACE[bone]).mul(unit());
		pose.translate(at.x, 1.5F - at.y, -at.z);
		pose.rotate(flip(new Quaternionf(TURN[bone]).mul(rest)));
	}

	/** Where the game puts a held item; it expects the hand ten pixels below the shoulder. */
	public static void hand(HumanoidModel<?> model, AvatarRenderState s, boolean left, PoseStack pose) {
		if (!use(s)) return;
		bones(model, s);
		model.root().translateAndRotate(pose);
		frame(pose, left ? ARM_L + 1 : ARM_R + 1, new Quaternionf().rotationZ(left ? OUT : -OUT), left ? mesh.palm.x : -mesh.palm.x, mesh.palm.y, mesh.palm.z);
		pose.translate(0, -0.625F, 0);
	}

	/** For headwear, which sits half a block above the neck of the block figure. */
	static void head(HumanoidModel<?> model, AvatarRenderState s, PoseStack pose) {
		if (!use(s)) return;
		bones(model, s);
		frame(pose, HEAD, new Quaternionf(), 0, 171, -1);
		pose.translate(0, 0.5F, 0);
	}

	static void back(HumanoidModel<?> model, AvatarRenderState s, PoseStack pose) {
		if (!use(s)) return;
		bones(model, s);
		frame(pose, CHEST, new Quaternionf(), 0, 146, -1 - Math.max(0, mesh.deep - 14));
	}

	// ---- on a stage of its own, for the finishers ----

	/** Angles of a pose: up in cm (from its feet, or of the hips when LOOSE), then in radians; arms count forward, out and up at the elbow. */
	public static final int UP = 0, LEAN = 1, CHEST_LEAN = 2, TWIST = 3, NOD = 4, RIGHT = 5, LEFT = 9, THIGH_R = 13, KNEE_R = 14, THIGH_L = 15, KNEE_L = 16, LOOSE = 17, POSE = 18;
	private static float[] stage = new float[0];
	private static double[] set = new double[0];
	private static int[] lit = new int[0];

	/** Draws a character on the ground at a place. Flat squeezes it, 1 is as it is. False while it is still being read. */
	public static boolean stage(int which, float[] pose, double x, double y, double z, double yaw, double scale, double flat) {
		Mesh m = cast(which);
		if (m == null) return false;
		mesh = m;
		TURN[HIPS].rotationX(pose[LEAN]);
		TURN[CHEST].set(TURN[HIPS]).rotateY(pose[TWIST]).rotateX(pose[CHEST_LEAN]);
		TURN[HEAD].set(TURN[CHEST]).rotateY(-pose[TWIST] * 0.7F).rotateX(pose[NOD]);
		for (int i = 0; i < 2; i++) {
			float side = i == 0 ? 1 : -1;
			int a = i == 0 ? RIGHT : LEFT, l = i == 0 ? THIGH_R : THIGH_L;
			Quaternionf rest = new Quaternionf().rotationZ(side * OUT), arm = new Quaternionf(TURN[CHEST]).rotateX(-pose[a]).rotateZ(-side * pose[a + 1]);
			TURN[ARM_R + i * 2].set(arm).mul(rest);
			TURN[ARM_R + i * 2 + 1].set(arm).rotateX(-pose[a + 2]).rotateZ(-side * pose[a + 3]).mul(rest);
			TURN[LEG_R + i * 2].set(TURN[HIPS]).rotateX(-pose[l]);
			TURN[LEG_R + i * 2 + 1].set(TURN[LEG_R + i * 2]).rotateX(pose[l + 1]);
		}
		PLACE[HIPS].set(m.joint[HIPS]);
		if (pose[LOOSE] > 0) PLACE[HIPS].y = 0;
		place();
		PLACE[HIPS].y += pose[UP] + (pose[LOOSE] > 0 ? 0 : 8.5F - Math.min(foot(LEG_R + 1), foot(LEG_L + 1)));
		place();
		if (stage.length < m.count * 6) stage = new float[m.count * 6];
		float[] at = skin(m, stage);
		double tall = scale * SIZE[which] * 0.01 * flat, wide = scale * SIZE[which] * 0.01 / Math.sqrt(flat), sin = Math.sin(yaw), cos = Math.cos(yaw);
		var level = Minecraft.getInstance().level;
		double day = 0.35 + 0.65 * level.getMaxLocalRawBrightness(net.minecraft.core.BlockPos.containing(x, y + 1, z)) / 15.0;
		if (set.length < m.count * 6) {
			set = new double[m.count * 6];
			lit = new int[m.count];
		}
		double[] put = set;
		int[] color = lit;
		int pieces = 8;
		IntStream.range(0, pieces).parallel().forEach(piece -> {
			for (int v = (int) ((long) m.count * piece / pieces), end = (int) ((long) m.count * (piece + 1) / pieces); v < end; v++) {
				int o = v * 6, c = m.painted[v];
				double nx = at[o + 3] * cos + at[o + 5] * sin, nz = -at[o + 3] * sin + at[o + 5] * cos;
				put[o] = x + (at[o] * cos + at[o + 2] * sin) * wide;
				put[o + 1] = y + at[o + 1] * tall;
				put[o + 2] = z + (-at[o] * sin + at[o + 2] * cos) * wide;
				put[o + 3] = nx;
				put[o + 4] = at[o + 4];
				put[o + 5] = nz;
				double shade = day * Mth.clamp(0.68 + 0.30 * at[o + 4] + 0.10 * nx + 0.06 * nz, 0.34, 1);
				color[v] = 0xFF000000 | (int) ((c >> 16 & 255) * shade) << 16 | (int) ((c >> 8 & 255) * shade) << 8 | (int) ((c & 255) * shade);
			}
		});
		for (int q = 0; q < m.quads; q++) {
			int o = m.corner[q * 4] * 6;
			// Moved back a little: another corner can still be seen when the first just cannot.
			if (!dev.halcyon.render.World3D.faces(put[o] - put[o + 3] * 1.4, put[o + 1] - put[o + 4] * 1.4, put[o + 2] - put[o + 5] * 1.4, put[o + 3], put[o + 4], put[o + 5])) continue;
			for (int k = 0; k < 4; k++) {
				int v = m.corner[q * 4 + k];
				o = v * 6;
				dev.halcyon.render.World3D.solid(put[o], put[o + 1], put[o + 2], color[v]);
			}
		}
		return true;
	}

	/** Your arm in first person. False leaves it to the game. */
	public static boolean arm(PoseStack pose, SubmitNodeCollector out, int light, boolean left) {
		if (!on() || !self.hand.on) return false;
		Mesh m = mesh = mine();
		int upper = left ? ARM_L : ARM_R;
		for (int b = 0; b < BONES; b++) {
			TURN[b].rotationZ((left ? -1 : 1) * OUT);
			PLACE[b].set(m.joint[b]).sub(m.joint[upper]);
			TURN[b].transform(PLACE[b]);
		}
		float[] at = skin();
		float unit = UNIT * 1.12F, down = -TURN[0].transform(new Vector3f(left ? m.palm.x : -m.palm.x, m.palm.y, m.palm.z).sub(m.joint[upper])).y * unit;
		pose.pushPose();
		pose.translate((left ? 5.5F : -5.5F) / 16, 2 / 16F + 0.60F - down, 0);
		pose.rotate(new Quaternionf().rotationZ(left ? -0.1F : 0.1F));
		out.submitCustomGeometry(pose, m.type[1], (where, vertices) -> draw(m, at, m.arm[left ? 0 : 1], unit, 0, where, vertices, light, false));
		pose.popPose();
		return true;
	}
}
