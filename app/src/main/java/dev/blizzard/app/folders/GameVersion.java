package dev.blizzard.app.folders;

/** A version of Minecraft that uses a folder. What is unknown, or the loader if it has none, is empty. */
public record GameVersion(String minecraft, String loader, String loaderVersion) {
    static final String FABRIC = "Fabric";
    static final String QUILT = "Quilt";
}
