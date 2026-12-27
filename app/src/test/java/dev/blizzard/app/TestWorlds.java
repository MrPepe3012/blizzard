package dev.blizzard.app;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;

/** Worlds with what Blizzard needs to know them. */
public final class TestWorlds {
    private TestWorlds() {
    }

    /** One in the saves of a folder. {@code lastPlayed} is in milliseconds. */
    public static Path create(Path gameDir, String name, long lastPlayed, int size) throws IOException {
        Path world = Files.createDirectories(gameDir.resolve("saves").resolve(name).resolve("region")).getParent();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(
                Files.newOutputStream(world.resolve("level.dat"))))) {
            out.writeByte(10);
            out.writeUTF("");
            out.writeByte(10);
            out.writeUTF("Data");
            out.writeByte(8);
            out.writeUTF("LevelName");
            out.writeUTF(name);
            out.writeByte(4);
            out.writeUTF("LastPlayed");
            out.writeLong(lastPlayed);
            out.writeByte(3);
            out.writeUTF("DataVersion");
            out.writeInt(5023);
            out.writeByte(10);
            out.writeUTF("Version");
            out.writeByte(8);
            out.writeUTF("Name");
            out.writeUTF("26.3");
            out.writeByte(0);
            out.writeByte(0);
            out.writeByte(0);
        }
        Files.write(world.resolve("region/r.0.0.mca"), new byte[size]);
        return world;
    }
}
