package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class WorldInfoTest {
    @TempDir
    private Path world;
    private Path level;

    @BeforeEach
    void setUp() {
        level = world.resolve("level.dat");
    }

    @Test
    void reads() throws IOException {
        Files.write(level, TestWorlds.REAL);
        WorldInfo info = WorldInfo.read(world);
        assertEquals("New World", info.name());
        assertEquals(5023, info.dataVersion());
        assertEquals("26.3", info.version());
        TestWorlds.write(level, TestWorlds.level("Año §anuevo", 3465, "1.20.1", 1700000000000L));
        assertEquals(new WorldInfo("Año §anuevo", 1700000000000L, 3465, "1.20.1"), WorldInfo.read(world));
    }

    @Test
    void readsOneFromBeforeVersionsWereSaved() throws IOException {
        TestWorlds.write(level, Map.of("Data", Map.of("LevelName", "", "LastPlayed", 5L)));
        assertEquals(new WorldInfo(world.getFileName().toString(), 5, 0, ""), WorldInfo.read(world));
    }

    @Test
    void takesTheOldFileIfItIsDamaged() throws IOException {
        byte[] garbage = {1, 2, 3, 4};
        for (byte[] content : new byte[][] {{}, garbage, Arrays.copyOf(TestWorlds.REAL, 200),
                Nbt.write(TestWorlds.level("Sin comprimir", 1, "1", 1))}) {
            Files.deleteIfExists(world.resolve("level.dat_old"));
            Files.write(level, content);
            assertThrows(IOException.class, () -> WorldInfo.read(world), content.length + " bytes");
            TestWorlds.write(world.resolve("level.dat_old"), TestWorlds.level("Viejo", 5023, "26.3", 1));
            assertEquals("Viejo", WorldInfo.read(world).name());
        }
        Files.delete(level);
        assertEquals("Viejo", WorldInfo.read(world).name());
        TestWorlds.write(level, Map.of("Data", "otra cosa"));
        assertEquals("Viejo", WorldInfo.read(world).name());
        TestWorlds.write(level, Map.of("LevelName", "sin datos"));
        assertEquals("Viejo", WorldInfo.read(world).name());
    }

    /** The app has little memory. */
    @Test
    void doesNotKeepWhatItDoesNotNeed() throws IOException {
        // 40 million numbers, which as objects would take more than 1 GB.
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(level))) {
            byte[] start = Nbt.write(Map.of("Data", Map.of()));
            out.write(start, 0, start.length - 2);
            out.write(new byte[] {9, 0, 1, 'x', 1, 0x02, 0x62, 0x5a, 0});
            byte[] zeros = new byte[1_000_000];
            for (int i = 0; i < 40; i++) {
                out.write(zeros);
            }
            out.write(new byte[] {8, 0, 9});
            out.write("LevelName".getBytes());
            out.write(new byte[] {0, 1, 'A', 0, 0});
        }
        long before = used();
        assertEquals("A", WorldInfo.read(world).name());
        assertEquals(0, Math.max(0, used() - before) / 100_000_000);
    }

    private static long used() {
        System.gc();
        return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
    }

    @Test
    void givesUpOnOneThatNeverEnds() throws IOException {
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(level))) {
            byte[] zeros = new byte[1_000_000];
            byte[] start = Nbt.write(Map.of("Data", Map.of()));
            out.write(start, 0, start.length - 2);
            out.write(new byte[] {7, 0, 1, 'x', 0x7f, (byte) 0xff, (byte) 0xff, (byte) 0xff});
            for (int i = 0; i < 100; i++) {
                out.write(zeros);
            }
        }
        assertThrows(IOException.class, () -> WorldInfo.read(world));
    }

    /** On Windows, nobody could move or delete the world until this program ended. */
    @Test
    @EnabledOnOs(OS.LINUX)
    void doesNotLeaveADamagedFileOpen() throws IOException {
        Path file = Files.write(level, new byte[] {1});
        assertThrows(IOException.class, () -> WorldInfo.read(world));
        try (Stream<Path> open = Files.list(Path.of("/proc/self/fd"))) {
            assertTrue(open.noneMatch(each -> {
                try {
                    return Files.readSymbolicLink(each).equals(file.toRealPath());
                } catch (IOException e) {
                    return false;
                }
            }));
        }
    }
}
