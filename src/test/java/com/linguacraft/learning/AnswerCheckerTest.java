package com.linguacraft.learning;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static com.linguacraft.learning.AnswerStrictness.LENIENT;
import static com.linguacraft.learning.AnswerStrictness.STRICT;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnswerCheckerTest {
	private static boolean accepts(String typed, String answer, String language, AnswerStrictness strictness) {
		return AnswerChecker.check(typed, answer, language, strictness, false).accepted();
	}

	private static boolean acceptsWithTypos(String typed, String answer, String language) {
		return AnswerChecker.check(typed, answer, language, LENIENT, true).accepted();
	}

	@Nested
	class TurkishDottedAndDotlessI {
		@Test
		void capitalIBecomesDotlessIInTurkish() {
			// "Işık" (light): I and ı are one letter pair in Turkish, İ and i another.
			assertTrue(accepts("IŞIK", "Işık", "tr_tr", STRICT));
			assertTrue(accepts("ışık", "Işık", "tr_tr", STRICT));
			assertFalse(accepts("işık", "Işık", "tr_tr", STRICT), "i is not ı in Turkish");
		}

		@Test
		void capitalDottedIBecomesI() {
			assertTrue(accepts("istiridye", "İstiridye", "tr_tr", STRICT));
			assertTrue(accepts("İSTİRİDYE", "istiridye", "tr_tr", STRICT));
		}

		@Test
		void plainToLowerCaseWouldGetThisWrong() {
			// The reason for using the learning language's locale: these differ from Locale.ROOT.
			assertNotEquals("İstiridye".toLowerCase(Locale.ROOT), "İstiridye".toLowerCase(Locale.forLanguageTag("tr-TR")));
			assertNotEquals("IŞIK".toLowerCase(Locale.ROOT), "IŞIK".toLowerCase(Locale.forLanguageTag("tr-TR")));
		}

		@Test
		void lenientLetsYouTypeTurkishLettersWithoutATurkishKeyboard() {
			assertTrue(accepts("isik", "Işık", "tr_tr", LENIENT));
		}
	}

	@Nested
	class GermanSharpS {
		@Test
		void strictNeedsTheSharpS() {
			assertTrue(accepts("straße", "Straße", "de_de", STRICT));
			assertFalse(accepts("strasse", "Straße", "de_de", STRICT));
		}

		@Test
		void capitalSharpSLowercasesToSharpS() {
			assertTrue(accepts("STRAẞE", "Straße", "de_de", STRICT));
		}

		@Test
		void lenientAcceptsSsForSharpS() {
			assertTrue(accepts("strasse", "Straße", "de_de", LENIENT));
			assertTrue(accepts("STRASSE", "Straße", "de_de", LENIENT));
		}
	}

	@Nested
	class FrenchAccents {
		@Test
		void lenientMakesAccentsOptional() {
			assertTrue(accepts("buche de chene", "Bûche de chêne", "fr_fr", LENIENT));
			assertTrue(accepts("Bûche de chêne", "Bûche de chêne", "fr_fr", LENIENT));
		}

		@Test
		void strictNeedsEveryAccent() {
			assertFalse(accepts("buche de chene", "Bûche de chêne", "fr_fr", STRICT));
			assertFalse(accepts("bûche de chene", "Bûche de chêne", "fr_fr", STRICT));
			assertTrue(accepts("bûche de chêne", "Bûche de chêne", "fr_fr", STRICT));
		}

		@Test
		void lenientIgnoresApostrophesHyphensAndLigatures() {
			assertTrue(accepts("oeil daraignee", "Œil d'araignée", "fr_fr", LENIENT));
			assertTrue(accepts("schweine spawn ei", "Schweine-Spawn-Ei", "de_de", LENIENT));
			assertTrue(accepts("schweinespawnei", "Schweine-Spawn-Ei", "de_de", LENIENT));
			assertFalse(accepts("schweine spawn ei", "Schweine-Spawn-Ei", "de_de", STRICT));
		}
	}

	@Nested
	class ExtraSpaces {
		@Test
		void spacesAroundAndRepeatedSpacesDontMatter() {
			assertTrue(accepts("   bûche   de    chêne  ", "Bûche de chêne", "fr_fr", STRICT));
			assertTrue(accepts("\tEichenstamm \n", "Eichenstamm", "de_de", STRICT));
			assertTrue(AnswerChecker.check("  Eichenstamm  ", "Eichenstamm", "de_de", STRICT, false).exact());
		}

		@Test
		void emptyAnswersNeverCount() {
			assertFalse(accepts("", "Eichenstamm", "de_de", LENIENT));
			assertFalse(accepts("   ", "Eichenstamm", "de_de", LENIENT));
			assertFalse(accepts("anything", "", "de_de", LENIENT));
		}
	}

	@Nested
	class OneLetterTypos {
		@Test
		void oneLetterWrongMissingExtraOrSwappedIsAcceptedWithTypoTolerance() {
			assertTrue(acceptsWithTypos("Eichenstamn", "Eichenstamm", "de_de"), "one wrong letter");
			assertTrue(acceptsWithTypos("Eichenstam", "Eichenstamm", "de_de"), "one missing letter");
			assertTrue(acceptsWithTypos("Eichenstammm", "Eichenstamm", "de_de"), "one extra letter");
			assertTrue(acceptsWithTypos("Eicehnstamm", "Eichenstamm", "de_de"), "two letters swapped");
		}

		@Test
		void twoMistakesAreTooMany() {
			assertFalse(acceptsWithTypos("Eichnstamn", "Eichenstamm", "de_de"));
		}

		@Test
		void shortAnswersMustBeExact() {
			assertFalse(acceptsWithTypos("Brit", "Brot", "de_de"), "under 6 letters, no typo allowed");
			assertTrue(acceptsWithTypos("Smarag", "Smaragd", "de_de"), "7 letters: one typo allowed");
		}

		@Test
		void typoToleranceIsOffByDefault() {
			assertFalse(accepts("Eichenstamn", "Eichenstamm", "de_de", LENIENT));
		}

		@Test
		void typosWorkInStrictModeToo() {
			assertTrue(AnswerChecker.check("Eichenstamn", "Eichenstamm", "de_de", STRICT, true).accepted());
		}
	}

	@Nested
	class OtherScripts {
		@Test
		void japaneseVoicingMarksAreNotTreatedAsAccents() {
			// ガ (ga) and カ (ka) are different sounds, so lenient mode must not merge them.
			assertFalse(accepts("カラス", "ガラス", "ja_jp", LENIENT));
			assertTrue(accepts("ガラス", "ガラス", "ja_jp", LENIENT));
		}

		@Test
		void cyrillicYoIsOptionalInLenient() {
			assertTrue(accepts("елка", "ёлка", "ru_ru", LENIENT));
			assertFalse(accepts("елка", "ёлка", "ru_ru", STRICT));
		}

		@Test
		void greekAccentsAreOptionalInLenient() {
			assertTrue(accepts("ΚΟΤΟΠΟΥΛΟ", "κοτόπουλο", "el_gr", LENIENT));
		}
	}

	@Nested
	class ShowingTheCorrectSpelling {
		@Test
		void exactOnlyWhenTypedPerfectly() {
			assertTrue(AnswerChecker.check("Eichenstamm", "Eichenstamm", "de_de", LENIENT, false).exact());
			AnswerChecker.Result lowercase = AnswerChecker.check("eichenstamm", "Eichenstamm", "de_de", LENIENT, false);
			assertTrue(lowercase.accepted());
			assertFalse(lowercase.exact(), "accepted, but the capital E was missing");
		}

		@Test
		void marksTheLettersThatDiffered() {
			AnswerChecker.Result result = AnswerChecker.check("buche de chene", "Bûche de chêne", "fr_fr", LENIENT, false);
			// B û c h e _ d e _ c h ê n e
			boolean[] expected = new boolean[14];
			expected[0] = true; // b vs B
			expected[1] = true; // u vs û
			expected[11] = true; // e vs ê
			assertArrayEquals(expected, result.differences());
		}

		@Test
		void marksMissingLetters() {
			AnswerChecker.Result result = AnswerChecker.check("Eichenstam", "Eichenstamm", "de_de", LENIENT, true);
			assertTrue(result.accepted());
			int marked = 0;
			for (boolean differs : result.differences()) {
				marked += differs ? 1 : 0;
			}
			assertEquals(1, marked, "exactly the one missing m is marked");
		}
	}
}
