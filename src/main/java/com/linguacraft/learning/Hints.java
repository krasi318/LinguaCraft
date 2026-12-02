package com.linguacraft.learning;

/**
 * Hints for a word, step by step:
 * <ol>
 *   <li>how many letters: {@code _ _ _ _ _ (5 letters)}</li>
 *   <li>the first letter: {@code T _ _ _ _}</li>
 *   <li>then one more letter per step, never the whole word: {@code T r _ _ _}</li>
 * </ol>
 * Spaces show as wider gaps; hyphens and apostrophes are shown as they are.
 */
public final class Hints {
	private Hints() {
	}

	/** How many hint steps a word allows: the letter count, then every letter but the last. */
	public static int maxLevel(String answer) {
		return Math.max(1, letterCount(answer));
	}

	/**
	 * The hint text at a given step (1 = letter count, 2 = first letter, 3 = two letters, ...).
	 * Step 0 means no hint and gives an empty string.
	 */
	public static String pattern(String answer, int level) {
		if (level <= 0 || answer == null || answer.isBlank()) {
			return "";
		}
		int letters = letterCount(answer);
		int revealed = Math.min(level - 1, letters - 1);
		StringBuilder hint = new StringBuilder();
		int seen = 0;
		for (int codePoint : answer.strip().codePoints().toArray()) {
			if (!hint.isEmpty()) {
				hint.append(' ');
			}
			if (Character.isWhitespace(codePoint)) {
				hint.append(' '); // a gap between words: two spaces in total
			} else if (Character.isLetterOrDigit(codePoint)) {
				hint.append(seen < revealed ? new String(Character.toChars(codePoint)) : "_");
				seen++;
			} else {
				hint.appendCodePoint(codePoint); // hyphen, apostrophe, ...
			}
		}
		if (level == 1) {
			hint.append("  (").append(letters).append(letters == 1 ? " letter)" : " letters)");
		}
		return hint.toString();
	}

	static int letterCount(String answer) {
		return answer == null ? 0 : (int) answer.codePoints().filter(Character::isLetterOrDigit).count();
	}
}
