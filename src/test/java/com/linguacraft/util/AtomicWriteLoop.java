package com.linguacraft.util;

import java.nio.file.Path;
import java.util.Random;

/**
 * Child process for {@link AtomicFilesKillTest}: saves a large JSON file over and over, as fast as it can,
 * until it gets killed. Each file holds a payload and a checksum of it, so a torn write is detectable.
 */
public final class AtomicWriteLoop {
	public static void main(String[] args) throws Exception {
		Path target = Path.of(args[0]);
		Random random = new Random();
		for (long round = 0; ; round++) {
			int length = 50_000 + random.nextInt(450_000);
			StringBuilder payload = new StringBuilder(length);
			for (int i = 0; i < length; i++) {
				payload.append((char) ('a' + random.nextInt(26)));
			}
			String json = "{\"round\": " + round + ", \"check\": " + payload.toString().hashCode()
					+ ", \"payload\": \"" + payload + "\"}";
			AtomicFiles.writeString(target, json);
		}
	}
}
