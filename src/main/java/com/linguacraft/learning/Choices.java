package com.linguacraft.learning;

import com.linguacraft.progress.Category;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/**
 * Multiple-choice options for languages where typing is impractical (Japanese, Chinese, Korean, ...).
 * Always the right answer plus up to three others, never two that look the same, in random order.
 * The others come from words you've seen in the same category first, then from your other seen words,
 * then from any other vocabulary if you haven't seen enough yet.
 */
public final class Choices {
	public static final int OPTIONS = 4;

	/** A word that could be offered as a wrong option. */
	public record Candidate(String key, Category category, String name) {
	}

	private Choices() {
	}

	public static List<String> pick(String answer, String answerKey, Category category, List<Candidate> seen,
			List<String> otherNames, String languageCode, Random random) {
		Locale locale = com.linguacraft.lang.LanguageLocales.of(languageCode);
		Set<String> used = new HashSet<>();
		List<String> options = new ArrayList<>();
		add(answer, options, used, locale);

		List<Candidate> sameCategory = new ArrayList<>();
		List<Candidate> otherCategories = new ArrayList<>();
		for (Candidate candidate : seen) {
			if (candidate.key().equals(answerKey)) {
				continue;
			}
			(candidate.category() == category ? sameCategory : otherCategories).add(candidate);
		}
		Collections.shuffle(sameCategory, random);
		Collections.shuffle(otherCategories, random);
		List<String> extras = new ArrayList<>(otherNames);
		Collections.shuffle(extras, random);

		for (Candidate candidate : sameCategory) {
			add(candidate.name(), options, used, locale);
		}
		for (Candidate candidate : otherCategories) {
			add(candidate.name(), options, used, locale);
		}
		for (String name : extras) {
			add(name, options, used, locale);
		}

		Collections.shuffle(options, random);
		return options;
	}

	/** Adds {@code name} unless the list is full, it's blank, or an option that looks the same is already there. */
	private static void add(String name, List<String> options, Set<String> used, Locale locale) {
		if (options.size() >= OPTIONS || name == null || name.isBlank()) {
			return;
		}
		String tidy = AnswerChecker.tidy(name);
		if (used.add(AnswerChecker.comparable(tidy, locale, AnswerStrictness.STRICT))) {
			options.add(tidy);
		}
	}
}
