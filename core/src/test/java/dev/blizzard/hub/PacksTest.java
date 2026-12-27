package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PacksTest {
    private static final long START = System.currentTimeMillis();
    private static int files;
    private static final int ROUNDS = 30;

    @TempDir
    private Path temp;
    private HubFolder hub;
    private Packs packs;
    private InstanceRecord pvp;
    private InstanceRecord survival;

    @BeforeEach
    void setUp() throws IOException {
        hub = new HubFolder(temp.resolve("hub"));
        packs = new Packs(hub);
        pvp = instance("PvP");
        survival = instance("Survival");
    }

    private InstanceRecord instance(String name) throws IOException {
        return new Instances(hub).connect(Files.createDirectories(temp.resolve(name).resolve(".minecraft")), 5023);
    }

    static byte[] zip(String content, String... names) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (String name : names.length == 0 ? new String[] {"pack.mcmeta"} : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(content.getBytes(StandardCharsets.UTF_8));
            }
        }
        return bytes.toByteArray();
    }

    private static Path folder(InstanceRecord instance) {
        return Path.of(instance.path, "resourcepacks");
    }

    /** Puts a pack as a browser or the game do: with another file, not over the one that was there. */
    private static Path put(InstanceRecord instance, String name, String content) throws IOException {
        Path file = Files.createDirectories(folder(instance)).resolve(name);
        Files.deleteIfExists(file);
        Files.write(file, zip(content));
        // Nobody does this twice in the same millisecond, but the tests do.
        return Files.setLastModifiedTime(file, FileTime.fromMillis(START + files++));
    }

    private static void remove(InstanceRecord instance, String name) throws IOException {
        Files.delete(folder(instance).resolve(name));
    }

    /** The packs of a folder with their contents, such as "A=1 B=2". */
    private static String has(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return "";
        }
        Set<String> names = new TreeSet<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(file -> file.toString().endsWith(".zip")).toList()) {
                try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(file.toFile())) {
                    names.add(file.getFileName().toString().replaceFirst("\\.zip$", "") + "="
                            + new String(zip.getInputStream(zip.getEntry("pack.mcmeta")).readAllBytes(),
                                    StandardCharsets.UTF_8));
                }
            }
        }
        return String.join(" ", names);
    }

    private static String has(InstanceRecord instance) throws IOException {
        return has(folder(instance));
    }

    private String common() throws IOException {
        return packs.list().stream().map(pack -> pack.name().replaceFirst("\\.zip$", "")).sorted()
                .collect(Collectors.joining(" "));
    }

    private String deleted() throws IOException {
        return packs.deleted().stream().map(pack -> pack.name().replaceFirst("\\.zip$", ""))
                .collect(Collectors.joining(" "));
    }

    private void sync(InstanceRecord instance, boolean open) throws IOException {
        while (packs.sync(instance, () -> open)) {
            // The rest.
        }
    }

    private void syncAll() throws IOException {
        for (int i = 0; i < 2; i++) {
            sync(pvp, false);
            sync(survival, false);
        }
    }

    private void options(InstanceRecord instance, String... names) throws IOException {
        Files.writeString(Path.of(instance.path, "options.txt"), "version:5023\nresourcePacks:["
                + Stream.of(names).map(name -> "\"file/" + name + "\"").collect(Collectors.joining(",")) + "]\n");
    }

    private static List<String> active(InstanceRecord instance) throws IOException {
        return PackNames.active(Path.of(instance.path, "options.txt"));
    }

    /** Checks that everybody has the same, and that nothing else has to be done. */
    private void settled(String expected) throws IOException {
        assertEquals(expected, has(pvp));
        assertEquals(expected, has(survival));
        assertEquals(expected, has(hub.root().resolve("resourcepacks")));
        for (InstanceRecord instance : List.of(pvp, survival)) {
            assertFalse(packs.sync(instance, () -> fail("There is nothing to do")));
        }
    }

    // New.

    @Test
    void aNewOneReachesTheOthers() throws IOException {
        put(pvp, "A.zip", "1");
        put(survival, "B.zip", "2");
        syncAll();
        settled("A=1 B=2");
        put(pvp, "C.zip", "3");
        // Also while the games are open.
        sync(pvp, true);
        sync(survival, true);
        settled("A=1 B=2 C=3");
        assertEquals(List.of("A.zip", "B.zip", "C.zip"), packs.list().stream().map(Pack::name).toList());
        assertEquals(zip("1").length, packs.list().get(0).size());
    }

    @Test
    void takesNoSpaceOnTheSameDisk() throws IOException {
        Path original = put(pvp, "A.zip", "1");
        syncAll();
        assertTrue(Files.isSameFile(original, packs.list().get(0).file()));
        assertTrue(Files.isSameFile(original, folder(survival).resolve("A.zip")));
    }

    @Test
    void theSameContentIsKeptOnce() throws IOException {
        put(pvp, "A.zip", "1");
        put(survival, "A.zip", "1");
        syncAll();
        settled("A=1");
        assertTrue(Files.isSameFile(folder(pvp).resolve("A.zip"), folder(survival).resolve("A.zip")));
    }

    @Test
    void theSameContentWithAnotherNameTakesTheCommonOne() throws IOException {
        put(pvp, "A.zip", "1");
        put(survival, "Otro.zip", "1");
        options(survival, "x.zip", "Otro.zip", "y.zip");
        sync(pvp, false);
        sync(survival, true);
        assertEquals("Otro=1", has(survival));
        syncAll();
        settled("A=1");
        assertEquals(List.of("x.zip", "A.zip", "y.zip"), active(survival));
    }

    @Test
    void theSameNameWithAnotherContentIsRenamed() throws IOException {
        put(pvp, "A.zip", "1");
        put(survival, "A.zip", "2");
        options(pvp, "A.zip");
        options(survival, "A.zip");
        sync(pvp, false);
        sync(survival, true);
        assertEquals("A=2", has(survival));
        assertEquals("A", common());
        syncAll();
        settled("A (2)=2 A=1");
        assertEquals(List.of("A.zip"), active(pvp));
        assertEquals(List.of("A (2).zip"), active(survival));
        assertEquals("", deleted());
    }

    @Test
    void twoCopiesInAFolderStayThere() throws IOException {
        put(pvp, "A.zip", "1");
        put(pvp, "A copia.zip", "1");
        syncAll();
        assertEquals("A copia=1 A=1", has(pvp));
        assertEquals("A=1", has(survival).replace("A copia", "A"));
        assertEquals(1, packs.list().size());
        syncAll();
        assertEquals("A copia=1 A=1", has(pvp));
    }

    // Changed.

    @Test
    void anUpdateReachesTheOthers() throws IOException {
        put(pvp, "A.zip", "1");
        syncAll();
        options(survival, "A.zip");
        put(survival, "A.zip", "nuevo");
        sync(survival, true);
        sync(pvp, true);
        // Its game may be using it.
        assertEquals("A=1", has(pvp));
        syncAll();
        settled("A=nuevo");
        assertEquals("A", deleted());
        packs.restore(packs.deleted().get(0));
        syncAll();
        settled("A (2)=1 A=nuevo");
    }

    @Test
    void twoUpdatesAreBothKept() throws IOException {
        put(pvp, "A.zip", "1");
        syncAll();
        put(pvp, "A.zip", "2");
        put(survival, "A.zip", "3");
        syncAll();
        settled("A (2)=3 A=2");
    }

    @Test
    void anUpdateWinsOverADeletion() throws IOException {
        put(pvp, "A.zip", "1");
        put(pvp, "B.zip", "1b");
        syncAll();
        put(pvp, "A.zip", "2");
        remove(survival, "A.zip");
        syncAll();
        settled("A=2 B=1b");
        put(pvp, "A.zip", "3");
        remove(survival, "A.zip");
        sync(survival, false);
        sync(pvp, false);
        syncAll();
        settled("A=3 B=1b");
    }

    /** Some programs write over the same file, which every folder shares. */
    @Test
    void aChangeInTheSameFileReachesEverybody() throws IOException {
        put(pvp, "A.zip", "1");
        syncAll();
        try (FileOutputStream file = new FileOutputStream(folder(pvp).resolve("A.zip").toFile())) {
            file.write(zip("cambiado"));
        }
        syncAll();
        settled("A=cambiado");
        assertEquals("", deleted());
        remove(pvp, "A.zip");
        syncAll();
        assertEquals("", has(survival));
        assertEquals("A", deleted());
    }

    // Missing.

    @Test
    void aDeletedOneLeavesEveryFolder() throws IOException {
        put(pvp, "A.zip", "1");
        put(pvp, "B.zip", "2");
        syncAll();
        remove(pvp, "A.zip");
        sync(pvp, true);
        assertEquals("B", common());
        assertEquals("A", deleted());
        sync(survival, true);
        assertEquals("A=1 B=2", has(survival));
        syncAll();
        settled("B=2");
        packs.restore(packs.deleted().get(0));
        assertEquals("", deleted());
        syncAll();
        settled("A=1 B=2");
    }

    @Test
    void anEmptyFolderIsNotDeleted() throws IOException {
        for (String name : List.of("A", "B", "C")) {
            put(pvp, name + ".zip", name);
        }
        syncAll();
        for (String name : List.of("A", "B", "C")) {
            remove(pvp, name + ".zip");
        }
        syncAll();
        settled("A=A B=B C=C");
        for (String name : List.of("A", "B", "C")) {
            remove(pvp, name + ".zip");
        }
        Files.delete(folder(pvp));
        syncAll();
        settled("A=A B=B C=C");
        assertEquals("", deleted());
        remove(pvp, "B.zip");
        syncAll();
        settled("A=A C=C");
        assertEquals("B", deleted());
    }

    /** Another program has replaced the folder. The user may delete all of them, but not while adding others. */
    @Test
    void aFolderWithOtherPacksIsNotDeleted() throws IOException {
        put(pvp, "A.zip", "1");
        put(pvp, "B.zip", "2");
        syncAll();
        remove(pvp, "A.zip");
        remove(pvp, "B.zip");
        put(pvp, "C.zip", "3");
        syncAll();
        settled("A=1 B=2 C=3");
        assertEquals("", deleted());
        // Renaming all of them is another thing.
        for (String name : List.of("A", "B", "C")) {
            Files.move(folder(pvp).resolve(name + ".zip"), folder(pvp).resolve(name + "2.zip"));
        }
        syncAll();
        settled("A2=1 B2=2 C2=3");
    }

    /** A copy to another disk may take minutes, and the app can remove the folder meanwhile. */
    @Test
    void aFolderThatIsRemovedMeanwhileIsForgotten() throws IOException {
        put(pvp, "A.zip", "1");
        put(pvp, "B.zip", "2");
        sync(pvp, false);
        packs = new Packs(hub, (source, target) -> {
            throw new FileSystemException("another disk");
        }, (source, target) -> {
            Screenshots.copy(source, target);
            new Instances(hub).remove(survival);
            packs.forget(survival);
        });
        packs.sync(survival, () -> false);
        assertFalse(Files.readString(hub.root().resolve("resourcepacks/.blizzard.json")).contains(survival.id));
    }

    @Test
    void theOnlyOneCanBeDeleted() throws IOException {
        put(pvp, "A.zip", "1");
        syncAll();
        remove(pvp, "A.zip");
        syncAll();
        settled("");
        put(pvp, "A.zip", "1");
        syncAll();
        settled("A=1");
        // Without its folder, nobody can tell.
        remove(pvp, "A.zip");
        Files.delete(folder(pvp));
        syncAll();
        settled("A=1");
    }

    // Renamed.

    @Test
    void renamingOneRenamesItEverywhere() throws IOException {
        put(pvp, "A.zip", "1");
        put(pvp, "B.zip", "2");
        syncAll();
        options(pvp, "A.zip");
        options(survival, "B.zip", "A.zip");
        Files.move(folder(pvp).resolve("A.zip"), folder(pvp).resolve("Z.zip"));
        sync(pvp, false);
        sync(survival, true);
        assertEquals("A=1 B=2", has(survival));
        syncAll();
        settled("B=2 Z=1");
        assertEquals(List.of("Z.zip"), active(pvp));
        assertEquals(List.of("B.zip", "Z.zip"), active(survival));
        assertEquals("", deleted());
    }

    @Test
    void swappingTwoNamesSwapsThemEverywhere() throws IOException {
        put(pvp, "A.zip", "1");
        put(pvp, "B.zip", "2");
        syncAll();
        put(pvp, "A.zip", "2");
        put(pvp, "B.zip", "1");
        syncAll();
        settled("A=2 B=1");
    }

    /** What it had stays in the trash, and nobody keeps something else with that name. */
    @Test
    void aCopyInThePlaceOfAnother() throws IOException {
        put(pvp, "A.zip", "1");
        put(pvp, "B.zip", "2");
        syncAll();
        put(pvp, "A.zip", "2");
        syncAll();
        assertEquals("A=2 B=2", has(pvp));
        assertEquals("B=2", has(survival));
        assertEquals("A", deleted());
    }

    // The rest.

    @Test
    void waitsUntilItIsComplete() throws IOException {
        byte[] whole = zip("1");
        Path file = Files.createDirectories(folder(pvp)).resolve("A.zip");
        Files.write(file, Arrays.copyOf(whole, whole.length - 5));
        syncAll();
        assertEquals("", common());
        assertFalse(Files.exists(folder(survival).resolve("A.zip")));
        Files.write(file, whole);
        syncAll();
        settled("A=1");
    }

    @Test
    void ignoresWhatIsNotAPack() throws IOException {
        Files.createDirectories(folder(pvp).resolve("Carpeta.zip"));
        Files.createDirectories(folder(pvp).resolve("Sin comprimir"));
        Files.writeString(folder(pvp).resolve("Sin comprimir/pack.mcmeta"), "{}");
        Files.write(folder(pvp).resolve("Mundo.zip"), zip("x", "level.dat", "dentro/pack.mcmeta"));
        Files.write(folder(pvp).resolve("A.rar"), zip("x"));
        Files.write(folder(pvp).resolve("A.zip.crdownload"), zip("x"));
        Files.createSymbolicLink(folder(pvp).resolve("Enlace.zip"), Files.write(temp.resolve("otro.zip"), zip("x")));
        put(survival, "Carpeta.zip", "1");
        put(survival, "Mundo.zip", "2");
        put(survival, "Enlace.zip", "3");
        syncAll();
        // Nothing takes their place.
        try (Stream<Path> files = Files.list(folder(pvp))) {
            assertEquals(6, files.count());
        }
        assertArrayEquals(zip("x", "level.dat", "dentro/pack.mcmeta"),
                Files.readAllBytes(folder(pvp).resolve("Mundo.zip")));
        assertEquals("Carpeta Enlace Mundo", common());
        assertEquals("", deleted());
    }

    @Test
    void copiesWhenItCannotLink() throws IOException {
        packs = new Packs(hub, (source, target) -> {
            throw new UnsupportedOperationException();
        }, Screenshots::copy);
        Path original = put(pvp, "A.zip", "1");
        syncAll();
        settled("A=1");
        assertFalse(Files.isSameFile(original, folder(survival).resolve("A.zip")));
        put(survival, "A.zip", "2");
        syncAll();
        settled("A=2");
        assertTrue(leftovers().isEmpty(), leftovers().toString());
    }

    /** A large pack may take a minute to reach another disk, and everything else has to go on. */
    @Test
    void doesNotLockWhileItCopies() throws IOException {
        boolean[] free = {false};
        packs = new Packs(hub, (source, target) -> {
            throw new FileSystemException("another disk");
        }, (source, target) -> {
            Thread other = new Thread(() -> {
                try {
                    free[0] = hub.locked(() -> true);
                } catch (IOException e) {
                    free[0] = false;
                }
            });
            other.start();
            try {
                other.join(2000);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            Screenshots.copy(source, target);
        });
        put(pvp, "A.zip", "1");
        syncAll();
        assertTrue(free[0]);
        settled("A=1");
    }

    private List<Path> leftovers() throws IOException {
        try (Stream<Path> files = Files.walk(temp)) {
            return files.filter(file -> file.toString().endsWith(".tmp")).toList();
        }
    }

    @Test
    void leavesNothingHalfDone() throws IOException {
        boolean[] full = {true};
        packs = new Packs(hub, (source, target) -> {
            throw new FileSystemException("another disk");
        }, (source, target) -> {
            if (full[0] && source.toString().contains("Grande")) {
                Files.write(target, Arrays.copyOf(Files.readAllBytes(source), 10));
                throw new IOException("No space left");
            }
            Screenshots.copy(source, target);
        });
        put(pvp, "Grande.zip", "1");
        put(pvp, "Z.zip", "2");
        assertThrows(IOException.class, () -> packs.sync(pvp, () -> false));
        assertEquals("Z", common());
        assertTrue(leftovers().isEmpty(), leftovers().toString());
        assertEquals("Grande=1 Z=2", has(pvp));
        full[0] = false;
        syncAll();
        settled("Grande=1 Z=2");
    }

    @Test
    void doesNotReadThemAgain() throws IOException {
        put(pvp, "A.zip", "1");
        put(survival, "B.zip", "2");
        syncAll();
        // It cannot be read again, but nothing has changed.
        for (InstanceRecord instance : List.of(pvp, survival)) {
            for (String name : List.of("A.zip", "B.zip")) {
                Path file = folder(instance).resolve(name);
                FileTime time = Files.getLastModifiedTime(file);
                Files.write(file, new byte[(int) Files.size(file)]);
                Files.setLastModifiedTime(file, time);
            }
        }
        packs = new Packs(hub);
        for (InstanceRecord instance : List.of(pvp, survival)) {
            assertFalse(packs.sync(instance, () -> fail("There is nothing to do")));
        }
        assertEquals("A B", common());
    }

    @Test
    void aSharedFolderCountsOnce() throws IOException {
        put(pvp, "A.zip", "1");
        put(pvp, "B.zip", "2");
        Files.createSymbolicLink(folder(survival), folder(pvp));
        syncAll();
        assertEquals("A=1 B=2", has(pvp));
        remove(pvp, "A.zip");
        syncAll();
        assertEquals("B=2", has(pvp));
        assertEquals("A", deleted());
        assertEquals("B", common());
    }

    /** Someone may have linked it by hand. */
    @Test
    void theBlizzardFolderItselfIsLeftAlone() throws IOException {
        put(pvp, "A.zip", "1");
        syncAll();
        remove(survival, "A.zip");
        Files.delete(folder(survival));
        Files.createSymbolicLink(folder(survival), hub.root().resolve("resourcepacks"));
        syncAll();
        assertEquals("A=1", has(survival));
        assertEquals("A=1", has(pvp));
        assertEquals("", deleted());
    }

    @Test
    void doesAFewAtATime() throws IOException {
        for (int i = 0; i < 45; i++) {
            put(pvp, "P" + i + ".zip", "p" + i);
        }
        assertTrue(packs.sync(pvp, () -> false));
        assertEquals(20, packs.list().size());
        // Those that are left are not deleted ones.
        assertTrue(packs.sync(pvp, () -> false));
        assertFalse(packs.sync(pvp, () -> false));
        assertEquals(45, packs.list().size());
        syncAll();
        assertEquals(has(pvp), has(survival));
        assertEquals("", deleted());
    }

    @Test
    void turningItOnAgainDeletesNothing() throws IOException {
        put(pvp, "A.zip", "1");
        put(pvp, "B.zip", "2");
        put(pvp, "C.zip", "3");
        syncAll();
        packs.forget(survival);
        remove(survival, "A.zip");
        put(survival, "B.zip", "otro");
        packs.delete(packs.list().get(2));
        syncAll();
        settled("A=1 B (2)=otro B=2 C=3");
    }

    @Test
    void survivesWithoutItsOwnFiles() throws IOException {
        put(pvp, "A.zip", "1");
        put(pvp, "B.zip", "2");
        syncAll();
        Path folder = hub.root().resolve("resourcepacks");
        Files.writeString(folder.resolve(".blizzard.json"), "{roto");
        syncAll();
        settled("A=1 B=2");
        Files.delete(folder.resolve("A.zip"));
        syncAll();
        settled("A=1 B=2");
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.toList()) {
                Files.delete(file);
            }
        }
        Files.delete(folder);
        assertEquals("", common());
        syncAll();
        settled("A=1 B=2");
        assertEquals("", deleted());
        // The user has put it there by hand.
        Files.write(folder.resolve("C.zip"), zip("3"));
        syncAll();
        settled("A=1 B=2 C=3");
    }

    @Test
    void changesFromTheApp() throws IOException {
        Path chosen = Files.write(temp.resolve("Nuevo.zip"), zip("1"));
        packs.add(chosen);
        syncAll();
        settled("Nuevo=1");
        assertFalse(Files.isSameFile(chosen, packs.list().get(0).file()));
        // Again, with the same name and other content, and something else.
        packs.add(chosen);
        assertEquals("Nuevo", common());
        Files.write(chosen, zip("2"));
        packs.add(chosen);
        syncAll();
        settled("Nuevo (2)=2 Nuevo=1");
        assertThrows(Packs.NotAPack.class, () -> packs.add(Files.write(temp.resolve("x.zip"), new byte[9])));
        assertThrows(Packs.NotAPack.class, () -> packs.add(Files.write(temp.resolve("y.rar"), zip("1"))));
        assertThrows(Packs.NotAPack.class, () -> packs.add(temp));

        Pack first = packs.list().get(0);
        Packs.Deleted old = packs.delete(first);
        assertThrows(NoSuchFileException.class, () -> packs.delete(first));
        syncAll();
        settled("Nuevo=1".equals(has(pvp)) ? "Nuevo=1" : "Nuevo (2)=2");
        packs.restore(old);
        assertThrows(NoSuchFileException.class, () -> packs.restore(old));
        syncAll();
        settled("Nuevo (2)=2 Nuevo=1");
    }

    /** On Windows, a pack that a game is using may not be moved in any folder. */
    @Test
    void finishesLaterWhatIsInUse() throws IOException {
        boolean[] used = {true};
        packs.mover = (source, target) -> {
            if (used[0]) {
                throw new FileSystemException(source.toString());
            }
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        };
        put(pvp, "A.zip", "1");
        put(pvp, "B.zip", "2");
        used[0] = false;
        syncAll();
        used[0] = true;
        // Deleted.
        Packs.Deleted old = packs.delete(packs.list().get(0));
        assertEquals("B", common());
        assertEquals("A", deleted());
        sync(survival, false);
        sync(pvp, true);
        assertEquals("B=2", has(survival));
        assertEquals("B", common());
        packs.restore(old);
        assertEquals("A B", common());
        syncAll();
        settled("A=1 B=2");
        packs.delete(packs.list().get(0));
        packs = new Packs(hub);
        syncAll();
        settled("B=2");
        assertEquals("A", deleted());
        assertTrue(Files.exists(hub.root().resolve("trash/resourcepacks/A.zip")));

        // Updated.
        used[0] = true;
        packs.mover = (source, target) -> {
            throw new FileSystemException(source.toString());
        };
        put(pvp, "B.zip", "nuevo");
        sync(pvp, true);
        assertEquals("B=2", has(hub.root().resolve("resourcepacks")));
        packs = new Packs(hub);
        syncAll();
        settled("B=nuevo");
    }

    /** The game may end, and Blizzard with it, at any moment. */
    @Test
    void remembersWhereItWasMovingADeletedOne() throws IOException {
        put(pvp, "A.zip", "1");
        put(pvp, "B.zip", "2");
        syncAll();
        Screenshots.Transfer mover = packs.mover;
        packs.mover = (source, target) -> {
            mover.run(source, target);
            throw new IllegalStateException("the end");
        };
        assertThrows(IllegalStateException.class, () -> packs.delete(packs.list().get(0)));
        packs = new Packs(hub);
        syncAll();
        settled("B=2");
        assertEquals("A", deleted());
        packs.restore(packs.deleted().get(0));
        syncAll();
        settled("A=1 B=2");
    }

    @Test
    void ignoresNamesThatAreNotOfPacks() throws IOException {
        put(pvp, "A.zip", "1");
        syncAll();
        Files.createDirectories(hub.root().resolve("trash/resourcepacks"));
        Path victim = Files.writeString(temp.resolve("victim.zip"), "x");
        Path state = hub.root().resolve("resourcepacks/.blizzard.json");
        String gone = "{\"id\":\"%s\",\"name\":\"%s\",\"hash\":\"x\",\"time\":1,\"file\":\"%s\"}";
        Files.writeString(state, Files.readString(state).replace("\"deleted\": []", "\"deleted\": ["
                + gone.formatted("1", "x.zip", "../../../victim.zip") + "," + gone.formatted("2", "", "x.zip") + ","
                + gone.formatted("3", "..\\\\x.zip", "x.zip") + "]").replace("\"packs\": {",
                "\"packs\": {\"\": {\"name\":\"\",\"hash\":\"x\"}, \"../b.zip\": {\"name\":\"../b.zip\",\"hash\":\"y\"},"));
        assertTrue(Files.readString(state).contains("victim"));
        packs.emptyTrash(Instant.now());
        syncAll();
        settled("A=1");
        assertTrue(Files.exists(victim));
        assertEquals("", deleted());
    }

    /** They may be still arriving, but the others do not have to wait. */
    @Test
    void manyThatAreNotPacksDoNotStopTheRest() throws IOException {
        Files.createDirectories(folder(pvp));
        for (int i = 0; i < 30; i++) {
            Files.write(folder(pvp).resolve("A" + i + ".zip"), new byte[] {1, 2, 3});
        }
        put(pvp, "Z.zip", "1");
        int times = 0;
        while (packs.sync(pvp, () -> false)) {
            assertTrue(++times < 5, "it does not end");
        }
        assertEquals("Z", common());
    }

    /** Some antivirus may have it open. */
    @Test
    void oneThatCannotBeReadMayBeAPack() throws IOException {
        assertThrows(IOException.class, () -> Packs.isPack(temp.resolve("missing.zip")));
        assertFalse(Packs.isPack(Files.write(temp.resolve("damaged.zip"), new byte[] {1, 2, 3})));
        assertFalse(Packs.isPack(Files.write(temp.resolve("empty.zip"), new byte[0])));
    }

    @Test
    void emptiesTheTrash() throws IOException {
        put(pvp, "A.zip", "1");
        syncAll();
        packs.delete(packs.list().get(0));
        sync(pvp, false);
        packs.emptyTrash(Instant.now().minusSeconds(60));
        assertEquals("A", deleted());
        packs.emptyTrash(Instant.now().plusSeconds(60));
        assertEquals("", deleted());
        assertFalse(Files.exists(hub.root().resolve("trash/resourcepacks/A.zip")));
        // Where it was not deleted yet, it is the last copy.
        syncAll();
        settled("A=1");
    }

    /** Whatever the user does, no content is lost, and everybody ends up with the same. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void losesNothing(boolean failing) throws IOException {
        Random random = new Random(11);
        for (int round = 0; round < ROUNDS; round++) {
            setUpAgain(round);
            boolean[] fails = {failing};
            Screenshots.Transfer mover = packs.mover;
            packs = new Packs(hub, (source, target) -> {
                if (fails[0] && random.nextInt(3) == 0) {
                    throw new FileSystemException("in use");
                }
                Files.createLink(target, source);
            }, (source, target) -> {
                if (fails[0] && random.nextInt(3) == 0) {
                    throw new FileSystemException("in use");
                }
                Screenshots.copy(source, target);
            });
            packs.mover = (source, target) -> {
                if (fails[0] && random.nextInt(3) == 0) {
                    throw new FileSystemException("in use");
                }
                mover.run(source, target);
            };
            Set<String> contents = new TreeSet<>();
            int next = 0;
            StringBuilder history = new StringBuilder("round " + round + ":");
            for (int step = 0; step < 25; step++) {
                InstanceRecord instance = random.nextBoolean() ? pvp : survival;
                String name = "P" + random.nextInt(4) + ".zip";
                Path file = folder(instance).resolve(name);
                switch (random.nextInt(6)) {
                    case 0, 1 -> {
                        String content = "c" + (random.nextInt(4) == 0 && next > 0 ? random.nextInt(next) : next++);
                        tryTo(instance, true);
                        contents.removeAll(onlyIn(file));
                        put(instance, name, content);
                        contents.add(content);
                        history.append(" put ").append(instance.name).append(name).append(content);
                    }
                    case 2 -> {
                        tryTo(instance, true);
                        contents.removeAll(onlyIn(file));
                        Files.deleteIfExists(file);
                        history.append(" del ").append(instance.name).append(name);
                    }
                    case 3 -> {
                        Path to = folder(instance).resolve("P" + random.nextInt(6) + ".zip");
                        if (Files.exists(file) && !Files.exists(to)) {
                            Files.move(file, to);
                            history.append(" move ").append(instance.name).append(name).append(to.getFileName());
                        }
                    }
                    default -> {
                        boolean open = random.nextBoolean();
                        tryTo(instance, open);
                        history.append(" sync ").append(instance.name).append(open);
                    }
                }
            }
            fails[0] = false;
            for (int i = 0; i < 4; i++) {
                syncAll();
            }
            Set<String> kept = new TreeSet<>();
            for (Path folder : List.of(folder(pvp), folder(survival), hub.root().resolve("resourcepacks"),
                    hub.root().resolve("trash/resourcepacks"))) {
                for (String pack : has(folder).split(" (?=P)")) {
                    kept.add(pack.replaceFirst(".*=", ""));
                }
            }
            assertTrue(kept.containsAll(contents), history + "\nlost: " + contents + "\nkept: " + kept);
            assertEquals(distinct(has(pvp)), distinct(has(survival)), history + "\nPvP: " + has(pvp)
                    + "\nSurvival: " + has(survival) + "\ncommon: " + has(hub.root().resolve("resourcepacks"))
                    + "\ntrash: " + has(hub.root().resolve("trash/resourcepacks")));
        }
    }

    /** What Blizzard could not take yet, because of its name and an open game. The user can delete it. */
    private Set<String> onlyIn(Path file) throws IOException {
        Set<String> content = new TreeSet<>();
        if (Files.exists(file)) {
            for (String pack : has(file.getParent()).split(" (?=P)")) {
                if (pack.startsWith(file.getFileName().toString().replace(".zip", "="))) {
                    content.add(pack.replaceFirst(".*=", ""));
                }
            }
        }
        for (Path folder : List.of(hub.root().resolve("resourcepacks"), hub.root().resolve("trash/resourcepacks"))) {
            content.removeAll(distinct(has(folder)));
        }
        return content;
    }

    /** Copies with another name stay in their folder. */
    private static Set<String> distinct(String packs) {
        return Stream.of(packs.split(" (?=P)")).map(pack -> pack.replaceFirst(".*=", ""))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /** The next time will do what fails now. */
    private void tryTo(InstanceRecord instance, boolean open) throws IOException {
        try {
            packs.sync(instance, () -> open);
        } catch (FileSystemException e) {
            assertEquals("in use", e.getMessage());
        }
    }

    private void setUpAgain(int round) throws IOException {
        hub = new HubFolder(temp.resolve("hub" + round));
        packs = new Packs(hub);
        pvp = instance("PvP" + round);
        survival = instance("Survival" + round);
        Files.createDirectories(folder(pvp));
        Files.createDirectories(folder(survival));
    }
}
