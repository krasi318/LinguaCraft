package com.linguacraft.ui;

import com.linguacraft.LinguaCraftClient;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.TextColor;

/** The colour learning-language names are drawn in (config "tooltipColor"), parsed once and cached. */
public final class LearningColor {
	private static final TextColor FALLBACK = TextColor.fromLegacyFormat(ChatFormatting.AQUA);

	private static volatile String cachedText;
	private static volatile TextColor cachedColor = FALLBACK;

	private LearningColor() {
	}

	public static TextColor get() {
		String text = LinguaCraftClient.config().tooltipColor;
		if (text != null && text.equals(cachedText)) {
			return cachedColor;
		}
		TextColor parsed = text == null ? FALLBACK : TextColor.parseColor(text.trim()).result().orElse(FALLBACK);
		cachedColor = parsed;
		cachedText = text;
		return parsed;
	}
}
