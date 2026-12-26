package dev.blizzard.app.folders;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

/** Mods that only have a description. */
public final class TestMods {
    private TestMods() {
    }

    /** With the same names, versions and requirements as the real ones. */
    public static ModInstaller installer(Path bundle) throws IOException {
        jar(bundle.resolve("Blizzard-1.7.0+26.3.jar.mod"), "blizzard", "1.7.0+26.3", "~26.3", ">=0.18.4");
        jar(bundle.resolve("fabric-api-0.161.0+26.3.jar.mod"), "fabric-api", "0.161.0+26.3", "~26.3-", ">=0.19.3");
        return new ModInstaller(bundle);
    }

    public static void jar(Path file, String id, String version, String minecraft, String loader) throws IOException {
        Files.createDirectories(file.getParent());
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(file))) {
            jar.putNextEntry(new JarEntry("fabric.mod.json"));
            jar.write(("{\"schemaVersion\":1,\"id\":\"" + id + "\",\"version\":\"" + version
                    + "\",\"depends\":{\"minecraft\":\"" + minecraft + "\",\"fabricloader\":\"" + loader + "\"}}")
                    .getBytes(StandardCharsets.UTF_8));
        }
    }
}
