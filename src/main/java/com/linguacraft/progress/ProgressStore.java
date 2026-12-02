package com.linguacraft.progress;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.linguacraft.util.AtomicFiles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Reads and writes {@code progress/<code>.json}, one file per learning language.
 *
 * <p>Plain Java with no Minecraft classes, so it can be unit-tested. Loading never throws:
 * <ul>
 *   <li>a missing file means a fresh start;</li>
 *   <li>an unreadable file is kept as {@code <code>.json.broken-<date>} and you start fresh;</li>
 *   <li>a damaged entry is skipped and the original file is copied to a backup, so nothing is lost.</li>
 * </ul>
 * Writes go through {@link AtomicFiles}, so killing the game mid-save can't corrupt the file.
 */
public final class ProgressStore {
	private static final Logger LOGGER = LoggerFactory.getLogger("linguacraft");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private final Path directory;

	public ProgressStore(Path directory) {
		this.directory = directory;
	}

	public Path file(String code) {
		return directory.resolve(code + ".json");
	}

	public Progress load(String code) {
		Path file = file(code);
		deleteLeftoverTempFile(file);
		if (!Files.exists(file)) {
			return new Progress(code);
		}

		JsonObject root;
		try {
			JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
			if (!parsed.isJsonObject()) {
				throw new IllegalStateException("top level is not a JSON object");
			}
			root = parsed.getAsJsonObject();
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Could not read progress file {} ({}). Starting fresh for '{}'.", file, e.getMessage(), code);
			keepBackup(file, true);
			return new Progress(code);
		}

		if (root.has("version") && root.get("version").isJsonPrimitive()
				&& root.get("version").getAsJsonPrimitive().isNumber()
				&& root.get("version").getAsInt() > Progress.CURRENT_VERSION) {
			LOGGER.warn("{} is from a newer version of the mod. Reading what this version understands.", file);
		}

		Progress progress = new Progress(code);
		int skipped = 0;
		JsonElement entries = root.get("entries");
		if (entries != null && entries.isJsonObject()) {
			for (Map.Entry<String, JsonElement> item : entries.getAsJsonObject().entrySet()) {
				try {
					Progress.Entry entry = GSON.fromJson(item.getValue(), Progress.Entry.class);
					if (entry == null) {
						skipped++;
						continue;
					}
					repair(item.getKey(), entry);
					progress.entries.put(item.getKey(), entry);
				} catch (RuntimeException e) {
					skipped++;
				}
			}
		} else if (entries != null) {
			skipped++;
		}

		if (skipped > 0) {
			LOGGER.warn("Skipped {} damaged entries in {}.", skipped, file);
			keepBackup(file, false);
		}
		return progress;
	}

	public String serialize(Progress progress) {
		return GSON.toJson(progress) + System.lineSeparator();
	}

	/** Writes already-serialised progress. Safe to call from a background thread. */
	public void write(String code, String json) throws IOException {
		AtomicFiles.writeString(file(code), json);
	}

	// ---- Progress management (Phase 9) ----------------------------------------------------------------

	/** Where exports and the automatic backups made by import/reset go. */
	public Path exportsDirectory() {
		return directory.resolveSibling("exports");
	}

	/** All exported files, newest first. */
	public java.util.List<Path> exports() throws IOException {
		Path dir = exportsDirectory();
		if (!Files.isDirectory(dir)) {
			return java.util.List.of();
		}
		try (java.util.stream.Stream<Path> files = Files.list(dir)) {
			return files.filter(path -> path.getFileName().toString().endsWith(".json"))
					.sorted(java.util.Comparator.comparing((Path path) -> path.getFileName().toString()).reversed())
					.toList();
		}
	}

	/**
	 * Copies a language's progress file to {@code exports/<code>-<date>-<time><suffix>.json}.
	 *
	 * @return the copy, or null if the language has no progress file yet
	 */
	public Path export(String code, String suffix) throws IOException {
		Path source = file(code);
		if (!Files.exists(source)) {
			return null;
		}
		String stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
		Path target = exportsDirectory().resolve(code + "-" + stamp + suffix + ".json");
		Files.createDirectories(target.getParent());
		Files.copy(source, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		return target;
	}

	/** What an import did. */
	public record Imported(String language, int words, Path backup) {
	}

	/**
	 * Makes an exported file the progress for the language written inside it. The language's current
	 * progress (if any) is exported first as a backup. The file is checked before anything is replaced.
	 *
	 * @throws IOException if the file can't be read or isn't a progress file
	 */
	public Imported importFrom(Path file) throws IOException {
		JsonObject root;
		try {
			JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
			if (!parsed.isJsonObject() || !parsed.getAsJsonObject().has("entries")
					|| !parsed.getAsJsonObject().get("entries").isJsonObject()) {
				throw new IOException(file.getFileName() + " isn't a LinguaCraft progress file");
			}
			root = parsed.getAsJsonObject();
		} catch (RuntimeException e) {
			throw new IOException(file.getFileName() + " can't be read: " + e.getMessage(), e);
		}
		String language = root.has("language") && root.get("language").isJsonPrimitive() ? root.get("language").getAsString() : "";
		if (!language.matches("[a-z0-9_.-]+")) {
			throw new IOException(file.getFileName() + " doesn't say which language it's for");
		}
		Path backup = export(language, "-before-import");
		AtomicFiles.writeString(file(language), Files.readString(file, StandardCharsets.UTF_8));
		return new Imported(language, load(language).entries.size(), backup);
	}

	/**
	 * Deletes a language's progress, after exporting it as a backup.
	 *
	 * @return the backup, or null if there was nothing to reset
	 */
	public Path reset(String code) throws IOException {
		Path backup = export(code, "-before-reset");
		Files.deleteIfExists(file(code));
		return backup;
	}

	/** Fills in fields that are missing or impossible, from what we do know. */
	private static void repair(String key, Progress.Entry entry) {
		if (entry.category == null) {
			entry.category = Category.fromKey(key);
		}
		if (entry.firstSeen == null || entry.firstSeen.isBlank()) {
			entry.firstSeen = Progress.now();
		}
		if (entry.lastSeen == null || entry.lastSeen.isBlank()) {
			entry.lastSeen = entry.firstSeen;
		}
		if (entry.timesSeen < 1) {
			entry.timesSeen = 1;
		}
		if (entry.unlocked && (entry.unlockedAt == null || entry.unlockedAt.isBlank())) {
			entry.unlockedAt = entry.lastSeen;
		}
		entry.correct = Math.max(0, entry.correct);
		entry.wrong = Math.max(0, entry.wrong);
		entry.hintsUsed = Math.max(0, entry.hintsUsed);
		entry.gaveUp = Math.max(0, entry.gaveUp);
		entry.box = Math.max(0, Math.min(Progress.MAX_BOX, entry.box));
		entry.setNote(entry.note);
	}

	/** A temp file next to the real one means a save was interrupted. The real file is intact, so drop it. */
	private static void deleteLeftoverTempFile(Path file) {
		Path temp = AtomicFiles.tempFileFor(file);
		try {
			if (Files.deleteIfExists(temp)) {
				LOGGER.info("Removed {} left over from an interrupted save; {} is intact.", temp.getFileName(), file.getFileName());
			}
		} catch (IOException e) {
			LOGGER.debug("Could not remove {}", temp, e);
		}
	}

	private static void keepBackup(Path file, boolean move) {
		try {
			Path backup = AtomicFiles.backUp(file, move);
			LOGGER.warn("Kept a copy of the original as {}", backup);
		} catch (IOException e) {
			LOGGER.warn("Could not back up {}", file, e);
		}
	}
}
