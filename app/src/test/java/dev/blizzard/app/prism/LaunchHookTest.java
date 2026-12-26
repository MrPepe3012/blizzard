package dev.blizzard.app.prism;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.hub.HubFolder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LaunchHookTest {
    private static final String PROGRAM = "C:\\Blizzard\\Blizzard Sync.exe";
    private static final String HEADER = "[General]\nConfigVersion=1.3\n";

    @TempDir
    private Path temp;
    private boolean prismOpen;
    private Path config;
    private LaunchHook hook;

    @BeforeEach
    void setUp() throws IOException {
        config = temp.resolve("prism/prismlauncher.cfg");
        write(config, HEADER + "Language=es\nPreLaunchCommand=\n\n[UI]\nx=1\n");
        hook = new LaunchHook(new PrismFolder(config.getParent()), new HubFolder(temp.resolve("hub")), PROGRAM,
                () -> prismOpen);
    }

    private static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private Path instance(String id, String settings) throws IOException {
        Path file = temp.resolve("prism/instances/" + id + "/instance.cfg");
        write(file, HEADER + "name=" + id + "\n" + settings);
        return file;
    }

    private static String command(Path file) throws IOException {
        return new IniFile(Files.readAllBytes(file)).get("PreLaunchCommand").orElse(null);
    }

    private static String added(String original) {
        return HookCommand.add(original, PROGRAM).orElseThrow();
    }

    @Test
    void installsAndUninstalls() throws IOException {
        Path own = instance("propio", "OverrideCommands=true\nPreLaunchCommand=mio.exe\n");
        Path empty = instance("vacio", "OverrideCommands=true\nPreLaunchCommand=\n");
        Path plain = instance("normal", "OverrideCommands=false\nPreLaunchCommand=no\n");
        Path inherits = instance("hereda", "OverrideCommands=true\nWrapperCommand=x\n");
        String plainBefore = Files.readString(plain);
        String inheritsBefore = Files.readString(inherits);
        assertFalse(hook.isInstalled());

        hook.install();
        assertTrue(hook.isInstalled());
        assertEquals(added(""), command(config));
        assertEquals(added("mio.exe"), command(own));
        assertEquals(added(""), command(empty));
        assertEquals(plainBefore, Files.readString(plain));
        assertEquals(inheritsBefore, Files.readString(inherits));
        assertTrue(Files.readString(config).startsWith(HEADER + "Language=es\n"));
        assertTrue(Files.readString(config).endsWith("\n\n[UI]\nx=1\n"));

        hook.uninstall();
        assertFalse(hook.isInstalled());
        assertEquals("", command(config));
        assertEquals("mio.exe", command(own));
        assertEquals("", command(empty));
    }

    @Test
    void keepsACopyOfWhatItChanges() throws IOException {
        Path own = instance("propio", "OverrideCommands=true\nPreLaunchCommand=mio.exe\n");
        String before = Files.readString(own);
        instance("normal", "");
        hook.install();
        try (var files = Files.walk(temp.resolve("hub/backups/prism"))) {
            List<Path> copies = files.filter(Files::isRegularFile).toList();
            assertEquals(2, copies.size());
            assertTrue(copies.stream().anyMatch(copy -> {
                try {
                    return Files.readString(copy).equals(before);
                } catch (IOException e) {
                    return false;
                }
            }));
        }
        hook.install();
        try (var files = Files.walk(temp.resolve("hub/backups/prism"))) {
            assertEquals(2, files.filter(Files::isRegularFile).count());
        }
    }

    @Test
    void changesNothingWhilePrismIsOpen() throws IOException {
        String before = Files.readString(config);
        prismOpen = true;
        assertThrows(IOException.class, hook::install);
        assertEquals(before, Files.readString(config));

        prismOpen = false;
        hook.install();
        String installed = Files.readString(config);
        prismOpen = true;
        assertThrows(IOException.class, hook::uninstall);
        assertEquals(installed, Files.readString(config));
    }

    @Test
    void namesTheInstancesItCannotConnect() throws IOException {
        Path own = instance("propio", "OverrideCommands=true\nPreLaunchCommand=a & b\n");
        instance("normal", "");
        assertTrue(hook.generalConflict().isEmpty());
        assertEquals(List.of("propio"), hook.conflicts().stream().map(PrismInstance::name).toList());
        hook.install();
        assertTrue(hook.isInstalled());
        assertEquals("a & b", command(own));

        write(config, HEADER + "PreLaunchCommand=x | y\n");
        assertEquals(List.of("propio"), hook.conflicts().stream().map(PrismInstance::name).toList());
        assertEquals("x | y", hook.generalConflict().orElseThrow());
        hook.install();
        assertEquals("x | y", command(config));
    }

    @Test
    void noticesThatTheProgramMoved() throws IOException {
        hook.install();
        LaunchHook moved = new LaunchHook(new PrismFolder(config.getParent()), new HubFolder(temp.resolve("hub")),
                "D:\\otra\\Blizzard Sync.exe", () -> false);
        assertFalse(moved.isInstalled());
        moved.install();
        assertTrue(moved.isInstalled());
        moved.uninstall();
        assertEquals("", command(config));
    }

    /** The name that this setting had in old versions of Prism, which still reads it. */
    @Test
    void keepsACommandWithItsOldName() throws IOException {
        write(config, HEADER + "PreLaunchCmd=mio.exe\n");
        hook.install();
        assertEquals(added("mio.exe"), command(config));
        hook.uninstall();
        assertEquals("mio.exe", command(config));
    }
}
