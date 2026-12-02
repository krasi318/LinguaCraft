package com.linguacraft.gametest;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.compat.modmenu.LinguaCraftModMenu;
import com.linguacraft.config.Config;
import com.linguacraft.hud.HudPosition;
import com.linguacraft.progress.Discovery;
import com.mojang.blaze3d.platform.Window;
import me.shedaniel.clothconfig2.api.AbstractConfigEntry;
import me.shedaniel.clothconfig2.gui.AbstractConfigScreen;
import me.shedaniel.clothconfig2.gui.ClothConfigTabButton;
import me.shedaniel.clothconfig2.gui.entries.BooleanListEntry;
import me.shedaniel.clothconfig2.gui.entries.DropdownBoxEntry;
import me.shedaniel.clothconfig2.gui.entries.IntegerSliderEntry;
import me.shedaniel.clothconfig2.gui.entries.SelectionListEntry;
import me.shedaniel.clothconfig2.gui.entries.TooltipListEntry;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import com.mojang.blaze3d.platform.InputConstants;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static com.linguacraft.gametest.LinguaCraftClientGameTest.check;

/**
 * The settings screen checks. Only loaded when Cloth Config is installed, because it uses Cloth's classes.
 */
final class ClothSettingsChecks {
	private ClothSettingsChecks() {
	}

	static void run(ClientGameTestContext context) {
		// Opening it from Mod Menu's button.
		if (FabricLoader.getInstance().isModLoaded("modmenu")) {
			Screen fromModMenu = context.computeOnClient(c -> new LinguaCraftModMenu().getModConfigScreenFactory().create(null));
			check(fromModMenu instanceof AbstractConfigScreen, "Mod Menu's Configure button opens the settings screen");
		}

		// Opening it with /lc settings.
		LinguaCraftClientGameTest.typeInChat(context, "/lc settings");
		context.waitFor(c -> c.gui.screen() instanceof AbstractConfigScreen, 100);
		context.waitTicks(3);
		check(true, "/lc settings opened the settings screen");
		context.takeScreenshot("15-settings-languages");

		// Every config.json setting is on the screen (each entry's tooltip names its field).
		Set<String> onScreen = context.computeOnClient(c -> fieldsOnScreen(screen(c.gui.screen())));
		Set<String> inConfig = configFields();
		check(onScreen.equals(inConfig), "every config.json setting is on the screen: " + inConfig + " (screen has " + onScreen + ")");

		for (String tab : List.of("Tooltips", "HUD", "Discovery", "Answers", "Modes", "Quiz")) {
			clickTab(context, tab);
			context.waitTicks(3);
			context.takeScreenshot("16-settings-" + tab.toLowerCase());
		}

		// Change settings the way a player would: click the tooltip toggle, pick a language,
		// drag the size slider, choose a position; then press "Save & Quit".
		clickTab(context, "Tooltips");
		context.waitTicks(3);
		BooleanListEntry toggle = context.computeOnClient(c -> entry(c.gui.screen(), "Show learning name in tooltips", BooleanListEntry.class));
		clickWidget(context, context.computeOnClient(c -> firstWidget(toggle)));
		check(!context.computeOnClient(c -> toggle.getValue()), "clicking the toggle switched it off");

		clickTab(context, "Languages");
		context.waitTicks(3);
		// Like a player: click the learning-language box, type, pick the suggestion.
		double scale = context.computeOnClient(c -> (double) c.getWindow().getScreenWidth() / c.getWindow().getGuiScaledWidth());
		context.getInput().setCursorPos(300 * scale, 141 * scale);
		context.waitTick();
		context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
		context.takeScreenshot("17a-language-list-open");
		context.getInput().typeChars("Espa");
		context.waitTicks(3);
		context.takeScreenshot("17b-language-typed");
		context.getInput().setCursorPos(306 * scale, 157 * scale); // the first suggestion
		context.waitTick();
		context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
		String picked = context.computeOnClient(c -> {
			@SuppressWarnings("unchecked")
			DropdownBoxEntry<String> learning = entry(c.gui.screen(), "Learning language", DropdownBoxEntry.class);
			return learning.getValue();
		});
		check(picked.startsWith("es_"), "clicking the box, typing \"Espa\" and clicking the suggestion picks Spanish (" + picked + ")");
		context.runOnClient(c -> {
			@SuppressWarnings("unchecked")
			DropdownBoxEntry<String> learning = entry(c.gui.screen(), "Learning language", DropdownBoxEntry.class);
			learning.getSelectionElement().getTopRenderer().setValue("es_es"); // the exact variant the checks below expect
		});
		clickTab(context, "HUD");
		context.waitTicks(3);
		context.runOnClient(c -> entry(c.gui.screen(), "Size", IntegerSliderEntry.class).setValue(150));
		@SuppressWarnings("unchecked")
		SelectionListEntry<HudPosition> position = context.computeOnClient(c -> entry(c.gui.screen(), "Position", SelectionListEntry.class));
		for (int click = 0; click < 10 && context.computeOnClient(c -> position.getValue()) != HudPosition.BOTTOM_LEFT; click++) {
			clickWidget(context, context.computeOnClient(c -> firstWidget(position)));
		}
		check(context.computeOnClient(c -> position.getValue()) == HudPosition.BOTTOM_LEFT, "clicking the position button cycled to Bottom left");
		context.waitTicks(2);
		context.takeScreenshot("17-settings-edited");

		context.clickScreenButton("text.cloth-config.save_and_done");
		context.waitFor(c -> c.gui.screen() == null, 100);

		// Applied straight away, no restart.
		Config config = context.computeOnClient(c -> LinguaCraftClient.config());
		check(!config.tooltipsEnabled, "saved: tooltipsEnabled = false");
		check(config.learningLanguage.equals("es_es"), "saved: learningLanguage = es_es");
		check(config.hudScale == 1.5, "saved: hudScale = 1.5");
		check(config.hudPosition == HudPosition.BOTTOM_LEFT, "saved: hudPosition = bottom_left");
		check(context.computeOnClient(c -> LinguaCraftClient.languages().learningCode()).equals("es_es"), "Spanish loaded without a restart");
		check(context.computeOnClient(c -> LinguaCraftClient.languages().getLearning("block.minecraft.oak_log")).equals("Tronco de roble"),
				"oak log is now \"Tronco de roble\"");
		check(context.computeOnClient(c -> Discovery.progress().language).equals("es_es"), "progress switched to es_es.json");
		check(context.computeOnClient(c -> tooltipLines(c, Items.OAK_LOG)).size() == 1, "tooltip line gone at once (tooltips switched off)");

		String file = context.computeOnClient(c -> {
			try {
				return Files.readString(Config.file(), StandardCharsets.UTF_8);
			} catch (java.io.IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
		});
		check(file.contains("\"learningLanguage\": \"es_es\"") && file.contains("\"tooltipsEnabled\": false")
				&& file.contains("\"hudScale\": 1.5") && file.contains("\"hudPosition\": \"bottom_left\""), "config.json on disk has the new values");

		// Put things back for the rest of the tests.
		context.runOnClient(c -> {
			Config current = LinguaCraftClient.config();
			current.tooltipsEnabled = true;
			current.learningLanguage = "de_de";
			current.hudScale = 1.0;
			current.hudPosition = HudPosition.TOP_CENTER;
			current.save();
			LinguaCraftClient.applyConfig();
		});
	}

	// ---- Helpers -------------------------------------------------------------------------------------

	private static AbstractConfigScreen screen(Screen screen) {
		return (AbstractConfigScreen) screen;
	}

	private static Set<String> configFields() {
		return Arrays.stream(Config.class.getDeclaredFields())
				.filter(field -> !Modifier.isStatic(field.getModifiers()) && !Modifier.isTransient(field.getModifiers()))
				.map(Field::getName)
				.filter(name -> !name.equals("version"))
				.collect(Collectors.toCollection(TreeSet::new));
	}

	private static Set<String> fieldsOnScreen(AbstractConfigScreen screen) {
		Set<String> fields = new TreeSet<>();
		for (List<AbstractConfigEntry<?>> entries : screen.getCategorizedEntries().values()) {
			for (AbstractConfigEntry<?> entry : entries) {
				if (entry instanceof TooltipListEntry<?> withTooltip) {
					withTooltip.getTooltip().ifPresent(lines -> {
						for (Component line : lines) {
							String text = line.getString();
							if (text.startsWith("config.json: ")) {
								fields.add(text.substring("config.json: ".length()));
							}
						}
					});
				}
			}
		}
		return fields;
	}

	private static <T> T entry(Screen screen, String name, Class<T> type) {
		for (List<AbstractConfigEntry<?>> entries : ((AbstractConfigScreen) screen).getCategorizedEntries().values()) {
			for (AbstractConfigEntry<?> entry : entries) {
				if (entry.getFieldName().getString().equals(name) && type.isInstance(entry)) {
					return type.cast(entry);
				}
			}
		}
		throw new AssertionError("FAILED: no setting called " + name);
	}

	private static AbstractWidget firstWidget(AbstractConfigEntry<?> entry) {
		for (GuiEventListener child : entry.children()) {
			if (child instanceof AbstractWidget widget) {
				return widget;
			}
		}
		throw new AssertionError("FAILED: " + entry.getFieldName().getString() + " has no button");
	}

	/** Cloth draws its category tabs itself, so find the tab button and click it with the mouse. */
	private static void clickTab(ClientGameTestContext context, String name) {
		AbstractWidget tab = context.computeOnClient(c -> findTab(c.gui.screen(), name));
		clickWidget(context, tab);
		context.waitTicks(2);
		check(context.computeOnClient(c -> ((me.shedaniel.clothconfig2.gui.ClothConfigScreen) c.gui.screen()).getSelectedCategory().getString())
				.equals(name), "switched to the " + name + " tab");
	}

	private static AbstractWidget findTab(Screen screen, String name) {
		for (GuiEventListener child : screen.children()) {
			if (child instanceof ClothConfigTabButton button && button.getMessage().getString().equals(name)) {
				return button;
			}
		}
		// Not among the screen's children: look through its fields for the list of tab buttons.
		for (Class<?> type = screen.getClass(); type != null; type = type.getSuperclass()) {
			for (Field field : type.getDeclaredFields()) {
				if (!List.class.isAssignableFrom(field.getType())) {
					continue;
				}
				try {
					field.setAccessible(true);
					for (Object item : (List<?>) field.get(screen)) {
						if (item instanceof ClothConfigTabButton button && button.getMessage().getString().equals(name)) {
							return button;
						}
					}
				} catch (ReflectiveOperationException | RuntimeException ignored) {
					// not the list we're after
				}
			}
		}
		throw new AssertionError("FAILED: no tab called " + name);
	}

	/** A real mouse click in the middle of a widget. */
	private static void clickWidget(ClientGameTestContext context, AbstractWidget widget) {
		double[] cursor = context.computeOnClient(c -> {
			Window window = c.getWindow();
			double scale = (double) window.getScreenWidth() / window.getGuiScaledWidth();
			return new double[] {(widget.getX() + widget.getWidth() / 2.0) * scale, (widget.getY() + widget.getHeight() / 2.0) * scale};
		});
		context.getInput().setCursorPos(cursor[0], cursor[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	private static List<Component> tooltipLines(net.minecraft.client.Minecraft c, Item item) {
		return new ItemStack(item).getTooltipLines(Item.TooltipContext.of(c.level), c.player, TooltipFlag.NORMAL);
	}
}
