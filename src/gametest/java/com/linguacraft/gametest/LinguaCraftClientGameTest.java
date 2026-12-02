package com.linguacraft.gametest;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.compat.JadeCompat;
import com.linguacraft.config.Config;
import com.linguacraft.dictionary.DictionaryKey;
import com.linguacraft.dictionary.DictionaryModel;
import com.linguacraft.dictionary.DictionaryScreen;
import com.linguacraft.hud.HudMode;
import com.linguacraft.hud.HudPosition;
import com.linguacraft.hud.LookAtHud;
import com.linguacraft.lang.LanguageService;
import com.linguacraft.lang.Script;
import com.linguacraft.lang.TranslationKeys;
import com.linguacraft.lang.Vocabulary;
import com.linguacraft.learning.AnswerStrictness;
import com.linguacraft.quiz.Quiz;
import com.linguacraft.ui.DisplayMode;
import com.linguacraft.ui.RevealKey;
import net.minecraft.network.chat.ClickEvent;
import com.linguacraft.progress.Category;
import com.linguacraft.progress.Discovery;
import com.linguacraft.progress.Progress;
import com.linguacraft.settings.SettingsScreens;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.concurrent.CompletableFuture;

/**
 * Acceptance checks for the finished phases, run inside a real game: {@code ./gradlew runClientGameTest}.
 * Types the {@code /lc} commands into chat like a player would, checks the results,
 * and saves screenshots to {@code build/run/clientGameTest/screenshots}.
 */
public class LinguaCraftClientGameTest implements FabricClientGameTest {
	private static final Logger LOGGER = LoggerFactory.getLogger("linguacraft-gametest");
	static final Logger LOGGER_PROBE = LOGGER;
	private static final String OAK_LOG = "block.minecraft.oak_log";
	private static final int AQUA = 0x55FFFF;

	@Override
	public void runTest(ClientGameTestContext context) {
		languageServiceChecks(context);

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			for (String item : List.of("oak_log", "diamond_pickaxe", "bread", "pig_spawn_egg")) {
				world.getServer().runCommand("give @a minecraft:" + item);
			}
			world.getConnection().waitForClientboundPackets();
			context.waitTicks(5);

			commandChecks(context);
			tooltipChecks(context);
			reloadCommandChecks(context);
			hudChecks(context, world);
			discoveryChecks(context, world);
			settingsChecks(context);
			dictionaryChecks(context);
			answerChecks(context);
			modeChecks(context);
			quizChecks(context, world);
			progressManagementChecks(context);
			resourceReloadChecks(context);

			typeInChat(context, "/lc lang");
			for (String line : chatLines(context)) {
				LOGGER.info("[chat] {}", line);
			}
		}

		savedOnLeavingWorldChecks(context);
		LOGGER.info("All LinguaCraft game tests passed");
	}

	// ---- Phase 1: language loading ------------------------------------------------------------

	private static void languageServiceChecks(ClientGameTestContext context) {
		// Startup load: default config is en_us -> de_de.
		check(context.computeOnClient(c -> languages().learningCode()).equals("de_de"), "default learning language is de_de");
		check(context.computeOnClient(c -> languages().getReference(OAK_LOG)).equals("Oak Log"), "en_us name of oak log");
		check(context.computeOnClient(c -> languages().getLearning(OAK_LOG)).equals("Eichenstamm"), "de_de name of oak log");

		// Missing keys are empty, never null and never the raw key.
		check(context.computeOnClient(c -> languages().getLearning("no.such.key")).isEmpty(), "missing key returns empty");
		check(!context.computeOnClient(c -> languages().has("no.such.key", "de_de")), "has() is false for a missing key");
		check(context.computeOnClient(c -> languages().has(OAK_LOG, "de_de")), "has() is true for oak log in de_de");

		// Translations shipped by another mod (here: this test mod's own namespace) are picked up.
		check(context.computeOnClient(c -> languages().getLearning("item.linguacraft_gametest.test_word")).equals("Testwort"),
				"lang file from another namespace is loaded");

		// Vocabulary covers block/item/entity names only.
		check(context.computeOnClient(c -> languages().isVocabulary(OAK_LOG)), "oak log is vocabulary");
		check(context.computeOnClient(c -> languages().isVocabulary("entity.minecraft.pig")), "pig is vocabulary");
		check(!context.computeOnClient(c -> languages().isVocabulary("block.minecraft.bed.no_sleep")), "a chat message is not vocabulary");

		// Script detection, worked out from each language's own words.
		check(context.computeOnClient(c -> languages().loadNow("de_de").script()) == Script.LATIN, "de_de is Latin");
		check(context.computeOnClient(c -> languages().loadNow("ru_ru").script()) == Script.CYRILLIC, "ru_ru is Cyrillic");
		check(context.computeOnClient(c -> languages().loadNow("ja_jp").script()) == Script.CJK, "ja_jp is CJK");
		check(context.computeOnClient(c -> languages().loadNow("ko_kr").script()) == Script.CJK, "ko_kr is CJK");
	}

	private static void commandChecks(ClientGameTestContext context) {
		holdHotbarSlot(context, Items.OAK_LOG);
		typeInChat(context, "/lc lookup");
		context.takeScreenshot("1-lookup-de_de");

		typeInChat(context, "/lc lang ja_jp");
		check(learningCode(context).equals("ja_jp"), "/lc lang ja_jp switched the language");
		check(context.computeOnClient(c -> LinguaCraftClient.config().learningLanguage).equals("ja_jp"), "config remembers ja_jp");
		typeInChat(context, "/lc lookup");
		context.takeScreenshot("2-lookup-ja_jp");

		typeInChat(context, "/lc lang xx_xx");
		check(learningCode(context).equals("ja_jp"), "invalid code leaves the language unchanged");
		context.takeScreenshot("3-invalid-code");

		typeInChat(context, "/lc lang de_de");
		check(learningCode(context).equals("de_de"), "/lc lang de_de switched back");
	}

	private static void resourceReloadChecks(ClientGameTestContext context) {
		// Equivalent of F3+T: both languages must still be there afterwards.
		String before = context.computeOnClient(c -> languages().getLearning(OAK_LOG));
		CompletableFuture<Void> reload = context.computeOnClient(Minecraft::reloadResourcePacks);
		context.waitFor(c -> reload.isDone() && c.gui.overlay() == null, 20 * 60);
		check(context.computeOnClient(c -> languages().getLearning(OAK_LOG)).equals(before), "learning language survives a resource reload");
		check(!context.computeOnClient(c -> languages().getReference(OAK_LOG)).isEmpty(), "reference language survives a resource reload");
	}

	// ---- Phase 2: tooltips ----------------------------------------------------------------------

	private static void tooltipChecks(ClientGameTestContext context) {
		// A block, a tool, a food and a spawn egg all get their learning name as line 2, in aqua.
		for (Item item : List.of(Items.OAK_LOG, Items.DIAMOND_PICKAXE, Items.BREAD, Items.PIG_SPAWN_EGG)) {
			ItemStack stack = new ItemStack(item);
			String expected = context.computeOnClient(c -> languages().getLearning(TranslationKeys.of(stack)));
			List<Component> lines = tooltip(context, stack);
			check(!expected.isEmpty() && lines.size() >= 2 && lines.get(1).getString().equals(expected),
					"tooltip of " + lines.getFirst().getString() + " shows \"" + expected + "\" on line 2");
			check(colorOf(lines.get(1)) == AQUA, "tooltip line for " + expected + " is aqua");
		}

		// No extra line when the learning name is the same as the reference name.
		ItemStack sameName = context.computeOnClient(c -> {
			for (Item item : BuiltInRegistries.ITEM) {
				ItemStack stack = new ItemStack(item);
				String key = TranslationKeys.of(stack);
				String learning = languages().getLearning(key);
				if (!stack.isEmpty() && !learning.isEmpty() && learning.equals(languages().getReference(key))) {
					return stack;
				}
			}
			return ItemStack.EMPTY;
		});
		if (sameName.isEmpty()) {
			LOGGER.info("skipped: no item has the same name in en_us and de_de");
		} else {
			List<String> enabled = strings(tooltip(context, sameName));
			setConfig(context, config -> config.tooltipsEnabled = false);
			List<String> disabled = strings(tooltip(context, sameName));
			setConfig(context, config -> config.tooltipsEnabled = true);
			check(enabled.equals(disabled), "no extra line for " + enabled.getFirst() + " (same name in both languages)");
		}

		ItemStack oakLog = new ItemStack(Items.OAK_LOG);

		// tooltipsEnabled = false hides the line.
		setConfig(context, config -> config.tooltipsEnabled = false);
		check(!strings(tooltip(context, oakLog)).contains("Eichenstamm"), "tooltipsEnabled=false hides the line");
		setConfig(context, config -> config.tooltipsEnabled = true);

		// tooltipRequiresShift: hidden until Shift is held.
		setConfig(context, config -> config.tooltipRequiresShift = true);
		check(!strings(tooltip(context, oakLog)).contains("Eichenstamm"), "Shift-only: line hidden without Shift");
		context.getInput().holdShift();
		context.waitTick();
		check(strings(tooltip(context, oakLog)).contains("Eichenstamm"), "Shift-only: line shown while Shift is held");
		context.getInput().releaseShift();
		context.waitTick();
		setConfig(context, config -> config.tooltipRequiresShift = false);

		// Custom colours: a colour name, and a broken value falls back to aqua.
		setConfig(context, config -> config.tooltipColor = "gold");
		check(colorOf(tooltip(context, oakLog).get(1)) == TextColor.fromLegacyFormat(ChatFormatting.GOLD).getValue(), "tooltipColor=gold");
		setConfig(context, config -> config.tooltipColor = "not a colour");
		check(colorOf(tooltip(context, oakLog).get(1)) == AQUA, "a broken tooltipColor falls back to aqua");
		setConfig(context, config -> config.tooltipColor = Config.DEFAULT_TOOLTIP_COLOR);

		// A real hovered tooltip in the inventory, before and after switching language.
		hoverInInventory(context, Items.OAK_LOG);
		context.takeScreenshot("4-tooltip-de_de");
		context.setScreen(() -> null);

		typeInChat(context, "/lc lang ja_jp");
		check(tooltip(context, oakLog).get(1).getString().equals("オークの原木"), "tooltip follows /lc lang ja_jp immediately");
		hoverInInventory(context, Items.PIG_SPAWN_EGG);
		context.takeScreenshot("5-tooltip-ja_jp");
		context.setScreen(() -> null);
		typeInChat(context, "/lc lang de_de");
	}

	private static void reloadCommandChecks(ClientGameTestContext context) {
		writeConfigFile(context, """
				{ "learningLanguage": "fr_fr", "tooltipRequiresShift": true, "tooltipsEnabled": "yes" }
				""");
		typeInChat(context, "/lc reload");
		check(learningCode(context).equals("fr_fr"), "/lc reload picks up a new learning language");
		check(context.computeOnClient(c -> LinguaCraftClient.config().tooltipRequiresShift), "/lc reload picks up tooltipRequiresShift");
		check(context.computeOnClient(c -> LinguaCraftClient.config().tooltipsEnabled), "\"yes\" is not a boolean, so tooltipsEnabled keeps its default");
		context.takeScreenshot("6-reload");

		writeConfigFile(context, "{}");
		typeInChat(context, "/lc reload");
		check(learningCode(context).equals("de_de"), "/lc reload with an empty file goes back to defaults");
	}

	// ---- Phase 3: look-at HUD -------------------------------------------------------------------

	private static void hudChecks(ClientGameTestContext context, TestSingleplayerContext world) {
		// A small stone platform in the sky with an oak log (south), a pig named Bob (east)
		// and a loaf of bread on the floor (west).
		for (String command : List.of(
				"gamemode creative @a", "time set noon", "weather clear",
				"fill -4 99 -4 4 99 4 minecraft:stone", "fill -4 100 -4 4 104 4 minecraft:air",
				"tp @a 0.5 100 0.5 0 0",
				"setblock 0 100 2 minecraft:oak_log",
				"summon minecraft:pig 2.5 100 0.5 {NoAI:1b,CustomName:\"Bob\",CustomNameVisible:1b}",
				"summon minecraft:item -1.5 100 0.5 {Item:{id:\"minecraft:bread\",count:1},PickupDelay:32767,Age:-32768}")) {
			world.getServer().runCommand(command);
		}
		world.getConnection().waitForClientboundPackets();
		context.waitTicks(20);
		world.getConnection().waitForChunksRender();

		boolean jade = context.computeOnClient(c -> JadeCompat.isLoaded());
		LOGGER.info("Jade installed: {}", jade);
		HudMode defaultMode = context.computeOnClient(c -> LinguaCraftClient.config().hudMode);
		check(defaultMode == (jade ? HudMode.JADE : HudMode.OWN), "default hudMode is " + defaultMode + " (Jade installed: " + jade + ")");
		setConfig(context, config -> config.hudMode = HudMode.OWN);

		// Block.
		context.getInput().lookAt(new BlockPos(0, 100, 2));
		context.waitTicks(3);
		checkTarget(context, "block.minecraft.oak_log", "Oak Log", "Eichenstamm", Items.OAK_LOG);
		context.takeScreenshot("7-hud-block");

		// Mob with a name tag: still shows the species, with its spawn egg as the icon.
		lookAtPoint(context, new Vec3(2.5, 100.45, 0.5));
		check(context.computeOnClient(c -> c.hitResult instanceof EntityHitResult hit && hit.getEntity().hasCustomName()),
				"the pig really has a custom name");
		checkTarget(context, "entity.minecraft.pig", "Pig", "Schwein", Items.PIG_SPAWN_EGG);
		context.takeScreenshot("8-hud-named-pig");

		// Dropped item (vanilla's crosshair ignores these).
		lookAtPoint(context, new Vec3(-1.5, 100.12, 0.5));
		checkTarget(context, "item.minecraft.bread", "Bread", "Brot", Items.BREAD);
		context.takeScreenshot("9-hud-dropped-item");

		// Nothing targeted: no panel.
		context.getInput().lookAt(0, -90);
		context.waitTicks(3);
		check(context.computeOnClient(c -> LookAtHud.currentTarget().isEmpty()), "looking at the sky targets nothing");
		checkDrawing(context, false, "no panel when nothing is targeted");

		// Back to the log for the remaining checks.
		context.getInput().lookAt(new BlockPos(0, 100, 2));
		context.waitTicks(3);
		checkDrawing(context, true, "panel drawn while looking at the log");

		// F1 hides it, F3 (debug screen) hides it.
		context.getInput().pressKey(InputConstants.KEY_F1);
		check(context.computeOnClient(c -> c.gui.hud.isHidden()), "F1 hid the HUD");
		checkDrawing(context, false, "no panel while the HUD is hidden (F1)");
		context.getInput().pressKey(InputConstants.KEY_F1);
		checkDrawing(context, true, "panel back after F1 again");

		context.getInput().pressKey(InputConstants.KEY_F3);
		check(context.computeOnClient(c -> c.getDebugOverlay().showDebugScreen()), "F3 opened the debug screen");
		checkDrawing(context, false, "no panel while the debug screen is open");
		context.getInput().pressKey(InputConstants.KEY_F3);
		checkDrawing(context, true, "panel back after closing the debug screen");

		// Position and scale.
		LookAtHud.Bounds normal = context.computeOnClient(c -> LookAtHud.lastBounds().orElseThrow());
		int guiWidth = context.computeOnClient(c -> c.getWindow().getGuiScaledWidth());
		int guiHeight = context.computeOnClient(c -> c.getWindow().getGuiScaledHeight());
		check(normal.y() == 4 && Math.abs(normal.x() + normal.width() / 2 - guiWidth / 2) <= 1, "default position is top centre: " + normal);

		setConfig(context, config -> {
			config.hudPosition = HudPosition.BOTTOM_RIGHT;
			config.hudScale = 1.5;
		});
		context.waitTicks(2);
		LookAtHud.Bounds big = context.computeOnClient(c -> LookAtHud.lastBounds().orElseThrow());
		check(big.x() + big.width() == guiWidth - 4 && big.y() + big.height() == guiHeight - 4, "bottom_right sits in the corner: " + big);
		check(Math.abs(big.width() - normal.width() * 1.5) <= 1 && Math.abs(big.height() - normal.height() * 1.5) <= 1,
				"hudScale 1.5 makes the panel 1.5x as big: " + normal + " -> " + big);
		context.takeScreenshot("10-hud-bottom-right-x1.5");

		setConfig(context, config -> {
			config.hudPosition = HudPosition.TOP_LEFT;
			config.hudScale = 1.0;
		});
		context.waitTicks(2);
		LookAtHud.Bounds topLeft = context.computeOnClient(c -> LookAtHud.lastBounds().orElseThrow());
		check(topLeft.x() == 4 && topLeft.y() == 4, "top_left sits in the corner: " + topLeft);
		setConfig(context, config -> config.hudPosition = HudPosition.TOP_CENTER);

		// Switching language updates the panel straight away.
		typeInChat(context, "/lc lang ja_jp");
		context.waitTicks(2);
		check(context.computeOnClient(c -> LookAtHud.lastLines()).equals(List.of("Oak Log", "オークの原木")), "panel follows /lc lang ja_jp");
		context.takeScreenshot("11-hud-ja_jp");
		typeInChat(context, "/lc lang de_de");

		// hudMode off.
		setConfig(context, config -> config.hudMode = HudMode.OFF);
		checkDrawing(context, false, "hudMode off draws nothing");

		// hudMode jade: Jade's panel gets our line; without Jade, our own panel stays as a fallback.
		setConfig(context, config -> config.hudMode = HudMode.JADE);
		if (jade) {
			int before = context.computeOnClient(c -> JadeCompat.linesAdded());
			checkDrawing(context, false, "hudMode jade with Jade installed: own panel is hidden");
			context.waitTicks(10);
			int after = context.computeOnClient(c -> JadeCompat.linesAdded());
			check(after > before, "hudMode jade: the learning name was added to Jade's panel (" + (after - before) + " times)");
			context.takeScreenshot("12-jade-panel");
		} else {
			checkDrawing(context, true, "hudMode jade without Jade falls back to the own panel");
		}
		setConfig(context, config -> config.hudMode = HudMode.OWN);

		// Rough FPS comparison with the frame cap lifted, panel on vs off, three rounds each
		// (logged, not asserted: FPS in a test window is noisy).
		context.runOnClient(c -> {
			c.options.enableVsync().set(false);
			c.options.framerateLimit().set(260); // 260 = unlimited
		});
		List<Integer> fpsOn = new ArrayList<>();
		List<Integer> fpsOff = new ArrayList<>();
		for (int round = 0; round < 3; round++) {
			setConfig(context, config -> config.hudMode = HudMode.OWN);
			context.waitTicks(50);
			fpsOn.add(context.computeOnClient(Minecraft::getFps));
			setConfig(context, config -> config.hudMode = HudMode.OFF);
			context.waitTicks(50);
			fpsOff.add(context.computeOnClient(Minecraft::getFps));
		}
		setConfig(context, config -> config.hudMode = HudMode.OWN);
		context.restoreDefaultGameOptions();
		LOGGER.info("FPS (uncapped) with panel: {}, without: {}", fpsOn, fpsOff);
	}

	// ---- Phase 6: dictionary ---------------------------------------------------------------------

	private static void dictionaryChecks(ClientGameTestContext context) {
		context.runOnClient(c -> {
			DictionaryScreen.resetView();
			Discovery.see("block.minecraft.stone", true); // a locked block with an "o", for the search test
		});

		// The J key opens it.
		context.getInput().pressKey(DictionaryKey.OPEN);
		context.waitForScreen(DictionaryScreen.class);
		context.waitTicks(2);
		check(true, "pressing J opened the dictionary");

		// Every seen word is listed, nothing else.
		Set<String> listed = context.computeOnClient(c -> keys(dictionary(c).rowsShown()));
		Set<String> seen = context.computeOnClient(c -> new TreeSet<>(Discovery.progress().entries().keySet()));
		check(listed.equals(seen), "the dictionary lists exactly the " + seen.size() + " seen words");
		check(!listed.contains("entity.minecraft.zombie"), "an unseen word (zombie) isn't listed");
		context.takeScreenshot("18-dictionary");

		// Click the oak log in the grid.
		int[] cell = context.computeOnClient(c -> dictionary(c).cellCentre("block.minecraft.oak_log"));
		clickAt(context, cell[0], cell[1]);
		check(context.computeOnClient(c -> dictionary(c).selectedRow().key).equals("block.minecraft.oak_log"), "clicking the oak log selects it");
		check(context.computeOnClient(c -> dictionary(c).answerBox().isFocused()), "the answer box is ready for typing");

		// A wrong answer, then the right one (spaces and capitals don't matter), each submitted with Enter.
		context.getInput().typeChars("Eiche");
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(2);
		Progress.Entry log = context.computeOnClient(c -> Discovery.progress().entries().get("block.minecraft.oak_log"));
		check(!log.unlocked && log.wrong == 1, "a wrong answer counts as wrong and stays locked");
		context.takeScreenshot("19-dictionary-wrong");
		context.runOnClient(c -> dictionary(c).answerBox().setValue(""));
		context.getInput().typeChars("  eichenSTAMM ");
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(2);
		check(log.unlocked && log.correct == 1 && log.unlockedAt != null, "the right answer unlocks it (" + log.unlockedAt + ")");

		// A personal note.
		int[] note = context.computeOnClient(c -> centre(dictionary(c).noteBox()));
		clickAt(context, note[0], note[1]);
		context.getInput().typeChars("der Stamm = trunk");
		context.waitTicks(2);
		check("der Stamm = trunk".equals(log.note), "typing a note saves it on the word");
		context.takeScreenshot("20-dictionary-unlocked");

		// Search, tab, filter and sort together, all through the controls.
		int[] searchBox = context.computeOnClient(c -> centre(dictionary(c).searchBox()));
		clickAt(context, searchBox[0], searchBox[1]);
		context.getInput().typeChars("o");
		context.clickScreenButton("Blocks");
		context.clickScreenButton("Show: All");     // -> Locked
		context.clickScreenButton("Sort: A–Z");     // -> Recently seen
		context.waitTicks(2);
		List<DictionaryModel.Row> rows = context.computeOnClient(c -> dictionary(c).rowsShown());
		check(!rows.isEmpty() && rows.stream().allMatch(row -> row.category() == Category.BLOCK && !row.unlocked()
				&& row.referenceName.toLowerCase().contains("o")), "search + Blocks + Locked all apply together: " + names(rows));
		check(isSortedByRecent(rows), "sorted by most recently seen");
		context.takeScreenshot("21-dictionary-filtered");
		context.clickScreenButton("Show: Locked");  // -> Unlocked
		context.waitTicks(2);
		check(keys(context.computeOnClient(c -> dictionary(c).rowsShown())).equals(Set.of("block.minecraft.oak_log")),
				"Blocks + Unlocked + \"o\" leaves just the oak log");

		// Unlocked words can be found by their learning-language name; locked ones can't (no spoilers).
		context.runOnClient(c -> dictionary(c).searchBox().setValue("eichen"));
		context.clickScreenButton("All");
		context.clickScreenButton("Show: Unlocked"); // -> All
		context.waitTicks(2);
		check(keys(context.computeOnClient(c -> dictionary(c).rowsShown())).equals(Set.of("block.minecraft.oak_log")),
				"searching \"eichen\" finds the unlocked oak log by its German name");
		context.runOnClient(c -> dictionary(c).searchBox().setValue("schwein"));
		context.waitTicks(1);
		check(context.computeOnClient(c -> dictionary(c).rowsShown()).isEmpty(), "the locked pig egg isn't found by its German name");

		// Close with Esc: saved. Read it back from disk like after a restart.
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitFor(c -> c.gui.screen() == null, 40);
		context.runOnClient(c -> Discovery.reloadFromDisk());
		Progress.Entry reloaded = context.computeOnClient(c -> Discovery.progress().entries().get("block.minecraft.oak_log"));
		check(reloaded.unlocked && reloaded.correct == 1 && reloaded.wrong == 1 && "der Stamm = trunk".equals(reloaded.note),
				"unlock, counts and note survive reloading from disk");
		String file = readProgressFile(context, "de_de");
		check(file.contains("\"unlocked\": true") && file.contains("\"note\": \"der Stamm = trunk\""), "de_de.json has the unlock and the note");

		// 1,000+ words: fill a separate language with every vocabulary word and time the screen.
		typeInChat(context, "/lc lang it_it");
		context.runOnClient(c -> {
			LinguaCraftClient.config().discoveryToasts = false;
			for (String key : Vocabulary.keys()) {
				Discovery.see(key, false);
			}
			c.options.enableVsync().set(false);
			c.options.framerateLimit().set(260);
		});
		int words = context.computeOnClient(c -> Discovery.progress().entries().size());
		check(words >= 1000, "it_it now has " + words + " words");
		double openMs = context.computeOnClient(c -> {
			long start = System.nanoTime();
			c.gui.setScreen(new DictionaryScreen());
			return (System.nanoTime() - start) / 1e6;
		});
		context.waitTicks(40);
		int fps = context.computeOnClient(Minecraft::getFps);
		double searchMs = context.computeOnClient(c -> {
			long start = System.nanoTime();
			for (String term : List.of("s", "st", "sto", "ston", "stone")) {
				dictionary(c).searchBox().setValue(term);
			}
			return (System.nanoTime() - start) / 1e6 / 5;
		});
		context.runOnClient(c -> dictionary(c).searchBox().setValue(""));
		int[] grid = context.computeOnClient(c -> dictionary(c).cellCentre(dictionary(c).rowsShown().getFirst().key));
		double guiScale = context.computeOnClient(c -> (double) c.getWindow().getScreenWidth() / c.getWindow().getGuiScaledWidth());
		context.getInput().setCursorPos(grid[0] * guiScale, grid[1] * guiScale);
		for (int i = 0; i < 40; i++) {
			context.getInput().scroll(-3);
		}
		context.waitTicks(3);
		context.takeScreenshot("22-dictionary-" + words + "-words");
		// The smallest window Minecraft allows at GUI scale 2 (320 x 240): controls wrap, nothing overlaps.
		context.getInput().resizeWindow(640, 480);
		context.waitTicks(5);
		context.takeScreenshot("23-dictionary-small-window");
		int[] layout = context.computeOnClient(c -> new int[] {c.getWindow().getGuiScaledWidth(), dictionary(c).gridTop(),
				c.gui.screen().children().stream().filter(child -> child instanceof net.minecraft.client.gui.components.Button
								&& ((net.minecraft.client.gui.components.Button) child).getX() < dictionary(c).answerBox().getX()) // not the side panel
						.mapToInt(child -> ((net.minecraft.client.gui.components.Button) child).getBottom()).max().orElse(0)});
		check(layout[2] <= layout[1], "small window (" + layout[0] + " wide): every button sits above the grid (buttons end at "
				+ layout[2] + ", grid starts at " + layout[1] + ")");
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(5);
		LOGGER.info("Dictionary with {} words: opens in {} ms, {} ms per keystroke of search, {} FPS uncapped",
				words, String.format("%.1f", openMs), String.format("%.2f", searchMs), fps);
		check(openMs < 250, "opens in under 250 ms (" + String.format("%.1f", openMs) + " ms)");
		check(searchMs < 30, "search keeps up with typing (" + String.format("%.2f", searchMs) + " ms per keystroke)");
		check(fps >= 60, "stays smooth with " + words + " words (" + fps + " FPS)");
		context.setScreen(() -> null);
		context.runOnClient(c -> {
			LinguaCraftClient.config().discoveryToasts = true;
			DictionaryScreen.resetView();
		});
		context.restoreDefaultGameOptions();
		typeInChat(context, "/lc lang de_de");
	}

	private static DictionaryScreen dictionary(Minecraft minecraft) {
		return (DictionaryScreen) minecraft.gui.screen();
	}

	private static Set<String> keys(List<DictionaryModel.Row> rows) {
		return rows.stream().map(row -> row.key).collect(Collectors.toCollection(TreeSet::new));
	}

	private static List<String> names(List<DictionaryModel.Row> rows) {
		return rows.stream().map(row -> row.referenceName).toList();
	}

	private static boolean isSortedByRecent(List<DictionaryModel.Row> rows) {
		for (int i = 1; i < rows.size(); i++) {
			if (rows.get(i - 1).entry.lastSeen.compareTo(rows.get(i).entry.lastSeen) < 0) {
				return false;
			}
		}
		return true;
	}

	private static int[] centre(net.minecraft.client.gui.components.AbstractWidget widget) {
		return new int[] {widget.getX() + widget.getWidth() / 2, widget.getY() + widget.getHeight() / 2};
	}

	/** A real left click at a GUI position. */
	private static void clickAt(ClientGameTestContext context, int guiX, int guiY) {
		double scale = context.computeOnClient(c -> (double) c.getWindow().getScreenWidth() / c.getWindow().getGuiScaledWidth());
		context.getInput().setCursorPos((guiX + 0.5) * scale, (guiY + 0.5) * scale);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	// ---- Phase 7: answer checking, hints, multiple choice -------------------------------------

	private static void answerChecks(ClientGameTestContext context) {
		context.runOnClient(c -> DictionaryScreen.resetView());
		context.getInput().pressKey(DictionaryKey.OPEN);
		context.waitForScreen(DictionaryScreen.class);

		// Two hints, then the answer in lower case: accepted, the correct spelling shown, "unlocked with help".
		String chest = learning(context, "block.minecraft.chest");
		selectWord(context, "block.minecraft.chest");
		context.clickScreenButton("Hint");
		String firstHint = context.computeOnClient(c -> dictionary(c).hintText());
		check(firstHint.startsWith("_") && firstHint.endsWith("(" + chest.length() + " letters)"), "hint 1 is the letter count: " + firstHint);
		context.clickScreenButton("Hint");
		String secondHint = context.computeOnClient(c -> dictionary(c).hintText());
		check(secondHint.startsWith(chest.substring(0, 1) + " _"), "hint 2 shows the first letter: " + secondHint);
		context.getInput().typeChars(chest.toLowerCase(java.util.Locale.GERMAN));
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(2);
		Progress.Entry chestEntry = entry(context, "block.minecraft.chest");
		check(chestEntry.unlocked && chestEntry.unlockedWithHelp && chestEntry.hintsUsed == 2,
				"unlocked with help after 2 hints (hintsUsed " + chestEntry.hintsUsed + ")");
		String spelling = context.computeOnClient(c -> dictionary(c).feedbackText());
		check(spelling.equals("Accepted! It's spelled " + chest), "the correct spelling is shown: " + spelling);
		context.takeScreenshot("24-hints-and-spelling");

		// Give up: the answer is shown, the word stays locked, it's queued for review today, and can't be answered now.
		String emerald = learning(context, "item.minecraft.emerald");
		selectWord(context, "item.minecraft.emerald");
		context.clickScreenButton("Give up");
		context.waitTicks(1);
		Progress.Entry emeraldEntry = entry(context, "item.minecraft.emerald");
		check(!emeraldEntry.unlocked && emeraldEntry.gaveUp == 1 && emeraldEntry.box() == 1,
				"give up: still locked, counted, back in review box 1");
		check(context.computeOnClient(c -> dictionary(c).feedbackText()).contains(emerald), "give up shows the answer");
		check(!context.computeOnClient(c -> dictionary(c).checkButton().active), "after giving up, Check is disabled");
		context.takeScreenshot("25-give-up");
		context.getInput().typeChars(emerald);
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(1);
		check(!emeraldEntry.unlocked, "typing the revealed answer doesn't unlock it");

		// Typo tolerance: one missing letter in a long word.
		String pickaxe = learning(context, "item.minecraft.diamond_pickaxe");
		setConfig(context, config -> config.typoTolerance = true);
		selectWord(context, "item.minecraft.diamond_pickaxe");
		context.getInput().typeChars(pickaxe.substring(0, pickaxe.length() - 1));
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(1);
		check(entry(context, "item.minecraft.diamond_pickaxe").unlocked, "typo tolerance accepts \"" + pickaxe.substring(0, pickaxe.length() - 1) + "\"");
		setConfig(context, config -> config.typoTolerance = false);

		// Strict vs lenient: hyphens.
		String egg = learning(context, "item.minecraft.pig_spawn_egg");
		String eggWithSpaces = egg.replace('-', ' ');
		selectWord(context, "item.minecraft.pig_spawn_egg");
		setConfig(context, config -> config.answerStrictness = AnswerStrictness.STRICT);
		context.getInput().typeChars(eggWithSpaces);
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(1);
		check(!entry(context, "item.minecraft.pig_spawn_egg").unlocked, "strict: \"" + eggWithSpaces + "\" isn't \"" + egg + "\"");
		setConfig(context, config -> config.answerStrictness = AnswerStrictness.LENIENT);
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(1);
		check(entry(context, "item.minecraft.pig_spawn_egg").unlocked, "lenient: \"" + eggWithSpaces + "\" is accepted");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitFor(c -> c.gui.screen() == null, 40);

		// Japanese: multiple choice by default; four different options with the answer among them.
		typeInChat(context, "/lc lang ja_jp");
		context.waitTicks(10);
		context.getInput().pressKey(DictionaryKey.OPEN);
		context.waitForScreen(DictionaryScreen.class);
		selectWord(context, "block.minecraft.oak_log");
		String oakLog = learning(context, "block.minecraft.oak_log");
		check(context.computeOnClient(c -> dictionary(c).isMultipleChoice()), "Japanese starts in multiple choice");
		List<String> options = context.computeOnClient(c -> dictionary(c).choiceButtons().stream()
				.filter(button -> button.visible).map(button -> button.getMessage().getString()).toList());
		check(options.size() == 4 && new HashSet<>(options).size() == 4 && options.contains(oakLog),
				"4 different options including " + oakLog + ": " + options);
		String wrongOption = options.stream().filter(option -> !option.equals(oakLog)).findFirst().orElseThrow();
		context.clickScreenButton(wrongOption);
		context.waitTicks(1);
		check(entry(context, "block.minecraft.oak_log").wrong == 1 && !entry(context, "block.minecraft.oak_log").unlocked,
				"a wrong pick counts as wrong");
		check(!context.computeOnClient(c -> dictionary(c).choiceButtons().stream()
				.filter(button -> button.getMessage().getString().equals(wrongOption)).findFirst().orElseThrow().active),
				"the wrong option is greyed out");
		context.takeScreenshot("26-multiple-choice-ja");
		context.clickScreenButton(oakLog);
		context.waitTicks(1);
		check(entry(context, "block.minecraft.oak_log").unlocked, "picking " + oakLog + " unlocks the oak log");

		// Typing stays available.
		selectWord(context, "item.minecraft.bread");
		context.clickScreenButton("Type");
		check(!context.computeOnClient(c -> dictionary(c).isMultipleChoice()) && context.computeOnClient(c -> dictionary(c).answerBox().visible),
				"\"Type\" switches to typing in Japanese too");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitFor(c -> c.gui.screen() == null, 40);

		// Russian (Cyrillic): typing by default, multiple choice offered.
		typeInChat(context, "/lc lang ru_ru");
		context.waitTicks(10);
		context.getInput().pressKey(DictionaryKey.OPEN);
		context.waitForScreen(DictionaryScreen.class);
		selectWord(context, "block.minecraft.oak_log");
		check(!context.computeOnClient(c -> dictionary(c).isMultipleChoice()), "Russian starts with typing");
		check(context.computeOnClient(c -> dictionary(c).modeButton().visible
				&& dictionary(c).modeButton().getMessage().getString().equals("Choose")), "Russian offers \"Choose\"");
		context.takeScreenshot("27-russian-typing");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitFor(c -> c.gui.screen() == null, 40);

		// Setting off: typing only, even in Japanese.
		setConfig(context, config -> config.multipleChoiceForNonLatin = false);
		typeInChat(context, "/lc lang ja_jp");
		context.getInput().pressKey(DictionaryKey.OPEN);
		context.waitForScreen(DictionaryScreen.class);
		selectWord(context, "item.minecraft.bread");
		check(!context.computeOnClient(c -> dictionary(c).isMultipleChoice()) && !context.computeOnClient(c -> dictionary(c).modeButton().visible),
				"multipleChoiceForNonLatin=false: Japanese is typing only");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitFor(c -> c.gui.screen() == null, 40);
		setConfig(context, config -> config.multipleChoiceForNonLatin = true);
		typeInChat(context, "/lc lang de_de");
		context.runOnClient(c -> DictionaryScreen.resetView());
	}

	private static String learning(ClientGameTestContext context, String key) {
		return context.computeOnClient(c -> LinguaCraftClient.languages().getLearning(key));
	}

	private static Progress.Entry entry(ClientGameTestContext context, String key) {
		return context.computeOnClient(c -> Discovery.progress().entries().get(key));
	}

	private static void selectWord(ClientGameTestContext context, String key) {
		context.runOnClient(c -> dictionary(c).select(key));
		context.waitTicks(1);
		check(context.computeOnClient(c -> dictionary(c).selectedRow() != null && dictionary(c).selectedRow().key.equals(key)),
				"selected " + key);
	}

	// ---- Phase 8: hide / reverse modes -----------------------------------------------------------

	private static void modeChecks(ClientGameTestContext context) {
		context.getInput().lookAt(new BlockPos(0, 100, 2));
		context.waitTicks(3);
		ItemStack oakLog = new ItemStack(Items.OAK_LOG);

		// Hide: only the learning name; H shows the other one.
		setConfig(context, config -> config.displayMode = DisplayMode.HIDE);
		context.waitTicks(2);
		check(context.computeOnClient(c -> LookAtHud.lastLines()).equals(List.of("Eichenstamm")), "hide: the panel shows only Eichenstamm");
		check(strings(tooltip(context, oakLog)).equals(List.of("Eichenstamm")), "hide: the tooltip name is Eichenstamm: " + strings(tooltip(context, oakLog)));
		context.takeScreenshot("28-hide-mode");
		context.getInput().holdKey(RevealKey.REVEAL);
		context.waitTicks(2);
		check(context.computeOnClient(c -> LookAtHud.lastLines()).equals(List.of("Eichenstamm", "Oak Log")), "hide + holding H: Oak Log appears");
		check(strings(tooltip(context, oakLog)).equals(List.of("Eichenstamm", "Oak Log")), "hide + holding H: tooltip shows Oak Log too");
		context.takeScreenshot("29-hide-mode-holding-h");
		context.getInput().releaseKey(RevealKey.REVEAL);
		context.waitTicks(2);

		// Reverse: only the reference name; H shows the learning one.
		setConfig(context, config -> config.displayMode = DisplayMode.REVERSE);
		context.waitTicks(2);
		check(context.computeOnClient(c -> LookAtHud.lastLines()).equals(List.of("Oak Log")), "reverse: the panel shows only Oak Log");
		check(strings(tooltip(context, oakLog)).equals(List.of("Oak Log")), "reverse: the tooltip has no German line");
		context.getInput().holdKey(RevealKey.REVEAL);
		context.waitTicks(2);
		check(context.computeOnClient(c -> LookAtHud.lastLines()).equals(List.of("Oak Log", "Eichenstamm")), "reverse + holding H: Eichenstamm appears");
		check(strings(tooltip(context, oakLog)).equals(List.of("Oak Log", "Eichenstamm")), "reverse + holding H: tooltip shows Eichenstamm");
		context.getInput().releaseKey(RevealKey.REVEAL);
		setConfig(context, config -> config.displayMode = DisplayMode.BOTH);
		context.waitTicks(2);
		check(context.computeOnClient(c -> LookAtHud.lastLines()).equals(List.of("Oak Log", "Eichenstamm")), "both: back to both names");
	}

	// ---- Phase 8: quiz in chat --------------------------------------------------------------------

	private static void quizChecks(ClientGameTestContext context, TestSingleplayerContext world) {
		// Asked on demand; a right answer moves the word up a box.
		typeInChat(context, "/lc quiz");
		Quiz.Question question = context.computeOnClient(c -> Quiz.pending());
		check(question != null && chatLines(context).stream().anyMatch(line -> line.contains("Quiz! What is " + question.referenceName() + " in Deutsch?")),
				"/lc quiz asks in chat: What is " + (question == null ? "?" : question.referenceName()) + " in Deutsch?");
		check(clickEventsOfLastMessages(context, 3).stream().allMatch(event -> event instanceof ClickEvent.SuggestCommand),
				"the clickable parts only fill in the chat box (nothing runs or goes to the server by itself)");
		context.takeScreenshot("30-quiz-in-chat");
		int boxBefore = entry(context, question.key()).box();
		typeInChat(context, "/lc a " + question.answer());
		check(context.computeOnClient(c -> Quiz.pending()) == null && chatLines(context).getLast().contains("Right!"), "the right answer: \"Right!\"");
		check(entry(context, question.key()).box() == Math.min(5, boxBefore + 1), "right answer: box " + boxBefore + " -> " + entry(context, question.key()).box());
		context.takeScreenshot("31-quiz-right");

		// A wrong answer sends the word to box 1.
		typeInChat(context, "/lc quiz");
		Quiz.Question second = context.computeOnClient(c -> Quiz.pending());
		check(!second.key().equals(question.key()), "never the same word twice in a row");
		typeInChat(context, "/lc a definitely wrong");
		check(chatLines(context).getLast().contains("Not quite") && entry(context, second.key()).box() == 1, "a wrong answer: \"Not quite\", back to box 1");

		// Show answer (skip): counted as a give-up, box 1.
		typeInChat(context, "/lc quiz");
		Quiz.Question third = context.computeOnClient(c -> Quiz.pending());
		int gaveUpBefore = entry(context, third.key()).gaveUp;
		typeInChat(context, "/lc skip");
		check(chatLines(context).getLast().contains(third.answer()) && entry(context, third.key()).gaveUp == gaveUpBefore + 1
				&& entry(context, third.key()).box() == 1, "/lc skip shows the answer and sends the word to box 1");

		// K opens chat with "/lc a " ready.
		typeInChat(context, "/lc quiz");
		Quiz.Question fourth = context.computeOnClient(c -> Quiz.pending());
		context.getInput().pressKey(Quiz.ANSWER);
		context.waitForScreen(ChatScreen.class);
		context.waitTicks(1);
		check(context.computeOnClient(c -> c.gui.screen().children().stream()
				.filter(child -> child instanceof net.minecraft.client.gui.components.EditBox)
				.map(child -> ((net.minecraft.client.gui.components.EditBox) child).getValue())
				.anyMatch(text -> text.equals("/lc a "))), "K opens chat with \"/lc a \" ready");
		context.getInput().typeChars(fourth.answer());
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(3);
		check(context.computeOnClient(c -> Quiz.pending()) == null && chatLines(context).getLast().contains("Right!"), "answering after K works");

		// Scheduled questions wait: not over a menu...
		setConfig(context, config -> {
			config.quizEnabled = true;
			config.quizIntervalMinutes = 2;
		});
		context.waitTicks(2);
		check(context.computeOnClient(c -> Quiz.ticksUntilDue()) <= 2 * 60 * 20, "the interval setting is used (2 minutes)");
		context.getInput().pressKey(DictionaryKey.OPEN);
		context.waitForScreen(DictionaryScreen.class);
		context.runOnClient(c -> Quiz.setTicksUntilDueForTests(1));
		context.waitTicks(20);
		check(context.computeOnClient(c -> Quiz.pending()) == null, "a due question waits while a menu is open");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(5);
		check(context.computeOnClient(c -> Quiz.pending()) != null, "...and is asked as soon as the menu closes");
		typeInChat(context, "/lc skip");

		// ...and not within 10 seconds of taking damage.
		world.getServer().runCommand("gamemode survival @a");
		world.getServer().runCommand("damage @p 2 minecraft:generic");
		world.getConnection().waitForClientboundPackets();
		context.waitTicks(5);
		float health = context.computeOnClient(c -> c.player.getHealth());
		check(health < 20, "the player really took damage (health " + health + ")");
		context.runOnClient(c -> Quiz.setTicksUntilDueForTests(1));
		context.waitTicks(100);
		check(context.computeOnClient(c -> Quiz.pending()) == null, "no question 5 seconds after taking damage");
		context.waitTicks(120);
		check(context.computeOnClient(c -> Quiz.pending()) != null, "asked once 10 calm seconds have passed");
		typeInChat(context, "/lc skip");
		world.getServer().runCommand("gamemode creative @a");
		setConfig(context, config -> config.quizEnabled = false);

		// Japanese: the four options are clickable in chat.
		typeInChat(context, "/lc lang ja_jp");
		context.waitTicks(10);
		typeInChat(context, "/lc quiz");
		Quiz.Question japanese = context.computeOnClient(c -> Quiz.pending());
		check(japanese.multipleChoice() && japanese.options().size() == 4 && new HashSet<>(japanese.options()).size() == 4
				&& japanese.options().contains(japanese.answer()), "Japanese quiz: 4 different options including " + japanese.answer());
		check(chatLines(context).stream().anyMatch(line -> line.contains("[" + japanese.answer() + "]")), "the options are shown in chat");
		context.takeScreenshot("32-quiz-japanese");
		typeInChat(context, "/lc a " + japanese.answer());
		check(chatLines(context).getLast().contains("Right!"), "picking the right option works");
		typeInChat(context, "/lc lang de_de");
	}

	/** The click events in the last few chat messages (walking into each message's parts). */
	private static List<ClickEvent> clickEventsOfLastMessages(ClientGameTestContext context, int count) {
		return context.computeOnClient(client -> {
			List<GuiMessage> messages;
			try {
				Field field = ChatComponent.class.getDeclaredField("allMessages");
				field.setAccessible(true);
				@SuppressWarnings("unchecked")
				List<GuiMessage> all = (List<GuiMessage>) field.get(client.gui.hud.getChat());
				messages = all.subList(0, Math.min(count, all.size()));
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			List<ClickEvent> events = new ArrayList<>();
			for (GuiMessage message : messages) {
				collectClickEvents(message.content(), events);
			}
			return events;
		});
	}

	private static void collectClickEvents(Component component, List<ClickEvent> events) {
		if (component.getStyle().getClickEvent() != null) {
			events.add(component.getStyle().getClickEvent());
		}
		for (Component sibling : component.getSiblings()) {
			collectClickEvents(sibling, events);
		}
	}

	// ---- Phase 9: progress management --------------------------------------------------------------

	private static void progressManagementChecks(ClientGameTestContext context) {
		context.runOnClient(c -> Discovery.flush());
		int words = context.computeOnClient(c -> Discovery.progress().entries().size());

		typeInChat(context, "/lc progress export");
		check(chatLines(context).getLast().contains("saved a copy"), "/lc progress export: " + chatLines(context).getLast());
		check(exportNames(context).stream().anyMatch(name -> name.startsWith("de_de-") && !name.contains("before")), "the copy is in exports/");

		typeInChat(context, "/lc progress reset");
		check(chatLines(context).getLast().contains("This deletes all " + words + " words"), "reset asks first");
		check(context.computeOnClient(c -> Discovery.progress().entries().size()) == words, "...and changes nothing until confirmed");

		typeInChat(context, "/lc progress reset de_de confirm");
		check(chatLines(context).getLast().contains("starts fresh"), "confirmed reset: " + chatLines(context).getLast());
		check(!isSeen(context, "entity.minecraft.cow") && !isSeen(context, "item.minecraft.emerald"), "after reset the words are gone");
		String backup = exportNames(context).stream().filter(name -> name.contains("before-reset")).findFirst().orElseThrow();

		typeInChat(context, "/lc progress import ../../config.json");
		check(chatLines(context).getLast().contains("Give just the file name"), "an import path outside exports/ is refused");

		typeInChat(context, "/lc progress import " + backup);
		check(chatLines(context).getLast().contains("imported " + words + " words"), "import: " + chatLines(context).getLast());
		check(isSeen(context, "entity.minecraft.cow") && entry(context, "block.minecraft.oak_log").unlocked
				&& "der Stamm = trunk".equals(entry(context, "block.minecraft.oak_log").note), "the backup brought everything back, note included");
		context.takeScreenshot("33-progress-management");
	}

	private static List<String> exportNames(ClientGameTestContext context) {
		return context.computeOnClient(c -> {
			try {
				return Discovery.store().exports().stream().map(path -> path.getFileName().toString()).toList();
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		});
	}

	// ---- Phase 5: settings screen ---------------------------------------------------------------

	private static void settingsChecks(ClientGameTestContext context) {
		boolean cloth = SettingsScreens.isAvailable();
		boolean modMenu = FabricLoader.getInstance().isModLoaded("modmenu");
		LOGGER.info("Cloth Config installed: {}, Mod Menu installed: {}", cloth, modMenu);
		if (cloth) {
			ClothSettingsChecks.run(context); // only loaded with Cloth Config, like the mod's own screen
			return;
		}
		check(context.computeOnClient(c -> SettingsScreens.create(null)) == null, "no settings screen without Cloth Config");
		typeInChat(context, "/lc settings");
		context.waitTicks(3);
		check(context.computeOnClient(c -> c.gui.screen()) == null, "/lc settings opens nothing without Cloth Config");
		check(chatLines(context).getLast().contains("needs the Cloth Config mod"), "/lc settings explains what's missing");
	}

	// ---- Phase 4: discovery tracking ------------------------------------------------------------

	private static void discoveryChecks(ClientGameTestContext context, TestSingleplayerContext world) {
		// Getting items into the inventory (the /give at the start of the test).
		checkSeen(context, "block.minecraft.oak_log", Category.BLOCK);
		checkSeen(context, "item.minecraft.diamond_pickaxe", Category.ITEM);
		checkSeen(context, "item.minecraft.bread", Category.ITEM);
		checkSeen(context, "item.minecraft.pig_spawn_egg", Category.ITEM);
		String firstSeen = context.computeOnClient(c -> Discovery.progress().entries().get("block.minecraft.oak_log").firstSeen);
		check(firstSeen.matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\dZ"), "firstSeen is an ISO time: " + firstSeen);

		for (String command : List.of(
				"summon minecraft:cow 0.5 100 -2.5 {NoAI:1b}",
				"summon minecraft:sheep -2.5 100 2.5 {NoAI:1b}",
				"setblock -3 100 -1 minecraft:barrier",
				"setblock 3 100 -2 minecraft:chest{Items:[{Slot:0b,id:\"minecraft:emerald\",count:1},{Slot:4b,id:\"minecraft:lapis_lazuli\",count:1}]}")) {
			world.getServer().runCommand(command);
		}
		world.getConnection().waitForClientboundPackets();
		context.waitTicks(5);

		// Looking: under a second doesn't count, a full second does, and each new look counts again.
		Vec3 cow = new Vec3(0.5, 100.7, -2.5);
		int toastsBefore = context.computeOnClient(c -> Discovery.toastsShown());
		lookAtPoint(context, cow);
		context.waitTicks(5);
		check(!isSeen(context, "entity.minecraft.cow"), "looking at the cow for under a second doesn't count");
		context.waitTicks(20);
		checkSeen(context, "entity.minecraft.cow", Category.MOB);
		check(context.computeOnClient(c -> Discovery.toastsShown()) > toastsBefore, "a 'New word' toast was shown for the cow");
		context.waitTicks(4);
		context.takeScreenshot("13-new-word-toast");
		context.getInput().lookAt(0, -90);
		context.waitTicks(3);
		lookAtPoint(context, cow);
		context.waitTicks(25);
		check(timesSeen(context, "entity.minecraft.cow") == 2, "looking away and back counts a second time");

		// Technical blocks are never recorded.
		context.getInput().lookAt(new BlockPos(-3, 100, -1));
		context.waitTicks(30);
		check(context.computeOnClient(c -> LookAtHud.currentTarget().map(t -> t.key()).orElse("")).equals("block.minecraft.barrier"),
				"looking at the barrier");
		check(!isSeen(context, "block.minecraft.barrier"), "barrier is excluded");

		// discoveryToasts=false: still recorded, no toast.
		setConfig(context, config -> config.discoveryToasts = false);
		int toastsBeforeSheep = context.computeOnClient(c -> Discovery.toastsShown());
		lookAtPoint(context, new Vec3(-2.5, 100.6, 2.5));
		context.waitTicks(25);
		checkSeen(context, "entity.minecraft.sheep", Category.MOB);
		check(context.computeOnClient(c -> Discovery.toastsShown()) == toastsBeforeSheep, "no toast with discoveryToasts=false");
		setConfig(context, config -> config.discoveryToasts = true);

		// Hovering a tooltip in a chest: a short hover doesn't count, a full second does.
		context.getInput().lookAt(new BlockPos(3, 100, -2));
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitForScreen(ContainerScreen.class);
		context.waitTicks(2);
		hoverSlotWith(context, Items.LAPIS_LAZULI);
		context.waitTicks(4);
		context.getInput().setCursorPos(2, 2);
		context.waitTicks(10);
		check(!isSeen(context, "item.minecraft.lapis_lazuli"), "a short tooltip hover doesn't count");
		hoverSlotWith(context, Items.EMERALD);
		context.waitTicks(40);
		checkSeen(context, "item.minecraft.emerald", Category.ITEM);
		check(context.computeOnClient(c -> !c.player.getInventory().contains(new ItemStack(Items.EMERALD))),
				"(the emerald was never in the inventory, so the tooltip hover is what counted)");
		context.takeScreenshot("14-chest-hover");
		context.setScreen(() -> null);
		context.waitTicks(2);

		// Separate file per learning language; the old one is kept.
		int germanWords = context.computeOnClient(c -> Discovery.progress().entries().size());
		typeInChat(context, "/lc lang ja_jp");
		context.waitTicks(10); // inventory re-scan into the new language
		check(context.computeOnClient(c -> Discovery.progress().language).equals("ja_jp"), "progress switched to ja_jp");
		check(isSeen(context, "block.minecraft.oak_log"), "ja_jp picked up the inventory");
		check(!isSeen(context, "entity.minecraft.cow"), "ja_jp has its own list (no cow yet)");
		context.runOnClient(c -> Discovery.awaitWrites());
		check(readProgressFile(context, "de_de").contains("entity.minecraft.cow"),
				"de_de.json was saved when switching and still has the cow");
		typeInChat(context, "/lc lang de_de");
		check(context.computeOnClient(c -> Discovery.progress().entries().size()) == germanWords, "back to de_de: all " + germanWords + " words still there");

		// "Restart": drop what's in memory and read the file again.
		context.runOnClient(c -> Discovery.reloadFromDisk());
		check(context.computeOnClient(c -> Discovery.progress().entries().size()) == germanWords, "progress survives reloading from disk");
		check(timesSeen(context, "entity.minecraft.cow") == 2, "times seen survives too");

		// A corrupted progress file: warn, keep a backup, start fresh.
		writeFile(context, "fr_fr.json", "{ \"version\": 1, \"entries\": { oops");
		typeInChat(context, "/lc lang fr_fr");
		check(!isSeen(context, "entity.minecraft.cow"), "fr_fr starts fresh after a corrupted file");
		check(context.computeOnClient(c -> {
			try (var files = Files.list(Discovery.store().file("fr_fr").getParent())) {
				return files.anyMatch(path -> path.getFileName().toString().startsWith("fr_fr.json.broken-"));
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}), "the corrupted fr_fr file was kept as a backup");
		typeInChat(context, "/lc lang de_de");
	}

	private static void savedOnLeavingWorldChecks(ClientGameTestContext context) {
		context.runOnClient(c -> Discovery.awaitWrites());
		String saved = readProgressFile(context, "de_de");
		for (String key : List.of("block.minecraft.oak_log", "entity.minecraft.cow", "entity.minecraft.sheep", "item.minecraft.emerald")) {
			check(saved.contains("\"" + key + "\""), "after leaving the world, de_de.json has " + key);
		}
		LOGGER.info("de_de.json after leaving the world:\n{}", saved);
	}

	private static boolean isSeen(ClientGameTestContext context, String key) {
		return context.computeOnClient(c -> Discovery.progress().contains(key));
	}

	private static int timesSeen(ClientGameTestContext context, String key) {
		return context.computeOnClient(c -> {
			Progress.Entry entry = Discovery.progress().entries().get(key);
			return entry == null ? 0 : entry.timesSeen;
		});
	}

	private static void checkSeen(ClientGameTestContext context, String key, Category category) {
		Category actual = context.computeOnClient(c -> {
			Progress.Entry entry = Discovery.progress().entries().get(key);
			return entry == null ? null : entry.category;
		});
		check(actual == category, key + " recorded as " + category + " (got " + actual + ")");
	}

	private static void writeFile(ClientGameTestContext context, String name, String text) {
		context.runOnClient(c -> {
			Path file = Discovery.store().file("x").resolveSibling(name);
			try {
				Files.createDirectories(file.getParent());
				Files.writeString(file, text, StandardCharsets.UTF_8);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		});
	}

	private static String readProgressFile(ClientGameTestContext context, String code) {
		return context.computeOnClient(c -> {
			try {
				return Files.readString(Discovery.store().file(code), StandardCharsets.UTF_8);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		});
	}

	private static void checkTarget(ClientGameTestContext context, String key, String reference, String learning, Item icon) {
		context.waitTicks(2);
		String actualKey = context.computeOnClient(c -> LookAtHud.currentTarget().map(t -> t.key()).orElse("<nothing>"));
		check(actualKey.equals(key), "target is " + key + " (got " + actualKey + ")");
		List<String> lines = context.computeOnClient(c -> LookAtHud.lastLines());
		check(lines.equals(List.of(reference, learning)), "panel shows " + reference + " / " + learning + " (got " + lines + ")");
		check(context.computeOnClient(c -> LookAtHud.currentTarget().orElseThrow().icon().is(icon)), "icon is " + icon);
	}

	private static void checkDrawing(ClientGameTestContext context, boolean expected, String what) {
		int before = context.computeOnClient(c -> LookAtHud.drawCount());
		context.waitTicks(5);
		int after = context.computeOnClient(c -> LookAtHud.drawCount());
		check((after > before) == expected, what);
	}

	private static void lookAtPoint(ClientGameTestContext context, Vec3 point) {
		float[] angles = context.computeOnClient(c -> {
			Vec3 delta = point.subtract(c.player.getEyePosition(1.0F));
			double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
			float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0);
			float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
			return new float[] {yaw, pitch};
		});
		context.getInput().lookAt(angles[0], angles[1]);
		context.waitTicks(3);
	}

	// ---- Helpers ---------------------------------------------------------------------------------

	private static LanguageService languages() {
		return LinguaCraftClient.languages();
	}

	private static String learningCode(ClientGameTestContext context) {
		return context.computeOnClient(c -> languages().learningCode());
	}

	private interface ConfigChange {
		void apply(Config config);
	}

	private static void setConfig(ClientGameTestContext context, ConfigChange change) {
		context.runOnClient(c -> change.apply(LinguaCraftClient.config()));
	}

	private static void writeConfigFile(ClientGameTestContext context, String json) {
		context.runOnClient(c -> {
			try {
				Files.writeString(Config.file(), json, StandardCharsets.UTF_8);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		});
	}

	private static List<Component> tooltip(ClientGameTestContext context, ItemStack stack) {
		return context.computeOnClient(c ->
				stack.getTooltipLines(Item.TooltipContext.of(c.level), c.player, TooltipFlag.NORMAL));
	}

	private static List<String> strings(List<Component> lines) {
		return lines.stream().map(Component::getString).toList();
	}

	private static int colorOf(Component line) {
		TextColor color = line.getStyle().getColor();
		return color == null ? -1 : color.getValue();
	}

	static void typeInChat(ClientGameTestContext context, String text) {
		context.setScreen(() -> new ChatScreen("", false));
		context.getInput().typeChars(text);
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(3);
	}

	private static void holdHotbarSlot(ClientGameTestContext context, Item item) {
		context.runOnClient(c -> {
			for (int slot = 0; slot < 9; slot++) {
				if (c.player.getInventory().getItem(slot).is(item)) {
					c.player.getInventory().setSelectedSlot(slot);
					return;
				}
			}
			throw new AssertionError("FAILED: " + item + " is not in the hotbar");
		});
		context.waitTick();
	}

	/** Opens the survival inventory and moves the mouse over the first slot holding {@code item}. */
	private static void hoverInInventory(ClientGameTestContext context, Item item) {
		context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
		context.waitTicks(2);
		hoverSlotWith(context, item);
	}

	/** Moves the mouse over the first slot holding {@code item} in the container screen that's open. */
	private static void hoverSlotWith(ClientGameTestContext context, Item item) {
		double[] cursor = context.computeOnClient(c -> {
			AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) c.gui.screen();
			int left = readInt(screen, "leftPos");
			int top = readInt(screen, "topPos");
			for (Slot slot : screen.getMenu().slots) {
				if (slot.getItem().is(item)) {
					Window window = c.getWindow();
					double scale = (double) window.getScreenWidth() / window.getGuiScaledWidth();
					return new double[] {(left + slot.x + 8) * scale, (top + slot.y + 8) * scale};
				}
			}
			throw new AssertionError("FAILED: " + item + " is not in the inventory");
		});
		context.getInput().setCursorPos(cursor[0], cursor[1]);
		context.waitTicks(3);
	}

	private static int readInt(Object target, String fieldName) {
		try {
			Field field = AbstractContainerScreen.class.getDeclaredField(fieldName);
			field.setAccessible(true);
			return field.getInt(target);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	static void check(boolean condition, String what) {
		if (!condition) {
			throw new AssertionError("FAILED: " + what);
		}
		LOGGER.info("ok: {}", what);
	}

	/** The chat history, oldest first. Reads vanilla's private list, which is fine in a test. */
	@SuppressWarnings("unchecked")
	private static List<String> chatLines(ClientGameTestContext context) {
		return context.computeOnClient(client -> {
			List<GuiMessage> messages;
			try {
				Field field = ChatComponent.class.getDeclaredField("allMessages");
				field.setAccessible(true);
				messages = (List<GuiMessage>) field.get(client.gui.hud.getChat());
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException("Could not read the chat history", e);
			}
			List<String> lines = new ArrayList<>();
			for (int i = messages.size() - 1; i >= 0; i--) {
				lines.add(messages.get(i).content().getString());
			}
			return lines;
		});
	}
}
