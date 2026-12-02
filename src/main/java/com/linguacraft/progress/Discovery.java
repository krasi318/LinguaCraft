package com.linguacraft.progress;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.config.Config;
import com.linguacraft.hud.LookTarget;
import com.linguacraft.hud.LookTracker;
import com.linguacraft.lang.LanguageService;
import com.linguacraft.lang.TranslationKeys;
import com.linguacraft.lang.Vocabulary;
import com.linguacraft.ui.LearningColor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Remembers every word the player encounters, per learning language. A word counts as seen when you:
 * <ul>
 *   <li>look at it for at least {@code discoveryLookSeconds} (block, mob or dropped item),</li>
 *   <li>get it into your inventory, or</li>
 *   <li>hover over its tooltip for at least {@code discoveryLookSeconds}.</li>
 * </ul>
 * Progress is saved when you leave a world, when the game closes and every 5 minutes, on a background
 * thread so saving never stutters the game.
 */
public final class Discovery {
	/** Technical things that aren't real vocabulary. */
	private static final Set<String> EXCLUDED = Set.of(
			"block.minecraft.air", "block.minecraft.void_air", "block.minecraft.cave_air",
			"block.minecraft.moving_piston", "block.minecraft.piston_head",
			"block.minecraft.barrier", "block.minecraft.light", "block.minecraft.structure_void",
			"block.minecraft.bubble_column", "block.minecraft.test_block", "block.minecraft.test_instance_block",
			"item.minecraft.debug_stick",
			"entity.minecraft.marker", "entity.minecraft.area_effect_cloud", "entity.minecraft.interaction",
			"entity.minecraft.block_display", "entity.minecraft.item_display", "entity.minecraft.text_display",
			"entity.minecraft.falling_block", "entity.minecraft.item", "entity.minecraft.ominous_item_spawner");

	private static final int AUTOSAVE_TICKS = 5 * 60 * 20;
	private static final int INVENTORY_SCAN_TICKS = 5;
	/** A tooltip counts as continuously hovered if it was drawn again within this time. */
	private static final long HOVER_GAP_NANOS = 250_000_000L;
	private static final SystemToast.SystemToastId NEW_WORD_TOAST = new SystemToast.SystemToastId(4000L);

	private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "LinguaCraft progress writer");
		thread.setDaemon(true);
		return thread;
	});

	private static ProgressStore store;
	private static Progress progress;
	private static boolean dirty;

	private static String lookKey;
	private static int lookTicks;
	private static boolean lookCounted;

	/** Words in the inventory at the last scan; null until the first scan after joining a world. */
	private static Set<String> inventoryKeys;
	private static int ticks;
	private static int ticksSinceSave;

	private static String hoverKey;
	private static long hoverStart;
	private static long hoverLast;
	private static boolean hoverCounted;

	private static int toastsShown;
	private static boolean errorLogged;

	private Discovery() {
	}

	/** Call after {@link LookTracker#register()}, so the look target is fresh each tick. */
	public static void register() {
		store = new ProgressStore(Config.directory().resolve("progress"));
		ClientTickEvents.END_CLIENT_TICK.register(Discovery::tick);
		ItemTooltipCallback.EVENT.register(Discovery::onTooltip);
		ClientLifecycleEvents.CLIENT_STARTED.register(minecraft -> progress());
		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> resetSession());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			saveInBackground();
			resetSession();
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(minecraft -> shutdown());
	}

	// ---- The current language's progress ---------------------------------------------------------

	/** Progress for the current learning language, switching (and saving the old one) if it changed. */
	public static Progress progress() {
		String code = LinguaCraftClient.config().learningLanguage;
		if (progress == null || !progress.language.equals(code)) {
			if (progress != null) {
				saveInBackground();
			}
			progress = store.load(code);
			dirty = false;
			inventoryKeys = null; // re-scan the inventory into the new language
			LinguaCraftClient.LOGGER.info("Progress for {}: {} words seen ({})", code, progress.entries.size(), store.file(code));
		}
		return progress;
	}

	public static ProgressStore store() {
		return store;
	}

	/**
	 * Records a sighting of {@code key}, if it's vocabulary and not excluded.
	 *
	 * @param count whether to add one to "times seen" when the word is already known
	 * @return true if this was a new word
	 */
	public static boolean see(String key, boolean count) {
		if (key == null || EXCLUDED.contains(key) || !Vocabulary.contains(key)) {
			return false;
		}
		boolean isNew = progress().see(key, count);
		if (isNew || count) {
			dirty = true;
		}
		if (isNew) {
			onNewWord(key);
		}
		return isNew;
	}

	/** Call after changing an entry directly (unlocking, notes), so it gets saved. */
	public static void markChanged() {
		dirty = true;
	}

	public static boolean isExcluded(String key) {
		return EXCLUDED.contains(key);
	}

	// ---- Saving --------------------------------------------------------------------------------------

	/** Serialises now (on this thread) and writes the file on the background writer thread. */
	public static void saveInBackground() {
		if (progress == null || !dirty) {
			return;
		}
		String code = progress.language;
		String json = store.serialize(progress);
		dirty = false;
		WRITER.execute(() -> {
			try {
				store.write(code, json);
			} catch (IOException e) {
				LinguaCraftClient.LOGGER.error("Could not save progress for {}", code, e);
			}
		});
	}

	/** Waits until every queued save has been written (used by the tests). */
	public static void awaitWrites() {
		try {
			WRITER.submit(() -> { }).get(10, TimeUnit.SECONDS);
		} catch (Exception e) {
			LinguaCraftClient.LOGGER.warn("Timed out waiting for progress to be written", e);
		}
	}

	/** Saves now and waits, so the file on disk is up to date (before export, import or reset). */
	public static void flush() {
		saveInBackground();
		awaitWrites();
	}

	/** Drops the in-memory progress without saving it and reads the file again (after import or reset). */
	public static void reloadWithoutSaving() {
		awaitWrites();
		progress = null;
		dirty = false;
		progress();
	}

	/** Forgets the in-memory progress and reads it from disk again, like after a restart (used by the tests). */
	public static void reloadFromDisk() {
		saveInBackground();
		awaitWrites();
		progress = null;
		progress();
	}

	private static void shutdown() {
		saveInBackground();
		WRITER.shutdown();
		try {
			if (!WRITER.awaitTermination(10, TimeUnit.SECONDS)) {
				LinguaCraftClient.LOGGER.warn("Progress was still being saved when the game closed");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	// ---- Triggers ------------------------------------------------------------------------------------

	private static void resetSession() {
		lookKey = null;
		lookTicks = 0;
		lookCounted = false;
		inventoryKeys = null;
		hoverKey = null;
		hoverCounted = false;
	}

	private static void tick(Minecraft minecraft) {
		try {
			LocalPlayer player = minecraft.player;
			if (player == null || minecraft.level == null) {
				return;
			}
			Config config = LinguaCraftClient.config();
			// Switch files first if the learning language changed, so this tick's scan goes to the new one.
			progress();

			// 1. Looking at something long enough. Counts once per continuous look.
			String key = LookTracker.current().map(Discovery::keyOf).orElse(null);
			if (key == null || !key.equals(lookKey)) {
				lookKey = key;
				lookTicks = 0;
				lookCounted = false;
			}
			if (key != null && !lookCounted && ++lookTicks >= ticksNeeded(config)) {
				see(key, true);
				lookCounted = true;
			}

			// 2. Items that arrived in the inventory since the last scan.
			if (++ticks % INVENTORY_SCAN_TICKS == 0) {
				scanInventory(player);
			}

			if (++ticksSinceSave >= AUTOSAVE_TICKS) {
				ticksSinceSave = 0;
				saveInBackground();
			}
		} catch (RuntimeException e) {
			logOnce(e);
		}
	}

	private static void scanInventory(LocalPlayer player) {
		Inventory inventory = player.getInventory();
		Set<String> now = new HashSet<>();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			String key = keyOf(inventory.getItem(slot));
			if (key != null) {
				now.add(key);
			}
		}

		Set<String> before = inventoryKeys;
		for (String key : now) {
			if (before == null) {
				// First scan after joining: whatever you're carrying counts as seen, but rejoining
				// a world shouldn't bump "times seen" for everything in your pockets.
				see(key, false);
			} else if (!before.contains(key)) {
				see(key, true);
			}
		}
		inventoryKeys = now;
	}

	/** 3. Hovering a tooltip long enough. The tooltip is rebuilt every frame while it's shown. */
	private static void onTooltip(ItemStack stack, Item.TooltipContext context, TooltipFlag flag, List<Component> lines) {
		try {
			Minecraft minecraft = Minecraft.getInstance();
			// Only real, on-screen tooltips: not creative-search indexing (another thread) or other mods' lookups.
			if (!minecraft.isSameThread() || minecraft.gui.screen() == null || minecraft.player == null) {
				return;
			}
			String key = keyOf(stack);
			if (key == null) {
				return;
			}

			long now = System.nanoTime();
			if (!key.equals(hoverKey) || now - hoverLast > HOVER_GAP_NANOS) {
				hoverKey = key;
				hoverStart = now;
				hoverCounted = false;
			}
			hoverLast = now;

			double seconds = LinguaCraftClient.config().discoveryLookSeconds;
			if (!hoverCounted && now - hoverStart >= (long) (seconds * 1_000_000_000L)) {
				see(key, true);
				hoverCounted = true;
			}
		} catch (RuntimeException e) {
			logOnce(e);
		}
	}

	// ---- Helpers -------------------------------------------------------------------------------------

	/** The vocabulary key for a stack, or null. Falls back to the plain item name (e.g. for potions). */
	static String keyOf(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		String key = TranslationKeys.of(stack);
		if (Vocabulary.contains(key)) {
			return key;
		}
		String plain = stack.getItem().getDescriptionId();
		return Vocabulary.contains(plain) ? plain : null;
	}

	private static String keyOf(LookTarget target) {
		if (Vocabulary.contains(target.key())) {
			return target.key();
		}
		return keyOf(target.icon());
	}

	private static int ticksNeeded(Config config) {
		return Math.max(1, (int) Math.ceil(config.discoveryLookSeconds * 20));
	}

	private static void onNewWord(String key) {
		LanguageService languages = LinguaCraftClient.languages();
		String learning = languages.getLearning(key);
		if (!LinguaCraftClient.config().discoveryToasts || learning.isBlank()) {
			return;
		}
		TextColor color = LearningColor.get();
		Component title = Component.literal("New word: ")
				.append(Component.literal(learning).withStyle(style -> style.withColor(color)));
		String reference = languages.getReference(key);
		Component message = Component.literal(reference.isBlank() ? LanguageService.PLACEHOLDER : reference)
				.withStyle(ChatFormatting.GRAY);
		// Updates the toast already on screen instead of stacking up many when lots of words arrive at once.
		SystemToast.addOrUpdate(Minecraft.getInstance().gui.toastManager(), NEW_WORD_TOAST, title, message);
		toastsShown++;
	}

	/** How many new-word toasts have been shown (for tests). */
	public static int toastsShown() {
		return toastsShown;
	}

	private static void logOnce(RuntimeException e) {
		if (!errorLogged) {
			errorLogged = true;
			LinguaCraftClient.LOGGER.error("Discovery tracking hit an error", e);
		}
	}
}
