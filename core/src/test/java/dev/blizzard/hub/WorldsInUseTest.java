package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Windows does not let anybody move a folder while another program has one of its files open. */
@EnabledOnOs(OS.WINDOWS)
class WorldsInUseTest {
    private static final String REGION = "region/r.0.0.mca";

    @TempDir
    private Path temp;
    private Path root;
    private Worlds worlds;
    private WorldProcess other;

    @BeforeEach
    void setUp() throws IOException {
        root = temp.resolve("hub");
        worlds = new Worlds(new HubFolder(root));
        other = new WorldProcess(root, "Otra");
    }

    @AfterEach
    void tearDown() {
        other.close();
    }

    private Path save(String name) throws IOException {
        return TestWorlds.create(temp.resolve("PvP/saves").resolve(name));
    }

    private static List<String> content(Path world) throws IOException {
        List<String> content = new ArrayList<>(TestWorlds.content(world));
        content.removeIf(line -> line.startsWith("session.lock"));
        return content;
    }

    @Test
    void nothingChangesWhileAFileIsOpen() throws IOException {
        Path saved = save("Mundo");
        List<String> before = content(saved);
        assertEquals("ok", other.ask("open " + saved.resolve(REGION)));
        assertThrows(FileSystemException.class, () -> worlds.share(saved, Progress.NONE));
        assertEquals(before, content(saved));
        assertEquals(List.of(), worlds.list());
        assertEquals("ok", other.ask("close"));

        World world = worlds.share(saved, Progress.NONE);
        Files.writeString(world.folder().resolve("nuevo.txt"), "x");
        List<String> after = content(world.folder());
        Backup backup = worlds.backups(world).get(0);
        assertEquals("ok", other.ask("open " + world.folder().resolve(REGION)));
        assertThrows(FileSystemException.class, () -> worlds.giveBack(world, temp.resolve("PvP"), Progress.NONE));
        assertThrows(FileSystemException.class, () -> worlds.restore(world, backup, Progress.NONE));
        assertThrows(FileSystemException.class, () -> worlds.delete(world));
        assertEquals(List.of(world), worlds.list());
        assertEquals(after, content(world.folder()));
        assertEquals(List.of(backup), worlds.backups(world));
        assertEquals(List.of(), worlds.deleted());
        assertFalse(Files.exists(saved));
        assertEquals("ok", other.ask("close"));

        Worlds.Deleted deleted = worlds.delete(world);
        World again = worlds.restore(deleted);
        World restored = worlds.restore(again, backup, Progress.NONE);
        assertEquals(before, content(restored.folder()));
        assertEquals(before, content(worlds.giveBack(restored, temp.resolve("PvP"), Progress.NONE)));
    }

    /** An antivirus looks at each new file for a moment. */
    @Test
    void waitsForWhoLooksAtAFile() throws Exception {
        Path saved = save("Mundo");
        World world = null;
        for (int step = 0; step < 4; step++) {
            Path folder = world == null ? saved : world.folder();
            assertEquals("ok", other.ask("open " + folder.resolve(REGION)));
            CompletableFuture<Void> closing = CompletableFuture.runAsync(() -> {
                try {
                    Thread.sleep(500);
                    other.tell("close");
                } catch (IOException | InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            });
            world = switch (step) {
                case 0 -> worlds.share(saved, Progress.NONE);
                case 1 -> worlds.restore(worlds.delete(world));
                case 2 -> worlds.restore(world, worlds.backups(world).get(0), Progress.NONE);
                default -> {
                    worlds.giveBack(world, temp.resolve("PvP"), Progress.NONE);
                    yield null;
                }
            };
            closing.get();
            assertEquals("ok", other.answer());
        }
        assertTrue(Worlds.isWorld(saved));
    }

    @Test
    void longPathsWithAccents() throws IOException {
        Path far = temp.resolve("José Ángel");
        for (int i = 0; i < 4; i++) {
            far = far.resolve("una carpeta con un nombre más bien largo, la número " + i);
        }
        assertTrue(far.toString().length() > 260);
        Worlds here = new Worlds(new HubFolder(far.resolve("hub")));
        Path saved = TestWorlds.create(far.resolve("PvP/saves/Año ñandú"));
        Files.writeString(Files.createDirectories(saved.resolve("datapacks/" + "largo".repeat(20)))
                .resolve("añadido.json"), "{}");
        List<String> before = content(saved);
        World world = here.share(saved, Progress.NONE);
        assertEquals(before, content(world.folder()));
        world = here.restore(world, here.backups(world).get(0), Progress.NONE);
        assertEquals(before, content(world.folder()));
        world = here.restore(here.delete(world));
        assertEquals(before, content(here.giveBack(world, far.resolve("Otra"), Progress.NONE)));
    }
}
