package com.linguacraft.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.linguacraft.LinguaCraftClient;
import com.linguacraft.compat.JadeCompat;
import com.linguacraft.hud.HudMode;
import com.linguacraft.hud.HudPosition;
import com.linguacraft.learning.AnswerStrictness;
import com.linguacraft.ui.DisplayMode;
import com.linguacraft.util.AtomicFiles;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.TextColor;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The mod's settings, stored in {@code config/linguacraft/config.json}.
 *
 * <p>To add a setting in a later phase, add a public field with its default value.
 * Loading fills in any field that is missing from the file, and a field with a broken value
 * falls back to its default without affecting the others.
 */
public final class Config {
	public static final int CURRENT_VERSION = 1;
	public static final String DEFAULT_REFERENCE_LANGUAGE = "en_us";
	public static final String DEFAULT_LEARNING_LANGUAGE = "de_de";
	public static final String DEFAULT_TOOLTIP_COLOR = "#55FFFF";

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final Pattern LANGUAGE_CODE = Pattern.compile("[a-z0-9_.-]+");

	public int version = CURRENT_VERSION;

	// Languages (Phase 1)
	public String referenceLanguage = DEFAULT_REFERENCE_LANGUAGE;
	public String learningLanguage = DEFAULT_LEARNING_LANGUAGE;

	// Tooltips (Phase 2)
	public boolean tooltipsEnabled = true;
	/** Show the learning-language line only while Shift is held. */
	public boolean tooltipRequiresShift = false;
	/** "#RRGGBB" or a Minecraft colour name such as "aqua". Also used for the learning name in the HUD. */
	public String tooltipColor = DEFAULT_TOOLTIP_COLOR;

	// Look-at HUD (Phase 3)
	/** Defaults to "jade" when Jade is installed, so the two panels don't draw on top of each other. */
	public HudMode hudMode = JadeCompat.isLoaded() ? HudMode.JADE : HudMode.OWN;
	public HudPosition hudPosition = HudPosition.TOP_CENTER;
	/** Size multiplier for the panel, 0.5 to 3. */
	public double hudScale = 1.0;
	/** Background darkness, 0 (invisible) to 1 (solid black). */
	public double hudBackgroundOpacity = 0.6;

	// Discovery (Phase 4)
	/** How long to look at something, or hover its tooltip, before it counts as seen. 0.1 to 10. */
	public double discoveryLookSeconds = 1.0;
	/** Show a "New word" toast the first time you see something. */
	public boolean discoveryToasts = true;

	// Answers (Phase 7)
	/** "lenient": accents, special letters, spaces, hyphens and apostrophes optional. "strict": exact letters. */
	public AnswerStrictness answerStrictness = AnswerStrictness.LENIENT;
	/** Accept one wrong letter in answers of 6 or more letters. */
	public boolean typoTolerance = false;
	/** Offer multiple choice for non-Latin languages (the default way to answer for Chinese, Japanese and Korean). */
	public boolean multipleChoiceForNonLatin = true;

	// Learning modes and quiz (Phase 8)
	/** "both", "hide" (learning name only) or "reverse" (reference name only). Hold H to see the other. */
	public DisplayMode displayMode = DisplayMode.BOTH;
	/** Ask a quiz question in chat every quizIntervalMinutes. */
	public boolean quizEnabled = false;
	/** Minutes between quiz questions, 1 to 60. */
	public int quizIntervalMinutes = 10;

	public static Path directory() {
		return FabricLoader.getInstance().getConfigDir().resolve(LinguaCraftClient.MOD_ID);
	}

	public static Path file() {
		return directory().resolve("config.json");
	}

	/** Loads the config, creating or repairing the file as needed. Never throws. */
	public static Config load() {
		Path file = file();
		if (!Files.exists(file)) {
			Config config = new Config();
			config.save();
			LinguaCraftClient.LOGGER.info("Created default config at {}", file);
			return config;
		}

		JsonObject json;
		try {
			JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
			if (!parsed.isJsonObject()) {
				throw new IllegalStateException("top level is not a JSON object");
			}
			json = parsed.getAsJsonObject();
		} catch (IOException | RuntimeException e) {
			LinguaCraftClient.LOGGER.warn("Could not read {} ({}). Starting with default settings.", file, e.getMessage());
			backUpBrokenFile(file);
			Config config = new Config();
			config.save();
			return config;
		}

		Config config = new Config();
		boolean repaired = config.readFrom(json);
		repaired |= config.validate();
		if (repaired) {
			config.save();
		}
		return config;
	}

	/** Writes the config to disk. Logs instead of throwing if that fails. */
	public void save() {
		try {
			AtomicFiles.writeString(file(), GSON.toJson(this) + System.lineSeparator());
		} catch (IOException e) {
			LinguaCraftClient.LOGGER.error("Could not save {}", file(), e);
		}
	}

	/**
	 * Copies every known field that is present and readable in {@code json}.
	 *
	 * @return true if any field was missing or broken, so the file should be rewritten
	 */
	private boolean readFrom(JsonObject json) {
		boolean repaired = false;
		for (Field field : Config.class.getDeclaredFields()) {
			int modifiers = field.getModifiers();
			if (Modifier.isStatic(modifiers) || Modifier.isTransient(modifiers)) {
				continue;
			}

			JsonElement element = json.get(field.getName());
			if (element == null || element.isJsonNull()) {
				repaired = true;
				continue;
			}

			// Gson would quietly read "yes" as false, so only accept a real true/false.
			if (field.getType() == boolean.class
					&& !(element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean())) {
				LinguaCraftClient.LOGGER.warn("Config field '{}' must be true or false, not {}. Using the default.",
						field.getName(), element);
				repaired = true;
				continue;
			}

			try {
				Object value = GSON.fromJson(element, field.getGenericType());
				if (value != null) {
					field.set(this, value);
				} else {
					// E.g. "hudMode": "sideways" -- not one of the allowed words.
					LinguaCraftClient.LOGGER.warn("Config field '{}' has an unknown value ({}). Using the default.",
							field.getName(), element);
					repaired = true;
				}
			} catch (RuntimeException | IllegalAccessException e) {
				LinguaCraftClient.LOGGER.warn("Config field '{}' has an invalid value ({}). Using the default.",
						field.getName(), element);
				repaired = true;
			}
		}
		return repaired;
	}

	/**
	 * Fixes values that parsed but don't make sense.
	 *
	 * @return true if anything was changed
	 */
	private boolean validate() {
		boolean changed = false;

		if (version > CURRENT_VERSION) {
			LinguaCraftClient.LOGGER.warn("config.json is from a newer version of the mod (version {}). Reading it anyway.", version);
		} else if (version < CURRENT_VERSION) {
			version = CURRENT_VERSION;
			changed = true;
		}

		String reference = normaliseLanguageCode(referenceLanguage, DEFAULT_REFERENCE_LANGUAGE);
		if (!reference.equals(referenceLanguage)) {
			referenceLanguage = reference;
			changed = true;
		}

		String learning = normaliseLanguageCode(learningLanguage, DEFAULT_LEARNING_LANGUAGE);
		if (!learning.equals(learningLanguage)) {
			learningLanguage = learning;
			changed = true;
		}

		if (tooltipColor == null || TextColor.parseColor(tooltipColor.trim()).isError()) {
			LinguaCraftClient.LOGGER.warn("Config field 'tooltipColor' is not a colour ({}). Using {}.", tooltipColor, DEFAULT_TOOLTIP_COLOR);
			tooltipColor = DEFAULT_TOOLTIP_COLOR;
			changed = true;
		}

		double scale = clamp("hudScale", hudScale, 0.5, 3.0, 1.0);
		if (scale != hudScale) {
			hudScale = scale;
			changed = true;
		}

		double opacity = clamp("hudBackgroundOpacity", hudBackgroundOpacity, 0.0, 1.0, 0.6);
		if (opacity != hudBackgroundOpacity) {
			hudBackgroundOpacity = opacity;
			changed = true;
		}

		int interval = Math.max(1, Math.min(60, quizIntervalMinutes));
		if (interval != quizIntervalMinutes) {
			LinguaCraftClient.LOGGER.warn("Config field 'quizIntervalMinutes' must be between 1 and 60. Using {}.", interval);
			quizIntervalMinutes = interval;
			changed = true;
		}

		double lookSeconds = clamp("discoveryLookSeconds", discoveryLookSeconds, 0.1, 10.0, 1.0);
		if (lookSeconds != discoveryLookSeconds) {
			discoveryLookSeconds = lookSeconds;
			changed = true;
		}

		return changed;
	}

	private static double clamp(String name, double value, double min, double max, double fallback) {
		if (Double.isNaN(value)) {
			return fallback;
		}
		double clamped = Math.max(min, Math.min(max, value));
		if (clamped != value) {
			LinguaCraftClient.LOGGER.warn("Config field '{}' must be between {} and {}. Using {}.", name, min, max, clamped);
		}
		return clamped;
	}

	/** Lowercases and trims a language code, or returns {@code fallback} if it can't be a valid code. */
	public static String normaliseLanguageCode(String code, String fallback) {
		if (code == null) {
			return fallback;
		}
		String normalised = code.trim().toLowerCase(Locale.ROOT);
		return LANGUAGE_CODE.matcher(normalised).matches() ? normalised : fallback;
	}

	private static void backUpBrokenFile(Path file) {
		try {
			Path backup = AtomicFiles.backUp(file, true);
			LinguaCraftClient.LOGGER.warn("Kept the unreadable config as {}", backup);
		} catch (IOException e) {
			LinguaCraftClient.LOGGER.warn("Could not back up the unreadable config", e);
		}
	}
}
