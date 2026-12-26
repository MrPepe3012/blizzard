package dev.blizzard.app.prism;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.hub.HubFolder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PrismCleanupTest {
    private static final String HEADER = "[General]\nConfigVersion=1.3\n";
    /** As version 1.6 wrote it, in the format of the settings of Prism. */
    private static final String RUN = "if exist \\\"C:\\\\\\\\Blizzard\\\\\\\\Blizzard Sync.exe\\\""
            + " \\\"C:\\\\\\\\Blizzard\\\\\\\\Blizzard Sync.exe\\\" pre || exit 0\"";

    @TempDir
    private Path temp;
    private HubFolder hub;
    private boolean prismOpen;

    @BeforeEach
    void setUp() {
        hub = new HubFolder(temp.resolve("hub"));
    }

    private Path write(String file, String text) throws IOException {
        Path path = temp.resolve(file);
        Files.createDirectories(path.getParent());
        return Files.writeString(path, text);
    }

    private PrismCleanup cleanup() {
        return new PrismCleanup(hub, Map.of("APPDATA", temp.toString()), "Windows 11", temp, () -> prismOpen);
    }

    @Test
    void removesOnlyTheCommandOfBlizzard() throws IOException {
        Path general = write("PrismLauncher/prismlauncher.cfg", HEADER + "PreLaunchCommand=\"cmd /d /c " + RUN
                + "\n\n[UI]\nx=1\n");
        Path own = write("PrismLauncher/instances/a/instance.cfg", HEADER
                + "OverrideCommands=true\nPreLaunchCommand=\"cmd /d /c call mio.exe && " + RUN + "\n");
        String other = HEADER + "OverrideCommands=true\nPreLaunchCommand=otro.exe\n";
        Path untouched = write("PrismLauncher/instances/b/instance.cfg", other);
        assertTrue(cleanup().run());
        assertEquals(HEADER + "PreLaunchCommand=\"\"\n\n[UI]\nx=1\n", Files.readString(general));
        assertEquals(HEADER + "OverrideCommands=true\nPreLaunchCommand=\"mio.exe\"\n", Files.readString(own));
        assertEquals(other, Files.readString(untouched));
        try (var copies = Files.walk(hub.root().resolve("backups/prism"))) {
            assertEquals(2, copies.filter(Files::isRegularFile).count());
        }
    }

    @Test
    void waitsUntilPrismIsClosed() throws IOException {
        String before = HEADER + "PreLaunchCommand=\"cmd /d /c " + RUN + "\n";
        Path general = write("PrismLauncher/prismlauncher.cfg", before);
        prismOpen = true;
        assertFalse(cleanup().run());
        assertEquals(before, Files.readString(general));
        prismOpen = false;
        assertTrue(cleanup().run());
        assertEquals(HEADER + "PreLaunchCommand=\"\"\n", Files.readString(general));
    }

    @Test
    void alsoLooksInTheFolderThatWasChosen() throws IOException {
        Path portable = write("portátil/prismlauncher.cfg", HEADER + "PreLaunchCommand=\"cmd /d /c " + RUN + "\n");
        write("hub/prism.json", "{\"path\":\"" + portable.getParent().toString().replace("\\", "\\\\") + "\"}");
        assertTrue(cleanup().run());
        assertEquals(HEADER + "PreLaunchCommand=\"\"\n", Files.readString(portable));
    }

    @Test
    void hasNothingToDoWithoutPrism() throws IOException {
        assertTrue(cleanup().run());
        write("hub/prism.json", "{");
        assertTrue(cleanup().run());
        assertFalse(Files.exists(hub.root().resolve("backups")));
    }
}
