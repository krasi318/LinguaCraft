package com.linguacraft.quiz;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.config.Config;
import com.linguacraft.dictionary.DictionaryKey;
import com.linguacraft.lang.LanguageService;
import com.linguacraft.lang.Script;
import com.linguacraft.lang.Vocabulary;
import com.linguacraft.learning.AnswerChecker;
import com.linguacraft.learning.Choices;
import com.linguacraft.learning.QuizPicker;
import com.linguacraft.progress.Discovery;
import com.linguacraft.progress.Progress;
import com.linguacraft.ui.LearningColor;
import com.linguacraft.ui.Sounds;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Quiz questions in chat: "What is Oak Log in German?". Answer with {@code /lc a <word>}, by clicking
 * [Answer] (fills in the chat box), or by pressing K. For Chinese, Japanese and Korean the four options
 * are clickable.
 *
 * <p>Everything is client-side: the question is a local chat message and {@code /lc} is a client command,
 * so nothing is ever sent to the server. Clicks only fill in the chat box (a "run command" click would go
 * through the server's command check); you press Enter.
 *
 * <p>A question is asked every {@code quizIntervalMinutes} of play while {@code quizEnabled} is on, but
 * never while a menu is open or within 10 seconds of taking damage; it waits until it's safe.
 */
public final class Quiz {
	private static final int TICKS_PER_MINUTE = 20 * 60;
	private static final int CALM_TICKS = 20 * 10;

	public static final KeyMapping ANSWER = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.linguacraft.quiz_answer", InputConstants.Type.KEYBOARD, InputConstants.KEY_K, DictionaryKey.CATEGORY));

	/** The question waiting for an answer. */
	public record Question(String key, String referenceName, String answer, List<String> options) {
		public boolean multipleChoice() {
			return !options.isEmpty();
		}
	}

	private static Question pending;
	private static String lastKey;
	private static int ticksUntilDue = -1;
	private static int ticks;
	private static int lastHurtTick = Integer.MIN_VALUE / 2;
	private static float lastHealth = Float.MAX_VALUE;
	private static final Random RANDOM = new Random();

	private Quiz() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(Quiz::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> pending = null);
	}

	// ---- Timing ----------------------------------------------------------------------------------------

	private static void tick(Minecraft minecraft) {
		try {
			LocalPlayer player = minecraft.player;
			if (player == null || minecraft.level == null) {
				return;
			}
			ticks++;
			// Taking damage: the red hurt flash, or health going down (e.g. hunger, fire).
			float health = player.getHealth();
			if (player.hurtTime > 0 || health < lastHealth) {
				lastHurtTick = ticks;
			}
			lastHealth = health;

			while (ANSWER.consumeClick()) {
				if (minecraft.gui.screen() == null) {
					minecraft.gui.setScreen(new ChatScreen("/lc a ", false));
				}
			}

			Config config = LinguaCraftClient.config();
			int interval = config.quizIntervalMinutes * TICKS_PER_MINUTE;
			if (!config.quizEnabled) {
				ticksUntilDue = interval;
				return;
			}
			if (ticksUntilDue < 0 || ticksUntilDue > interval) {
				ticksUntilDue = interval; // first tick, or the interval was shortened in the settings
			}
			if (ticksUntilDue > 0) {
				ticksUntilDue--;
				return;
			}
			// Due: wait for a calm moment. Never over a menu, never in the middle of a fight.
			if (minecraft.gui.screen() == null && ticks - lastHurtTick >= CALM_TICKS) {
				ask(false);
				ticksUntilDue = interval;
			}
		} catch (RuntimeException e) {
			LinguaCraftClient.LOGGER.error("Quiz hit an error", e);
			ticksUntilDue = LinguaCraftClient.config().quizIntervalMinutes * TICKS_PER_MINUTE;
		}
	}

	// ---- Asking ----------------------------------------------------------------------------------------

	/**
	 * Asks a question in chat.
	 *
	 * @param manual true for {@code /lc quiz}, which also says so when there's nothing to ask
	 * @return whether a question was asked
	 */
	public static boolean ask(boolean manual) {
		LanguageService languages = LinguaCraftClient.languages();
		Map<String, Progress.Entry> words = Discovery.progress().entries();
		String key = QuizPicker.pick(words, word -> !languages.getLearning(word).isBlank(), lastKey, RANDOM);
		if (key == null) {
			if (manual) {
				chat(prefix().append(Component.literal("no words to ask yet. Look around for a bit first!").withStyle(ChatFormatting.GRAY)));
			}
			return false;
		}

		String answer = AnswerChecker.tidy(languages.getLearning(key));
		String reference = languages.getReference(key);
		if (reference.isBlank()) {
			reference = key;
		}
		List<String> options = List.of();
		Config config = LinguaCraftClient.config();
		if (config.multipleChoiceForNonLatin && languages.learning().script() == Script.CJK) {
			options = options(key, answer, words);
		}
		pending = new Question(key, reference, answer, options);
		lastKey = key;

		String language = languages.name(languages.learningCode());
		chat(prefix().append(Component.literal("Quiz! ").withStyle(ChatFormatting.YELLOW))
				.append(Component.literal("What is "))
				.append(Component.literal(reference).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD))
				.append(Component.literal(" in " + language + "?")));

		MutableComponent actions = Component.literal("  ");
		if (pending.multipleChoice()) {
			for (int i = 0; i < options.size(); i++) {
				actions.append(button("[" + options.get(i) + "]", "/lc a " + options.get(i), "Click, then press Enter"));
				actions.append(Component.literal(" "));
			}
		} else {
			actions.append(button("[Answer]", "/lc a ", "Click, type the word, press Enter (or press K)"));
			actions.append(Component.literal(" "));
		}
		actions.append(button("[Show answer]", "/lc skip", "Click, then press Enter"));
		chat(actions);
		chat(Component.literal("  Open chat to click, or type /lc a <word>" + (pending.multipleChoice() ? "" : " (K opens it for you)"))
				.withStyle(ChatFormatting.DARK_GRAY));
		return true;
	}

	private static List<String> options(String key, String answer, Map<String, Progress.Entry> words) {
		LanguageService languages = LinguaCraftClient.languages();
		List<Choices.Candidate> seen = new ArrayList<>();
		for (Map.Entry<String, Progress.Entry> word : words.entrySet()) {
			seen.add(new Choices.Candidate(word.getKey(), word.getValue().category, languages.getLearning(word.getKey())));
		}
		List<String> others = seen.size() < Choices.OPTIONS * 2
				? Vocabulary.keys().stream().limit(400).map(languages::getLearning).toList()
				: List.of();
		return Choices.pick(answer, key, words.get(key).category, seen, others, languages.learningCode(), RANDOM);
	}

	// ---- Answering -------------------------------------------------------------------------------------

	/** {@code /lc a <answer>}. */
	public static void answer(String typed) {
		Question question = pending;
		if (question == null) {
			chat(prefix().append(Component.literal("no quiz question right now. Type /lc quiz to get one.").withStyle(ChatFormatting.GRAY)));
			return;
		}
		Progress.Entry entry = Discovery.progress().entries().get(question.key());
		if (entry == null) {
			pending = null;
			return;
		}
		Config config = LinguaCraftClient.config();
		AnswerChecker.Result result = AnswerChecker.check(typed, question.answer(),
				LinguaCraftClient.languages().learningCode(), config.answerStrictness, config.typoTolerance);
		pending = null;
		entry.reviewed(result.accepted());
		Discovery.markChanged();

		TextColor color = LearningColor.get();
		Component pair = Component.literal(question.referenceName() + " = ").withStyle(ChatFormatting.WHITE)
				.append(Component.literal(question.answer()).withStyle(style -> style.withColor(color)));
		if (result.accepted()) {
			Sounds.right();
			MutableComponent message = prefix().append(Component.literal("✔ Right! ").withStyle(ChatFormatting.GREEN)).append(pair);
			if (!result.exact()) {
				message.append(Component.literal("  (check the spelling)").withStyle(ChatFormatting.GRAY));
			}
			chat(message);
		} else {
			Sounds.wrong();
			chat(prefix().append(Component.literal("✘ Not quite. ").withStyle(ChatFormatting.RED)).append(pair)
					.append(Component.literal("  It'll come up again soon.").withStyle(ChatFormatting.GRAY)));
		}
	}

	/** {@code /lc skip}: shows the answer; the word goes back to box 1. */
	public static void skip() {
		Question question = pending;
		if (question == null) {
			chat(prefix().append(Component.literal("no quiz question right now.").withStyle(ChatFormatting.GRAY)));
			return;
		}
		pending = null;
		Progress.Entry entry = Discovery.progress().entries().get(question.key());
		if (entry != null) {
			entry.revealedAnswer();
			Discovery.markChanged();
		}
		TextColor color = LearningColor.get();
		chat(prefix().append(Component.literal(question.referenceName() + " = ").withStyle(ChatFormatting.WHITE))
				.append(Component.literal(question.answer()).withStyle(style -> style.withColor(color)))
				.append(Component.literal("  It'll come up again soon.").withStyle(ChatFormatting.GRAY)));
	}

	// ---- Helpers ---------------------------------------------------------------------------------------

	private static MutableComponent prefix() {
		return Component.literal("[LinguaCraft] ").withStyle(ChatFormatting.GOLD);
	}

	/** Clickable text that fills in the chat box (it never runs anything by itself). */
	private static Component button(String label, String command, String hover) {
		return Component.literal(label).withStyle(style -> style
				.withColor(ChatFormatting.AQUA)
				.withClickEvent(new ClickEvent.SuggestCommand(command))
				.withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))));
	}

	private static void chat(Component message) {
		Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(message);
	}

	// ---- For the settings screen and the tests ---------------------------------------------------------

	public static Question pending() {
		return pending;
	}

	/** Ticks until the next question is due (it then waits for a calm moment). */
	public static int ticksUntilDue() {
		return ticksUntilDue;
	}

	public static void setTicksUntilDueForTests(int value) {
		ticksUntilDue = value;
	}
}
