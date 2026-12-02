package com.linguacraft.dictionary;

import com.linguacraft.LinguaCraftClient;
import com.linguacraft.config.Config;
import com.linguacraft.dictionary.DictionaryModel.Filter;
import com.linguacraft.dictionary.DictionaryModel.Row;
import com.linguacraft.dictionary.DictionaryModel.Sort;
import com.linguacraft.dictionary.DictionaryModel.Tab;
import com.linguacraft.lang.LanguageLocales;
import com.linguacraft.lang.LanguageService;
import com.linguacraft.lang.Script;
import com.linguacraft.lang.Vocabulary;
import com.linguacraft.learning.AnswerChecker;
import com.linguacraft.learning.Choices;
import com.linguacraft.learning.Hints;
import com.linguacraft.progress.Discovery;
import com.linguacraft.progress.Progress;
import com.linguacraft.ui.LearningColor;
import com.linguacraft.ui.Sounds;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The dictionary: every word you've seen, which you unlock by answering in the learning language.
 *
 * <pre>
 *  Dictionary · Deutsch (de_de)                    Seen 143 · Unlocked 57
 *  [Search...      ] [All][Blocks][Items][Mobs]  | [icon] Oak Log
 *  [Show: All] [Sort: A–Z]                        |        ???
 *  ┌──────────────────────────────┐               | Type it in Deutsch:
 *  │ grid of icons, gold border   │               | [answer      ] [Check]
 *  │ = unlocked                   │               | [Hint][Give up][Choose]
 *  └──────────────────────────────┘               | Notes: [            ]
 * </pre>
 */
public final class DictionaryScreen extends Screen {
	private static final int MARGIN = 8;
	private static final int CELL = 20;
	private static final int PANEL_WIDTH = 140;
	private static final int GOLD = 0xFFFFB000;
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());

	// Side panel rows (GUI y coordinates).
	private static final int PROMPT_Y = 60;
	private static final int ANSWER_Y = 72;
	private static final int ACTIONS_Y = 94;
	private static final int HINT_Y = 114;
	private static final int FEEDBACK_Y = 126;
	private static final int CHOICE_HEIGHT = 17;
	private static final int CHOICE_STEP = 18;
	private static final int CHOICE_ACTIONS_Y = ANSWER_Y + Choices.OPTIONS * CHOICE_STEP + 3;
	private static final int CHOICE_FEEDBACK_Y = CHOICE_ACTIONS_Y + 20;

	// Remembered while the game runs, so the dictionary reopens the way you left it.
	private static String search = "";
	private static Tab tab = Tab.ALL;
	private static Filter filter = Filter.ALL;
	private static Sort sort = Sort.A_TO_Z;
	private static String selectedKey;

	private DictionaryModel model;
	private List<Row> rows = List.of();
	private Row selected;
	private int scrollRow;
	private Progress modelProgress;
	private int modelSize;
	/** Where the grid starts; lower when the controls need an extra row on narrow screens. */
	private int gridTop = 64;
	private int unlockedCount;

	private EditBox searchBox;
	private final List<Button> tabButtons = new ArrayList<>();
	private EditBox answerBox;
	private Button checkButton;
	private Button hintButton;
	private Button giveUpButton;
	private Button modeButton;
	private final List<Button> choiceButtons = new ArrayList<>();
	private EditBox noteBox;
	private Component feedback;

	/** What happened to each word during this visit: hints taken, given up, how it's being answered. */
	private static final class WordState {
		int hintLevel;
		boolean gaveUp;
		boolean multipleChoice;
		List<String> choices;
		final Set<String> wrongChoices = new HashSet<>();
	}

	private final Map<String, WordState> states = new HashMap<>();

	public DictionaryScreen() {
		super(Component.literal("Dictionary"));
	}

	// ---- Layout --------------------------------------------------------------------------------------

	private int gridLeft() {
		return MARGIN;
	}

	private int gridRight() {
		return width - MARGIN - PANEL_WIDTH - MARGIN;
	}

	private int gridBottom() {
		return height - MARGIN;
	}

	private int columns() {
		return Math.max(1, (gridRight() - gridLeft() - 6) / CELL);
	}

	private int visibleRows() {
		return Math.max(1, (gridBottom() - gridTop) / CELL);
	}

	private int panelLeft() {
		return width - MARGIN - PANEL_WIDTH;
	}

	private int notesLabelY() {
		return height - MARGIN - 30;
	}

	@Override
	protected void init() {
		buildModel();
		tabButtons.clear();
		choiceButtons.clear();

		// The controls sit above the grid. On narrow screens the tabs get their own row.
		int available = gridRight() - MARGIN;
		boolean roomy = available >= 104 + 4 * 40;
		int searchWidth = roomy ? 100 : available;
		int tabsX = roomy ? MARGIN + 104 : MARGIN;
		int tabsY = roomy ? 18 : 40;
		int tabWidth = roomy ? 38 : (available - 6) / 4;
		int optionsY = roomy ? 40 : 62;
		int filterWidth = Math.min(100, (available - 4) / 2);
		int sortWidth = Math.min(120, available - filterWidth - 4);
		gridTop = optionsY + 24;

		searchBox = new EditBox(font, MARGIN, 18, searchWidth, 18, Component.literal("Search"));
		searchBox.setHint(Component.literal("Search…").withStyle(ChatFormatting.DARK_GRAY));
		searchBox.setMaxLength(50);
		searchBox.setValue(search);
		searchBox.setResponder(text -> {
			search = text;
			refresh();
		});
		addRenderableWidget(searchBox);

		int x = tabsX;
		for (Tab each : Tab.values()) {
			Button button = Button.builder(Component.literal(each.label), b -> {
				tab = each;
				refresh();
			}).bounds(x, tabsY, tabWidth, 18).build();
			tabButtons.add(addRenderableWidget(button));
			x += tabWidth + 2;
		}
		addRenderableWidget(Button.builder(filterLabel(), b -> {
			filter = filter.next();
			b.setMessage(filterLabel());
			refresh();
		}).bounds(MARGIN, optionsY, filterWidth, 18).build());
		addRenderableWidget(Button.builder(sortLabel(), b -> {
			sort = sort.next();
			b.setMessage(sortLabel());
			refresh();
		}).bounds(MARGIN + filterWidth + 4, optionsY, sortWidth, 18).build());

		// Side panel: typing.
		int px = panelLeft();
		answerBox = new EditBox(font, px, ANSWER_Y, PANEL_WIDTH - 44, 18, Component.literal("Answer"));
		answerBox.setMaxLength(64);
		addRenderableWidget(answerBox);
		checkButton = addRenderableWidget(Button.builder(Component.literal("Check"), b -> checkAnswer())
				.bounds(px + PANEL_WIDTH - 40, ANSWER_Y, 40, 18).build());
		hintButton = addRenderableWidget(Button.builder(Component.literal("Hint"), b -> takeHint())
				.bounds(px, ACTIONS_Y, 44, 16)
				.tooltip(Tooltip.create(Component.literal("Letter count, then the first letter, then one more each time. "
						+ "Words unlocked with hints come up for review sooner.")))
				.build());
		giveUpButton = addRenderableWidget(Button.builder(Component.literal("Give up"), b -> giveUp())
				.bounds(px + 46, ACTIONS_Y, 48, 16)
				.tooltip(Tooltip.create(Component.literal("Show the answer. The word stays locked and is queued for review.")))
				.build());
		modeButton = addRenderableWidget(Button.builder(Component.literal("Choose"), b -> toggleMode())
				.bounds(px + 96, ACTIONS_Y, 44, 16).build());

		// Side panel: multiple choice.
		for (int i = 0; i < Choices.OPTIONS; i++) {
			int index = i;
			choiceButtons.add(addRenderableWidget(Button.builder(Component.empty(), b -> choose(index))
					.bounds(px, ANSWER_Y + i * CHOICE_STEP, PANEL_WIDTH, CHOICE_HEIGHT).build()));
		}

		noteBox = new EditBox(font, px, height - MARGIN - 18, PANEL_WIDTH, 18, Component.literal("Notes"));
		noteBox.setHint(Component.literal("Gender, plural, memory trick…").withStyle(ChatFormatting.DARK_GRAY));
		noteBox.setMaxLength(200);
		noteBox.setResponder(this::saveNote);
		addRenderableWidget(noteBox);

		refresh();
		Row keep = findRow(selectedKey);
		select(keep != null ? keep : rows.isEmpty() ? null : rows.getFirst());
		setInitialFocus(searchBox);
	}

	private Component filterLabel() {
		return Component.literal("Show: " + filter.label);
	}

	private Component sortLabel() {
		return Component.literal("Sort: " + sort.label);
	}

	// ---- Data ----------------------------------------------------------------------------------------

	private void buildModel() {
		LanguageService languages = LinguaCraftClient.languages();
		Progress progress = Discovery.progress();
		model = new DictionaryModel(progress.entries(), languages::getReference, languages::getLearning,
				LanguageLocales.of(languages.referenceCode()), LanguageLocales.of(languages.learningCode()));
		modelProgress = progress;
		modelSize = progress.entries().size();
	}

	/** Re-runs search / tab / filter / sort. */
	private void refresh() {
		rows = model.query(search, tab, filter, sort);
		for (int i = 0; i < tabButtons.size(); i++) {
			tabButtons.get(i).active = Tab.values()[i] != tab; // the current tab looks pressed
		}
		unlockedCount = model.unlockedCount();
		int maxScroll = Math.max(0, (rows.size() + columns() - 1) / columns() - visibleRows());
		scrollRow = Math.min(scrollRow, maxScroll);
		// The selected word stays in the side panel even if the grid no longer shows it
		// (e.g. you just unlocked it while showing only locked words).
		if (selected == null && !rows.isEmpty() && answerBox != null) {
			select(rows.getFirst());
		}
	}

	private Row findRow(String key) {
		if (key == null) {
			return null;
		}
		for (Row row : model.all()) {
			if (row.key.equals(key)) {
				return row;
			}
		}
		return null;
	}

	@Override
	public void tick() {
		// New words can arrive while the dictionary is open (in multiplayer the game doesn't pause),
		// and the learning language can change: rebuild when that happens.
		Progress progress = Discovery.progress();
		if (progress != modelProgress || progress.entries().size() != modelSize) {
			if (progress != modelProgress) {
				states.clear();
			}
			String keep = selected == null ? null : selected.key;
			buildModel();
			refresh();
			Row again = findRow(keep);
			select(again != null ? again : rows.isEmpty() ? null : rows.getFirst());
		}
	}

	// ---- Answering -------------------------------------------------------------------------------------

	private boolean answerable(Row row) {
		return row != null && !row.unlocked() && !row.learningName.isBlank();
	}

	/** Multiple choice is offered for non-Latin learning languages (if the setting allows it). */
	private static boolean multipleChoiceOffered() {
		Config config = LinguaCraftClient.config();
		return config.multipleChoiceForNonLatin && !LinguaCraftClient.languages().learning().script().isLatin();
	}

	private WordState state(Row row) {
		return states.computeIfAbsent(row.key, key -> {
			WordState state = new WordState();
			// Chinese, Japanese and Korean start in multiple choice; typing is one click away.
			state.multipleChoice = multipleChoiceOffered() && LinguaCraftClient.languages().learning().script() == Script.CJK;
			return state;
		});
	}

	private List<String> choices(Row row, WordState state) {
		if (state.choices == null) {
			List<Choices.Candidate> seen = new ArrayList<>();
			for (Row other : model.all()) {
				seen.add(new Choices.Candidate(other.key, other.category(), other.learningName));
			}
			List<String> others = List.of();
			if (seen.size() < Choices.OPTIONS * 2) {
				// Not many words seen yet: fill up from the rest of the vocabulary.
				LanguageService languages = LinguaCraftClient.languages();
				others = Vocabulary.keys().stream().limit(400).map(languages::getLearning).toList();
			}
			state.choices = Choices.pick(row.learningName, row.key, row.category(), seen, others,
					LinguaCraftClient.languages().learningCode(), new Random());
		}
		return state.choices;
	}

	private void select(Row row) {
		selected = row;
		selectedKey = row == null ? null : row.key;
		feedback = null;
		answerBox.setValue("");
		String note = row == null || row.entry.note == null ? "" : row.entry.note;
		if (!noteBox.getValue().equals(note)) {
			noteBox.setValue(note);
		}
		updatePanelWidgets();
		if (answerable(row) && !state(row).multipleChoice) {
			setFocused(answerBox);
		}
	}

	private void updatePanelWidgets() {
		boolean answerable = answerable(selected);
		WordState state = answerable ? state(selected) : null;
		boolean choosing = answerable && state.multipleChoice;
		boolean typing = answerable && !choosing;
		boolean open = answerable && !state.gaveUp;

		answerBox.visible = typing;
		answerBox.setEditable(open);
		checkButton.visible = typing;
		checkButton.active = open;
		hintButton.visible = typing;
		hintButton.active = open && state.hintLevel < Hints.maxLevel(selected.learningName);

		giveUpButton.visible = answerable;
		giveUpButton.active = open;
		giveUpButton.setX(panelLeft() + (choosing ? 0 : 46));
		giveUpButton.setY(choosing ? CHOICE_ACTIONS_Y : ACTIONS_Y);

		modeButton.visible = answerable && multipleChoiceOffered();
		modeButton.active = open;
		modeButton.setMessage(Component.literal(choosing ? "Type" : "Choose"));
		modeButton.setTooltip(Tooltip.create(Component.literal(choosing ? "Type the answer instead" : "Pick from 4 options instead")));
		modeButton.setX(panelLeft() + (choosing ? 50 : 96));
		modeButton.setY(choosing ? CHOICE_ACTIONS_Y : ACTIONS_Y);

		List<String> options = choosing ? choices(selected, state) : List.of();
		for (int i = 0; i < choiceButtons.size(); i++) {
			Button button = choiceButtons.get(i);
			button.visible = i < options.size();
			if (button.visible) {
				String option = options.get(i);
				button.setMessage(Component.literal(option));
				button.setTooltip(Tooltip.create(Component.literal(option)));
				button.active = open && !state.wrongChoices.contains(option);
			}
		}
		noteBox.visible = selected != null;
	}

	private void checkAnswer() {
		if (!answerable(selected) || answerBox.getValue().isBlank()) {
			return;
		}
		WordState state = state(selected);
		if (state.gaveUp) {
			return;
		}
		Config config = LinguaCraftClient.config();
		AnswerChecker.Result result = AnswerChecker.check(answerBox.getValue(), selected.learningName,
				LinguaCraftClient.languages().learningCode(), config.answerStrictness, config.typoTolerance);
		if (result.accepted()) {
			unlock(state, result);
		} else {
			answeredWrongly();
		}
	}

	private void choose(int index) {
		if (!answerable(selected)) {
			return;
		}
		WordState state = state(selected);
		if (state.gaveUp || state.choices == null || index >= state.choices.size()) {
			return;
		}
		String option = state.choices.get(index);
		if (option.equals(AnswerChecker.tidy(selected.learningName))) {
			unlock(state, null);
		} else {
			state.wrongChoices.add(option);
			answeredWrongly();
		}
	}

	/** @param result the typed answer's check, or null for a multiple-choice answer (always exact) */
	private void unlock(WordState state, AnswerChecker.Result result) {
		selected.entry.answeredCorrectly(state.hintLevel > 0);
		Discovery.markChanged();
		Sounds.right();
		refresh();
		updatePanelWidgets();
		if (result == null || result.exact()) {
			feedback = Component.literal("Correct! Unlocked.").withStyle(ChatFormatting.GREEN);
		} else {
			feedback = Component.literal("Accepted! It's spelled ").withStyle(ChatFormatting.GREEN).append(spelling(result));
		}
	}

	private void answeredWrongly() {
		selected.entry.answeredWrongly();
		Discovery.markChanged();
		Sounds.wrong();
		feedback = Component.literal("Not quite – try again.").withStyle(ChatFormatting.RED);
		updatePanelWidgets();
	}

	private void takeHint() {
		if (!answerable(selected)) {
			return;
		}
		WordState state = state(selected);
		if (state.gaveUp || state.hintLevel >= Hints.maxLevel(selected.learningName)) {
			return;
		}
		state.hintLevel++;
		selected.entry.usedHint();
		Discovery.markChanged();
		updatePanelWidgets();
		setFocused(answerBox);
	}

	private void giveUp() {
		if (!answerable(selected)) {
			return;
		}
		WordState state = state(selected);
		if (state.gaveUp) {
			return;
		}
		state.gaveUp = true;
		selected.entry.revealedAnswer();
		Discovery.markChanged();
		TextColor color = LearningColor.get();
		feedback = Component.literal("It's ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(selected.learningName).withStyle(style -> style.withColor(color)))
				.append(Component.literal(". Still locked; it's queued for review.").withStyle(ChatFormatting.GRAY));
		updatePanelWidgets();
	}

	private void toggleMode() {
		if (!answerable(selected)) {
			return;
		}
		WordState state = state(selected);
		state.multipleChoice = !state.multipleChoice;
		feedback = null;
		updatePanelWidgets();
		if (!state.multipleChoice) {
			setFocused(answerBox);
		}
	}

	/** The correct spelling, with the letters that were typed differently underlined in yellow. */
	private static Component spelling(AnswerChecker.Result result) {
		TextColor color = LearningColor.get();
		MutableComponent text = Component.empty();
		int[] codePoints = result.answer().codePoints().toArray();
		boolean[] differs = result.differences();
		int start = 0;
		while (start < codePoints.length) {
			int end = start;
			while (end < codePoints.length && differs[end] == differs[start]) {
				end++;
			}
			String run = new String(codePoints, start, end - start);
			boolean wrong = differs[start];
			text.append(Component.literal(run).withStyle(style -> wrong
					? style.withColor(ChatFormatting.YELLOW).withUnderlined(true)
					: style.withColor(color)));
			start = end;
		}
		return text;
	}

	private void saveNote(String text) {
		if (selected == null) {
			return;
		}
		String before = selected.entry.note;
		selected.entry.setNote(text);
		if (before == null ? selected.entry.note != null : !before.equals(selected.entry.note)) {
			Discovery.markChanged();
		}
	}

	@Override
	public void removed() {
		Discovery.saveInBackground();
		super.removed();
	}

	// ---- Input ---------------------------------------------------------------------------------------

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (answerBox.visible && answerBox.isFocused() && event.isConfirmation()) {
			checkAnswer();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		int index = cellAt(event.x(), event.y());
		if (index >= 0) {
			select(rows.get(index));
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= gridLeft() && mouseX < gridRight() && mouseY >= gridTop && mouseY < gridBottom()) {
			int maxScroll = Math.max(0, (rows.size() + columns() - 1) / columns() - visibleRows());
			scrollRow = Math.max(0, Math.min(maxScroll, scrollRow - (int) Math.signum(scrollY)));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	/** The index into {@link #rows} of the cell at a screen position, or -1. */
	private int cellAt(double mouseX, double mouseY) {
		if (mouseX < gridLeft() || mouseY < gridTop || mouseY >= gridBottom()) {
			return -1;
		}
		int column = (int) ((mouseX - gridLeft()) / CELL);
		int row = (int) ((mouseY - gridTop) / CELL);
		if (column >= columns() || row >= visibleRows()) {
			return -1;
		}
		int index = (scrollRow + row) * columns() + column;
		return index < rows.size() ? index : -1;
	}

	@Override
	public boolean isPauseScreen() {
		return true;
	}

	// ---- Drawing -------------------------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		LanguageService languages = LinguaCraftClient.languages();

		graphics.text(font, Component.literal("Dictionary · " + languages.label(languages.learningCode())), MARGIN, 6, 0xFFFFFFFF, true);
		String counts = "Seen " + model.seenCount() + " · Unlocked " + unlockedCount;
		graphics.text(font, counts, width - MARGIN - font.width(counts), 6, 0xFFFFD866, true);

		drawGrid(graphics, mouseX, mouseY);
		drawPanel(graphics);
	}

	private void drawGrid(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int left = gridLeft();
		int right = gridRight();
		graphics.fill(left - 2, gridTop - 2, right + 2, gridBottom() + 2, 0x66000000);

		if (rows.isEmpty()) {
			String message = model.seenCount() == 0
					? "No words yet. Look at things around you!"
					: "Nothing matches.";
			graphics.text(font, message, left + 4, gridTop + 4, 0xFFAAAAAA, true);
			return;
		}

		int columns = columns();
		int first = scrollRow * columns;
		int last = Math.min(rows.size(), first + (visibleRows() + 1) * columns);
		int hovered = cellAt(mouseX, mouseY);
		graphics.enableScissor(left, gridTop, right, gridBottom());
		for (int i = first; i < last; i++) {
			Row row = rows.get(i);
			int x = left + (i % columns) * CELL;
			int y = gridTop + (i / columns - scrollRow) * CELL;
			int background = row == selected ? 0xC0FFFFFF : i == hovered ? 0x80FFFFFF : 0x40FFFFFF;
			graphics.fill(x, y, x + CELL - 2, y + CELL - 2, background);
			if (row.unlocked()) {
				graphics.outline(x, y, CELL - 2, CELL - 2, GOLD);
			}
			ItemStack icon = Icons.of(row.key);
			if (icon.isEmpty()) {
				graphics.centeredText(font, "?", x + (CELL - 2) / 2, y + 5, 0xFFFFFFFF);
			} else {
				graphics.item(icon, x + 1, y + 1);
			}
		}
		graphics.disableScissor();

		// Scrollbar.
		int totalRows = (rows.size() + columns - 1) / columns;
		if (totalRows > visibleRows()) {
			int trackHeight = gridBottom() - gridTop;
			int thumbHeight = Math.max(10, trackHeight * visibleRows() / totalRows);
			int thumbTop = gridTop + (trackHeight - thumbHeight) * scrollRow / Math.max(1, totalRows - visibleRows());
			graphics.fill(right - 3, gridTop, right, gridBottom(), 0x40FFFFFF);
			graphics.fill(right - 3, thumbTop, right, thumbTop + thumbHeight, 0xC0FFFFFF);
		}

		if (hovered >= 0) {
			Row row = rows.get(hovered);
			graphics.setComponentTooltipForNextFrame(font, List.of(
					Component.literal(row.referenceName),
					learningLine(row)), mouseX, mouseY);
		}
	}

	private void drawPanel(GuiGraphicsExtractor graphics) {
		int px = panelLeft();
		graphics.fill(px - 4, 16, width - MARGIN + 2, height - MARGIN + 2, 0x66000000);
		if (selected == null) {
			graphics.text(font, "Pick a word on the left.", px, 22, 0xFFAAAAAA, true);
			return;
		}
		Progress.Entry entry = selected.entry;

		// Large icon.
		ItemStack icon = Icons.of(selected.key);
		if (!icon.isEmpty()) {
			graphics.pose().pushMatrix();
			graphics.pose().translate(px, 20);
			graphics.pose().scale(2.0F, 2.0F);
			graphics.item(icon, 0, 0);
			graphics.pose().popMatrix();
		}

		// Names, wrapped next to the icon.
		int textX = px + 38;
		int y = 22;
		for (FormattedCharSequence line : font.split(Component.literal(selected.referenceName), PANEL_WIDTH - 38)) {
			graphics.text(font, line, textX, y, 0xFFFFFFFF, true);
			y += 10;
		}
		for (FormattedCharSequence line : font.split(learningLine(selected), PANEL_WIDTH - 38)) {
			graphics.text(font, line, textX, y, 0xFFFFFFFF, true);
			y += 10;
		}

		LanguageService languages = LinguaCraftClient.languages();
		String languageName = languages.name(languages.learningCode());
		if (!entry.unlocked) {
			if (selected.learningName.isBlank()) {
				graphics.text(font, "No " + languageName + " name to learn.", px, PROMPT_Y, 0xFFAAAAAA, true);
			} else {
				WordState state = state(selected);
				String prompt = state.multipleChoice ? "Pick the " + languageName + " name:" : "Type it in " + languageName + ":";
				graphics.text(font, prompt, px, PROMPT_Y, 0xFFDDDDDD, true);
				if (!state.multipleChoice && state.hintLevel > 0) {
					drawWrapped(graphics, Component.literal(Hints.pattern(selected.learningName, state.hintLevel))
							.withStyle(ChatFormatting.AQUA), px, HINT_Y);
				}
				if (feedback != null) {
					drawWrapped(graphics, feedback, px, state.multipleChoice ? CHOICE_FEEDBACK_Y : FEEDBACK_Y);
				}
			}
		} else {
			int infoY = PROMPT_Y;
			if (feedback != null) {
				infoY = drawWrapped(graphics, feedback, px, infoY) + 2;
			}
			graphics.text(font, "Unlocked " + date(entry.unlockedAt), px, infoY, GOLD, true);
			if (entry.unlockedWithHelp) {
				infoY += 10;
				graphics.text(font, "with hints: reviewed sooner", px, infoY, 0xFFAAAAAA, true);
			}
			graphics.text(font, "Correct " + entry.correct + " · Wrong " + entry.wrong, px, infoY + 12, 0xFFDDDDDD, true);
		}

		StringBuilder stats = new StringBuilder("Seen " + entry.timesSeen + (entry.timesSeen == 1 ? " time" : " times"));
		if (!entry.unlocked && entry.wrong > 0) {
			stats.append(" · Wrong ").append(entry.wrong);
		}
		if (entry.hintsUsed > 0) {
			stats.append(" · Hints ").append(entry.hintsUsed);
		}
		if (entry.gaveUp > 0) {
			stats.append(" · Gave up ").append(entry.gaveUp);
		}
		graphics.text(font, stats.toString(), px, notesLabelY() - 12, 0xFF999999, true);
		graphics.text(font, "Notes", px, notesLabelY(), 0xFFDDDDDD, true);
	}

	/** Draws text wrapped to the panel width; returns the y below it. */
	private int drawWrapped(GuiGraphicsExtractor graphics, Component text, int x, int y) {
		for (FormattedCharSequence line : font.split(text, PANEL_WIDTH)) {
			graphics.text(font, line, x, y, 0xFFFFFFFF, true);
			y += 10;
		}
		return y;
	}

	/** The learning name if unlocked (in the learning colour), else "???". */
	private static Component learningLine(Row row) {
		if (!row.unlocked()) {
			return Component.literal("???").withStyle(ChatFormatting.GRAY);
		}
		TextColor color = LearningColor.get();
		return Component.literal(row.learningName.isBlank() ? LanguageService.PLACEHOLDER : row.learningName)
				.withStyle(style -> style.withColor(color));
	}

	private static String date(String isoInstant) {
		try {
			return DATE.format(Instant.parse(isoInstant));
		} catch (RuntimeException e) {
			return "?";
		}
	}

	// ---- Read and driven by the game tests ------------------------------------------------------------

	public List<Row> rowsShown() {
		return rows;
	}

	public Row selectedRow() {
		return selected;
	}

	public void select(String key) {
		select(findRow(key));
	}

	public EditBox answerBox() {
		return answerBox;
	}

	public EditBox noteBox() {
		return noteBox;
	}

	public EditBox searchBox() {
		return searchBox;
	}

	public Button checkButton() {
		return checkButton;
	}

	public Button hintButton() {
		return hintButton;
	}

	public Button giveUpButton() {
		return giveUpButton;
	}

	public Button modeButton() {
		return modeButton;
	}

	public List<Button> choiceButtons() {
		return choiceButtons;
	}

	/** The hint line currently shown, or "". */
	public String hintText() {
		return answerable(selected) ? Hints.pattern(selected.learningName, state(selected).hintLevel) : "";
	}

	public String feedbackText() {
		return feedback == null ? "" : feedback.getString();
	}

	public boolean isMultipleChoice() {
		return answerable(selected) && state(selected).multipleChoice;
	}

	/** Centre of the grid cell showing {@code key}, in GUI coordinates, or null if it's scrolled away. */
	public int[] cellCentre(String key) {
		int index = rows.indexOf(findRow(key));
		if (index < 0) {
			return null;
		}
		int row = index / columns() - scrollRow;
		if (row < 0 || row >= visibleRows()) {
			return null;
		}
		return new int[] {gridLeft() + (index % columns()) * CELL + CELL / 2, gridTop + row * CELL + CELL / 2};
	}

	/** Top of the grid, in GUI coordinates. */
	public int gridTop() {
		return gridTop;
	}

	public static void resetView() {
		search = "";
		tab = Tab.ALL;
		filter = Filter.ALL;
		sort = Sort.A_TO_Z;
		selectedKey = null;
	}
}
