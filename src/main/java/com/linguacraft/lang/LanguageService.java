package com.linguacraft.lang;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.config.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.LanguageInfo;
import net.minecraft.locale.DeprecatedTranslationsInfo;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Holds the reference language (the one you know) and the learning language (the one you study),
 * and looks up the same translation key in both.
 *
 * <p>The words come straight from Minecraft's own language files, plus any {@code lang/<code>.json}
 * that mods and resource packs ship. Nothing is translated by the mod itself.
 */
public final class LanguageService {
	/** Shown wherever a translation is missing. */
	public static final String PLACEHOLDER = "—";

	// Replaced with the configured languages on the first resource load, before any world opens.
	private volatile LoadedLanguage reference = LoadedLanguage.empty(Config.DEFAULT_REFERENCE_LANGUAGE);
	private volatile LoadedLanguage learning = LoadedLanguage.empty(Config.DEFAULT_LEARNING_LANGUAGE);

	// ---- Lookups --------------------------------------------------------------------------------

	/** The name in the reference language, or "" if it has none. Never null, never the raw key. */
	public String getReference(String key) {
		return reference.get(key);
	}

	/** The name in the learning language, or "" if it has none. Never null, never the raw key. */
	public String getLearning(String key) {
		return learning.get(key);
	}

	/** Whether {@code lang} (one of the two loaded languages) has a name for {@code key}. */
	public boolean has(String key, String lang) {
		LoadedLanguage reference = this.reference;
		LoadedLanguage learning = this.learning;
		if (learning.code().equals(lang)) {
			return learning.has(key);
		}
		if (reference.code().equals(lang)) {
			return reference.has(key);
		}
		return false;
	}

	/** Whether {@code key} names a block, item or entity type (as opposed to a UI string etc.). */
	public boolean isVocabulary(String key) {
		return Vocabulary.contains(key);
	}

	public LoadedLanguage reference() {
		return reference;
	}

	public LoadedLanguage learning() {
		return learning;
	}

	public String referenceCode() {
		return reference.code();
	}

	public String learningCode() {
		return learning.code();
	}

	// ---- Switching languages ----------------------------------------------------------------------

	/** Installs freshly loaded languages. Called after a resource reload and when a setting changes. */
	public void setLanguages(LoadedLanguage reference, LoadedLanguage learning) {
		this.reference = reference;
		this.learning = learning;
		LinguaCraftClient.LOGGER.info("Languages loaded: reference {} ({} words, {}), learning {} ({} words, {})",
				reference.code(), reference.vocabularyCount(), reference.script().displayName(),
				learning.code(), learning.vocabularyCount(), learning.script().displayName());
	}

	public void setLearning(LoadedLanguage learning) {
		setLanguages(reference, learning);
	}

	public void setReference(LoadedLanguage reference) {
		setLanguages(reference, learning);
	}

	/**
	 * Switches to the given language pair, loading only the languages that changed.
	 * Call on the client thread.
	 */
	public void useLanguages(String referenceCode, String learningCode) {
		LoadedLanguage reference = this.reference;
		LoadedLanguage learning = this.learning;
		if (reference.code().equals(referenceCode) && learning.code().equals(learningCode)) {
			return;
		}

		LoadedLanguage newReference = reference.code().equals(referenceCode) ? reference : loadNow(referenceCode);
		LoadedLanguage newLearning;
		if (learning.code().equals(learningCode)) {
			newLearning = learning;
		} else if (learningCode.equals(referenceCode)) {
			newLearning = newReference;
		} else {
			newLearning = loadNow(learningCode);
		}
		setLanguages(newReference, newLearning);
	}

	/** Loads a language from the game's current resources. Call on the client thread. */
	public LoadedLanguage loadNow(String code) {
		return load(Minecraft.getInstance().getResourceManager(), code);
	}

	// ---- Available languages ----------------------------------------------------------------------

	/** A language the game knows about, for pickers and validation. */
	public record AvailableLanguage(String code, String name, String region) {
		/** E.g. "Deutsch (de_de)". */
		public String label() {
			return name + " (" + code + ")";
		}
	}

	/** Every language the game (and the loaded resource packs) lists, sorted by code. */
	public List<AvailableLanguage> availableLanguages() {
		List<AvailableLanguage> result = new ArrayList<>();
		for (Map.Entry<String, LanguageInfo> entry : Minecraft.getInstance().getLanguageManager().getLanguages().entrySet()) {
			LanguageInfo info = entry.getValue();
			result.add(new AvailableLanguage(entry.getKey(), info.name(), info.region()));
		}
		return result;
	}

	public Set<String> availableCodes() {
		return Minecraft.getInstance().getLanguageManager().getLanguages().keySet();
	}

	public boolean isAvailable(String code) {
		return code != null && Minecraft.getInstance().getLanguageManager().getLanguage(code) != null;
	}

	/** E.g. "Deutsch", or the code if the game doesn't know it. */
	public String name(String code) {
		LanguageInfo info = code == null ? null : Minecraft.getInstance().getLanguageManager().getLanguage(code);
		return info == null ? String.valueOf(code) : info.name();
	}

	/** E.g. "Deutsch (de_de)", or just the code if the game doesn't know it. */
	public String label(String code) {
		LanguageInfo info = code == null ? null : Minecraft.getInstance().getLanguageManager().getLanguage(code);
		return info == null ? String.valueOf(code) : info.name() + " (" + code + ")";
	}

	// ---- Loading ---------------------------------------------------------------------------------

	/**
	 * Reads {@code <namespace>:lang/<code>.json} from every namespace and every resource pack,
	 * the same way the vanilla client builds its own language ({@code ClientLanguage.loadFrom}),
	 * but for one arbitrary code and without falling back to English.
	 * Higher-priority packs override lower ones. Never throws: a broken file is logged and skipped.
	 */
	public static LoadedLanguage load(ResourceManager resources, String code) {
		Map<String, String> names = new HashMap<>();
		String path = String.format(Locale.ROOT, "lang/%s.json", code);

		for (String namespace : resources.getNamespaces()) {
			List<Resource> stack;
			try {
				stack = resources.getResourceStack(Identifier.fromNamespaceAndPath(namespace, path));
			} catch (RuntimeException e) {
				LinguaCraftClient.LOGGER.warn("Could not look up {}:{}", namespace, path, e);
				continue;
			}

			// The stack is ordered from lowest to highest priority, so later packs win.
			for (Resource resource : stack) {
				try (InputStream in = resource.open()) {
					Language.loadFromJson(in, names::put);
				} catch (IOException | RuntimeException e) {
					LinguaCraftClient.LOGGER.warn("Failed to load translations for {} from pack {}: {}",
							code, resource.sourcePackId(), e.getMessage());
				}
			}
		}

		try {
			// Vanilla also applies this file, which handles translation keys renamed between versions.
			DeprecatedTranslationsInfo.loadFromDefaultResource().applyToMap(names);
		} catch (RuntimeException e) {
			LinguaCraftClient.LOGGER.debug("Could not apply deprecated translation renames", e);
		}

		if (names.isEmpty()) {
			LinguaCraftClient.LOGGER.warn("No translations found for language '{}'", code);
			return LoadedLanguage.empty(code);
		}

		List<String> vocabularyNames = new ArrayList<>();
		for (String key : Vocabulary.keys()) {
			String name = names.get(key);
			if (name != null && !name.isBlank()) {
				vocabularyNames.add(name);
			}
		}
		Script script = Script.detect(vocabularyNames.isEmpty() ? names.values() : vocabularyNames);

		return new LoadedLanguage(code, Map.copyOf(names), script, vocabularyNames.size());
	}
}
