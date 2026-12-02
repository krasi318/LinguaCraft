package com.linguacraft.learning;

import com.linguacraft.lang.LanguageLocales;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Decides whether a typed answer matches the learning-language name, fairly for any language.
 *
 * <p>Both texts are first <b>normalised</b>: trimmed, runs of spaces collapsed, and lowercased with
 * the learning language's own rules (so Turkish "I" becomes "ı" and "İ" becomes "i"; never a plain
 * {@code toLowerCase()}). Then, depending on {@link AnswerStrictness}:
 * <ul>
 *   <li><b>strict</b>: the normalised texts must be identical;</li>
 *   <li><b>lenient</b>: accents are optional (é = e, ç = c, ё = е), special letters have their usual
 *       stand-ins (ß = ss, ı = i, ø = o, æ = ae, œ = oe, ł = l, ...), and spaces, hyphens and
 *       apostrophes are ignored ("Schweine-Spawn-Ei" = "schweine spawn ei").</li>
 * </ul>
 * With <b>typo tolerance</b> on, answers of 6+ letters also pass with one letter wrong, missing,
 * extra, or two neighbouring letters swapped.
 *
 * <p>Plain Java with no Minecraft classes, so it's unit-tested (see AnswerCheckerTest).
 */
public final class AnswerChecker {
	public static final int TYPO_MIN_LENGTH = 6;

	private static final Pattern SPACES = Pattern.compile("\\s+");
	/**
	 * Combining accents on Latin, Greek and Cyrillic letters. Deliberately not the Japanese voicing
	 * marks (U+3099, U+309A): か and が are different sounds, not an accent.
	 */
	private static final Pattern ACCENTS = Pattern.compile("[\\u0300-\\u036f\\u1ab0-\\u1aff\\u1dc0-\\u1dff\\u20d0-\\u20ff\\ufe20-\\ufe2f]");
	private static final Pattern IGNORED_IN_LENIENT = Pattern.compile("[\\s\\-\\u2010\\u2011\\u2012\\u2013'\\u2018\\u2019\\u02bc`]");
	/** Letters that aren't accented forms (so NFD can't split them) but have a usual plain-keyboard stand-in. */
	private static final Map<Integer, String> SPECIAL_LETTERS = Map.ofEntries(
			Map.entry((int) 'ß', "ss"), Map.entry((int) 'ı', "i"), Map.entry((int) 'ø', "o"),
			Map.entry((int) 'æ', "ae"), Map.entry((int) 'œ', "oe"), Map.entry((int) 'ł', "l"),
			Map.entry((int) 'đ', "d"), Map.entry((int) 'ð', "d"), Map.entry((int) 'þ', "th"),
			Map.entry((int) 'ħ', "h"), Map.entry((int) 'ŀ', "l"));

	private AnswerChecker() {
	}

	/**
	 * The outcome of one check.
	 *
	 * @param accepted    whether the answer counts as right
	 * @param exact       whether it was typed exactly right (apart from extra spaces); when false but
	 *                    accepted, show the correct spelling
	 * @param answer      the correct answer, tidied (spaces collapsed)
	 * @param differences one flag per code point of {@code answer}: true where the typed text differed
	 */
	public record Result(boolean accepted, boolean exact, String answer, boolean[] differences) {
	}

	public static Result check(String typed, String answer, String languageCode, AnswerStrictness strictness, boolean typoTolerance) {
		String shownAnswer = tidy(answer == null ? "" : answer);
		String shownTyped = tidy(typed == null ? "" : typed);
		if (shownAnswer.isEmpty() || shownTyped.isEmpty()) {
			return new Result(false, false, shownAnswer, new boolean[shownAnswer.codePointCount(0, shownAnswer.length())]);
		}

		Locale locale = LanguageLocales.of(languageCode);
		String typedKey = comparable(shownTyped, locale, strictness);
		String answerKey = comparable(shownAnswer, locale, strictness);
		boolean accepted = typedKey.equals(answerKey)
				|| typoTolerance && answerKey.codePointCount(0, answerKey.length()) >= TYPO_MIN_LENGTH && distance(typedKey, answerKey) <= 1;

		boolean exact = shownTyped.equals(shownAnswer);
		return new Result(accepted, exact, shownAnswer, differences(shownTyped, shownAnswer));
	}

	/** Trimmed, with runs of whitespace collapsed to one space. Case and letters untouched. */
	public static String tidy(String text) {
		return SPACES.matcher(text.strip()).replaceAll(" ");
	}

	/** The form two answers are compared in. */
	static String comparable(String text, Locale locale, AnswerStrictness strictness) {
		String lower = tidy(text).toLowerCase(locale);
		if (strictness == AnswerStrictness.STRICT) {
			return lower;
		}
		String noAccents = ACCENTS.matcher(Normalizer.normalize(lower, Normalizer.Form.NFD)).replaceAll("");
		StringBuilder folded = new StringBuilder(noAccents.length());
		noAccents.codePoints().forEach(codePoint -> {
			String standIn = SPECIAL_LETTERS.get(codePoint);
			if (standIn != null) {
				folded.append(standIn);
			} else {
				folded.appendCodePoint(codePoint);
			}
		});
		return IGNORED_IN_LENIENT.matcher(Normalizer.normalize(folded, Normalizer.Form.NFC)).replaceAll("");
	}

	/**
	 * Edit distance counting one wrong, missing or extra letter, or two neighbouring letters swapped,
	 * as one step (optimal string alignment distance). Works on code points.
	 */
	static int distance(String a, String b) {
		int[] x = a.codePoints().toArray();
		int[] y = b.codePoints().toArray();
		int[][] d = new int[x.length + 1][y.length + 1];
		for (int i = 0; i <= x.length; i++) {
			d[i][0] = i;
		}
		for (int j = 0; j <= y.length; j++) {
			d[0][j] = j;
		}
		for (int i = 1; i <= x.length; i++) {
			for (int j = 1; j <= y.length; j++) {
				int cost = x[i - 1] == y[j - 1] ? 0 : 1;
				d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
				if (i > 1 && j > 1 && x[i - 1] == y[j - 2] && x[i - 2] == y[j - 1]) {
					d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
				}
			}
		}
		return d[x.length][y.length];
	}

	/**
	 * Which letters of the answer the typed text didn't have exactly (case and accents count),
	 * found by lining the two texts up with the fewest changes.
	 */
	static boolean[] differences(String typed, String answer) {
		int[] t = typed.codePoints().toArray();
		int[] a = answer.codePoints().toArray();
		int[][] d = new int[t.length + 1][a.length + 1];
		for (int i = 0; i <= t.length; i++) {
			d[i][0] = i;
		}
		for (int j = 0; j <= a.length; j++) {
			d[0][j] = j;
		}
		for (int i = 1; i <= t.length; i++) {
			for (int j = 1; j <= a.length; j++) {
				int cost = t[i - 1] == a[j - 1] ? 0 : 1;
				d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
			}
		}

		boolean[] differs = new boolean[a.length];
		int i = t.length;
		int j = a.length;
		while (j > 0) {
			if (i > 0 && d[i][j] == d[i - 1][j - 1] + (t[i - 1] == a[j - 1] ? 0 : 1)) {
				differs[j - 1] = t[i - 1] != a[j - 1];
				i--;
				j--;
			} else if (d[i][j] == d[i][j - 1] + 1) {
				differs[j - 1] = true; // a letter the typed text left out
				j--;
			} else {
				i--; // an extra typed letter: nothing to mark in the answer
			}
		}
		return differs;
	}
}
