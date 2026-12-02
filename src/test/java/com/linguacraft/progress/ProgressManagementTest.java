package com.linguacraft.progress;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProgressManagementTest {
	@TempDir
	Path config;

	private ProgressStore store() {
		return new ProgressStore(config.resolve("progress"));
	}

	private void save(ProgressStore store, String code, String... keys) throws IOException {
		Progress progress = new Progress(code);
		for (String key : keys) {
			progress.see(key, true);
		}
		store.write(code, store.serialize(progress));
	}

	@Test
	void exportCopiesTheFile() throws IOException {
		ProgressStore store = store();
		save(store, "de_de", "block.minecraft.oak_log", "entity.minecraft.pig");
		Path exported = store.export("de_de", "");
		assertNotNull(exported);
		assertTrue(exported.getFileName().toString().startsWith("de_de-"));
		assertEquals(Files.readString(store.file("de_de")), Files.readString(exported));
		assertEquals(1, store.exports().size());
		assertNull(store.export("fr_fr", ""), "nothing to export for a language without progress");
	}

	@Test
	void resetDeletesAfterABackup() throws IOException {
		ProgressStore store = store();
		save(store, "de_de", "block.minecraft.oak_log");
		save(store, "es_es", "entity.minecraft.cow");
		Path backup = store.reset("de_de");
		assertFalse(Files.exists(store.file("de_de")));
		assertTrue(Files.exists(backup));
		assertTrue(store.load("de_de").entries.isEmpty());
		assertEquals(1, store.load("es_es").entries.size(), "other languages are untouched");
	}

	@Test
	void importRestoresAnExport() throws IOException {
		ProgressStore store = store();
		save(store, "de_de", "block.minecraft.oak_log", "entity.minecraft.pig");
		Path backup = store.reset("de_de");
		save(store, "de_de", "item.minecraft.bread"); // played a bit after the reset
		ProgressStore.Imported imported = store.importFrom(backup);
		assertEquals("de_de", imported.language());
		assertEquals(2, imported.words());
		assertNotNull(imported.backup(), "what was there before the import is kept too");
		assertTrue(store.load("de_de").contains("entity.minecraft.pig"));
	}

	@Test
	void importRefusesFilesThatArentProgress() throws IOException {
		ProgressStore store = store();
		save(store, "de_de", "block.minecraft.oak_log");
		Path junk = config.resolve("junk.json");
		Files.writeString(junk, "{ \"hello\": 1 }", StandardCharsets.UTF_8);
		assertThrows(IOException.class, () -> store.importFrom(junk));
		Files.writeString(junk, "not json at all", StandardCharsets.UTF_8);
		assertThrows(IOException.class, () -> store.importFrom(junk));
		Files.writeString(junk, "{ \"language\": \"../evil\", \"entries\": {} }", StandardCharsets.UTF_8);
		assertThrows(IOException.class, () -> store.importFrom(junk), "a bad language code can't write outside the folder");
		assertEquals(1, store.load("de_de").entries.size(), "nothing was changed");
	}
}
