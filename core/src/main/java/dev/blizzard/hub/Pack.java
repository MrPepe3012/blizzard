package dev.blizzard.hub;

import java.nio.file.Path;

/** A resource pack that every folder shares. The name ends in ".zip". */
public record Pack(String name, Path file, long size) {
}
