package dev.halcyon.test.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MouseHandler.class)
public interface MouseAccessor {
	@Accessor("xpos")
	void glasune$x(double x);

	@Accessor("ypos")
	void glasune$y(double y);
}
