package com.linguacraft.compat.modmenu;

import com.linguacraft.settings.SettingsScreens;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Puts a "Configure" button on LinguaCraft's page in Mod Menu. Registered through the "modmenu"
 * entrypoint, which only Mod Menu asks for, so without Mod Menu this class is never loaded.
 * Without Cloth Config the factory returns no screen, and Mod Menu shows no button.
 */
public final class LinguaCraftModMenu implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return SettingsScreens::create;
	}
}
