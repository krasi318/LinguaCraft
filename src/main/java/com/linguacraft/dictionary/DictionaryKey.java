package com.linguacraft.dictionary;

import com.linguacraft.LinguaCraftClient;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/** The key that opens the dictionary: J by default, rebindable under Options → Controls → Key Binds → LinguaCraft. */
public final class DictionaryKey {
	public static final KeyMapping.Category CATEGORY =
			KeyMapping.Category.register(Identifier.fromNamespaceAndPath(LinguaCraftClient.MOD_ID, "main"));

	public static final KeyMapping OPEN = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.linguacraft.dictionary", InputConstants.Type.KEYBOARD, InputConstants.KEY_J, CATEGORY));

	private DictionaryKey() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			while (OPEN.consumeClick()) {
				if (minecraft.player != null && minecraft.gui.screen() == null) {
					minecraft.gui.setScreen(new DictionaryScreen());
				}
			}
		});
	}
}
