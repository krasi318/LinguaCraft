package com.linguacraft.lang;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;

/** Finds the translation key that names a game object. */
public final class TranslationKeys {
	private TranslationKeys() {
	}

	/**
	 * The key for an item stack's own name, ignoring any name given with an anvil or name tag.
	 * Uses the stack's item-name component where it is a plain translation (so e.g. potions get
	 * their specific name), otherwise the item's description id.
	 */
	public static String of(ItemStack stack) {
		Component itemName = stack.getItemName();
		if (itemName.getContents() instanceof TranslatableContents translatable && translatable.getArgs().length == 0) {
			return translatable.getKey();
		}
		return stack.getItem().getDescriptionId();
	}
}
