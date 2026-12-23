package dev.halcyon.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Arms, legs and torsos that bend in the middle. Every box of the part is cut into strips that follow a curve. */
public interface Limb {
	/** Half the length of the curve, in pixels, and how many strips it is made of. */
	float R = 2;
	int STRIPS = 6;

	/** @param turn how the half beyond the joint is turned, or null for a straight part */
	void halcyon$bend(Quaternionf turn, float joint);

	boolean halcyon$bent();

	Quaternionf halcyon$turn();

	static void bend(ModelPart part, Quaternionf turn, float joint) {
		// Sleeves, trousers and jackets lie over the limb and go with it.
		for (ModelPart p : part.getAllParts()) if (p == part || p.x == 0 && p.y == 0 && p.z == 0) ((Limb) (Object) p).halcyon$bend(turn, joint);
	}

	static boolean bent(ModelPart part) {
		return ((Limb) (Object) part).halcyon$bent();
	}

	static void draw(List<ModelPart.Cube> cubes, Quaternionf turn, float joint, PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int color) {
		Quaternionf part = new Quaternionf();
		Vector3f at = new Vector3f(), n = new Vector3f(), end = turn.transform(new Vector3f(0, R, 0));
		for (ModelPart.Cube cube : cubes) {
			for (ModelPart.Polygon side : cube.polygons) {
				ModelPart.Vertex[] v = side.vertices();
				float top = Float.MAX_VALUE, low = -Float.MAX_VALUE;
				for (ModelPart.Vertex a : v) {
					top = Math.min(top, a.y());
					low = Math.max(low, a.y());
				}
				float from = top;
				for (int s = 0; s <= STRIPS + 1; s++) {
					float to = s > STRIPS ? low : Math.min(low, Math.max(top, joint - R + 2 * R * s / STRIPS));
					boolean flat = low - top < 0.001F;
					if (!flat && to - from < 0.001F) continue;
					for (int i = 0; i < 4; i++) {
						ModelPart.Vertex a = v[i], b = v[(i + 1) % 4];
						if (Math.abs(b.y() - a.y()) < 0.001F) b = v[(i + 3) % 4];
						float y = flat ? a.y() : a.y() < (top + low) / 2 ? from : to, k = flat ? 0 : (y - a.y()) / (b.y() - a.y());
						float f = Math.max(0, Math.min(1, (y - joint + R) / (2 * R)));
						part.identity().slerp(turn, f);
						if (f <= 0) at.set(a.x(), y, a.z());
						else if (f >= 1) part.transform(at.set(a.x(), y - joint, a.z())).add(0, joint, 0);
						else {
							// The middle runs along a curve that leaves one half and meets the other without a corner.
							float g = 1 - f;
							part.transform(at.set(a.x(), 0, a.z())).add(f * f * end.x, joint - g * g * R + f * f * end.y, f * f * end.z);
						}
						pose.pose().transformPosition(at.div(16));
						pose.transformNormal(part.transform(n.set(side.normal())), n);
						out.addVertex(at.x, at.y, at.z, color, a.u() + (b.u() - a.u()) * k, a.v() + (b.v() - a.v()) * k, overlay, light, n.x, n.y, n.z);
					}
					from = to;
					if (flat) break;
				}
			}
		}
	}
}
