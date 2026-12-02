package com.linguacraft.settings;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;

/**
 * The settings screen needs Cloth Config. This class never touches a Cloth class itself, so it's safe
 * to call without Cloth installed; {@link ClothSettingsScreen} is only loaded when Cloth is there.
 */
public final class SettingsScreens {
	private static final boolean CLOTH_LOADED = FabricLoader.getInstance().isModLoaded("cloth-config");

	private SettingsScreens() {
	}

	public static boolean isAvailable() {
		return CLOTH_LOADED;
	}

	/** The settings screen, or null without Cloth Config. {@code parent} is shown again when it closes. */
	public static Screen create(Screen parent) {
		return CLOTH_LOADED ? ClothSettingsScreen.create(parent) : null;
	}
}
