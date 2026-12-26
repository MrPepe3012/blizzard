package dev.blizzard.app.prism;

import java.nio.file.Path;

/** An instance of Prism Launcher. The version and the loader are empty if it has none or they are unknown. */
public record PrismInstance(Path root, Path gameDir, String name, String minecraft, String loader) {
}
