package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorldBackupsTest {
    @TempDir
    private Path temp;
    private Path root;
    private Worlds worlds;
    private World world;
    private List<String> original;

    @BeforeEach
    void setUp() throws IOException {
        root = temp.resolve("hub");
        worlds = new Worlds(new HubFolder(root));
        Path saved = TestWorlds.create(temp.resolve("PvP/saves/Año ñ"));
        Files.createDirectories(saved.resolve("data/vacía"));
        byte[] blocks = new byte[2_000_000];
        new Random(1).nextBytes(blocks);
        Files.write(saved.resolve("region/r.1.0.mca"), blocks);
        original = content(saved);
        world = worlds.share(saved, Progress.NONE);
    }

    private static List<String> content(Path world) throws IOException {
        List<String> content = new ArrayList<>(TestWorlds.content(world));
        content.removeIf(line -> line.startsWith("session.lock"));
        return content;
    }

    private void play(String what) throws IOException {
        Files.writeString(worlds.list().get(0).folder().resolve("region/r.0.0.mca"), what);
    }

    private List<Path> files(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).sorted().toList();
        }
    }

    @Test
    void sharingAWorldMakesOne() throws IOException {
        Backup backup = worlds.backups(world).get(0);
        assertEquals(1, worlds.backups(world).size());
        assertEquals(Files.size(backup.file()), backup.size());
        // The game can also restore it.
        try (ZipFile zip = new ZipFile(backup.file().toFile())) {
            assertTrue(zip.stream().allMatch(entry -> entry.getName().startsWith("Año ñ/")), backup.toString());
            assertTrue(zip.stream().noneMatch(entry -> entry.getName().endsWith("session.lock")));
        }
    }

    @Test
    void restoresTheSameWorld() throws IOException {
        worlds.setHidden(world, "a", true);
        play("otros bloques");
        List<Long> progress = new ArrayList<>();
        World restored = worlds.restore(world, worlds.backups(world).get(0), (done, total) -> {
            assertTrue(done <= total);
            progress.add(done);
        });
        assertTrue(progress.get(progress.size() - 1) >= 2_000_000);
        assertEquals(original, content(restored.folder()));
        assertEquals("Año ñ", restored.folder().getFileName().toString());
        assertEquals(Set.of("a"), restored.hiddenFrom());
        assertEquals(List.of(restored), worlds.list());
        assertEquals(1, worlds.backups(restored).size());

        Worlds.Deleted deleted = worlds.deleted().get(0);
        World previous = worlds.restore(deleted);
        assertEquals("otros bloques", Files.readString(previous.folder().resolve("region/r.0.0.mca")));
        assertEquals(2, worlds.list().size());
    }

    @Test
    void keepsTheLastThree() throws IOException {
        for (int i = 1; i <= 4; i++) {
            play("versión " + i);
            worlds.backUp(world, Progress.NONE);
        }
        List<Backup> backups = worlds.backups(world);
        assertEquals(3, backups.size());
        assertEquals(3, files(root.resolve("backups")).size());
        for (int i = 0; i < 3; i++) {
            try (ZipFile zip = new ZipFile(backups.get(i).file().toFile())) {
                assertEquals("versión " + (4 - i), new String(zip.getInputStream(zip.getEntry("Año ñ/region/r.0.0.mca"))
                        .readAllBytes(), StandardCharsets.UTF_8));
            }
        }
    }

    @Test
    void aFailedOneRemovesNothing() throws IOException {
        worlds.backUp(world, Progress.NONE);
        worlds.backUp(world, Progress.NONE);
        List<Path> before = files(root.resolve("backups"));
        assertEquals(3, before.size());
        Worlds full = new Worlds(new HubFolder(root), new WorldFiles() {
            @Override
            long free(Path folder) {
                return 100;
            }
        });
        assertThrows(NoSpace.class, () -> full.backUp(world, Progress.NONE));
        assertThrows(IOException.class, () -> worlds.backUp(world, (done, total) -> {
            throw new IOException("stopped");
        }));
        assertThrows(IOException.class, () -> worlds.backUp(world, (done, total) -> {
            if (done == total) {
                play("cambia");
            }
        }));
        assertThrows(NoSpace.class, () -> full.restore(world, worlds.backups(world).get(0), Progress.NONE));
        assertEquals(before, files(root.resolve("backups")));
        assertEquals(1, worlds.list().size());
        assertEquals(List.of(), worlds.deleted());
    }

    @Test
    void restoringCanBeInterrupted() throws IOException {
        play("actual");
        boolean done = false;
        for (int cut = 1; !done; cut++) {
            World now = worlds.list().get(0);
            List<String> current = content(now.folder());
            Backup backup = worlds.backups(now).get(0);
            try {
                new Worlds(new HubFolder(root), new CutShort(cut, false)).restore(now, backup, Progress.NONE);
                done = true;
                assertTrue(cut > 5, "every step was tried: " + cut);
            } catch (CutShort.Cut e) {
                // As if the power was cut.
            }
            Set<List<String>> seen = new HashSet<>();
            for (World world : worlds.list()) {
                seen.add(content(world.folder()));
            }
            assertTrue(seen.contains(current) || seen.contains(original), "cut " + cut);
            for (Worlds.Deleted deleted : worlds.deleted()) {
                seen.add(content(worlds.restore(deleted).folder()));
            }
            assertTrue(seen.contains(current), "cut " + cut);
            assertFalse(files(root.resolve("backups")).isEmpty());
            // Only the one that was being restored stays for the next time.
            for (World world : worlds.list()) {
                if (worlds.list().size() > 1 && content(world.folder()).equals(original)) {
                    for (Backup kept : worlds.backups(world)) {
                        Files.move(kept.file(), Files.createDirectories(root.resolve("backups/worlds").resolve(now.id()))
                                .resolve(kept.file().getFileName()));
                    }
                    worlds.delete(world);
                    worlds.emptyTrash(Instant.now().plusSeconds(60));
                }
            }
        }
    }

    @Test
    void refusesFilesThatWouldGoElsewhere() throws IOException {
        Path folder = worlds.backups(world).get(0).file().getParent();
        for (String name : List.of("../fuera.txt", "Mundo/../../fuera.txt", "/fuera.txt", "C:/fuera.txt",
                "Mundo\\..\\fuera.txt", "Mundo/a:b", "suelto.txt")) {
            Path file = folder.resolve("malo.zip");
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
                zip.putNextEntry(new ZipEntry("Mundo/level.dat"));
                zip.write(TestWorlds.REAL);
                zip.putNextEntry(new ZipEntry(name));
                zip.write(1);
            }
            Backup bad = worlds.backups(world).stream().filter(backup -> backup.file().equals(file)).findFirst()
                    .orElseThrow();
            assertThrows(IOException.class, () -> worlds.restore(world, bad, Progress.NONE), name);
        }
        assertEquals(List.of(world.id()), worlds.list().stream().map(World::id).toList());
        assertEquals(original, content(worlds.list().get(0).folder()));
        try (Stream<Path> all = Files.walk(temp)) {
            assertTrue(all.noneMatch(file -> file.endsWith("fuera.txt")));
        }
    }

    @Test
    void aDamagedOneChangesNothing() throws IOException {
        Path file = worlds.backups(world).get(0).file();
        byte[] whole = Files.readAllBytes(file);
        Files.write(file, Arrays.copyOf(whole, whole.length / 2));
        assertThrows(IOException.class, () -> worlds.restore(world, worlds.backups(world).get(0), Progress.NONE));
        // One byte of what is compressed.
        int region = new String(whole, StandardCharsets.ISO_8859_1).indexOf("region/r.1.0.mca");
        whole[region + 100] ^= 1;
        Files.write(file, whole);
        assertThrows(IOException.class, () -> worlds.restore(world, worlds.backups(world).get(0), Progress.NONE));
        assertEquals(original, content(worlds.list().get(0).folder()));
        assertEquals(1, worlds.list().size());
    }

    @Test
    void notWhileItIsInUse() throws IOException {
        try (WorldUse use = worlds.use(world, "PvP")) {
            assertThrows(InUse.class, () -> worlds.restore(world, worlds.backups(world).get(0), Progress.NONE));
        }
    }

    /** The game cancels with an exception of its own. */
    @Test
    void aCancelledOneLeavesNothing() throws IOException {
        List<Path> before = files(root.resolve("backups"));
        assertThrows(CancellationException.class, () -> worlds.backUp(world, (done, total) -> {
            throw new CancellationException();
        }));
        assertEquals(before, files(root.resolve("backups")));
    }

    @Test
    void theyGoWithTheWorld() throws IOException {
        worlds.backUp(world, Progress.NONE);
        worlds.giveBack(world, temp.resolve("Otra"), Progress.NONE);
        List<Path> given = files(temp.resolve("Otra/backups"));
        assertEquals(2, given.size());
        assertTrue(given.get(0).getFileName().toString().matches("\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d-\\d\\d_Año ñ.*\\.zip"),
                given.toString());
        assertEquals(List.of(), files(root.resolve("backups")));
        // The game reads them as its own.
        World again = worlds.share(temp.resolve("Otra/saves/Año ñ"), Progress.NONE);
        worlds.delete(again);
        worlds.emptyTrash(Instant.now().minusSeconds(60));
        assertEquals(1, files(root.resolve("backups")).size());
        worlds.emptyTrash(Instant.now().plusSeconds(60));
        assertEquals(List.of(), files(root.resolve("backups")));
    }

    /** On Windows, a world cannot be moved while another program has one of its files open. */
    @Test
    void aWorldThatCannotBeReplacedStaysAlone() throws IOException {
        play("después");
        World now = worlds.list().get(0);
        List<String> before = content(now.folder());
        Worlds stuck = new Worlds(new HubFolder(root), new WorldFiles() {
            @Override
            void move(Path from, Path to) throws IOException {
                if (to.startsWith(root.resolve("trash"))) {
                    throw new AccessDeniedException(from.toString());
                }
                super.move(from, to);
            }
        });
        assertThrows(AccessDeniedException.class, () -> stuck.restore(now, worlds.backups(now).get(0), Progress.NONE));
        assertEquals(List.of(now), worlds.list());
        assertEquals(before, content(now.folder()));
        assertEquals(1, worlds.backups(now).size());
        assertEquals(List.of(), worlds.deleted());
    }
}
