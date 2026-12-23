package dev.halcyon.mixin;

import dev.halcyon.combat.AutoDrain;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
	@Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"))
	private void halcyon$changed(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
		AutoDrain.changed((ClientLevel) (Object) this, pos, state);
	}
}
