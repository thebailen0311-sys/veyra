package dev.halcyon.mixin;

import dev.halcyon.misc.Social;
import net.minecraft.client.Options;
import net.minecraft.server.level.ClientInformation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Options.class)
abstract class OptionsMixin {
	/** On the home server only, see Layers. */
	@Inject(method = "buildPlayerInformation", at = @At("RETURN"), cancellable = true)
	private void halcyon$layers(CallbackInfoReturnable<ClientInformation> cir) {
		ClientInformation i = cir.getReturnValue();
		int layers = Social.layers(i.modelCustomisation());
		if (layers != i.modelCustomisation()) cir.setReturnValue(new ClientInformation(i.language(), i.viewDistance(), i.chatVisibility(), i.chatColors(), layers, i.mainHand(), i.textFilteringEnabled(), i.allowsListing(), i.particleStatus()));
	}
}
