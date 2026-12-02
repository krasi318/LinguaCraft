package com.linguacraft.hud;

import com.linguacraft.LinguaCraftClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * Works out what's under the crosshair once per game tick. Shared by the look-at panel and discovery
 * tracking, so the target is found once even when both need it (and even with the panel turned off).
 */
public final class LookTracker {
	private static LookTarget current;
	private static boolean errorLogged;

	private LookTracker() {
	}

	/** Must be registered before anything that reads {@link #current()} in the same tick. */
	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(LookTracker::tick);
	}

	public static Optional<LookTarget> current() {
		return Optional.ofNullable(current);
	}

	private static void tick(Minecraft minecraft) {
		try {
			LookTarget found = LookTarget.find(minecraft).orElse(null);
			// Keep the same object while the target doesn't change, so caches keyed on it stay valid.
			LookTarget previous = current;
			if (found != null && previous != null && found.key().equals(previous.key())
					&& ItemStack.isSameItemSameComponents(found.icon(), previous.icon())) {
				return;
			}
			current = found;
		} catch (RuntimeException e) {
			current = null;
			if (!errorLogged) {
				errorLogged = true;
				LinguaCraftClient.LOGGER.error("Could not work out what's under the crosshair", e);
			}
		}
	}
}
