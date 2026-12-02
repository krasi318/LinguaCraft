package com.linguacraft.lang;

import java.util.Locale;

/** Turns a Minecraft language code into a Java locale, for language-aware lowercasing and sorting. */
public final class LanguageLocales {
	private LanguageLocales() {
	}

	/** "tr_tr" → tr-TR, "pt_br" → pt-BR. Unknown or odd codes give a locale with just the language part. */
	public static Locale of(String code) {
		if (code == null || code.isBlank()) {
			return Locale.ROOT;
		}
		return Locale.forLanguageTag(code.trim().replace('_', '-'));
	}
}
