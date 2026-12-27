package dev.blizzard.hub;

import java.nio.file.Path;
import java.time.Instant;

/** A resource pack that every folder shares. The name ends in ".zip", and the time is that of its last change. */
public record Pack(String name, Path file, long size, Instant time) {
}
