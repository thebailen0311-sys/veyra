package dev.halcyon.mixin;

import dev.halcyon.hud.Tps;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
	@Inject(method = "handleSetTime", at = @At("TAIL"))
	private void halcyon$clock(ClientboundSetTimePacket packet, CallbackInfo ci) {
		Tps.heard(packet.gameTime());
	}

	@Inject(method = "handleEntityEvent", at = @At("TAIL"))
	private void halcyon$sign(ClientboundEntityEventPacket packet, CallbackInfo ci) {
		if (Minecraft.getInstance().level != null) dev.halcyon.visual.Kills.sign(packet.getEntity(Minecraft.getInstance().level), packet.getEventId());
	}

	@Inject(method = "handleSystemChat", at = @At("TAIL"))
	private void halcyon$told(ClientboundSystemChatPacket packet, CallbackInfo ci) {
		dev.halcyon.visual.Kills.hear(packet.content().getString());
	}
}
