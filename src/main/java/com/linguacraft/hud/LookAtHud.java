package com.linguacraft.hud;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.compat.JadeCompat;
import com.linguacraft.config.Config;
import com.linguacraft.lang.LanguageService;
import com.linguacraft.lang.LoadedLanguage;
import com.linguacraft.ui.DisplayMode;
import com.linguacraft.ui.LearningColor;
import com.linguacraft.ui.RevealKey;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/**
 * A WAILA-style panel showing the name of whatever is under the crosshair in both languages.
 *
 * <p>The target is worked out once per game tick by {@link LookTracker}, and the panel's text and size
 * only when the target, a language or the colour changes. Each frame just draws the cached panel.
 */
public final class LookAtHud {
	private static final int PADDING = 4;
	private static final int ICON_SIZE = 16;
	private static final int ICON_GAP = 4;

	private static Panel panel;
	private static Bounds lastBounds;
	private static int drawCount;
	private static boolean errorLogged;

	/** The finished panel for one target, in unscaled GUI units. */
	private record Panel(LookTarget target, LoadedLanguage reference, LoadedLanguage learning, TextColor color,
			DisplayMode mode, boolean revealed, List<Component> lines, int width, int height) {
	}

	/** Where the panel was last drawn, in scaled GUI units. */
	public record Bounds(int x, int y, int width, int height) {
	}

	private LookAtHud() {
	}

	public static void register() {
		// Drawn just before chat, so chat messages stay on top of the panel.
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath(LinguaCraftClient.MOD_ID, "look_at"), LookAtHud::extractRenderState);
	}

	/** The mode actually in use: "jade" without Jade installed falls back to the own panel. */
	public static HudMode effectiveMode(Config config) {
		if (config.hudMode == HudMode.JADE && !JadeCompat.isLoaded()) {
			return HudMode.OWN;
		}
		return config.hudMode;
	}

	// ---- Read by the game tests -----------------------------------------------------------------

	public static Optional<LookTarget> currentTarget() {
		return LookTracker.current();
	}

	/** The two lines of the panel as last drawn: reference name, learning name. */
	public static List<String> lastLines() {
		Panel current = panel;
		return current == null ? List.of() : current.lines().stream().map(Component::getString).toList();
	}

	public static Optional<Bounds> lastBounds() {
		return Optional.ofNullable(lastBounds);
	}

	/** Goes up by one every frame the panel is drawn. */
	public static int drawCount() {
		return drawCount;
	}

	// ---- Render: draw the cached panel ------------------------------------------------------------

	private static void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		try {
			draw(graphics);
		} catch (RuntimeException e) {
			logOnce(e);
		}
	}

	private static void draw(GuiGraphicsExtractor graphics) {
		Minecraft minecraft = Minecraft.getInstance();
		Config config = LinguaCraftClient.config();
		LookTarget current = LookTracker.current().orElse(null);
		if (current == null
				|| effectiveMode(config) != HudMode.OWN
				|| minecraft.gui.hud.isHidden()
				|| minecraft.getDebugOverlay().showDebugScreen()) {
			return;
		}

		Font font = minecraft.font;
		Panel shown = panelFor(current, font);

		float scale = (float) config.hudScale;
		int scaledWidth = Math.round(shown.width() * scale);
		int scaledHeight = Math.round(shown.height() * scale);
		int x = config.hudPosition.x(graphics.guiWidth(), scaledWidth);
		int y = config.hudPosition.y(graphics.guiHeight(), scaledHeight);

		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale, scale);

		int alpha = (int) Math.round(config.hudBackgroundOpacity * 255);
		if (alpha > 0) {
			graphics.fill(0, 0, shown.width(), shown.height(), alpha << 24);
		}

		int textX = PADDING;
		ItemStack icon = shown.target().icon();
		if (!icon.isEmpty()) {
			graphics.item(icon, PADDING, (shown.height() - ICON_SIZE) / 2);
			textX += ICON_SIZE + ICON_GAP;
		}
		int textY = (shown.height() - textHeight(font, shown.lines().size())) / 2;
		for (Component line : shown.lines()) {
			graphics.text(font, line, textX, textY, 0xFFFFFFFF, true);
			textY += font.lineHeight + 1;
		}

		graphics.pose().popMatrix();

		lastBounds = new Bounds(x, y, scaledWidth, scaledHeight);
		drawCount++;
	}

	/** Builds the panel, or reuses the last one if nothing it depends on has changed. */
	private static Panel panelFor(LookTarget target, Font font) {
		LanguageService languages = LinguaCraftClient.languages();
		LoadedLanguage reference = languages.reference();
		LoadedLanguage learning = languages.learning();
		TextColor color = LearningColor.get();
		DisplayMode mode = LinguaCraftClient.config().displayMode;
		boolean revealed = mode != DisplayMode.BOTH && RevealKey.isHeld();

		Panel cached = panel;
		if (cached != null && cached.target() == target && cached.reference() == reference
				&& cached.learning() == learning && cached.color().equals(color)
				&& cached.mode() == mode && cached.revealed() == revealed) {
			return cached;
		}

		Component referenceLine = nameOrPlaceholder(reference.get(target.key()), null);
		Component learningLine = nameOrPlaceholder(learning.get(target.key()), color);
		// Both names, or only one of them in hide/reverse mode (the other while H is held).
		List<Component> lines = switch (mode) {
			case BOTH -> List.of(referenceLine, learningLine);
			case HIDE -> revealed ? List.of(learningLine, referenceLine.copy().withStyle(ChatFormatting.GRAY)) : List.of(learningLine);
			case REVERSE -> revealed ? List.of(referenceLine, learningLine) : List.of(referenceLine);
		};

		int textWidth = 0;
		for (Component line : lines) {
			textWidth = Math.max(textWidth, font.width(line));
		}
		int iconWidth = target.icon().isEmpty() ? 0 : ICON_SIZE + ICON_GAP;
		int width = PADDING + iconWidth + textWidth + PADDING;
		int height = PADDING + Math.max(ICON_SIZE, textHeight(font, lines.size())) + PADDING;

		Panel built = new Panel(target, reference, learning, color, mode, revealed, lines, width, height);
		panel = built;
		return built;
	}

	private static Component nameOrPlaceholder(String name, TextColor color) {
		if (name.isBlank()) {
			return Component.literal(LanguageService.PLACEHOLDER).withStyle(ChatFormatting.DARK_GRAY);
		}
		return color == null
				? Component.literal(name)
				: Component.literal(name).withStyle(style -> style.withColor(color));
	}

	private static int textHeight(Font font, int lines) {
		return font.lineHeight * lines + (lines - 1);
	}

	private static void logOnce(RuntimeException e) {
		if (!errorLogged) {
			errorLogged = true;
			LinguaCraftClient.LOGGER.error("The look-at panel hit an error; it will stay hidden where it can't be drawn", e);
		}
	}
}
