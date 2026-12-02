package com.linguacraft.learning;

import com.linguacraft.progress.Progress;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Predicate;

/**
 * Chooses the next quiz word: spaced repetition without dates. Each word's review box sets how likely
 * it is to be picked: box 1 is 16 times as likely as box 5, so new, missed and hinted words come up
 * often and well-known ones now and then. The previous word is never asked twice in a row.
 */
public final class QuizPicker {
	private QuizPicker() {
	}

	/** How much more likely a word is to be picked than one in box 5. */
	public static int weight(int box) {
		return 1 << (Progress.MAX_BOX - Math.max(1, Math.min(Progress.MAX_BOX, box)));
	}

	/**
	 * @param entries   the player's words
	 * @param askable   which keys can be asked (e.g. those with a name in the learning language)
	 * @param previous  the last word asked, or null
	 * @return the key to ask, or null if there's nothing to ask
	 */
	public static String pick(Map<String, Progress.Entry> entries, Predicate<String> askable, String previous, Random random) {
		List<String> keys = new ArrayList<>();
		List<Integer> weights = new ArrayList<>();
		int total = 0;
		for (Map.Entry<String, Progress.Entry> item : entries.entrySet()) {
			if (!askable.test(item.getKey())) {
				continue;
			}
			keys.add(item.getKey());
			int weight = weight(item.getValue().box());
			weights.add(weight);
			total += weight;
		}
		if (keys.isEmpty()) {
			return null;
		}
		if (keys.size() > 1 && previous != null) {
			int index = keys.indexOf(previous);
			if (index >= 0) {
				total -= weights.get(index);
				keys.remove(index);
				weights.remove(index);
			}
		}
		int roll = random.nextInt(total);
		for (int i = 0; i < keys.size(); i++) {
			roll -= weights.get(i);
			if (roll < 0) {
				return keys.get(i);
			}
		}
		return keys.getLast();
	}
}
