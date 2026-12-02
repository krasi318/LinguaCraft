package com.linguacraft.learning;

import com.linguacraft.progress.Progress;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuizPickerTest {
	private static Progress.Entry entry(int box) {
		Progress.Entry entry = new Progress.Entry();
		entry.box = box;
		return entry;
	}

	@Test
	void rightAnswersMoveUpABoxWrongOnesBackToBoxOne() {
		Progress.Entry word = new Progress.Entry();
		assertEquals(1, word.box(), "a new locked word starts in box 1");
		word.reviewed(true);
		assertEquals(2, word.box());
		assertTrue(word.unlocked, "a right quiz answer also unlocks the word");
		word.reviewed(true);
		word.reviewed(true);
		word.reviewed(true);
		word.reviewed(true);
		assertEquals(5, word.box(), "box 5 is the top");
		word.reviewed(false);
		assertEquals(1, word.box(), "one mistake: back to box 1");
		assertEquals(5, word.correct);
		assertEquals(1, word.wrong);
	}

	@Test
	void unlockingWithHintsOrGivingUpMeansBoxOne() {
		Progress.Entry plain = new Progress.Entry();
		plain.answeredCorrectly(false);
		assertEquals(2, plain.box());
		Progress.Entry hinted = new Progress.Entry();
		hinted.answeredCorrectly(true);
		assertEquals(1, hinted.box());
		Progress.Entry givenUp = entry(4);
		givenUp.revealedAnswer();
		assertEquals(1, givenUp.box());
	}

	@Test
	void lowBoxesComeUpFarMoreOften() {
		Map<String, Progress.Entry> words = new HashMap<>();
		words.put("weak", entry(1));
		words.put("known", entry(5));
		Random random = new Random(7);
		int weak = 0;
		for (int i = 0; i < 17_000; i++) {
			if (QuizPicker.pick(words, key -> true, null, random).equals("weak")) {
				weak++;
			}
		}
		// Expected 16:1, i.e. about 16,000 of 17,000.
		assertTrue(weak > 15_500 && weak < 16_500, "box 1 picked " + weak + " times out of 17,000");
	}

	@Test
	void neverTheSameWordTwiceInARow() {
		Map<String, Progress.Entry> words = Map.of("a", entry(1), "b", entry(5));
		Random random = new Random(1);
		String previous = null;
		for (int i = 0; i < 200; i++) {
			String next = QuizPicker.pick(words, key -> true, previous, random);
			assertNotEquals(previous, next);
			previous = next;
		}
	}

	@Test
	void onlyAsksAskableWords() {
		Map<String, Progress.Entry> words = Map.of("named", entry(3), "nameless", entry(1));
		for (int i = 0; i < 50; i++) {
			assertEquals("named", QuizPicker.pick(words, key -> key.equals("named"), null, new Random(i)));
		}
		assertNull(QuizPicker.pick(Map.of(), key -> true, null, new Random()));
		assertEquals("named", QuizPicker.pick(Map.of("named", entry(1)), key -> true, "named", new Random()),
				"with only one word, it can repeat");
	}
}
