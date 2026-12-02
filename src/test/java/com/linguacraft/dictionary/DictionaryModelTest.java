package com.linguacraft.dictionary;

import com.linguacraft.dictionary.DictionaryModel.Filter;
import com.linguacraft.dictionary.DictionaryModel.Row;
import com.linguacraft.dictionary.DictionaryModel.Sort;
import com.linguacraft.dictionary.DictionaryModel.Tab;
import com.linguacraft.progress.Progress;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DictionaryModelTest {
	private static final Map<String, String> ENGLISH = Map.of(
			"block.minecraft.oak_log", "Oak Log",
			"block.minecraft.oak_planks", "Oak Planks",
			"item.minecraft.bread", "Bread",
			"item.minecraft.apple", "Apple",
			"entity.minecraft.pig", "Pig",
			"entity.minecraft.cow", "Cow");
	private static final Map<String, String> GERMAN = Map.of(
			"block.minecraft.oak_log", "Eichenstamm",
			"block.minecraft.oak_planks", "Eichenholzbretter",
			"item.minecraft.bread", "Brot",
			"item.minecraft.apple", "Apfel",
			"entity.minecraft.pig", "Schwein",
			"entity.minecraft.cow", "Kuh");

	private static DictionaryModel model() {
		Progress progress = new Progress("de_de");
		for (String key : ENGLISH.keySet()) {
			progress.see(key, true);
		}
		// Seen counts and times: cow seen most, apple most recently.
		progress.entries.get("entity.minecraft.cow").timesSeen = 9;
		progress.entries.get("item.minecraft.bread").timesSeen = 4;
		progress.entries.get("item.minecraft.apple").lastSeen = "2099-01-01T00:00:00Z";
		progress.entries.get("block.minecraft.oak_log").answeredCorrectly(false);
		progress.entries.get("item.minecraft.bread").answeredCorrectly(false);
		return new DictionaryModel(progress.entries, ENGLISH::get, GERMAN::get, Locale.ENGLISH, Locale.GERMAN);
	}

	private static List<String> names(List<Row> rows) {
		return rows.stream().map(row -> row.referenceName).toList();
	}

	@Test
	void showsEverySeenWordAndCounts() {
		DictionaryModel model = model();
		assertEquals(6, model.seenCount());
		assertEquals(2, model.unlockedCount());
		assertEquals(List.of("Apple", "Bread", "Cow", "Oak Log", "Oak Planks", "Pig"), names(model.query("", Tab.ALL, Filter.ALL, Sort.A_TO_Z)));
	}

	@Test
	void tabs() {
		DictionaryModel model = model();
		assertEquals(List.of("Oak Log", "Oak Planks"), names(model.query("", Tab.BLOCKS, Filter.ALL, Sort.A_TO_Z)));
		assertEquals(List.of("Apple", "Bread"), names(model.query("", Tab.ITEMS, Filter.ALL, Sort.A_TO_Z)));
		assertEquals(List.of("Cow", "Pig"), names(model.query("", Tab.MOBS, Filter.ALL, Sort.A_TO_Z)));
	}

	@Test
	void filters() {
		DictionaryModel model = model();
		assertEquals(List.of("Bread", "Oak Log"), names(model.query("", Tab.ALL, Filter.UNLOCKED, Sort.A_TO_Z)));
		assertEquals(List.of("Apple", "Cow", "Oak Planks", "Pig"), names(model.query("", Tab.ALL, Filter.LOCKED, Sort.A_TO_Z)));
	}

	@Test
	void sorts() {
		DictionaryModel model = model();
		assertEquals("Apple", names(model.query("", Tab.ALL, Filter.ALL, Sort.RECENTLY_SEEN)).getFirst());
		assertEquals(List.of("Cow", "Bread"), names(model.query("", Tab.ALL, Filter.ALL, Sort.MOST_SEEN)).subList(0, 2));
	}

	@Test
	void searchMatchesReferenceNamesIgnoringCase() {
		assertEquals(List.of("Oak Log", "Oak Planks"), names(model().query("oAK", Tab.ALL, Filter.ALL, Sort.A_TO_Z)));
	}

	@Test
	void searchMatchesLearningNamesOnlyOnceUnlocked() {
		DictionaryModel model = model();
		assertEquals(List.of("Oak Log"), names(model.query("eichenstamm", Tab.ALL, Filter.ALL, Sort.A_TO_Z)), "unlocked: found by German name");
		assertTrue(model.query("Eichenholz", Tab.ALL, Filter.ALL, Sort.A_TO_Z).isEmpty(), "locked: German name must not give the answer away");
	}

	@Test
	void everythingCombines() {
		DictionaryModel model = model();
		// "o" in Blocks+Items, locked only, most seen first.
		assertEquals(List.of("Apple", "Oak Planks"), names(model.query("p", Tab.ALL, Filter.LOCKED, Sort.A_TO_Z)).subList(0, 2));
		assertEquals(List.of("Oak Planks"), names(model.query("oak", Tab.BLOCKS, Filter.LOCKED, Sort.MOST_SEEN)));
		assertEquals(List.of("Bread"), names(model.query("br", Tab.ITEMS, Filter.UNLOCKED, Sort.RECENTLY_SEEN)));
		assertTrue(model.query("pig", Tab.ITEMS, Filter.ALL, Sort.A_TO_Z).isEmpty());
	}

	@Test
	void staysFastWithThousandsOfWords() {
		Progress progress = new Progress("de_de");
		for (int i = 0; i < 2500; i++) {
			progress.see("item.test.word_" + i, true);
		}
		long start = System.nanoTime();
		DictionaryModel model = new DictionaryModel(progress.entries, key -> "Word " + key.hashCode(), key -> "Wort " + key,
				Locale.ENGLISH, Locale.GERMAN);
		long built = System.nanoTime();
		for (String term : List.of("", "w", "wo", "wor", "word 1", "word 12")) {
			model.query(term, Tab.ALL, Filter.ALL, Sort.A_TO_Z);
			model.query(term, Tab.ITEMS, Filter.LOCKED, Sort.MOST_SEEN);
		}
		long queried = System.nanoTime();
		double buildMs = (built - start) / 1e6;
		double perQueryMs = (queried - built) / 1e6 / 12;
		System.out.printf("2500 words: built in %.1f ms, %.2f ms per search/filter/sort%n", buildMs, perQueryMs);
		assertTrue(buildMs < 500, "building took " + buildMs + " ms");
		assertTrue(perQueryMs < 20, "a query took " + perQueryMs + " ms");
	}
}
