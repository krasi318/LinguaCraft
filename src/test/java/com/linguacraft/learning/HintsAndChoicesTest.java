package com.linguacraft.learning;

import com.linguacraft.progress.Category;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HintsAndChoicesTest {
	// ---- Hints ----------------------------------------------------------------------------------------

	@Test
	void hintStepsGoLetterCountThenFirstLetterThenOneMore() {
		assertEquals("", Hints.pattern("Truhe", 0));
		assertEquals("_ _ _ _ _  (5 letters)", Hints.pattern("Truhe", 1));
		assertEquals("T _ _ _ _", Hints.pattern("Truhe", 2));
		assertEquals("T r _ _ _", Hints.pattern("Truhe", 3));
	}

	@Test
	void hintsNeverRevealTheWholeWord() {
		assertEquals(5, Hints.maxLevel("Truhe"));
		assertEquals("T r u h _", Hints.pattern("Truhe", 5));
		assertEquals("T r u h _", Hints.pattern("Truhe", 99));
	}

	@Test
	void hintsKeepSpacesAndHyphens() {
		assertEquals("_ _ _ _ _ _ _ _ - _ _ _ _ _ - _ _  (15 letters)", Hints.pattern("Schweine-Spawn-Ei", 1));
		assertEquals("B _ _ _ _   _ _   _ _ _ _ _", Hints.pattern("Bûche de chêne", 2));
		assertEquals("_ _ _ _ _ _  (6 letters)", Hints.pattern("オークの原木", 1));
	}

	// ---- Multiple choice ----------------------------------------------------------------------------

	private static final List<Choices.Candidate> SEEN = List.of(
			new Choices.Candidate("block.minecraft.oak_log", Category.BLOCK, "オークの原木"),
			new Choices.Candidate("block.minecraft.stone", Category.BLOCK, "石"),
			new Choices.Candidate("block.minecraft.dirt", Category.BLOCK, "土"),
			new Choices.Candidate("block.minecraft.coarse_dirt", Category.BLOCK, "粗い土"),
			new Choices.Candidate("block.minecraft.sand", Category.BLOCK, "砂"),
			new Choices.Candidate("block.minecraft.sand_copy", Category.BLOCK, "砂"), // two keys, same name
			new Choices.Candidate("item.minecraft.bread", Category.ITEM, "パン"),
			new Choices.Candidate("entity.minecraft.pig", Category.MOB, "ブタ"));

	@RepeatedTest(50)
	void alwaysFourDifferentOptionsIncludingTheAnswer() {
		List<String> options = Choices.pick("オークの原木", "block.minecraft.oak_log", Category.BLOCK, SEEN, List.of(), "ja_jp", new Random());
		assertEquals(4, options.size());
		assertEquals(4, new HashSet<>(options).size(), "no option twice: " + options);
		assertTrue(options.contains("オークの原木"), "the right answer is there: " + options);
	}

	@RepeatedTest(20)
	void prefersTheSameCategory() {
		List<String> options = Choices.pick("オークの原木", "block.minecraft.oak_log", Category.BLOCK, SEEN, List.of(), "ja_jp", new Random());
		for (String option : options) {
			assertTrue(List.of("オークの原木", "石", "土", "粗い土", "砂").contains(option), "only blocks: " + options);
		}
	}

	@Test
	void fillsUpFromOtherCategoriesAndThenOtherWords() {
		List<Choices.Candidate> fewSeen = List.of(
				new Choices.Candidate("block.minecraft.oak_log", Category.BLOCK, "オークの原木"),
				new Choices.Candidate("item.minecraft.bread", Category.ITEM, "パン"));
		List<String> options = Choices.pick("オークの原木", "block.minecraft.oak_log", Category.BLOCK, fewSeen,
				List.of("石", "石", "オークの原木", "土"), "ja_jp", new Random(1));
		assertEquals(4, options.size());
		assertEquals(4, new HashSet<>(options).size(), "no duplicates even from the extra pool: " + options);
		assertTrue(options.contains("オークの原木") && options.contains("パン"));
	}

	@Test
	void namesThatOnlyDifferInCaseOrSpacesCountAsTheSame() {
		List<String> options = Choices.pick("Kuh", "entity.minecraft.cow", Category.MOB, List.of(
				new Choices.Candidate("a", Category.MOB, "kuh"),
				new Choices.Candidate("b", Category.MOB, " KUH "),
				new Choices.Candidate("c", Category.MOB, "Schaf")), List.of(), "de_de", new Random(1));
		assertEquals(2, options.size(), "only Kuh and Schaf are really different: " + options);
	}
}
