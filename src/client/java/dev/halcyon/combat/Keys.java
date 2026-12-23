package dev.halcyon.combat;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** The real state of the keyboard and mouse, underneath whatever we press for you. */
public final class Keys {
	private static final Minecraft mc = Minecraft.getInstance();

	private Keys() {
	}

	/** Whether the player's finger is really on the key, whatever we did to it. */
	public static boolean held(KeyMapping key) {
		InputConstants.Key bound = InputConstants.getKey(key.saveString());
		if (bound.getType() == InputConstants.Type.MOUSE) {
			return bound.getValue() == 0 ? mc.mouseHandler.isLeftPressed() : bound.getValue() == 1 && mc.mouseHandler.isRightPressed();
		}
		return bound.getValue() > 0 && InputConstants.isKeyDown(mc.getWindow(), bound.getValue());
	}

	/** One press of a key, handled where the game handles yours. */
	public static void press(KeyMapping key) {
		KeyMapping.click(net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.getBoundKeyOf(key));
	}
}
