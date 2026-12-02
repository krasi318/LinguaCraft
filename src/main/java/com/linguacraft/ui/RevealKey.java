package com.linguacraft.ui;

import com.linguacraft.dictionary.DictionaryKey;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * Hold H (rebindable) to see the hidden name in hide and reverse mode.
 * Works in the world and inside inventories, where normal key bindings are paused.
 */
public final class RevealKey {
	public static final KeyMapping REVEAL = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.linguacraft.reveal", InputConstants.Type.KEYBOARD, InputConstants.KEY_H, DictionaryKey.CATEGORY));

	private static boolean forTests;

	private RevealKey() {
	}

	/** Loads the class, which registers the key. */
	public static void register() {
	}

	/** True while the reveal key is held. Call on the game thread. */
	public static boolean isHeld() {
		if (forTests) {
			return true;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (!minecraft.isSameThread()) {
			return false;
		}
		InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(REVEAL);
		if (key.getType() == InputConstants.Type.KEYBOARD && key.getValue() != InputConstants.UNKNOWN.getValue()) {
			return InputConstants.isKeyDown(key.getValue());
		}
		return REVEAL.isDown();
	}

	/** Lets the automated tests "hold" the key. */
	public static void holdForTests(boolean held) {
		forTests = held;
	}
}
