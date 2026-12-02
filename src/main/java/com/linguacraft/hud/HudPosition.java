package com.linguacraft.hud;

import com.google.gson.annotations.SerializedName;

/** Where the look-at panel sits on screen. Written in config.json as e.g. "top_center". */
public enum HudPosition {
	@SerializedName("top_center") TOP_CENTER,
	@SerializedName("top_left") TOP_LEFT,
	@SerializedName("top_right") TOP_RIGHT,
	@SerializedName("bottom_left") BOTTOM_LEFT,
	@SerializedName("bottom_right") BOTTOM_RIGHT;

	private static final int MARGIN = 4;

	/** Left edge of a panel {@code width} wide on a screen {@code screenWidth} wide (GUI units). */
	public int x(int screenWidth, int width) {
		return switch (this) {
			case TOP_CENTER -> (screenWidth - width) / 2;
			case TOP_LEFT, BOTTOM_LEFT -> MARGIN;
			case TOP_RIGHT, BOTTOM_RIGHT -> screenWidth - width - MARGIN;
		};
	}

	/** Top edge of a panel {@code height} tall on a screen {@code screenHeight} tall (GUI units). */
	public int y(int screenHeight, int height) {
		return switch (this) {
			case TOP_CENTER, TOP_LEFT, TOP_RIGHT -> MARGIN;
			case BOTTOM_LEFT, BOTTOM_RIGHT -> screenHeight - height - MARGIN;
		};
	}
}
