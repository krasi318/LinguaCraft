package com.linguacraft.lang;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.util.HashSet;
import java.util.Set;

/**
 * The translation keys that count as vocabulary: the names of every registered block, item and
 * entity type, from vanilla and from mods. UI strings, advancements, death messages etc. are not included.
 *
 * <p>Built from the game's registries rather than by guessing from key patterns, so keys like
 * {@code block.minecraft.bed.no_sleep} (a chat message) are correctly left out.
 */
public final class Vocabulary {
	private static volatile Set<String> keys;

	private Vocabulary() {
	}

	public static boolean contains(String key) {
		return key != null && keys().contains(key);
	}

	public static Set<String> keys() {
		Set<String> result = keys;
		if (result == null) {
			synchronized (Vocabulary.class) {
				result = keys;
				if (result == null) {
					result = build();
					keys = result;
				}
			}
		}
		return result;
	}

	private static Set<String> build() {
		Set<String> result = new HashSet<>();
		for (Block block : BuiltInRegistries.BLOCK) {
			result.add(block.getDescriptionId());
		}
		for (Item item : BuiltInRegistries.ITEM) {
			result.add(item.getDescriptionId());
		}
		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			result.add(type.getDescriptionId());
		}
		return Set.copyOf(result);
	}
}
