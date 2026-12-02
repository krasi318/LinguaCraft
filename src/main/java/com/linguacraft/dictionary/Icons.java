package com.linguacraft.dictionary;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.Block;

import java.util.HashMap;
import java.util.Map;

/**
 * The icon for each word: the item itself, a block's item, or a mob's spawn egg (else an item with the
 * same name, e.g. a minecart or boat). Built once from the game's registries, so modded things work too.
 */
final class Icons {
	private static Map<String, ItemStack> icons;

	private Icons() {
	}

	/** The icon for a translation key, or an empty stack if nothing fits (e.g. water, lightning). */
	static ItemStack of(String key) {
		if (icons == null) {
			icons = build();
		}
		return icons.getOrDefault(key, ItemStack.EMPTY);
	}

	private static Map<String, ItemStack> build() {
		Map<String, ItemStack> result = new HashMap<>();
		for (Item item : BuiltInRegistries.ITEM) {
			if (item != Items.AIR) {
				result.putIfAbsent(item.getDescriptionId(), new ItemStack(item));
			}
		}
		for (Block block : BuiltInRegistries.BLOCK) {
			Item item = block.asItem();
			if (item != Items.AIR) {
				result.putIfAbsent(block.getDescriptionId(), new ItemStack(item));
			}
		}
		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			ItemStack icon = SpawnEggItem.byId(type).map(ItemStack::new).orElse(ItemStack.EMPTY);
			if (icon.isEmpty()) {
				Identifier id = EntityType.getKey(type);
				icon = BuiltInRegistries.ITEM.getOptional(id).filter(item -> item != Items.AIR).map(ItemStack::new).orElse(ItemStack.EMPTY);
			}
			if (!icon.isEmpty()) {
				result.putIfAbsent(type.getDescriptionId(), icon);
			}
		}
		return result;
	}
}
