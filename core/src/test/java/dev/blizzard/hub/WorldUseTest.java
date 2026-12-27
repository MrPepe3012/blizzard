package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorldUseTest {
    @TempDir
    private Path temp;
    private Worlds worlds;
    private World world;

    @BeforeEach
    void setUp() throws IOException {
        worlds = new Worlds(new HubFolder(temp));
        TestWorlds.create(temp.resolve("worlds").resolve(UUID.randomUUID().toString()).resolve("Mundo"));
        world = worlds.list().get(0);
    }

    @Test
    void onlyOneProgramUsesIt() throws Exception {
        assertEquals(Optional.empty(), worlds.usedBy(world));
        try (WorldProcess other = new WorldProcess(temp, "PvP ñ")) {
            assertEquals("ok", other.ask("use " + world.id()));
            assertEquals(Optional.of("PvP ñ"), worlds.usedBy(world));
            assertEquals("PvP ñ", assertThrows(InUse.class, () -> worlds.use(world, "Otra")).owner());
            assertEquals("ok", other.ask("release"));
            assertEquals(Optional.empty(), worlds.usedBy(world));

            try (WorldUse use = worlds.use(world, "Aquí")) {
                assertEquals(world, use.world());
                assertEquals("in use by Aquí", other.ask("use " + world.id()));
            }
            assertEquals("ok", other.ask("use " + world.id()));
            other.kill();
        }
        worlds.use(world, "Aquí").close();
        assertEquals(Optional.empty(), worlds.usedBy(world));
    }

    @Test
    void askingNeverStopsAnotherFromUsingIt() throws Exception {
        try (WorldProcess other = new WorldProcess(temp, "Otra")) {
            other.tell("repeat " + world.id());
            for (int i = 0; i < 1000; i++) {
                worlds.usedBy(world);
            }
            assertEquals("ok", other.answer());
        }
    }

    @Test
    void severalMayAskAtOnce() throws Exception {
        try (WorldProcess other = new WorldProcess(temp, "Otra")) {
            assertEquals("ok", other.ask("use " + world.id()));
            assertEquals("ok", other.ask("release"));
        }
        Thread[] threads = new Thread[4];
        boolean[] wrong = new boolean[1];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = new Thread(() -> {
                try {
                    for (int j = 0; j < 300; j++) {
                        wrong[0] |= worlds.usedBy(world).isPresent();
                    }
                } catch (IOException | RuntimeException e) {
                    wrong[0] = true;
                }
            });
            threads[i].start();
        }
        for (Thread thread : threads) {
            thread.join();
        }
        assertFalse(wrong[0]);
    }

    @Test
    void theSameProgramCannotUseItTwice() throws Exception {
        try (WorldUse use = worlds.use(world, "Aquí")) {
            assertEquals("Aquí", assertThrows(InUse.class, () -> new Worlds(new HubFolder(temp)).use(world, "Otra"))
                    .owner());
            assertEquals(Optional.of("Aquí"), worlds.usedBy(world));
            // Asking has not released it for the others.
            try (WorldProcess other = new WorldProcess(temp, "Otra")) {
                assertEquals("in use by Aquí", other.ask("use " + world.id()));
            }
            use.close();
        }
        assertTrue(worlds.usedBy(world).isEmpty());
    }

    @Test
    void oneThatIsGoneCannotBeUsed() throws IOException {
        Files.move(world.folder().getParent(), temp.resolve("fuera"));
        assertThrows(NoSuchFileException.class, () -> worlds.use(world, "Aquí"));
        assertEquals(Optional.empty(), worlds.usedBy(world));
    }
}
