package com.linguacraft.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * "Killing the game process mid-play never leaves a broken file": a separate Java process saves a
 * large file non-stop and is force-killed (like Task Manager's End task) at random moments.
 * After every kill the file must be complete and valid.
 */
class AtomicFilesKillTest {
	private static final int KILLS = 15;

	@TempDir
	Path dir;

	@Test
	void fileIsAlwaysCompleteAfterAHardKill() throws Exception {
		Path target = dir.resolve("progress.json");
		String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
		Random random = new Random(42);
		long lastRound = -1;
		int tempLeftBehind = 0;

		for (int kill = 0; kill < KILLS; kill++) {
			Process child = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
					AtomicWriteLoop.class.getName(), target.toString())
					.redirectErrorStream(true)
					.redirectOutput(ProcessBuilder.Redirect.DISCARD)
					.start();
			Thread.sleep(300 + random.nextInt(700));
			child.destroyForcibly();
			assertTrue(child.waitFor(10, TimeUnit.SECONDS), "child process ended");

			if (Files.exists(AtomicFiles.tempFileFor(target))) {
				tempLeftBehind++;
			}
			if (!Files.exists(target)) {
				continue; // killed before the very first save finished
			}

			String text = Files.readString(target, StandardCharsets.UTF_8);
			JsonObject json = JsonParser.parseString(text).getAsJsonObject(); // throws if torn
			String payload = json.get("payload").getAsString();
			assertEquals(json.get("check").getAsInt(), payload.hashCode(), "payload matches its checksum after kill " + kill);
			lastRound = json.get("round").getAsLong();
		}

		System.out.printf("%d hard kills: file always valid; last completed save in a run was #%d; "
				+ "a half-written temp file was left behind %d times (ignored on load)%n", KILLS, lastRound, tempLeftBehind);
		assertTrue(lastRound >= 0, "the child managed to save at least once");
	}
}
