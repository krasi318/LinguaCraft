package com.linguacraft.lang;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.config.Config;
import net.fabricmc.fabric.api.resource.v1.reloader.SimpleReloadListener;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * Reloads both languages whenever the game reloads its resources: at startup, on F3+T,
 * and when resource packs change. Files are read off the main thread, then swapped in.
 */
public final class LanguageReloadListener extends SimpleReloadListener<LanguageReloadListener.Loaded> {
	record Loaded(LoadedLanguage reference, LoadedLanguage learning) {
	}

	@Override
	protected Loaded prepare(PreparableReloadListener.SharedState state) {
		ResourceManager resources = state.resourceManager();
		Config config = LinguaCraftClient.config();
		String referenceCode = config.referenceLanguage;
		String learningCode = config.learningLanguage;

		LoadedLanguage reference = LanguageService.load(resources, referenceCode);
		LoadedLanguage learning = learningCode.equals(referenceCode)
				? reference
				: LanguageService.load(resources, learningCode);
		return new Loaded(reference, learning);
	}

	@Override
	protected void apply(Loaded loaded, PreparableReloadListener.SharedState state) {
		LinguaCraftClient.languages().setLanguages(loaded.reference(), loaded.learning());
	}
}
