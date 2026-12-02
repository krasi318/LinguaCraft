package com.linguacraft.lang;

import java.util.EnumMap;
import java.util.Map;

/**
 * The writing system a language mostly uses. Detected from the language's own vocabulary,
 * so it works for any language, including ones added by resource packs.
 * Later phases use it to offer multiple choice where typing is impractical.
 */
public enum Script {
	LATIN("Latin"),
	CYRILLIC("Cyrillic"),
	GREEK("Greek"),
	/** Chinese, Japanese or Korean. */
	CJK("CJK"),
	/** Any other non-Latin script: Arabic, Hebrew, Thai, Armenian, Georgian, ... */
	OTHER("other non-Latin");

	private final String displayName;

	Script(String displayName) {
		this.displayName = displayName;
	}

	public String displayName() {
		return displayName;
	}

	public boolean isLatin() {
		return this == LATIN;
	}

	public boolean isCjk() {
		return this == CJK;
	}

	/** Finds the script most of the letters in {@code names} are written in. Empty input counts as Latin. */
	public static Script detect(Iterable<String> names) {
		Map<Character.UnicodeScript, Integer> letters = new EnumMap<>(Character.UnicodeScript.class);
		for (String name : names) {
			name.codePoints()
					.filter(Character::isLetter)
					.mapToObj(Character.UnicodeScript::of)
					.filter(script -> script != Character.UnicodeScript.COMMON && script != Character.UnicodeScript.INHERITED)
					.forEach(script -> letters.merge(script, 1, Integer::sum));
		}

		Character.UnicodeScript dominant = null;
		int best = 0;
		for (Map.Entry<Character.UnicodeScript, Integer> entry : letters.entrySet()) {
			if (entry.getValue() > best) {
				best = entry.getValue();
				dominant = entry.getKey();
			}
		}
		return dominant == null ? LATIN : of(dominant);
	}

	private static Script of(Character.UnicodeScript script) {
		return switch (script) {
			case LATIN -> LATIN;
			case CYRILLIC -> CYRILLIC;
			case GREEK -> GREEK;
			case HAN, HIRAGANA, KATAKANA, HANGUL, BOPOMOFO -> CJK;
			default -> OTHER;
		};
	}
}
