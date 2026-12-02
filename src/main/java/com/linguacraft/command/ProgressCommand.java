package com.linguacraft.command;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.config.Config;
import com.linguacraft.lang.LanguageService;
import com.linguacraft.progress.Discovery;
import com.linguacraft.progress.ProgressStore;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * {@code /lc progress}: export, import and reset the progress files.
 * <ul>
 *   <li>{@code /lc progress export}: copies the current language's progress to config/linguacraft/exports/</li>
 *   <li>{@code /lc progress import <file>}: restores an export (Tab lists them); what was there is exported first</li>
 *   <li>{@code /lc progress reset [code]}: asks to confirm, exports a backup, then starts that language fresh</li>
 * </ul>
 */
final class ProgressCommand {
	private ProgressCommand() {
	}

	static LiteralArgumentBuilder<FabricClientCommandSource> build() {
		return literal("progress")
				.executes(context -> LcCommand.run(context.getSource(), ProgressCommand::overview))
				.then(literal("export")
						.executes(context -> LcCommand.run(context.getSource(), ProgressCommand::export)))
				.then(literal("import")
						.then(argument("file", StringArgumentType.greedyString())
								.suggests((context, builder) -> SharedSuggestionProvider.suggest(exportNames(), builder))
								.executes(context -> {
									String file = StringArgumentType.getString(context, "file");
									return LcCommand.run(context.getSource(), source -> importFile(source, file));
								})))
				.then(literal("reset")
						.executes(context -> LcCommand.run(context.getSource(),
								source -> reset(source, LinguaCraftClient.config().learningLanguage, false)))
						.then(argument("code", StringArgumentType.word())
								.suggests((context, builder) -> SharedSuggestionProvider.suggest(LinguaCraftClient.languages().availableCodes(), builder))
								.executes(context -> {
									String code = StringArgumentType.getString(context, "code");
									return LcCommand.run(context.getSource(), source -> reset(source, code, false));
								})
								.then(literal("confirm")
										.executes(context -> {
											String code = StringArgumentType.getString(context, "code");
											return LcCommand.run(context.getSource(), source -> reset(source, code, true));
										}))));
	}

	private static ProgressStore store() {
		return Discovery.store();
	}

	private static int overview(FabricClientCommandSource source) {
		LanguageService languages = LinguaCraftClient.languages();
		String code = LinguaCraftClient.config().learningLanguage;
		source.sendFeedback(prefix().append(languages.label(code) + ": " + Discovery.progress().entries().size() + " words."));
		source.sendFeedback(gray("  /lc progress export – save a copy"));
		source.sendFeedback(gray("  /lc progress import <file> – restore a copy (Tab lists them)"));
		source.sendFeedback(gray("  /lc progress reset – start this language over (asks first)"));
		List<String> exports = exportNames();
		if (!exports.isEmpty()) {
			MutableComponent line = gray("  Copies: ");
			for (String name : exports.subList(0, Math.min(3, exports.size()))) {
				line.append(suggest("[" + name + "]", "/lc progress import " + name, "Click, then press Enter to restore this copy"));
				line.append(" ");
			}
			source.sendFeedback(line.append(folderLink()));
		}
		return 1;
	}

	private static int export(FabricClientCommandSource source) throws IOException {
		String code = LinguaCraftClient.config().learningLanguage;
		Discovery.flush();
		Path file = store().export(code, "");
		if (file == null) {
			source.sendError(Component.literal("Nothing to export yet for " + LinguaCraftClient.languages().label(code) + "."));
			return 0;
		}
		source.sendFeedback(prefix().append("saved a copy of your " + LinguaCraftClient.languages().label(code)
				+ " progress as " + file.getFileName() + " ").append(folderLink()));
		return 1;
	}

	private static int importFile(FabricClientCommandSource source, String name) throws IOException {
		String fileName = name.strip();
		if (fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
			source.sendError(Component.literal("Give just the file name from config/linguacraft/exports/ (press Tab)."));
			return 0;
		}
		if (!fileName.endsWith(".json")) {
			fileName += ".json";
		}
		Path file = store().exportsDirectory().resolve(fileName);
		if (!file.toFile().isFile()) {
			source.sendError(Component.literal("No file called " + fileName + " in config/linguacraft/exports/."));
			return 0;
		}
		Discovery.flush();
		ProgressStore.Imported imported;
		try {
			imported = store().importFrom(file);
		} catch (IOException e) {
			source.sendError(Component.literal("Not imported: " + e.getMessage()));
			return 0;
		}
		boolean current = imported.language().equals(LinguaCraftClient.config().learningLanguage);
		if (current) {
			Discovery.reloadWithoutSaving();
		}
		LanguageService languages = LinguaCraftClient.languages();
		source.sendFeedback(prefix().append("imported " + imported.words() + " words for " + languages.label(imported.language()) + "."
				+ (imported.backup() != null ? " What was there before is saved as " + imported.backup().getFileName() + "." : "")));
		if (!current) {
			source.sendFeedback(gray("  You're learning " + languages.label(LinguaCraftClient.config().learningLanguage)
					+ " right now; switch with /lc lang " + imported.language()));
		}
		return 1;
	}

	private static int reset(FabricClientCommandSource source, String input, boolean confirmed) throws IOException {
		String code = Config.normaliseLanguageCode(input, "");
		if (code.isEmpty()) {
			source.sendError(Component.literal("Unknown language code '" + input + "'."));
			return 0;
		}
		LanguageService languages = LinguaCraftClient.languages();
		boolean current = code.equals(LinguaCraftClient.config().learningLanguage);
		if (current) {
			Discovery.flush();
		}
		int words = current ? Discovery.progress().entries().size() : store().load(code).entries.size();
		if (words == 0 && !store().file(code).toFile().exists()) {
			source.sendError(Component.literal("There's no progress for " + languages.label(code) + " to reset."));
			return 0;
		}
		if (!confirmed) {
			source.sendFeedback(prefix().append(Component.literal("This deletes all " + words + " words for "
					+ languages.label(code) + " (unlocks, notes, everything). A copy is saved first. ").withStyle(ChatFormatting.RED))
					.append(suggest("[Yes, reset " + languages.name(code) + "]", "/lc progress reset " + code + " confirm",
							"Click, then press Enter")));
			return 1;
		}
		Path backup = store().reset(code);
		if (current) {
			Discovery.reloadWithoutSaving();
		}
		source.sendFeedback(prefix().append(languages.label(code) + " starts fresh."
				+ (backup != null ? " The old progress is saved as " + backup.getFileName() + " (/lc progress import to undo)." : "")));
		return 1;
	}

	private static List<String> exportNames() {
		try {
			return store().exports().stream().map(path -> path.getFileName().toString()).toList();
		} catch (IOException e) {
			return List.of();
		}
	}

	private static Component folderLink() {
		Path folder = store().exportsDirectory();
		return Component.literal("[Open folder]").withStyle(style -> style.withColor(ChatFormatting.AQUA)
				.withClickEvent(new ClickEvent.OpenFile(folder))
				.withHoverEvent(new HoverEvent.ShowText(Component.literal(folder.toString()))));
	}

	private static Component suggest(String label, String command, String hover) {
		return Component.literal(label).withStyle(style -> style.withColor(ChatFormatting.AQUA)
				.withClickEvent(new ClickEvent.SuggestCommand(command))
				.withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))));
	}

	private static MutableComponent prefix() {
		return Component.literal("[LinguaCraft] ").withStyle(ChatFormatting.GOLD);
	}

	private static MutableComponent gray(String text) {
		return Component.literal(text).withStyle(ChatFormatting.GRAY);
	}
}
