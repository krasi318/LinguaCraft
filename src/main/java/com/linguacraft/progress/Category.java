package com.linguacraft.progress;

import com.google.gson.annotations.SerializedName;

/** The dictionary tab a word belongs to. Written in the progress file as "block", "item" or "mob". */
public enum Category {
	@SerializedName("block") BLOCK,
	@SerializedName("item") ITEM,
	@SerializedName("mob") MOB;

	/**
	 * Works out the category from the translation key itself, so the same word always lands in the
	 * same category no matter how it was seen ("block.minecraft.oak_log" is a block even when you
	 * pick up the log item).
	 */
	public static Category fromKey(String key) {
		if (key.startsWith("block.")) {
			return BLOCK;
		}
		if (key.startsWith("entity.")) {
			return MOB;
		}
		return ITEM;
	}
}
