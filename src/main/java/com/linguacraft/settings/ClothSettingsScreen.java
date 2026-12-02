package com.linguacraft.settings;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.compat.JadeCompat;
import com.linguacraft.config.Config;
import com.linguacraft.hud.HudMode;
import com.linguacraft.hud.HudPosition;
import com.linguacraft.lang.LanguageService;
import com.linguacraft.learning.AnswerStrictness;
import com.linguacraft.progress.Discovery;
import com.linguacraft.ui.DisplayMode;
import com.linguacraft.ui.LearningColor;
import me.shedaniel.clothconfig2.api.AbstractConfigListEntry;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import me.shedaniel.clothconfig2.gui.entries.DropdownBoxEntry;
import me.shedaniel.clothconfig2.impl.builders.DropdownMenuBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The in-game settings screen, built with Cloth Config. Only loaded when Cloth Config is installed
 * (through {@link SettingsScreens}).
 *
 * <p>Every entry's tooltip ends with the config.json field it changes. Saving writes config.json
 * and applies everything at once; nothing needs a restart.
 */
final class ClothSettingsScreen {
	private ClothSettingsScreen() {
	}

	static Screen create(Screen parent) {
		Config config = LinguaCraftClient.config();
		ConfigBuilder builder = ConfigBuilder.create()
				.setParentScreen(parent)
				.setTitle(Component.literal("LinguaCraft settings"))
				.setSavingRunnable(() -> {
					config.save();
					LinguaCraftClient.applyConfig();
				});
		ConfigEntryBuilder entries = builder.entryBuilder();

		addLanguages(builder.getOrCreateCategory(Component.literal("Languages")), entries, config);
		addTooltips(builder.getOrCreateCategory(Component.literal("Tooltips")), entries, config);
		addHud(builder.getOrCreateCategory(Component.literal("HUD")), entries, config);
		addDiscovery(builder.getOrCreateCategory(Component.literal("Discovery")), entries, config);
		addAnswers(builder.getOrCreateCategory(Component.literal("Answers")), entries, config);
		addModes(builder.getOrCreateCategory(Component.literal("Modes")), entries, config);
		addQuiz(builder.getOrCreateCategory(Component.literal("Quiz")), entries, config);
		return builder.build();
	}

	// ---- Languages ---------------------------------------------------------------------------------

	private static void addLanguages(ConfigCategory category, ConfigEntryBuilder entries, Config config) {
		category.addEntry(languageDropdown(entries, "Reference language",
				"The language you already know.", "referenceLanguage",
				config.referenceLanguage, Config.DEFAULT_REFERENCE_LANGUAGE, code -> config.referenceLanguage = code));
		category.addEntry(languageDropdown(entries, "Learning language",
				"The language you're studying. Each one keeps its own progress.", "learningLanguage",
				config.learningLanguage, Config.DEFAULT_LEARNING_LANGUAGE, code -> config.learningLanguage = code));
		category.addEntry(entries.startTextDescription(Component.literal(
						"Type to search, e.g. \"Deutsch\" or \"ja_jp\". These are independent of the language the game itself uses.")
				.withStyle(ChatFormatting.GRAY)).build());
	}

	/** A searchable dropdown of every language the game lists, shown as e.g. "Deutsch (de_de)". */
	private static AbstractConfigListEntry<String> languageDropdown(ConfigEntryBuilder entries, String name, String description,
			String field, String value, String defaultValue, Consumer<String> save) {
		LanguageService languages = LinguaCraftClient.languages();
		List<LanguageService.AvailableLanguage> available = languages.availableLanguages().stream()
				.sorted(Comparator.comparing(language -> language.label().toLowerCase(Locale.ROOT)))
				.toList();
		List<String> codes = available.stream().map(LanguageService.AvailableLanguage::code).toList();

		return entries.startDropdownMenu(Component.literal(name),
						new LanguageCell(value, text -> toCode(text, available), code -> Component.literal(languages.label(code))),
						DropdownMenuBuilder.CellCreatorBuilder.of(code -> Component.literal(languages.label(code))))
				.setSelections(codes)
				.setDefaultValue(defaultValue)
				.setErrorSupplier(code -> languages.isAvailable(code)
						? Optional.empty()
						: Optional.of(Component.literal("Not a language Minecraft knows")))
				.setTooltip(tooltip(description, field))
				.setSaveConsumer(save)
				.build();
	}

	/**
	 * Cloth's text box for the dropdown, made friendlier: while it still shows the current language, the
	 * list shows every language (Cloth would filter by "Deutsch (de_de)" and show only that), and the
	 * first key you press replaces that text instead of being added to the end of it.
	 */
	private static final class LanguageCell extends DropdownBoxEntry.DefaultSelectionTopCellElement<String> {
		LanguageCell(String value, java.util.function.Function<String, String> toCode,
				java.util.function.Function<String, Component> toText) {
			super(value, toCode, toText);
		}

		/** True while the box shows a language's own label, i.e. nothing has been typed yet. */
		private boolean showingLabel() {
			String text = textFieldWidget.getValue();
			return text.equals(toTextFunction.apply(getValue()).getString());
		}

		@Override
		public Component getSearchTerm() {
			return showingLabel() ? Component.empty() : super.getSearchTerm();
		}

		@Override
		public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
			if (textFieldWidget.isFocused() && showingLabel()) {
				textFieldWidget.setValue("");
			}
			return super.charTyped(event);
		}

		@Override
		public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
			if (textFieldWidget.isFocused() && showingLabel()
					&& (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE
					|| event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_DELETE)) {
				textFieldWidget.setValue("");
				return true;
			}
			return super.keyPressed(event);
		}
	}

	/** Turns what was typed or picked ("Deutsch (de_de)", "de_de", "Deutsch") into a language code. */
	private static String toCode(String text, List<LanguageService.AvailableLanguage> available) {
		String typed = text.trim();
		for (LanguageService.AvailableLanguage language : available) {
			if (language.code().equalsIgnoreCase(typed) || language.label().equalsIgnoreCase(typed)) {
				return language.code();
			}
		}
		for (LanguageService.AvailableLanguage language : available) {
			if (language.name().equalsIgnoreCase(typed)) {
				return language.code();
			}
		}
		return typed.toLowerCase(Locale.ROOT); // not a known language; the error supplier says so
	}

	// ---- Tooltips ----------------------------------------------------------------------------------

	private static void addTooltips(ConfigCategory category, ConfigEntryBuilder entries, Config config) {
		category.addEntry(entries.startBooleanToggle(Component.literal("Show learning name in tooltips"), config.tooltipsEnabled)
				.setDefaultValue(true)
				.setTooltip(tooltip("Adds the learning-language name under every item's name.", "tooltipsEnabled"))
				.setSaveConsumer(value -> config.tooltipsEnabled = value)
				.build());
		category.addEntry(entries.startBooleanToggle(Component.literal("Only while Shift is held"), config.tooltipRequiresShift)
				.setDefaultValue(false)
				.setTooltip(tooltip("Hide the extra line until you hold Shift.", "tooltipRequiresShift"))
				.setSaveConsumer(value -> config.tooltipRequiresShift = value)
				.build());

		String originalColor = config.tooltipColor;
		int originalRgb = LearningColor.get().getValue() & 0xFFFFFF;
		category.addEntry(entries.startColorField(Component.literal("Learning-language colour"), originalRgb)
				.setDefaultValue(0x55FFFF)
				.setTooltip(tooltip("Colour of learning-language names in tooltips, the HUD and toasts.", "tooltipColor"))
				.setSaveConsumer(rgb -> {
					int value = rgb & 0xFFFFFF;
					// Keep e.g. "gold" as written unless the colour was actually changed.
					config.tooltipColor = value == originalRgb ? originalColor : String.format(Locale.ROOT, "#%06X", value);
				})
				.build());
	}

	// ---- HUD ---------------------------------------------------------------------------------------

	private static void addHud(ConfigCategory category, ConfigEntryBuilder entries, Config config) {
		String jadeNote = JadeCompat.isLoaded()
				? "Jade is installed."
				: "Jade isn't installed, so \"Jade\" shows LinguaCraft's own panel.";
		category.addEntry(entries.startEnumSelector(Component.literal("Look-at panel"), HudMode.class, config.hudMode)
				.setDefaultValue(JadeCompat.isLoaded() ? HudMode.JADE : HudMode.OWN)
				.setEnumNameProvider(mode -> Component.literal(switch ((HudMode) mode) {
					case OWN -> "LinguaCraft's own";
					case JADE -> "Inside Jade";
					case OFF -> "Off";
				}))
				.setTooltip(tooltip("Show the names of what you're looking at. " + jadeNote, "hudMode"))
				.setSaveConsumer(mode -> config.hudMode = mode)
				.build());
		category.addEntry(entries.startEnumSelector(Component.literal("Position"), HudPosition.class, config.hudPosition)
				.setDefaultValue(HudPosition.TOP_CENTER)
				.setEnumNameProvider(position -> Component.literal(switch ((HudPosition) position) {
					case TOP_CENTER -> "Top centre";
					case TOP_LEFT -> "Top left";
					case TOP_RIGHT -> "Top right";
					case BOTTOM_LEFT -> "Bottom left";
					case BOTTOM_RIGHT -> "Bottom right";
				}))
				.setTooltip(tooltip("Where the panel sits on screen.", "hudPosition"))
				.setSaveConsumer(position -> config.hudPosition = position)
				.build());
		category.addEntry(entries.startIntSlider(Component.literal("Size"), (int) Math.round(config.hudScale * 100), 50, 300)
				.setDefaultValue(100)
				.setTextGetter(percent -> Component.literal(percent + "%"))
				.setTooltip(tooltip("How big the panel is.", "hudScale"))
				.setSaveConsumer(percent -> config.hudScale = percent / 100.0)
				.build());
		category.addEntry(entries.startIntSlider(Component.literal("Background"), (int) Math.round(config.hudBackgroundOpacity * 100), 0, 100)
				.setDefaultValue(60)
				.setTextGetter(percent -> Component.literal(percent + "% dark"))
				.setTooltip(tooltip("How dark the panel's background is. 0% is see-through.", "hudBackgroundOpacity"))
				.setSaveConsumer(percent -> config.hudBackgroundOpacity = percent / 100.0)
				.build());
	}

	// ---- Discovery -----------------------------------------------------------------------------------

	private static void addDiscovery(ConfigCategory category, ConfigEntryBuilder entries, Config config) {
		category.addEntry(entries.startIntSlider(Component.literal("Time before a word counts"),
						(int) Math.round(config.discoveryLookSeconds * 10), 1, 100)
				.setDefaultValue(10)
				.setTextGetter(tenths -> Component.literal(String.format(Locale.ROOT, "%.1f s", tenths / 10.0)))
				.setTooltip(tooltip("How long to look at something, or hover its tooltip, before it counts as seen.",
						"discoveryLookSeconds"))
				.setSaveConsumer(tenths -> config.discoveryLookSeconds = tenths / 10.0)
				.build());
		category.addEntry(entries.startBooleanToggle(Component.literal("\"New word\" pop-ups"), config.discoveryToasts)
				.setDefaultValue(true)
				.setTooltip(tooltip("Show a toast the first time you see something.", "discoveryToasts"))
				.setSaveConsumer(value -> config.discoveryToasts = value)
				.build());
		int seen = Discovery.progress().entries().size();
		category.addEntry(entries.startTextDescription(Component.literal("Words seen so far in "
						+ LinguaCraftClient.languages().label(Discovery.progress().language) + ": " + seen)
				.withStyle(ChatFormatting.GRAY)).build());
	}

	// ---- Answers -------------------------------------------------------------------------------------

	private static void addAnswers(ConfigCategory category, ConfigEntryBuilder entries, Config config) {
		category.addEntry(entries.startEnumSelector(Component.literal("Spelling"), AnswerStrictness.class, config.answerStrictness)
				.setDefaultValue(AnswerStrictness.LENIENT)
				.setEnumNameProvider(strictness -> Component.literal(strictness == AnswerStrictness.LENIENT ? "Lenient" : "Strict"))
				.setTooltip(tooltip("Lenient: accents and special letters are optional (é = e, ß = ss), and spaces, hyphens "
						+ "and apostrophes don't matter. Strict: every letter and accent must be right.", "answerStrictness"))
				.setSaveConsumer(strictness -> config.answerStrictness = strictness)
				.build());
		category.addEntry(entries.startBooleanToggle(Component.literal("Forgive one typo"), config.typoTolerance)
				.setDefaultValue(false)
				.setTooltip(tooltip("Accept one wrong, missing or swapped letter in words of 6 or more letters.", "typoTolerance"))
				.setSaveConsumer(value -> config.typoTolerance = value)
				.build());
		category.addEntry(entries.startBooleanToggle(Component.literal("Multiple choice for non-Latin scripts"), config.multipleChoiceForNonLatin)
				.setDefaultValue(true)
				.setTooltip(tooltip("Offer 4 options to pick from for languages like Japanese, Russian or Greek. "
						+ "Chinese, Japanese and Korean start in multiple choice; typing is always available.", "multipleChoiceForNonLatin"))
				.setSaveConsumer(value -> config.multipleChoiceForNonLatin = value)
				.build());
	}

	// ---- Learning modes and quiz -------------------------------------------------------------------

	private static void addModes(ConfigCategory category, ConfigEntryBuilder entries, Config config) {
		category.addEntry(entries.startEnumSelector(Component.literal("Show names"), DisplayMode.class, config.displayMode)
				.setDefaultValue(DisplayMode.BOTH)
				.setEnumNameProvider(mode -> Component.literal(switch ((DisplayMode) mode) {
					case BOTH -> "Both languages";
					case HIDE -> "Hide: learning language only";
					case REVERSE -> "Reverse: recall it yourself";
				}))
				.setTooltip(tooltip("For the look-at panel and tooltips. Hide shows only the language you're learning; "
						+ "reverse shows only the one you know, so you have to think of the word. Hold H to see the other name.",
						"displayMode"))
				.setSaveConsumer(mode -> config.displayMode = mode)
				.build());
	}

	private static void addQuiz(ConfigCategory category, ConfigEntryBuilder entries, Config config) {
		// One slider for both settings: "Off", or how many minutes between questions.
		category.addEntry(entries.startIntSlider(Component.literal("Quiz questions in chat"),
						config.quizEnabled ? config.quizIntervalMinutes : 0, 0, 60)
				.setDefaultValue(0)
				.setTextGetter(minutes -> Component.literal(minutes == 0 ? "Off"
						: minutes == 1 ? "Every minute" : "Every " + minutes + " minutes"))
				.setTooltip(
						Component.literal("Now and then, ask \"What is Oak Log in German?\" in chat. Answer with /lc a <word> or K. "
								+ "Never over a menu or within 10 seconds of taking damage. Only on your screen; nothing is sent to the server."),
						Component.literal("config.json: quizEnabled").withStyle(ChatFormatting.GRAY),
						Component.literal("config.json: quizIntervalMinutes").withStyle(ChatFormatting.GRAY))
				.setSaveConsumer(minutes -> {
					config.quizEnabled = minutes > 0;
					if (minutes > 0) {
						config.quizIntervalMinutes = minutes;
					}
				})
				.build());
		category.addEntry(entries.startTextDescription(Component.literal(
						"Words you miss, give up on or unlock with hints come up most often; words you know well, rarely.")
				.withStyle(ChatFormatting.GRAY)).build());
	}

	// ---- Helpers -------------------------------------------------------------------------------------

	/** A description plus, in grey, the config.json field it changes. */
	private static Component[] tooltip(String description, String field) {
		return new Component[] {
				Component.literal(description),
				Component.literal("config.json: " + field).withStyle(ChatFormatting.GRAY)
		};
	}
}
