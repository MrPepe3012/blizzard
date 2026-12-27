package dev.blizzard.hub;

import java.nio.file.Path;
import java.time.Instant;

/** A screenshot in the shared folder, and the instance where it was taken. */
public record Screenshot(Path file, String instanceId, String instanceName, Instant time) {
}
