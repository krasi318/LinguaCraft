package com.linguacraft;

import com.linguacraft.command.LcCommand;
import com.linguacraft.config.Config;
import com.linguacraft.dictionary.DictionaryKey;
import com.linguacraft.hud.LookAtHud;
import com.linguacraft.hud.LookTracker;
import com.linguacraft.lang.LanguageReloadListener;
import com.linguacraft.lang.LanguageService;
import com.linguacraft.progress.Discovery;
import com.linguacraft.quiz.Quiz;
import com.linguacraft.ui.RevealKey;
import com.linguacraft.tooltip.LearningTooltip;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.ResourceReloaderKeys;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LinguaCraftClient implements ClientModInitializer {
	public static final String MOD_ID = "linguacraft";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static final LanguageService LANGUAGES = new LanguageService();
	private static volatile Config config;

	@Override
	public void onInitializeClient() {
		config();

		// Load both languages at startup and again on every resource reload (F3+T, pack changes).
		// Runs after vanilla's own language reload, so the game's language list is up to date.
		Identifier listenerId = Identifier.fromNamespaceAndPath(MOD_ID, "languages");
		ResourceLoader resourceLoader = ResourceLoader.get(PackType.CLIENT_RESOURCES);
		resourceLoader.registerReloadListener(listenerId, new LanguageReloadListener());
		resourceLoader.addListenerOrdering(ResourceReloaderKeys.Client.LANGUAGES, listenerId);

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> LcCommand.register(dispatcher));
		LearningTooltip.register();
		// Order matters: the tracker finds the crosshair target first, then the HUD and discovery read it.
		LookTracker.register();
		LookAtHud.register();
		Discovery.register();
		DictionaryKey.register();
		RevealKey.register();
		Quiz.register();
	}

	public static Config config() {
		Config current = config;
		if (current == null) {
			synchronized (LinguaCraftClient.class) {
				current = config;
				if (current == null) {
					current = Config.load();
					config = current;
				}
			}
		}
		return current;
	}

	/** Re-reads config.json and applies it, including any language change. Call on the client thread. */
	public static Config reloadConfig() {
		config = Config.load();
		applyConfig();
		return config;
	}

	/**
	 * Applies settings that need more than a field change: loads the languages if they changed.
	 * Everything else (tooltips, HUD, discovery) reads the config live. Call on the client thread.
	 */
	public static void applyConfig() {
		Config current = config();
		LANGUAGES.useLanguages(current.referenceLanguage, current.learningLanguage);
	}

	public static LanguageService languages() {
		return LANGUAGES;
	}
}
