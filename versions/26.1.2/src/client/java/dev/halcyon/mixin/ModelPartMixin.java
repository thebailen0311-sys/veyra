package dev.halcyon.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.halcyon.cosmetic.Limb;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Runs before other mods that draw model parts their own way, and only for parts that are bent right now. */
@Mixin(value = ModelPart.class, priority = 500)
abstract class ModelPartMixin implements Limb {
	@Shadow
	@Final
	private List<ModelPart.Cube> cubes;
	@Unique
	private Quaternionf halcyon$turn;
	@Unique
	private float halcyon$joint;

	@Override
	public void halcyon$bend(Quaternionf turn, float joint) {
		halcyon$turn = turn;
		halcyon$joint = joint;
	}

	@Override
	public boolean halcyon$bent() {
		return halcyon$turn != null;
	}

	@Override
	public Quaternionf halcyon$turn() {
		return halcyon$turn;
	}

	@Inject(method = "compile", at = @At("HEAD"), cancellable = true)
	private void halcyon$bends(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int color, CallbackInfo ci) {
		if (halcyon$turn == null) return;
		Limb.draw(cubes, halcyon$turn, halcyon$joint, pose, out, light, overlay, color);
		ci.cancel();
	}
}
