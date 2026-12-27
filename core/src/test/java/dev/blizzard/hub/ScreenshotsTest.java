package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ScreenshotsTest {
    private static final byte[] END = {0, 0, 0, 0, 'I', 'E', 'N', 'D', (byte) 0xAE, 0x42, 0x60, (byte) 0x82};
    private static final Instant NOW = Instant.parse("2026-12-26T15:00:00Z");

    @TempDir
    private Path temp;
    private HubFolder hub;
    private Instances instances;
    private Screenshots screenshots;

    @BeforeEach
    void setUp() {
        hub = new HubFolder(temp.resolve("hub"));
        instances = new Instances(hub);
        screenshots = new Screenshots(hub);
    }

    private InstanceRecord instance(String folder) throws IOException {
        return instances.connect(Files.createDirectories(temp.resolve(folder).resolve(".minecraft")), 5023);
    }

    private static byte[] image(String content) {
        byte[] start = ("\u0089PNG" + content).getBytes(StandardCharsets.ISO_8859_1);
        byte[] image = Arrays.copyOf(start, start.length + END.length);
        System.arraycopy(END, 0, image, start.length, END.length);
        return image;
    }

    private static Path folder(InstanceRecord instance) {
        return Path.of(instance.path, "screenshots");
    }

    /** A screenshot that was taken some minutes ago. */
    private static Path take(InstanceRecord instance, String name, String content, int minutes) throws IOException {
        Path file = Files.createDirectories(folder(instance)).resolve(name);
        Files.write(file, image(content));
        Files.setLastModifiedTime(file, FileTime.from(NOW.minusSeconds(60L * minutes)));
        return file;
    }

    private List<String> names() throws IOException {
        return screenshots.list().stream().map(shot -> shot.instanceName() + "/" + shot.file().getFileName()).toList();
    }

    @Test
    void collectsEachScreenshotOnce() throws IOException {
        InstanceRecord pvp = instance("PvP");
        assertFalse(screenshots.collect(pvp));
        assertEquals(List.of(), screenshots.list());
        take(pvp, "b.png", "1", 30);
        take(pvp, "a.png", "2", 10);
        assertFalse(screenshots.collect(pvp));
        assertFalse(screenshots.collect(pvp));
        assertFalse(new Screenshots(hub).collect(pvp));
        assertEquals(List.of("PvP/a.png", "PvP/b.png"), names());
        Screenshot latest = screenshots.list().get(0);
        assertEquals(NOW.minusSeconds(600), latest.time());
        assertEquals(pvp.id, latest.instanceId());
        assertEquals(hub.root().resolve("screenshots/PvP/a.png"), latest.file());
    }

    /** The game writes it bit by bit, already with its name. */
    @Test
    void waitsUntilItIsComplete() throws IOException {
        InstanceRecord pvp = instance("PvP");
        byte[] image = image("contenido");
        Path file = Files.createDirectories(folder(pvp)).resolve("a.png");
        Files.write(file, Arrays.copyOf(image, image.length - 5));
        screenshots.collect(pvp);
        assertEquals(List.of(), names());
        Files.write(file, Arrays.copyOfRange(image, image.length - 5, image.length), StandardOpenOption.APPEND);
        screenshots.collect(pvp);
        assertEquals(List.of("PvP/a.png"), names());
        assertArrayEquals(image, Files.readAllBytes(screenshots.list().get(0).file()));
    }

    @Test
    void noticesNewOnesInAnOldFolder() throws IOException {
        InstanceRecord pvp = instance("PvP");
        take(pvp, "a.png", "1", 30);
        Files.setLastModifiedTime(folder(pvp), FileTime.from(NOW.minusSeconds(3600)));
        screenshots.collect(pvp);
        screenshots.collect(pvp);
        take(pvp, "b.png", "2", 20);
        screenshots.collect(pvp);
        assertEquals(2, names().size());
    }

    @Test
    void ignoresOtherFiles() throws IOException {
        InstanceRecord pvp = instance("PvP");
        Files.createDirectories(folder(pvp).resolve("carpeta.png"));
        take(pvp, "notas.txt", "x", 1);
        take(pvp, "a.png.tmp", "x", 1);
        Files.write(folder(pvp).resolve("vacía.png"), new byte[0]);
        screenshots.collect(pvp);
        assertEquals(List.of(), names());
    }

    @Test
    void takesNoSpaceOnTheSameDisk() throws IOException {
        InstanceRecord pvp = instance("PvP");
        Path original = take(pvp, "a.png", "1", 1);
        screenshots.collect(pvp);
        assertTrue(Files.isSameFile(original, screenshots.list().get(0).file()));
    }

    @Test
    void copiesWhenItCannotLink() throws IOException {
        screenshots = new Screenshots(hub, (source, target) -> {
            throw new UnsupportedOperationException();
        }, Screenshots::copy);
        InstanceRecord pvp = instance("PvP");
        Path original = take(pvp, "a.png", "1", 7);
        screenshots.collect(pvp);
        Screenshot copy = screenshots.list().get(0);
        assertFalse(Files.isSameFile(original, copy.file()));
        assertArrayEquals(Files.readAllBytes(original), Files.readAllBytes(copy.file()));
        assertEquals(NOW.minusSeconds(420), copy.time());
    }

    /** As when the disk is full. */
    @Test
    void leavesNothingHalfDone() throws IOException {
        InstanceRecord pvp = instance("PvP");
        take(pvp, "a.png", "1", 1);
        take(pvp, "grande.png", "grande", 2);
        take(pvp, "c.png", "3", 3);
        Screenshots full = new Screenshots(hub, (source, target) -> {
            throw new IOException("another disk");
        }, (source, target) -> {
            if (source.endsWith("grande.png")) {
                Files.write(target, new byte[3]);
                throw new IOException("the disk is full");
            }
            Screenshots.copy(source, target);
        });
        assertEquals("the disk is full", assertThrows(IOException.class, () -> full.collect(pvp)).getMessage());
        assertEquals(List.of("PvP/a.png", "PvP/c.png"), names());
        try (var files = Files.walk(hub.root().resolve("screenshots"))) {
            assertEquals(List.of(".blizzard.json", "a.png", "c.png"), files.filter(Files::isRegularFile)
                    .map(file -> file.getFileName().toString()).sorted().toList());
        }
        screenshots.collect(pvp);
        assertEquals(3, names().size());
    }

    @Test
    void deletingOneDoesNotDeleteTheOther() throws IOException {
        InstanceRecord pvp = instance("PvP");
        Path first = take(pvp, "a.png", "1", 1);
        Path second = take(pvp, "b.png", "2", 2);
        screenshots.collect(pvp);
        screenshots.delete(screenshots.list().get(0));
        assertTrue(Files.exists(first));
        Files.delete(second);
        screenshots.collect(pvp);
        assertEquals(List.of("PvP/b.png"), names());
    }

    @Test
    void aDeletedOneDoesNotComeBack() throws IOException {
        InstanceRecord pvp = instance("PvP");
        take(pvp, "a.png", "1", 1);
        screenshots.collect(pvp);
        Screenshot shot = screenshots.list().get(0);
        Path deleted = screenshots.delete(shot);
        assertThrows(NoSuchFileException.class, () -> screenshots.delete(shot));
        take(pvp, "b.png", "2", 2);
        new Screenshots(hub).collect(pvp);
        assertEquals(List.of("PvP/b.png"), names());
        instances.remove(pvp);
        new Screenshots(hub).collect(instance("PvP"));
        assertEquals(List.of("PvP/b.png"), names());
        screenshots.restore(shot, deleted);
        assertEquals(List.of(shot, screenshots.list().get(1)), screenshots.list());
    }

    /** Some people delete the config folder to start again. */
    @Test
    void knowsAFolderThatHasLostItsId() throws IOException {
        InstanceRecord pvp = instance("PvP");
        take(pvp, "a.png", "1", 1);
        screenshots.collect(pvp);
        Files.delete(Path.of(pvp.path, "config/blizzard-instance.json"));
        InstanceRecord renewed = instance("PvP");
        screenshots.collect(renewed);
        assertEquals(List.of("PvP/a.png"), names());
        take(renewed, "b.png", "2", 2);
        screenshots.collect(renewed);
        assertEquals(List.of("PvP/a.png", "PvP/b.png"), names());
        assertEquals(renewed.id, screenshots.list().get(0).instanceId());
    }

    @Test
    void keepsBothWithTheSameName() throws IOException {
        InstanceRecord pvp = instance("PvP");
        Path file = take(pvp, "a.png", "1", 5);
        screenshots.collect(pvp);
        Files.delete(file);
        take(pvp, "a.png", "otra", 1);
        screenshots.collect(pvp);
        screenshots.collect(pvp);
        assertEquals(List.of("PvP/a (2).png", "PvP/a.png"), names());
    }

    @Test
    void separatesInstancesWithTheSameName() throws IOException {
        InstanceRecord one = instance("uno/PvP");
        InstanceRecord other = instance("otro/PvP");
        Path first = take(one, "a.png", "1", 1);
        take(other, "a.png", "2", 2);
        screenshots.collect(one);
        screenshots.collect(other);
        assertEquals(List.of("PvP/a.png", "PvP/a.png"), names());
        assertTrue(Files.isSameFile(first, hub.root().resolve("screenshots/PvP/a.png")));
        assertTrue(Files.exists(hub.root().resolve("screenshots/PvP (2)/a.png")));
    }

    @Test
    void namesAreValidOnWindows() {
        assertEquals("PvP_ 1_2", Screenshots.folderName("PvP: 1/2. "));
        assertEquals("CON_", Screenshots.folderName("CON"));
        assertEquals("nul.x_", Screenshots.folderName("nul.x"));
        assertEquals("Minecraft", Screenshots.folderName("..."));
        assertEquals("Año ñ", Screenshots.folderName("Año ñ"));
        assertEquals(80, Screenshots.folderName("x".repeat(300)).length());
    }

    @Test
    void aSharedFolderCountsOnce() throws IOException {
        InstanceRecord real = instance("Zeta");
        InstanceRecord linked = instance("Alfa");
        InstanceRecord alsoLinked = instance("Beta");
        take(real, "a.png", "1", 1);
        Files.createSymbolicLink(folder(linked), folder(real));
        Files.createSymbolicLink(folder(alsoLinked), folder(real));
        for (InstanceRecord instance : List.of(linked, alsoLinked, real)) {
            screenshots.collect(instance);
        }
        assertEquals(List.of("Zeta/a.png"), names());
        instances.update(real, record -> record.loadOnStart = false);
        take(real, "b.png", "2", 2);
        for (InstanceRecord instance : List.of(alsoLinked, linked)) {
            screenshots.collect(instance);
        }
        assertEquals(List.of("Zeta/a.png", "Alfa/b.png"), names());
        // Neither do they come back when it is on again.
        instances.update(real, record -> record.loadOnStart = true);
        take(real, "c.png", "3", 3);
        screenshots.collect(real);
        assertEquals(List.of("Zeta/a.png", "Alfa/b.png", "Zeta/c.png"), names());
    }

    @Test
    void aSharedFolderIsOfWhoSharesIt() throws IOException {
        InstanceRecord real = instance("Zeta");
        InstanceRecord linked = instance("Alfa");
        take(real, "a.png", "1", 1);
        Files.createSymbolicLink(folder(linked), folder(real));
        new SyncChoices(new HubFolder(temp.resolve("hub"))).turnOff(real.id, Set.of(Shared.SCREENSHOTS));
        screenshots.collect(real);
        screenshots.collect(linked);
        assertEquals(List.of("Alfa/a.png"), names());
    }

    @Test
    void aDeletedOneDoesNotComeBackFromASharedFolder() throws IOException {
        Path outside = Files.createDirectories(temp.resolve("fuera"));
        InstanceRecord pvp = instance("PvP");
        Files.createSymbolicLink(folder(pvp), outside);
        take(pvp, "a.png", "1", 1);
        take(pvp, "b.png", "2", 2);
        screenshots.collect(pvp);
        screenshots.delete(screenshots.list().get(0));
        InstanceRecord anarchy = instance("Anarchy");
        Files.createSymbolicLink(folder(anarchy), outside);
        take(pvp, "c.png", "3", 3);
        for (InstanceRecord instance : instances.list()) {
            screenshots.collect(instance);
        }
        assertEquals(List.of("PvP/b.png", "Anarchy/c.png"), names());
        instances.remove(pvp);
        new Screenshots(hub).collect(anarchy);
        assertEquals(List.of("PvP/b.png", "Anarchy/c.png"), names());
    }

    /** As when another program has the copy open. */
    @Test
    void oneThatCannotBeMovedDoesNotStopTheOthers() throws IOException {
        InstanceRecord pvp = instance("PvP");
        for (int i = 0; i < 6; i++) {
            take(pvp, i + ".png", "" + i, i);
        }
        Screenshots failing = new Screenshots(hub, (source, target) -> {
            throw new IOException("another disk");
        }, (source, target) -> {
            if (!source.endsWith("2.png")) {
                Screenshots.copy(source, target);
            }
        });
        assertThrows(IOException.class, () -> failing.collect(pvp));
        assertEquals(List.of("PvP/0.png", "PvP/1.png", "PvP/3.png", "PvP/4.png", "PvP/5.png"), names());
        take(pvp, "6.png", "6", 6);
        assertThrows(IOException.class, () -> failing.collect(pvp));
        assertEquals(6, names().size());
        screenshots.delete(screenshots.list().get(0));
        screenshots.collect(pvp);
        assertEquals(List.of("PvP/1.png", "PvP/2.png", "PvP/3.png", "PvP/4.png", "PvP/5.png", "PvP/6.png"), names());
        assertEquals(List.of("PvP"), folders());
    }

    private List<String> folders() throws IOException {
        try (var files = Files.list(hub.root().resolve("screenshots"))) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    /** On Windows, a file that is open cannot be moved or deleted, not even with another name. */
    @Test
    void collectsAndKeepsOneThatIsOpen() throws IOException {
        InstanceRecord pvp = instance("PvP");
        Path file = take(pvp, "a.png", "1", 1);
        try (var open = new FileInputStream(file.toFile())) {
            assertEquals(0x89, open.read());
            screenshots.collect(pvp);
            Path other = take(pvp, "b.png", "2", 2);
            try (var alsoOpen = new FileInputStream(other.toFile())) {
                assertEquals(0x89, alsoOpen.read());
                screenshots.collect(pvp);
            }
        }
        assertEquals(List.of("PvP/a.png", "PvP/b.png"), names());
        assertEquals(List.of("PvP"), folders());
    }

    /** The computer was turned off before it could write down what it had collected. */
    @Test
    void doesNotRepeatThemAfterAnInterruption() throws IOException {
        InstanceRecord pvp = instance("PvP");
        take(pvp, "a.png", "1", 1);
        boolean[] interrupted = new boolean[1];
        Screenshots dying = new Screenshots(hub, (source, target) -> {
            Files.createLink(target, source);
            interrupted[0] = true;
            throw new IllegalStateException("off");
        }, Screenshots::copy);
        assertThrows(IllegalStateException.class, () -> dying.collect(pvp));
        assertTrue(interrupted[0]);
        screenshots.collect(pvp);
        assertEquals(List.of("PvP/a.png"), names());
        assertEquals(List.of("PvP"), folders().stream().filter(name -> !name.endsWith(".tmp")).toList());
    }

    /** Some disks, such as those with exFAT, do not change the date of a folder when it gets another file. */
    @Test
    void noticesNewOnesWithoutTheDateOfTheFolder() throws IOException {
        long[] time = {0};
        screenshots.clock = () -> time[0];
        InstanceRecord pvp = instance("PvP");
        FileTime old = FileTime.from(NOW.minusSeconds(3600));
        take(pvp, "a.png", "1", 30);
        Files.setLastModifiedTime(folder(pvp), old);
        screenshots.collect(pvp);
        take(pvp, "b.png", "2", 20);
        Files.setLastModifiedTime(folder(pvp), old);
        time[0] = Duration.ofSeconds(31).toNanos();
        screenshots.collect(pvp);
        assertEquals(2, names().size());
    }

    /** The other program collected it, and the user deleted it, while this one was still copying. */
    @Test
    void remembersWhatAnotherProgramHasCollected() throws IOException {
        InstanceRecord pvp = instance("PvP");
        take(pvp, "a.png", "1", 1);
        screenshots.collect(pvp);
        take(pvp, "b.png", "2", 2);
        Screenshots slow = new Screenshots(hub, (source, target) -> {
            throw new IOException("another disk");
        }, (source, target) -> {
            Screenshots.copy(source, target);
            take(pvp, "c.png", "3", 0);
            screenshots.collect(pvp);
            screenshots.delete(screenshots.list().get(0));
        });
        slow.collect(pvp);
        screenshots.collect(pvp);
        new Screenshots(hub).collect(pvp);
        assertEquals(List.of("PvP/a.png", "PvP/b.png"), names());
    }

    @Test
    void twoProgramsAtOnce() throws Exception {
        InstanceRecord pvp = instance("PvP");
        for (int i = 0; i < 300; i++) {
            take(pvp, i + ".png", "" + i, i);
        }
        List<Callable<Void>> programs = Collections.nCopies(3, () -> {
            Screenshots program = new Screenshots(hub);
            while (program.collect(pvp)) {
                // The rest.
            }
            return null;
        });
        ExecutorService threads = Executors.newFixedThreadPool(3);
        for (var program : threads.invokeAll(programs)) {
            program.get();
        }
        threads.shutdown();
        assertEquals(300, names().size());
        assertEquals(List.of("PvP"), folders());
    }

    @Test
    void theTrashKeepsBothWithTheSameName() throws IOException {
        InstanceRecord pvp = instance("PvP");
        Path file = take(pvp, "a.png", "1", 5);
        screenshots.collect(pvp);
        Screenshot first = screenshots.list().get(0);
        Path deletedFirst = screenshots.delete(first);
        Files.delete(file);
        screenshots.collect(pvp);
        take(pvp, "a.png", "otra", 1);
        screenshots.collect(pvp);
        Screenshot second = screenshots.list().get(0);
        Path deletedSecond = screenshots.delete(second);
        screenshots.restore(first, deletedFirst);
        assertArrayEquals(image("1"), Files.readAllBytes(first.file()));
        screenshots.restore(second, deletedSecond);
        assertEquals(List.of("PvP/a (2).png", "PvP/a.png"), names());
    }

    @Test
    void oneThatCannotBeDeletedDoesNotStopTheTrash() throws IOException {
        InstanceRecord pvp = instance("PvP");
        for (int i = 0; i < 4; i++) {
            take(pvp, i + ".png", "" + i, i);
        }
        screenshots.collect(pvp);
        for (Screenshot shot : screenshots.list()) {
            Path deleted = screenshots.delete(shot);
            if (deleted.endsWith("1.png")) {
                Files.delete(deleted);
                Files.createDirectories(deleted.resolve("no vacía"));
            }
        }
        screenshots.emptyTrash(Instant.now().plusSeconds(60));
        try (var files = Files.walk(hub.root().resolve("trash"))) {
            assertEquals(List.of("1.png.deleted"), files.filter(Files::isRegularFile)
                    .map(file -> file.getFileName().toString()).toList());
        }
    }

    /** The other one is not synchronized. */
    @Test
    void aSharedFolderStillCountsIfTheOtherIsOff() throws IOException {
        InstanceRecord real = instance("Alfa");
        InstanceRecord linked = instance("Zeta");
        take(real, "a.png", "1", 1);
        Files.createSymbolicLink(folder(linked), folder(real));
        screenshots.collect(linked);
        assertEquals(List.of(), names());
        instances.update(real, record -> record.loadOnStart = false);
        screenshots.collect(linked);
        assertEquals(List.of("Zeta/a.png"), names());
    }

    @Test
    void doesAFewAtATime() throws IOException {
        InstanceRecord pvp = instance("PvP");
        for (int i = 0; i < 120; i++) {
            take(pvp, i + ".png", "" + i, i);
        }
        assertTrue(screenshots.collect(pvp));
        // The latest ones first.
        assertEquals("PvP/0.png", names().get(0));
        assertTrue(screenshots.collect(pvp));
        assertFalse(screenshots.collect(pvp));
        assertEquals(120, names().size());
    }

    /** They have the date of the screenshot, which says nothing about when it was being brought. */
    @Test
    void cleansUpInterruptedCopies() throws IOException {
        Path folder = Files.createDirectories(hub.root().resolve("screenshots"));
        long now = System.currentTimeMillis();
        Path recent = Files.write(folder.resolve(now + "-x.tmp"), new byte[1]);
        Path old = Files.write(folder.resolve(now - 2 * 86_400_000L + "-x.tmp"), new byte[1]);
        Files.setLastModifiedTime(recent, FileTime.from(NOW.minusSeconds(86_400 * 90)));
        screenshots.emptyTrash(Instant.EPOCH);
        assertTrue(Files.exists(recent));
        assertFalse(Files.exists(old));
    }

    @Test
    void emptiesTheTrash() throws IOException {
        InstanceRecord pvp = instance("PvP");
        take(pvp, "a.png", "1", 60 * 24 * 90);
        screenshots.collect(pvp);
        Screenshot shot = screenshots.list().get(0);
        Path deleted = screenshots.delete(shot);
        // It is an old screenshot, but it has just been deleted.
        screenshots.emptyTrash(Instant.now().minusSeconds(60));
        screenshots.restore(shot, deleted);
        Path again = screenshots.delete(shot);
        screenshots.emptyTrash(Instant.now().plusSeconds(60));
        assertThrows(NoSuchFileException.class, () -> screenshots.restore(shot, again));
        assertTrue(Files.exists(folder(pvp).resolve("a.png")));
        try (var files = Files.walk(hub.root().resolve("trash"))) {
            assertEquals(0, files.filter(Files::isRegularFile).count());
        }
    }
}
