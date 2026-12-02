package com.linguacraft.util;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Writes files so that a crash mid-write can never leave a half-written file behind:
 * the text goes to a temp file first, is flushed to disk, and then replaces the target in one rename.
 */
public final class AtomicFiles {
	private AtomicFiles() {
	}

	public static void writeString(Path target, String content) throws IOException {
		Path parent = target.toAbsolutePath().getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}

		Path temp = tempFileFor(target);
		try (FileChannel channel = FileChannel.open(temp,
				StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
			ByteBuffer buffer = ByteBuffer.wrap(content.getBytes(StandardCharsets.UTF_8));
			while (buffer.hasRemaining()) {
				channel.write(buffer);
			}
			channel.force(true);
		}

		try {
			Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** The temp file {@link #writeString} uses. One left behind means a write was interrupted; the target is intact. */
	public static Path tempFileFor(Path target) {
		return target.resolveSibling(target.getFileName() + ".tmp");
	}

	/**
	 * Keeps a copy of a file that couldn't be read, as {@code <name>.broken-<date>-<time>}.
	 *
	 * @param move true to move the file away, false to copy it and leave the original in place
	 * @return the backup's path
	 */
	public static Path backUp(Path file, boolean move) throws IOException {
		String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
		Path backup = file.resolveSibling(file.getFileName() + ".broken-" + stamp);
		if (move) {
			Files.move(file, backup, StandardCopyOption.REPLACE_EXISTING);
		} else {
			Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
		}
		return backup;
	}
}
