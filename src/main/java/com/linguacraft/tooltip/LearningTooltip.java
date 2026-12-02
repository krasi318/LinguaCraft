package com.linguacraft.tooltip;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.config.Config;
import com.linguacraft.lang.LanguageService;
import com.linguacraft.lang.TranslationKeys;
import com.linguacraft.ui.LearningColor;
import com.linguacraft.ui.RevealKey;
import net.minecraft.ChatFormatting;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.Optional;

/**
 * Adds the learning-language name as the second line of every item tooltip, right under the item's name.
 * In hide mode the learning name replaces the item's name instead; in reverse mode it only shows while H is held.
 *
 * <p>Fabric's tooltip event fires wherever the game builds a tooltip: every inventory and container,
 * the creative tabs and the recipe book. The name is looked up fresh each time,
 * so switching the learning language changes tooltips immediately.
 */
public final class LearningTooltip {
	private static volatile boolean errorLogged;

	private LearningTooltip() {
	}

	public static void register() {
		ItemTooltipCallback.EVENT.register(LearningTooltip::onTooltip);
	}

	private static void onTooltip(ItemStack stack, Item.TooltipContext context, TooltipFlag flag, List<Component> lines) {
		try {
			Config config = LinguaCraftClient.config();
			if (!config.tooltipsEnabled || lines.isEmpty()) {
				return;
			}
			if (config.tooltipRequiresShift && !isShiftDown()) {
				return;
			}
			switch (config.displayMode) {
				case BOTH -> lineFor(stack, config).ifPresent(line -> lines.add(1, line));
				case HIDE -> hideReferenceName(stack, lines);
				case REVERSE -> {
					// Only the game's own name; the learning name appears while H is held.
					if (RevealKey.isHeld()) {
						lineFor(stack, config).ifPresent(line -> lines.add(1, line));
					}
				}
			}
		} catch (RuntimeException e) {
			// A tooltip runs every frame, so log the first failure only and never crash the game.
			if (!errorLogged) {
				errorLogged = true;
				LinguaCraftClient.LOGGER.error("Could not add the learning-language tooltip line", e);
			}
		}
	}

	/**
	 * The extra tooltip line for {@code stack}: its learning-language name in the configured colour.
	 * Empty when the learning language has no name for it, or the name is the same as the reference name.
	 */
	public static Optional<Component> lineFor(ItemStack stack, Config config) {
		if (stack.isEmpty()) {
			return Optional.empty();
		}

		LanguageService languages = LinguaCraftClient.languages();
		String key = TranslationKeys.of(stack);
		String learning = languages.getLearning(key).trim();
		if (learning.isEmpty() || learning.equals(languages.getReference(key).trim())) {
			return Optional.empty();
		}

		TextColor color = LearningColor.get();
		return Optional.of(Component.literal(learning).withStyle(style -> style.withColor(color)));
	}

	/**
	 * Hide mode: the learning-language name takes the place of the item's name. Holding H shows the
	 * original name underneath. Only on the game thread, so creative-tab search still knows the real names.
	 */
	private static void hideReferenceName(ItemStack stack, List<Component> lines) {
		if (stack.isEmpty() || !Minecraft.getInstance().isSameThread()) {
			return;
		}
		String learning = LinguaCraftClient.languages().getLearning(TranslationKeys.of(stack)).trim();
		if (learning.isEmpty()) {
			return; // nothing to show instead
		}
		Component original = lines.getFirst();
		TextColor color = LearningColor.get();
		lines.set(0, Component.literal(learning).withStyle(style -> style.withColor(color)));
		if (RevealKey.isHeld()) {
			lines.add(1, original.copy().withStyle(ChatFormatting.GRAY));
		}
	}

	/** Tooltips are also built off the main thread (e.g. for creative search), where keys can't be read. */
	private static boolean isShiftDown() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.isSameThread() && minecraft.hasShiftDown();
	}
}
