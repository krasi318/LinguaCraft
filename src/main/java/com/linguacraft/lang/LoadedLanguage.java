package com.linguacraft.lang;

import java.util.Map;

/**
 * One language's full key→name map, as read from every namespace's {@code lang/<code>.json}.
 *
 * @param code            the language code, e.g. {@code de_de}
 * @param names           every translation key the language defines, mapped to its text
 * @param script          the writing system its vocabulary is mostly written in
 * @param vocabularyCount how many block, item and entity names it translates
 */
public record LoadedLanguage(String code, Map<String, String> names, Script script, int vocabularyCount) {
	public static LoadedLanguage empty(String code) {
		return new LoadedLanguage(code, Map.of(), Script.LATIN, 0);
	}

	public boolean isEmpty() {
		return names.isEmpty();
	}

	/** The name for {@code key}, or an empty string if this language doesn't define it. */
	public String get(String key) {
		if (key == null) {
			return "";
		}
		return names.getOrDefault(key, "");
	}

	public boolean has(String key) {
		return key != null && names.containsKey(key);
	}
}
