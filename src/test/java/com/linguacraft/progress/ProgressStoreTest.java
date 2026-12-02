package com.linguacraft.progress;

import com.linguacraft.util.AtomicFiles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProgressStoreTest {
	@TempDir
	Path dir;

	@Test
	void missingFileStartsEmpty() {
		Progress progress = new ProgressStore(dir).load("de_de");
		assertEquals("de_de", progress.language);
		assertTrue(progress.entries.isEmpty());
	}

	@Test
	void savesAndLoadsEntries() throws IOException {
		ProgressStore store = new ProgressStore(dir);
		Progress progress = new Progress("de_de");
		assertTrue(progress.see("block.minecraft.oak_log", true), "first sighting is new");
		assertFalse(progress.see("block.minecraft.oak_log", true), "second sighting is not new");
		progress.see("entity.minecraft.pig", true);
		progress.see("item.minecraft.bread", false);
		store.write("de_de", store.serialize(progress));

		Progress loaded = store.load("de_de");
		assertEquals(3, loaded.entries.size());
		Progress.Entry log = loaded.entries.get("block.minecraft.oak_log");
		assertEquals(Category.BLOCK, log.category);
		assertEquals(2, log.timesSeen);
		assertTrue(log.firstSeen.matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\dZ"), "ISO time: " + log.firstSeen);
		assertEquals(Category.MOB, loaded.entries.get("entity.minecraft.pig").category);
		assertEquals(Category.ITEM, loaded.entries.get("item.minecraft.bread").category);
	}

	@Test
	void fileFormatMatchesTheSpec() throws IOException {
		ProgressStore store = new ProgressStore(dir);
		Progress progress = new Progress("de_de");
		progress.see("block.minecraft.oak_log", true);
		String json = store.serialize(progress);
		assertTrue(json.contains("\"version\": 1"), json);
		assertTrue(json.contains("\"language\": \"de_de\""), json);
		assertTrue(json.contains("\"category\": \"block\""), json);
		assertTrue(json.contains("\"timesSeen\": 1"), json);
	}

	@Test
	void languagesHaveSeparateFiles() throws IOException {
		ProgressStore store = new ProgressStore(dir);
		Progress german = new Progress("de_de");
		german.see("block.minecraft.oak_log", true);
		store.write("de_de", store.serialize(german));
		Progress spanish = new Progress("es_es");
		spanish.see("entity.minecraft.pig", true);
		store.write("es_es", store.serialize(spanish));

		assertEquals(List.of("block.minecraft.oak_log"), List.copyOf(store.load("de_de").entries.keySet()));
		assertEquals(List.of("entity.minecraft.pig"), List.copyOf(store.load("es_es").entries.keySet()));
	}

	@Test
	void unreadableFileIsBackedUpAndStartsFresh() throws IOException {
		ProgressStore store = new ProgressStore(dir);
		Files.writeString(store.file("de_de"), "{ this is not json ]]", StandardCharsets.UTF_8);

		Progress progress = store.load("de_de");
		assertTrue(progress.entries.isEmpty());
		assertFalse(Files.exists(store.file("de_de")), "broken file was moved aside");
		assertEquals(1, backups(), "one backup kept");
	}

	@Test
	void damagedEntryIsSkippedAndTheRestKept() throws IOException {
		ProgressStore store = new ProgressStore(dir);
		Files.writeString(store.file("de_de"), """
				{
				  "version": 1,
				  "language": "de_de",
				  "entries": {
				    "block.minecraft.oak_log": { "category": "block", "firstSeen": "2026-12-01T18:22:05Z", "timesSeen": 37 },
				    "entity.minecraft.pig": { "category": "mob", "timesSeen": "lots" },
				    "item.minecraft.bread": { "category": "sideways", "timesSeen": 0 },
				    "item.minecraft.apple": {}
				  },
				  "somethingFromTheFuture": true
				}
				""", StandardCharsets.UTF_8);

		Progress progress = store.load("de_de");
		assertEquals(37, progress.entries.get("block.minecraft.oak_log").timesSeen);
		assertEquals("2026-12-01T18:22:05Z", progress.entries.get("block.minecraft.oak_log").lastSeen, "lastSeen filled from firstSeen");
		assertFalse(progress.entries.containsKey("entity.minecraft.pig"), "entry with a broken number skipped");
		assertEquals(Category.ITEM, progress.entries.get("item.minecraft.bread").category, "unknown category repaired from the key");
		assertEquals(1, progress.entries.get("item.minecraft.bread").timesSeen, "impossible count repaired");
		assertTrue(progress.entries.containsKey("item.minecraft.apple"), "empty entry repaired");
		assertTrue(Files.exists(store.file("de_de")), "original left in place");
		assertEquals(1, backups(), "copy kept because an entry was skipped");
	}

	@Test
	void leftoverTempFileFromAnInterruptedSaveIsIgnored() throws IOException {
		ProgressStore store = new ProgressStore(dir);
		Progress progress = new Progress("de_de");
		progress.see("block.minecraft.oak_log", true);
		store.write("de_de", store.serialize(progress));
		Path temp = AtomicFiles.tempFileFor(store.file("de_de"));
		Files.writeString(temp, "{ \"version\": 1, \"entr", StandardCharsets.UTF_8); // half-written

		assertEquals(1, store.load("de_de").entries.size());
		assertFalse(Files.exists(temp), "leftover temp file removed");
	}

	private long backups() throws IOException {
		try (Stream<Path> files = Files.list(dir)) {
			return files.filter(path -> path.getFileName().toString().contains(".broken-")).count();
		}
	}
}
