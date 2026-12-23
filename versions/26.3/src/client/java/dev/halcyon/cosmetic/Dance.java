package dev.halcyon.cosmetic;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.halcyon.Halcyon;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * An animation made in Blender (tools/emotes.py): for every frame and each of the six parts a place, a turn, and how
 * the half beyond the elbow, knee or waist is turned against it.
 */
final class Dance {
	private static final int EACH = 11;
	private final float fps;
	private final float[][] frames;

	private Dance(float fps, float[][] frames) {
		this.fps = fps;
		this.frames = frames;
	}

	static Dance load(String name) {
		try (var in = new InputStreamReader(Dance.class.getResourceAsStream("/assets/halcyon/emotes/" + name + ".json"), StandardCharsets.UTF_8)) {
			JsonObject all = JsonParser.parseReader(in).getAsJsonObject();
			JsonArray rows = all.getAsJsonArray("frames");
			float[][] out = new float[rows.size()][];
			for (int i = 0; i < out.length; i++) {
				JsonArray row = rows.get(i).getAsJsonArray();
				out[i] = new float[row.size()];
				for (int k = 0; k < out[i].length; k++) out[i][k] = row.get(k).getAsInt() / 1000F;
			}
			return new Dance(all.get("fps").getAsFloat(), out);
		} catch (Exception e) {
			Halcyon.LOG.warn("Emote {} did not load", name, e);
			return new Dance(1, new float[0][]);
		}
	}

	private static Quaternionf turn(float[] a, float[] b, int i, float k) {
		return new Quaternionf(a[i], a[i + 1], a[i + 2], a[i + 3]).normalize().slerp(new Quaternionf(b[i], b[i + 1], b[i + 2], b[i + 3]).normalize(), k);
	}

	/** @param weight 0 leaves the pose the game chose, 1 is only the dance */
	void pose(HumanoidModel<?> m, float seconds, float weight) {
		if (frames.length == 0) return;
		float at = seconds * fps % frames.length, k = at - (int) at;
		float[] a = frames[(int) at], b = frames[((int) at + 1) % frames.length];
		ModelPart root = m.root();
		float keep = 1 - weight;
		root.x *= keep;
		root.y *= keep;
		root.z *= keep;
		root.xRot *= keep;
		root.yRot *= keep;
		root.zRot *= keep;
		ModelPart[] parts = {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg};
		Vector3f euler = new Vector3f();
		for (int i = 0; i < 6; i++) {
			ModelPart p = parts[i];
			int o = i * EACH;
			p.x += (a[o] + (b[o] - a[o]) * k - p.x) * weight;
			p.y += (a[o + 1] + (b[o + 1] - a[o + 1]) * k - p.y) * weight;
			p.z += (a[o + 2] + (b[o + 2] - a[o + 2]) * k - p.z) * weight;
			new Quaternionf().rotationZYX(p.zRot, p.yRot, p.xRot).slerp(turn(a, b, o + 3, k), weight).getEulerAnglesZYX(euler);
			p.xRot = euler.x;
			p.yRot = euler.y;
			p.zRot = euler.z;
			if (i > 0) Limb.bend(p, new Quaternionf().slerp(turn(a, b, o + 7, k), weight), i == 2 || i == 3 ? 4 : 6);
		}
	}

	static void straighten(HumanoidModel<?> m) {
		if (!Limb.bent(m.body)) return;
		for (ModelPart p : new ModelPart[] {m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg}) Limb.bend(p, null, 0);
	}
}
