package com.linguacraft.dictionary;

import com.linguacraft.progress.Category;
import com.linguacraft.progress.Progress;

import java.text.CollationKey;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * The words in the dictionary and the search / tab / filter / sort logic, with no Minecraft classes,
 * so it can be unit-tested. Names and sort keys are worked out once, so re-filtering on every
 * keystroke stays fast even with thousands of words.
 */
public final class DictionaryModel {
	public enum Tab {
		ALL("All"), BLOCKS("Blocks"), ITEMS("Items"), MOBS("Mobs");

		public final String label;

		Tab(String label) {
			this.label = label;
		}

		boolean includes(Category category) {
			return switch (this) {
				case ALL -> true;
				case BLOCKS -> category == Category.BLOCK;
				case ITEMS -> category == Category.ITEM;
				case MOBS -> category == Category.MOB;
			};
		}
	}

	public enum Filter {
		ALL("All"), LOCKED("Locked"), UNLOCKED("Unlocked");

		public final String label;

		Filter(String label) {
			this.label = label;
		}

		public Filter next() {
			return values()[(ordinal() + 1) % values().length];
		}
	}

	public enum Sort {
		A_TO_Z("A–Z"), RECENTLY_SEEN("Last seen"), MOST_SEEN("Most seen");

		public final String label;

		Sort(String label) {
			this.label = label;
		}

		public Sort next() {
			return values()[(ordinal() + 1) % values().length];
		}
	}

	/** One word as shown in the dictionary. {@code entry} is the live progress entry. */
	public static final class Row {
		public final String key;
		public final Progress.Entry entry;
		/** Name in the reference language; falls back to the key if the language has none. */
		public final String referenceName;
		/** Name in the learning language; empty if the language has none. */
		public final String learningName;
		private final String referenceSearch;
		private final String learningSearch;
		private final CollationKey sortKey;

		Row(String key, Progress.Entry entry, String referenceName, String learningName,
				Locale referenceLocale, Locale learningLocale, Collator collator) {
			this.key = key;
			this.entry = entry;
			this.referenceName = referenceName.isBlank() ? key : referenceName;
			this.learningName = learningName;
			this.referenceSearch = this.referenceName.toLowerCase(referenceLocale);
			this.learningSearch = learningName.toLowerCase(learningLocale);
			this.sortKey = collator.getCollationKey(this.referenceName);
		}

		public boolean unlocked() {
			return entry.unlocked;
		}

		public Category category() {
			return entry.category;
		}
	}

	private final List<Row> rows;
	private final Locale referenceLocale;
	private final Locale learningLocale;

	public DictionaryModel(Map<String, Progress.Entry> entries, Function<String, String> referenceName,
			Function<String, String> learningName, Locale referenceLocale, Locale learningLocale) {
		this.referenceLocale = referenceLocale;
		this.learningLocale = learningLocale;
		Collator collator = Collator.getInstance(referenceLocale);
		collator.setStrength(Collator.SECONDARY); // ignore case, respect accents
		List<Row> built = new ArrayList<>(entries.size());
		for (Map.Entry<String, Progress.Entry> item : entries.entrySet()) {
			built.add(new Row(item.getKey(), item.getValue(), referenceName.apply(item.getKey()),
					learningName.apply(item.getKey()), referenceLocale, learningLocale, collator));
		}
		this.rows = List.copyOf(built);
	}

	public int seenCount() {
		return rows.size();
	}

	/** Every seen word, unfiltered (e.g. to pick multiple-choice options from). */
	public List<Row> all() {
		return rows;
	}

	public int unlockedCount() {
		int count = 0;
		for (Row row : rows) {
			if (row.unlocked()) {
				count++;
			}
		}
		return count;
	}

	/**
	 * The rows that match all four controls together.
	 * The search matches reference names, and learning names only of unlocked words (so it can't give answers away).
	 */
	public List<Row> query(String search, Tab tab, Filter filter, Sort sort) {
		String term = search == null ? "" : search.strip();
		String referenceTerm = term.toLowerCase(referenceLocale);
		String learningTerm = term.toLowerCase(learningLocale);

		List<Row> result = new ArrayList<>();
		for (Row row : rows) {
			if (!tab.includes(row.category())) {
				continue;
			}
			if (filter == Filter.LOCKED && row.unlocked() || filter == Filter.UNLOCKED && !row.unlocked()) {
				continue;
			}
			if (!term.isEmpty() && !row.referenceSearch.contains(referenceTerm)
					&& !(row.unlocked() && row.learningSearch.contains(learningTerm))) {
				continue;
			}
			result.add(row);
		}
		result.sort(comparator(sort));
		return result;
	}

	private static Comparator<Row> comparator(Sort sort) {
		Comparator<Row> byName = (a, b) -> a.sortKey.compareTo(b.sortKey);
		return switch (sort) {
			case A_TO_Z -> byName;
			case RECENTLY_SEEN -> Comparator.comparing((Row row) -> nullToEmpty(row.entry.lastSeen)).reversed().thenComparing(byName);
			case MOST_SEEN -> Comparator.comparingInt((Row row) -> row.entry.timesSeen).reversed().thenComparing(byName);
		};
	}

	private static String nullToEmpty(String text) {
		return text == null ? "" : text;
	}
}
