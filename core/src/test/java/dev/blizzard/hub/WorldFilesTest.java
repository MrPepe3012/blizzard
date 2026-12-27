package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorldFilesTest {
    @TempDir
    private Path temp;
    private final WorldFiles files = new WorldFiles();
    private Path world;

    @BeforeEach
    void setUp() throws IOException {
        world = TestWorlds.create(temp.resolve("Mundo ñ"));
        Files.createDirectories(world.resolve("data/vacía"));
        Files.write(world.resolve("region/r.1.0.mca"), new byte[3_000_000]);
        Files.setLastModifiedTime(world.resolve("level.dat"), FileTime.fromMillis(1_600_000_000_000L));
    }

    @Test
    void copiesEverythingButTheLockOfTheGame() throws IOException {
        List<Long> progress = new ArrayList<>();
        files.copy(world, temp.resolve("copia/x"), (done, total) -> {
            assertEquals(files.size(world), total);
            progress.add(done);
        });
        List<String> expected = new ArrayList<>(TestWorlds.content(world));
        expected.removeIf(line -> line.startsWith("session.lock"));
        assertEquals(expected, TestWorlds.content(temp.resolve("copia/x")));
        assertEquals(1_600_000_000_000L, Files.getLastModifiedTime(temp.resolve("copia/x/level.dat")).toMillis());
        assertEquals(files.size(world), progress.get(progress.size() - 1));
        assertEquals(progress.stream().sorted().toList(), progress);
    }

    @Test
    void noticesThatTheWorldHasChanged() {
        for (String change : List.of("level.dat", "region/nuevo.mca", "region/r.0.0.mca")) {
            assertThrows(IOException.class, () -> files.copy(world, temp.resolve("copia " + change.length()),
                    (done, total) -> {
                        if (done == total) {
                            Files.writeString(world.resolve(change), "otra cosa " + System.nanoTime());
                        }
                    }), change);
        }
    }

    @Test
    void refusesLinks() throws IOException {
        Path outside = Files.createDirectories(temp.resolve("fuera"));
        Files.writeString(outside.resolve("a.txt"), "a");
        Files.createSymbolicLink(temp.resolve("enlace"), world);
        assertThrows(HasLinks.class, () -> files.size(temp.resolve("enlace")));
        Files.createSymbolicLink(world.resolve("data/fuera"), outside);
        assertThrows(HasLinks.class, () -> files.size(world));
        assertThrows(HasLinks.class, () -> files.copy(world, temp.resolve("copia"), Progress.NONE));
    }

    @Test
    void deletesWithoutFollowingLinks() throws IOException {
        Path outside = Files.createDirectories(temp.resolve("fuera"));
        Files.writeString(outside.resolve("a.txt"), "a");
        Files.createSymbolicLink(world.resolve("data/fuera"), outside);
        assertTrue(files.measure(world) > 3_000_000);
        files.delete(world);
        assertFalse(Files.exists(world));
        assertTrue(Files.exists(outside.resolve("a.txt")));
        files.delete(world);
    }

    @Test
    void saysHowMuchSpaceIsMissing() throws IOException {
        long size = files.size(world);
        WorldFiles full = new WorldFiles() {
            @Override
            long free(Path folder) {
                assertTrue(Files.isDirectory(folder));
                return size - 10;
            }
        };
        assertEquals(10, assertThrows(NoSpace.class, () -> full.needSpace(temp.resolve("aún/no/existe"), size))
                .needed());
        full.needSpace(temp, size - 10);
    }
}
