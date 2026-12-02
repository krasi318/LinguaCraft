package com.linguacraft.command;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.config.Config;
import com.linguacraft.lang.LanguageService;
import com.linguacraft.lang.LoadedLanguage;
import com.linguacraft.lang.TranslationKeys;
import com.linguacraft.progress.Discovery;
import com.linguacraft.progress.Progress;
import com.linguacraft.quiz.Quiz;
import com.linguacraft.settings.SettingsScreens;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;


import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * Client-side {@code /lc} commands. They run only on your own game and never reach the server.
 * <ul>
 *   <li>{@code /lc lookup}: the held item's translation key and its name in both languages</li>
 *   <li>{@code /lc lang}: shows the current languages</li>
 *   <li>{@code /lc lang <code>}: switches the learning language, no restart needed</li>
 * </ul>
 */
public final class LcCommand {
	private LcCommand() {
	}

	public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(literal("lc")
				.executes(context -> run(context.getSource(), LcCommand::help))
				.then(literal("lookup")
						.executes(context -> run(context.getSource(), LcCommand::lookup)))
				.then(literal("reload")
						.executes(context -> run(context.getSource(), LcCommand::reload)))
				.then(literal("settings")
						.executes(context -> run(context.getSource(), LcCommand::settings)))
				.then(ProgressCommand.build())
				.then(literal("quiz")
						.executes(context -> run(context.getSource(), source -> Quiz.ask(true) ? 1 : 0)))
				.then(literal("a")
						.then(argument("answer", StringArgumentType.greedyString())
								.executes(context -> {
									String answer = StringArgumentType.getString(context, "answer");
									return run(context.getSource(), source -> {
										Quiz.answer(answer);
										return 1;
									});
								})))
				.then(literal("skip")
						.executes(context -> run(context.getSource(), source -> {
							Quiz.skip();
							return 1;
						})))
				.then(literal("lang")
						.executes(context -> run(context.getSource(), LcCommand::showLanguages))
						.then(argument("code", StringArgumentType.word())
								.suggests((context, builder) ->
										SharedSuggestionProvider.suggest(LinguaCraftClient.languages().availableCodes(), builder))
								.executes(context -> {
									String code = StringArgumentType.getString(context, "code");
									return run(context.getSource(), source -> setLearningLanguage(source, code));
								}))));
	}

	/** Runs a command body so that an unexpected error becomes a chat message instead of a crash. */
	/** A command body; may throw, e.g. when a file can't be read. */
	interface Body {
		int run(FabricClientCommandSource source) throws Exception;
	}

	static int run(FabricClientCommandSource source, Body body) {
		try {
			return body.run(source);
		} catch (Exception e) {
			LinguaCraftClient.LOGGER.error("/lc command failed", e);
			source.sendError(Component.literal("LinguaCraft hit an error: " + e.getMessage() + " (details in the log)"));
			return 0;
		}
	}

	private static int help(FabricClientCommandSource source) {
		source.sendFeedback(prefix().append("commands:"));
		source.sendFeedback(Component.literal("  /lc lookup").withStyle(ChatFormatting.YELLOW)
				.append(Component.literal(" – names of the item in your hand").withStyle(ChatFormatting.GRAY)));
		source.sendFeedback(Component.literal("  /lc lang").withStyle(ChatFormatting.YELLOW)
				.append(Component.literal(" – show your languages").withStyle(ChatFormatting.GRAY)));
		source.sendFeedback(Component.literal("  /lc lang <code>").withStyle(ChatFormatting.YELLOW)
				.append(Component.literal(" – change the learning language, e.g. de_de").withStyle(ChatFormatting.GRAY)));
		source.sendFeedback(Component.literal("  /lc reload").withStyle(ChatFormatting.YELLOW)
				.append(Component.literal(" – apply changes made to config.json").withStyle(ChatFormatting.GRAY)));
		source.sendFeedback(Component.literal("  /lc quiz").withStyle(ChatFormatting.YELLOW)
				.append(Component.literal(" – ask a quiz question now; answer with /lc a <word>").withStyle(ChatFormatting.GRAY)));
		source.sendFeedback(Component.literal("  /lc progress").withStyle(ChatFormatting.YELLOW)
				.append(Component.literal(" – export, import or reset your progress").withStyle(ChatFormatting.GRAY)));
		source.sendFeedback(Component.literal("  /lc settings").withStyle(ChatFormatting.YELLOW)
				.append(Component.literal(" – open the settings screen (needs Cloth Config)").withStyle(ChatFormatting.GRAY)));
		return 1;
	}

	private static int settings(FabricClientCommandSource source) {
		if (!SettingsScreens.isAvailable()) {
			source.sendError(Component.literal("The settings screen needs the Cloth Config mod (and Mod Menu to open it from the mods list). "
					+ "Without them, edit config/linguacraft/config.json and type /lc reload."));
			return 0;
		}
		Minecraft minecraft = source.getClient();
		// Queue it: execute() would run it right now, and closing the chat box would close it again.
		minecraft.schedule(() -> minecraft.gui.setScreen(SettingsScreens.create(null)));
		return 1;
	}

	private static int reload(FabricClientCommandSource source) {
		Config config = LinguaCraftClient.reloadConfig();
		LanguageService languages = LinguaCraftClient.languages();

		source.sendFeedback(prefix().append("reloaded config.json."));
		source.sendFeedback(languageLine("Reference", languages.reference(), ChatFormatting.WHITE));
		source.sendFeedback(languageLine("Learning", languages.learning(), ChatFormatting.AQUA));
		source.sendFeedback(progressLine());
		String tooltips = !config.tooltipsEnabled ? "off"
				: config.tooltipRequiresShift ? "on, only while Shift is held"
				: "on";
		source.sendFeedback(Component.literal("  Tooltips: " + tooltips + ", colour " + config.tooltipColor)
				.withStyle(ChatFormatting.GRAY));
		return 1;
	}

	private static int lookup(FabricClientCommandSource source) {
		LocalPlayer player = source.getPlayer();
		ItemStack stack = player.getMainHandItem();
		if (stack.isEmpty()) {
			stack = player.getOffhandItem();
		}
		if (stack.isEmpty()) {
			source.sendError(Component.literal("Hold an item first, then run /lc lookup."));
			return 0;
		}

		LanguageService languages = LinguaCraftClient.languages();
		String key = TranslationKeys.of(stack);

		source.sendFeedback(prefix().append(Component.literal(key).withStyle(ChatFormatting.GRAY)));
		source.sendFeedback(nameLine(languages.label(languages.referenceCode()), languages.getReference(key), ChatFormatting.WHITE));
		source.sendFeedback(nameLine(languages.label(languages.learningCode()), languages.getLearning(key), ChatFormatting.AQUA));
		return 1;
	}

	private static int showLanguages(FabricClientCommandSource source) {
		LanguageService languages = LinguaCraftClient.languages();
		source.sendFeedback(prefix().append("your languages:"));
		source.sendFeedback(languageLine("Reference", languages.reference(), ChatFormatting.WHITE));
		source.sendFeedback(languageLine("Learning", languages.learning(), ChatFormatting.AQUA));
		source.sendFeedback(progressLine());
		source.sendFeedback(Component.literal("  Change with /lc lang <code> (press Tab for the list).").withStyle(ChatFormatting.GRAY));
		return 1;
	}

	private static int setLearningLanguage(FabricClientCommandSource source, String input) {
		LanguageService languages = LinguaCraftClient.languages();
		String code = Config.normaliseLanguageCode(input, "");

		if (code.isEmpty() || !languages.isAvailable(code)) {
			source.sendError(Component.literal("Unknown language code '" + input + "'. "
					+ "Type /lc lang and press Tab to see the codes Minecraft supports."));
			return 0;
		}

		if (code.equals(languages.learningCode()) && !languages.learning().isEmpty()) {
			source.sendFeedback(prefix().append("you're already learning " + languages.label(code) + "."));
			return 1;
		}

		LoadedLanguage loaded = languages.loadNow(code);
		if (loaded.isEmpty()) {
			source.sendError(Component.literal("Minecraft lists " + languages.label(code)
					+ ", but no translations were found for it. Still learning " + languages.label(languages.learningCode()) + "."));
			return 0;
		}

		Config config = LinguaCraftClient.config();
		config.learningLanguage = code;
		config.save();
		languages.setLearning(loaded);

		source.sendFeedback(prefix().append("now learning ")
				.append(Component.literal(languages.label(code)).withStyle(ChatFormatting.AQUA))
				.append(": " + loaded.vocabularyCount() + " words, " + loaded.script().displayName() + " script."));
		if (code.equals(languages.referenceCode())) {
			source.sendFeedback(Component.literal("  (That's also your reference language, so both names will match.)")
					.withStyle(ChatFormatting.GRAY));
		}
		return 1;
	}

	private static Component progressLine() {
		Progress progress = Discovery.progress();
		return Component.literal("  Words seen: " + progress.entries().size()
				+ " (saved in config/linguacraft/progress/" + progress.language + ".json)").withStyle(ChatFormatting.GRAY);
	}

	private static MutableComponent prefix() {
		return Component.literal("[LinguaCraft] ").withStyle(ChatFormatting.GOLD);
	}

	private static Component nameLine(String languageLabel, String name, ChatFormatting colour) {
		MutableComponent value = name.isEmpty()
				? Component.literal(LanguageService.PLACEHOLDER + " (no translation)").withStyle(ChatFormatting.DARK_GRAY)
				: Component.literal(name).withStyle(colour);
		return Component.literal("  " + languageLabel + ": ").withStyle(ChatFormatting.GRAY).append(value);
	}

	private static Component languageLine(String role, LoadedLanguage language, ChatFormatting colour) {
		String label = LinguaCraftClient.languages().label(language.code());
		MutableComponent line = Component.literal("  " + role + ": ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(label).withStyle(colour));
		if (language.isEmpty()) {
			return line.append(Component.literal(" – no translations loaded").withStyle(ChatFormatting.RED));
		}
		return line.append(Component.literal(" – " + language.vocabularyCount() + " words, "
				+ language.script().displayName() + " script").withStyle(ChatFormatting.GRAY));
	}
}
