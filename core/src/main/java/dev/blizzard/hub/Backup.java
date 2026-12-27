package dev.blizzard.hub;

import java.nio.file.Path;
import java.time.Instant;

/** A copy of a shared world, in a file like those that the game makes. */
public record Backup(Path file, Instant time, long size) {
}
