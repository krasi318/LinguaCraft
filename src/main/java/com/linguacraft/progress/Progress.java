package com.linguacraft.progress;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/**
 * Everything learned in one learning language: the contents of {@code progress/<code>.json}.
 * Later phases add fields to {@link Entry} (unlocked, review box, note, ...).
 */
public final class Progress {
	public static final int CURRENT_VERSION = 1;
	public static final int MAX_BOX = 5;

	public int version = CURRENT_VERSION;
	public String language;
	/** Sorted by key, so the file is easy to read and diff. */
	public TreeMap<String, Entry> entries = new TreeMap<>();

	/** One word the player has encountered, stored under its translation key. */
	public static final class Entry {
		public Category category;
		/** ISO-8601 UTC, e.g. "2026-12-01T18:22:05Z". */
		public String firstSeen;
		/** When it was last seen; used to sort by "recently seen" in the dictionary. */
		public String lastSeen;
		public int timesSeen;

		// Dictionary (Phase 6) and answers (Phase 7), in the order of the spec's example file.
		/** True once the word has been answered correctly in the learning language. */
		public boolean unlocked;
		/** True if hints were used on the way to unlocking it, so it comes up for review sooner. */
		public boolean unlockedWithHelp;
		/** ISO-8601 UTC time it was unlocked; null while locked. */
		public String unlockedAt;
		/** Answers given: right and wrong. */
		public int correct;
		public int wrong;
		/** How many hint steps were taken, and how many times the answer was revealed ("Give up"). */
		public int hintsUsed;
		public int gaveUp;
		/**
		 * Review box 1–5 (0 = not set yet). Box 1 words come up in quizzes most often, box 5 rarely.
		 * A right quiz answer moves a word up a box; a wrong one, a give-up or hints send it back to box 1.
		 */
		public int box;
		/** The player's own note, e.g. grammatical gender or a memory trick. Null when empty. */
		public String note;

		/**
		 * Records a correct answer; unlocks the word the first time.
		 *
		 * @param withHelp whether hints were used for this answer
		 */
		public void answeredCorrectly(boolean withHelp) {
			correct++;
			if (!unlocked) {
				unlocked = true;
				unlockedWithHelp = withHelp;
				unlockedAt = now();
				box = withHelp ? 1 : 2;
			}
		}

		/** The review box, working one out for words saved before boxes existed. */
		public int box() {
			if (box >= 1) {
				return Math.min(box, MAX_BOX);
			}
			return unlocked && !unlockedWithHelp && gaveUp == 0 ? 2 : 1;
		}

		/** A quiz answer: right moves the word up one box (and unlocks it), wrong sends it back to box 1. */
		public void reviewed(boolean right) {
			if (right) {
				int next = Math.min(MAX_BOX, box() + 1);
				answeredCorrectly(false);
				box = next;
			} else {
				answeredWrongly();
				box = 1;
			}
		}

		public void answeredWrongly() {
			wrong++;
		}

		public void usedHint() {
			hintsUsed++;
		}

		/** "Give up": the answer was shown. The word stays locked and goes to box 1, so quizzes ask it often. */
		public void revealedAnswer() {
			gaveUp++;
			box = 1;
		}

		public void setNote(String text) {
			note = text == null || text.isBlank() ? null : text.strip();
		}
	}

	public Progress(String language) {
		this.language = language;
	}

	public Map<String, Entry> entries() {
		return Collections.unmodifiableMap(entries);
	}

	public boolean contains(String key) {
		return entries.containsKey(key);
	}

	/**
	 * Records that {@code key} was seen now.
	 *
	 * @param count whether to add one to "timesSeen" if the word is already known
	 * @return true if this is a new word
	 */
	public boolean see(String key, boolean count) {
		String now = now();
		Entry entry = entries.get(key);
		if (entry == null) {
			entry = new Entry();
			entry.category = Category.fromKey(key);
			entry.firstSeen = now;
			entry.lastSeen = now;
			entry.timesSeen = 1;
			entries.put(key, entry);
			return true;
		}
		if (count) {
			entry.timesSeen++;
			entry.lastSeen = now;
		}
		return false;
	}

	static String now() {
		return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
	}
}
