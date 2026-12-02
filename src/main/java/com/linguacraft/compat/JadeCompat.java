package com.linguacraft.compat;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.hud.HudMode;
import com.linguacraft.ui.DisplayMode;
import com.linguacraft.ui.LearningColor;
import com.linguacraft.ui.RevealKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Everything the rest of the mod needs to know about Jade, without touching a single Jade class.
 * The Jade plugin itself lives in {@code compat.jade} and is only loaded by Jade.
 */
public final class JadeCompat {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("jade");
	private static final AtomicInteger LINES_ADDED = new AtomicInteger();

	private JadeCompat() {
	}

	public static boolean isLoaded() {
		return LOADED;
	}

	/** True when Jade is installed and the config asks for the line to go into Jade's panel. */
	public static boolean isActive() {
		return LOADED && LinguaCraftClient.config().hudMode == HudMode.JADE;
	}

	/**
	 * The line the Jade plugin adds under Jade's object name, or empty when there's nothing to add.
	 * In reverse mode it only appears while H is held; in hide mode see {@link #hiddenNameReplacement}.
	 */
	public static Optional<Component> learningLine(String key) {
		if (!isActive()) {
			return Optional.empty();
		}
		DisplayMode mode = LinguaCraftClient.config().displayMode;
		if (mode != DisplayMode.BOTH && !RevealKey.isHeld()) {
			return Optional.empty();
		}
		return line(key);
	}

	/** In hide mode (H not held): the learning name to show instead of Jade's object name. */
	public static Optional<Component> hiddenNameReplacement(String key) {
		if (!isActive() || LinguaCraftClient.config().displayMode != DisplayMode.HIDE || RevealKey.isHeld()) {
			return Optional.empty();
		}
		return line(key);
	}

	private static Optional<Component> line(String key) {
		String name = LinguaCraftClient.languages().getLearning(key);
		if (name.isBlank()) {
			return Optional.empty();
		}
		LINES_ADDED.incrementAndGet();
		TextColor color = LearningColor.get();
		return Optional.of(Component.literal(name).withStyle(style -> style.withColor(color)));
	}

	/** How many lines have been added to Jade's panel so far (for tests and debugging). */
	public static int linesAdded() {
		return LINES_ADDED.get();
	}
}
