package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class WorldsTest {
    @TempDir
    private Path temp;
    private Path root;
    private Worlds worlds;

    @BeforeEach
    void setUp() {
        root = temp.resolve("hub");
        worlds = new Worlds(new HubFolder(root));
    }

    private Path place(String folder) {
        return root.resolve("worlds").resolve(UUID.randomUUID().toString()).resolve(folder);
    }

    private List<String> names() throws IOException {
        return worlds.list().stream().map(world -> world.folder().getFileName().toString()).toList();
    }

    @Test
    void listsThemLatestFirst() throws IOException {
        assertEquals(List.of(), worlds.list());
        TestWorlds.create(place("Viejo"), "Viejo", 3465, "1.20.1", 10);
        TestWorlds.create(place("Nuevo"), "Otro nombre", 5023, "26.3", 20);
        Files.createDirectories(root.resolve("worlds").resolve(UUID.randomUUID().toString()));
        Files.createDirectories(root.resolve("worlds/otra cosa/mundo"));
        Files.writeString(root.resolve("worlds/leeme.txt"), "");
        TestWorlds.create(root.resolve("worlds/." + UUID.randomUUID() + ".tmp/A medias"));
        assertEquals(List.of("Nuevo", "Viejo"), names());
        assertEquals(new WorldInfo("Otro nombre", 20, 5023, "26.3"), worlds.list().get(0).info());
        World first = worlds.list().get(0);
        assertEquals(first, worlds.find(first.id()).orElseThrow());
        assertTrue(worlds.find("../..").isEmpty());
        assertTrue(worlds.find(UUID.randomUUID().toString()).isEmpty());
    }

    @Test
    void showsTheDamagedOnes() throws IOException {
        Files.createDirectories(place("Roto"));
        Files.writeString(Files.createDirectories(place("Cortado")).resolve("level.dat"), "x");
        assertEquals(Set.of("Roto", "Cortado"), Set.copyOf(names()));
        assertNull(worlds.list().get(0).info());
    }

    @Test
    void theRecordCanBeMissingOrDamaged() throws IOException {
        Path world = TestWorlds.create(place("Mundo"));
        Path record = world.resolveSibling(".blizzard.json");
        for (String text : List.of("", "{", "null", "[]", "{\"folder\":3}", "{\"folder\":\"../..\"}",
                "{\"folder\":\"no está\",\"hidden\":null}", "{\"folder\":\"\\u0000\"}")) {
            Files.writeString(record, text);
            assertEquals(List.of("Mundo"), names(), text);
            assertEquals(Set.of(), worlds.list().get(0).hiddenFrom(), text);
        }
        worlds.setHidden(worlds.list().get(0), "a", true);
        assertEquals(Set.of("a"), worlds.list().get(0).hiddenFrom());
    }

    /** The game converts old worlds in folders next to theirs, and may be closed at any moment. */
    @Test
    void findsTheWorldWhoseConversionWasInterrupted() throws IOException {
        Path world = TestWorlds.create(place("Mundo"));
        worlds.setHidden(worlds.list().get(0), "a", true);
        Path converted = TestWorlds.create(world.resolveSibling("Mundo upgraded"));
        Files.setLastModifiedTime(converted.resolve("level.dat"), FileTime.fromMillis(System.currentTimeMillis() + 10_000));
        assertEquals(List.of("Mundo"), names());
        Files.move(world, world.resolveSibling("Mundo OUTDATED"));
        assertEquals(List.of("Mundo upgraded"), names());
        assertEquals(Set.of("a"), worlds.list().get(0).hiddenFrom());
        Files.move(converted, world);
        assertEquals(List.of("Mundo"), names());
    }

    /** The game empties the old one of its level.dat before it moves it away, which on Windows can fail. */
    @Test
    void aConversionThatStoppedHalfwayIsNotADamagedWorld() throws IOException {
        for (boolean both : new boolean[] {true, false}) {
            World world = worlds.share(save("PvP", "Mundo"), Progress.NONE);
            Path old = world.folder();
            Files.copy(old.resolve("level.dat"), old.resolve("level.dat_old"));
            Path converted = TestWorlds.create(old.resolveSibling("Mundo upgraded"));
            List<String> whole = content(converted);
            // It deletes them in this order.
            Files.delete(old.resolve("level.dat"));
            if (both) {
                Files.delete(old.resolve("level.dat_old"));
            }
            World now = worlds.find(world.id()).orElseThrow();
            assertEquals(converted, now.folder());
            Path back = worlds.giveBack(now, temp.resolve("Otra"), Progress.NONE);
            assertEquals(whole, content(back));
        }
    }

    @Test
    void remembersWhereItCameFrom() throws IOException {
        InstanceRecord pvp = new Instances(new HubFolder(root)).connect(temp.resolve("PvP"), 5023);
        World world = worlds.share(save("PvP", "Mundo"), Progress.NONE);
        assertEquals(pvp.id, world.last().instance());
        assertEquals(pvp.name, world.last().name());
        assertNull(world.last().content(), "nobody knows its mods yet");
        assertNull(worlds.share(save("Desconocida", "Otro"), Progress.NONE).last());
    }

    @Test
    void theCopiesAlsoNeedSpace() throws IOException {
        World world = worlds.share(save("PvP", "Mundo"), Progress.NONE);
        long size = worlds.size(world);
        Worlds small = new Worlds(new HubFolder(root), new OtherDisk() {
            @Override
            long free(Path folder) {
                return size + 1;
            }
        });
        assertThrows(NoSpace.class, () -> small.giveBack(world, temp.resolve("Otra"), Progress.NONE));
        assertEquals(List.of("Mundo"), names());
        assertEquals(1, worlds.backups(world).size());
        assertFalse(Files.exists(temp.resolve("Otra/saves/Mundo")));
    }

    /** Once the world is there, what goes wrong with its copies is not a reason to say that it is not. */
    @Test
    void copiesThatCannotGoStay() throws IOException {
        World world = worlds.share(save("PvP", "Mundo"), Progress.NONE);
        List<String> whole = content(world.folder());
        Worlds stuck = new Worlds(new HubFolder(root), new OtherDisk() {
            @Override
            byte[] copyFile(Path from, Path to, Copied copied) throws IOException {
                if (to.startsWith(temp.resolve("Otra/backups"))) {
                    throw new AccessDeniedException(to.toString());
                }
                return super.copyFile(from, to, copied);
            }
        });
        Path back = stuck.giveBack(world, temp.resolve("Otra"), Progress.NONE);
        assertEquals(whole, content(back));
        assertEquals(List.of(), names());
        assertEquals(1, worlds.backups(world).size());
    }

    @Test
    void aCopyOfAnotherDiskIsCheckedBeforeTheOriginalIsDeleted() throws IOException {
        World world = worlds.share(save("PvP", "Mundo"), Progress.NONE);
        Worlds damaging = new Worlds(new HubFolder(root), new OtherDisk() {
            @Override
            byte[] copyFile(Path from, Path to, Copied copied) throws IOException {
                byte[] digest = super.copyFile(from, to, copied);
                if (to.startsWith(temp.resolve("Otra/backups"))) {
                    Files.write(to, new byte[(int) Files.size(to)]);
                }
                return digest;
            }
        });
        damaging.giveBack(world, temp.resolve("Otra"), Progress.NONE);
        assertEquals(1, worlds.backups(world).size());
        try (Stream<Path> given = Files.list(temp.resolve("Otra/backups"))) {
            assertEquals(List.of(), given.toList());
        }
    }

    /** The game would list what is left as a world. */
    @Test
    void aWorldOfAnotherDiskIsNotSharedIfHalfOfItStays() throws IOException {
        Path world = save("PvP", "Mundo");
        Files.copy(world.resolve("level.dat"), world.resolve("level.dat_old"));
        Worlds stuck = new Worlds(new HubFolder(root), new OtherDisk() {
            @Override
            void deleteFile(Path file) throws IOException {
                if (file.equals(world.resolve("level.dat_old"))) {
                    throw new AccessDeniedException(file.toString());
                }
                super.deleteFile(file);
            }
        });
        List<String> before = content(world);
        assertThrows(AccessDeniedException.class, () -> stuck.share(world, Progress.NONE));
        assertEquals(before, content(world));
        assertEquals(List.of(), names());
    }

    /** What another time left can be open in another program for long. */
    @Test
    void whatCannotBeCleanedDoesNotStopTheRest() throws IOException {
        Path left = Files.createDirectories(root.resolve("worlds/." + UUID.randomUUID() + ".tmp"));
        Path given = Files.createDirectories(temp.resolve("Otra/saves/.blizzard-" + UUID.randomUUID() + ".tmp"));
        Worlds stuck = new Worlds(new HubFolder(root), new WorldFiles() {
            @Override
            void deleteFile(Path file) throws IOException {
                if (file.equals(left) || file.equals(given)) {
                    throw new AccessDeniedException(file.toString());
                }
                super.deleteFile(file);
            }
        });
        World world = stuck.share(save("PvP", "Mundo"), Progress.NONE);
        Files.write(root.resolve("backups/worlds").resolve(world.id()).resolve("a.zip.tmp"), new byte[1]);
        assertTrue(Files.exists(stuck.giveBack(world, temp.resolve("Otra"), Progress.NONE).resolve("level.dat")));
    }

    /** As a network disk could do. */
    @Test
    void aMoveThatFailsAfterItIsDoneDeletesNothing() throws IOException {
        Path world = save("PvP", "Mundo");
        List<String> whole = content(world);
        Worlds strange = new Worlds(new HubFolder(root), new WorldFiles() {
            @Override
            void move(Path from, Path to) throws IOException {
                super.move(from, to);
                if (from.equals(world)) {
                    throw new IOException("Connection lost");
                }
            }
        });
        assertThrows(IOException.class, () -> strange.share(world, Progress.NONE));
        assertEquals(whole, content(worlds.list().get(0).folder()));
    }

    @Test
    void oneThatDisappearsDoesNotHideTheRest() throws Exception {
        for (int i = 0; i < 10; i++) {
            worlds.share(save("PvP", "Mundo " + i), Progress.NONE);
        }
        AtomicBoolean stop = new AtomicBoolean();
        AtomicReference<Exception> failure = new AtomicReference<>();
        Thread reader = new Thread(() -> {
            while (!stop.get()) {
                try {
                    worlds.list();
                } catch (IOException | RuntimeException e) {
                    failure.set(e);
                }
            }
        });
        reader.start();
        World world = worlds.list().get(0);
        for (int i = 0; i < 1000 && failure.get() == null; i++) {
            world = worlds.restore(worlds.delete(world));
        }
        stop.set(true);
        reader.join();
        assertNull(failure.get());
    }

    @Test
    void remembersHowItWasOpened() throws IOException {
        TestWorlds.create(place("Mundo"));
        assertNull(worlds.list().get(0).last());
        World.Opened opened = new World.Opened("id", "PvP", 5023, "26.3", Map.of("create", "Create"));
        worlds.opened(worlds.list().get(0), opened);
        assertEquals(opened, worlds.list().get(0).last());
    }

    @Test
    void anInstanceMayNotSeeSome() throws IOException {
        TestWorlds.create(place("Uno"));
        TestWorlds.create(place("Dos"), "Dos", 5023, "26.3", 5);
        InstanceRecord pvp = new Instances(new HubFolder(root)).connect(temp.resolve("PvP"), 5023);
        InstanceRecord survival = new Instances(new HubFolder(root)).connect(temp.resolve("Survival"), 5023);
        worlds.setHidden(worlds.list().get(0), pvp.id, true);
        assertEquals(List.of("Uno"), visible(pvp));
        assertEquals(List.of("Dos", "Uno"), visible(survival));
        worlds.setHidden(worlds.list().get(0), pvp.id, false);
        assertEquals(List.of("Dos", "Uno"), visible(pvp));
        new SyncChoices(new HubFolder(root)).turnOff(pvp.id, Set.of(Shared.WORLDS));
        assertEquals(List.of(), visible(pvp));
        survival.loadOnStart = false;
        assertEquals(List.of(), visible(survival));
    }

    private List<String> visible(InstanceRecord instance) throws IOException {
        return worlds.visibleTo(instance).stream().map(world -> world.folder().getFileName().toString()).toList();
    }

    // Sharing.

    private Path save(String instance, String name) throws IOException {
        Path world = TestWorlds.create(temp.resolve(instance).resolve("saves").resolve(name));
        Files.createDirectories(world.resolve("data/vacía"));
        return world;
    }

    /** Without the lock of the game, which is not a part of the world. */
    private static List<String> content(Path world) throws IOException {
        List<String> content = new ArrayList<>(TestWorlds.content(world));
        content.removeIf(line -> line.startsWith("session.lock"));
        return content;
    }

    /** As if the shared folder was in another disk. */
    private static class OtherDisk extends WorldFiles {
        @Override
        void move(Path from, Path to) throws IOException {
            if (isInSaves(from) != isInSaves(to)) {
                throw new AtomicMoveNotSupportedException(from.toString(), to.toString(), "other disk");
            }
            super.move(from, to);
        }

        private static boolean isInSaves(Path path) {
            return !path.toString().contains("hub");
        }
    }

    private void sharesAndGivesBack() throws IOException {
        Path world = save("PvP", "Mi mundo");
        List<String> before = content(world);
        World shared = worlds.share(world, Progress.NONE);
        assertFalse(Files.exists(world));
        assertEquals(before, content(shared.folder()));
        assertEquals(List.of("Mi mundo"), names());
        assertEquals(shared, worlds.list().get(0));

        Files.createDirectories(temp.resolve("Otra/saves/Mi mundo"));
        worlds.setHidden(shared, "a", true);
        Path back = worlds.giveBack(shared, temp.resolve("Otra"), Progress.NONE);
        assertEquals(temp.resolve("Otra/saves/Mi mundo (2)"), back);
        assertEquals(before, content(back));
        assertEquals(List.of(), names());
        assertEquals(List.of(), worlds.deleted());
        assertEquals(List.of(), leftovers());
    }

    /** What is in the folders besides worlds and locks. */
    private List<Path> leftovers() throws IOException {
        List<Path> found = new ArrayList<>();
        for (String instance : List.of("PvP", "Otra")) {
            if (Files.isDirectory(temp.resolve(instance).resolve("saves"))) {
                try (Stream<Path> files = Files.list(temp.resolve(instance).resolve("saves"))) {
                    files.filter(file -> file.getFileName().toString().startsWith(".")).forEach(found::add);
                }
            }
        }
        for (Path folder : List.of(root.resolve("worlds"), temp.resolve("PvP"), temp.resolve("Otra"))) {
            if (Files.isDirectory(folder)) {
                try (Stream<Path> files = Files.list(folder)) {
                    files.filter(file -> !file.endsWith("saves") && !file.endsWith("backups") && !file.toString().endsWith(".in-use"))
                            .filter(file -> !Files.exists(file.resolve(".blizzard.json"))
                                    || !file.getParent().equals(root.resolve("worlds"))).forEach(found::add);
                }
            }
        }
        return found;
    }

    @Test
    void sharesInOneMove() throws IOException {
        sharesAndGivesBack();
    }

    @Test
    void sharesFromAnotherDisk() throws IOException {
        worlds = new Worlds(new HubFolder(root), new OtherDisk());
        sharesAndGivesBack();
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void sharesFromARealDisk() throws IOException {
        root = Files.createTempDirectory(Path.of("/dev/shm"), "hub");
        try {
            worlds = new Worlds(new HubFolder(root));
            sharesAndGivesBack();
        } finally {
            new WorldFiles().delete(root);
        }
    }

    @Test
    void neverLosesIt() throws IOException {
        for (boolean otherDisk : new boolean[] {false, true}) {
            boolean done = false;
            for (int cut = 1; !done; cut++) {
                String name = "Mundo " + otherDisk + cut;
                Path world = save("PvP", name);
                List<String> before = content(world);
                CutShort files = new CutShort(cut, otherDisk);
                try {
                    new Worlds(new HubFolder(root), files).share(world, Progress.NONE);
                    done = true;
                    assertTrue(cut >= (otherDisk ? 10 : 3), "every step was tried: " + cut);
                } catch (CutShort.Cut e) {
                    // The next one works, whatever was left.
                }
                assertTrue(whole(before, name, "PvP"), "sharing " + name);
                if (Files.exists(world.resolve("level.dat"))) {
                    worlds.share(world, Progress.NONE);
                }
            }
            done = false;
            for (int cut = 1; !done; cut++) {
                String name = "Devuelto " + otherDisk + cut;
                World shared = worlds.share(save("PvP", name), Progress.NONE);
                List<String> before = content(shared.folder());
                CutShort files = new CutShort(cut, otherDisk);
                try {
                    new Worlds(new HubFolder(root), files).giveBack(shared, temp.resolve("Otra"), Progress.NONE);
                    done = true;
                } catch (CutShort.Cut e) {
                    // The next one works, whatever was left.
                }
                assertTrue(whole(before, name, "Otra"), "giving back " + name);
            }
        }
        // Nothing that was left takes space forever.
        worlds.giveBack(worlds.share(save("PvP", "Último"), Progress.NONE), temp.resolve("Otra"), Progress.NONE);
        assertEquals(List.of(), leftovers());
    }

    /** The next time that the program starts. */
    @Test
    void sharingThatWasStoppedLeavesNoCopies() throws IOException {
        for (boolean otherDisk : new boolean[] {false, true}) {
            boolean done = false;
            for (int cut = 1; !done; cut++) {
                Path world = save("PvP", "Mundo " + otherDisk + cut);
                try {
                    new Worlds(new HubFolder(root), new CutShort(cut, otherDisk)).share(world, Progress.NONE);
                    done = true;
                } catch (CutShort.Cut e) {
                    // The power was cut.
                }
                worlds.cleanUp();
                assertEquals(List.of(), hidden(root.resolve("worlds"), ".tmp"));
                Set<String> copied = names(root.resolve("backups/worlds"));
                assertEquals(worlds.list().stream().map(World::id).collect(Collectors.toSet()), copied);
                for (World shared : worlds.list()) {
                    assertEquals(1, worlds.backups(shared).size());
                    // Those of a deleted world are for when it is restored.
                    worlds.delete(shared);
                    worlds.cleanUp();
                    assertEquals(1, worlds.backups(shared).size());
                    worlds.emptyTrash(Instant.now().plusSeconds(60));
                }
            }
        }
    }

    /** It is another program that is still doing it. */
    @Test
    void whatIsBeingSharedIsNotCleaned() throws IOException {
        World world = worlds.share(save("PvP", "Mundo"), (done, total) -> {
            new Worlds(new HubFolder(root)).cleanUp();
            assertEquals(1, folders(root.resolve("backups/worlds")).size());
        });
        assertEquals(1, worlds.backups(world).size());
    }

    /** They stay for the user, who was told where they are. */
    @Test
    void copiesOfAWorldThatWasGivenBackAreNotCleaned() throws IOException {
        World world = worlds.share(save("PvP", "Mundo"), Progress.NONE);
        Files.createDirectories(temp.resolve("Otra"));
        Files.writeString(temp.resolve("Otra/backups"), "");
        worlds.giveBack(world, temp.resolve("Otra"), Progress.NONE);
        worlds.cleanUp();
        assertEquals(1, worlds.backups(world).size());
    }

    private static Set<String> names(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return Set.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).collect(Collectors.toSet());
        }
    }

    private static List<String> folders(Path folder) throws IOException {
        return names(folder).stream().filter(name -> !name.startsWith(".")).toList();
    }

    private static List<String> hidden(Path folder, String end) throws IOException {
        return names(folder).stream().filter(name -> name.endsWith(end)).toList();
    }

    /** Whether the player can see a whole world with a name. */
    private boolean whole(List<String> expected, String name, String instance) throws IOException {
        Path saved = temp.resolve(instance).resolve("saves").resolve(name);
        boolean here = Files.exists(saved.resolve("level.dat")) && content(saved).equals(expected);
        for (World world : worlds.list()) {
            here |= world.name().equals(name) && content(world.folder()).equals(expected);
        }
        return here;
    }

    /** On Windows, neither the folder of a world nor a file can be moved while another program has it open. */
    @Test
    void openFilesOnAnotherDisk() throws IOException {
        Worlds stuck = new Worlds(new HubFolder(root), new OtherDisk() {
            @Override
            void move(Path from, Path to) throws IOException {
                if (from.getFileName().toString().equals("Mundo") && from.startsWith(root) && to.startsWith(root)) {
                    throw new AccessDeniedException(from.toString());
                }
                super.move(from, to);
            }

            @Override
            void deleteFile(Path file) throws IOException {
                if (file.startsWith(temp.resolve("PvP/saves")) && file.toString().endsWith("r.0.0.mca")) {
                    throw new AccessDeniedException(file.toString());
                }
                super.deleteFile(file);
            }
        });
        Path saved = save("PvP", "Mundo");
        List<String> before = content(saved);
        // What is left there is no longer a world.
        World shared = stuck.share(saved, Progress.NONE);
        assertEquals(before, content(shared.folder()));
        assertFalse(Worlds.isWorld(saved));

        assertThrows(AccessDeniedException.class, () -> stuck.giveBack(shared, temp.resolve("Otra"), Progress.NONE));
        assertEquals(before, content(worlds.list().get(0).folder()));
        try (Stream<Path> left = Files.walk(temp.resolve("Otra/saves"))) {
            assertEquals(1, left.count());
        }
    }

    @Test
    void aWorldOfAnotherDiskThatCannotBeRemovedIsNotShared() throws IOException {
        Path saved = save("PvP", "Mundo");
        List<String> before = content(saved);
        assertThrows(AccessDeniedException.class, () -> new Worlds(new HubFolder(root), new OtherDisk() {
            @Override
            void deleteFile(Path file) throws IOException {
                if (file.equals(saved.resolve("level.dat"))) {
                    throw new AccessDeniedException(file.toString());
                }
                super.deleteFile(file);
            }
        }).share(saved, Progress.NONE));
        assertEquals(before, content(saved));
        assertEquals(List.of(), worlds.list());
        assertFalse(Files.exists(root.resolve("backups/worlds")) && Files.list(root.resolve("backups/worlds"))
                .findAny().isPresent());
    }

    @Test
    void anErrorLeavesEverythingAsItWas() throws IOException {
        Path world = save("PvP", "Mundo");
        List<String> before = content(world);
        for (boolean otherDisk : new boolean[] {false, true}) {
            WorldFiles failing = new CutShort(Integer.MAX_VALUE, otherDisk) {
                @Override
                void move(Path from, Path to) throws IOException {
                    if (!otherDisk || from.toString().endsWith(".tmp")) {
                        throw new AccessDeniedException(from.toString());
                    }
                    super.move(from, to);
                }
            };
            assertThrows(AccessDeniedException.class, () -> new Worlds(new HubFolder(root), failing).share(world,
                    Progress.NONE));
            assertEquals(before, content(world));
            assertEquals(List.of(), names());
            assertEquals(List.of(), leftovers());
        }
    }

    @Test
    void aChangeDuringTheCopyStopsIt() throws IOException {
        worlds = new Worlds(new HubFolder(root), new OtherDisk());
        Path world = save("PvP", "Mundo");
        assertThrows(IOException.class, () -> worlds.share(world, (done, total) -> {
            if (done == total) {
                Files.writeString(world.resolve("region/r.0.0.mca"), "otros bloques");
            }
        }));
        assertEquals("otros bloques", Files.readString(world.resolve("region/r.0.0.mca")));
        assertEquals(List.of(), names());
        assertEquals(List.of(), leftovers());
    }

    @Test
    void refusesWhatCannotBeShared() throws Exception {
        Path world = save("PvP", "Mundo");
        List<String> before = TestWorlds.content(world);
        try (WorldProcess game = new WorldProcess(root, "")) {
            assertEquals("ok", game.ask("lock " + world.resolve("session.lock")));
            assertThrows(InUse.class, () -> worlds.share(world, Progress.NONE));
        }
        assertThrows(IOException.class, () -> worlds.share(world.resolve("region"), Progress.NONE));
        assertThrows(NoSpace.class, () -> new Worlds(new HubFolder(root), new OtherDisk() {
            @Override
            long free(Path folder) {
                return 5;
            }
        }).share(world, Progress.NONE));
        Files.createSymbolicLink(world.resolveSibling("Enlace"), world);
        assertThrows(HasLinks.class, () -> worlds.share(world.resolveSibling("Enlace"), Progress.NONE));
        assertEquals(before, TestWorlds.content(world));
        assertEquals(List.of(), names());
        assertEquals(List.of(), leftovers());
    }

    @Test
    void oneInUseStaysWhereItIs() throws IOException {
        World shared = worlds.share(save("PvP", "Mundo"), Progress.NONE);
        try (WorldUse use = worlds.use(shared, "PvP")) {
            assertEquals("PvP", assertThrows(InUse.class, () -> worlds.delete(shared)).owner());
            assertThrows(InUse.class, () -> worlds.giveBack(shared, temp.resolve("PvP"), Progress.NONE));
        }
        assertEquals(List.of("Mundo"), names());
    }

    @Test
    void deletesAndRestores() throws IOException {
        World shared = worlds.share(save("PvP", "Mundo"), Progress.NONE);
        worlds.setHidden(shared, "a", true);
        List<String> before = content(shared.folder());
        Worlds.Deleted deleted = worlds.delete(shared);
        assertEquals(List.of(), names());
        assertEquals(List.of(deleted), worlds.deleted());
        assertEquals("Mundo", deleted.name());
        assertTrue(deleted.size() > 100, deleted.toString());
        assertTrue(Duration.between(deleted.time(), Instant.now()).toSeconds() < 60, deleted.toString());
        worlds.emptyTrash(Instant.now().minusSeconds(60));

        World restored = worlds.restore(deleted);
        assertEquals(shared.id(), restored.id());
        assertEquals(Set.of("a"), restored.hiddenFrom());
        assertEquals(before, content(restored.folder()));
        assertEquals(List.of(), worlds.deleted());

        worlds.delete(restored);
        worlds.emptyTrash(Instant.now().plusSeconds(60));
        assertEquals(List.of(), worlds.deleted());
        assertEquals(List.of(), names());
        assertThrows(IOException.class, () -> worlds.restore(deleted));
    }

    /** What the game left next to it when it was closed in the middle of a conversion may be useful. */
    @Test
    void whatWasNextToAWorldGoesToTheTrash() throws IOException {
        World shared = worlds.share(save("PvP", "Mundo"), Progress.NONE);
        TestWorlds.create(shared.folder().resolveSibling("Mundo OUTDATED"));
        worlds.giveBack(shared, temp.resolve("Otra"), Progress.NONE);
        assertEquals(List.of("Mundo OUTDATED"), worlds.deleted().stream().map(Worlds.Deleted::name).toList());
        assertEquals(List.of(), names());
    }
}
