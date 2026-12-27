package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Windows does not let anybody move or delete a pack that a game has open, whatever folder it is in. */
@EnabledOnOs(OS.WINDOWS)
class PacksInUseTest {
    @TempDir
    private Path temp;
    private HubFolder hub;
    private Packs packs;
    private InstanceRecord playing;
    private InstanceRecord closed;
    /** As if it were on another disk, so that its own file can be changed. */
    private InstanceRecord external;

    @BeforeEach
    void setUp() throws IOException {
        hub = new HubFolder(temp.resolve("hub"));
        packs = new Packs(hub, (source, target) -> {
            if (source.toString().contains("Externa") || target.toString().contains("Externa")) {
                throw new FileSystemException("another disk");
            }
            Files.createLink(target, source);
        }, Screenshots::copy);
        playing = instance("Jugando");
        closed = instance("Cerrada");
        external = instance("Externa");
        Files.createDirectories(folder(playing));
        Files.write(folder(playing).resolve("A.zip"), PacksTest.zip("1"));
        Files.write(folder(playing).resolve("B.zip"), PacksTest.zip("b"));
        sync(true);
        sync(true);
        for (InstanceRecord instance : List.of(playing, closed, external)) {
            assertEquals(List.of("A.zip", "B.zip"), names(folder(instance)));
        }
        assertTrue(Files.isSameFile(folder(playing).resolve("A.zip"), folder(closed).resolve("A.zip")));
    }

    private InstanceRecord instance(String name) throws IOException {
        return new Instances(hub).connect(Files.createDirectories(temp.resolve(name)), 5023);
    }

    private static Path folder(InstanceRecord instance) {
        return Path.of(instance.path, "resourcepacks");
    }

    private void sync(boolean open) throws IOException {
        packs.sync(playing, () -> open);
        packs.sync(closed, () -> false);
        packs.sync(external, () -> false);
    }

    private static List<String> names(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> !name.equals(".blizzard.json"))
                    .sorted().toList();
        }
    }

    private static String content(ZipFile zip) throws IOException {
        return new String(zip.getInputStream(zip.getEntry("pack.mcmeta")).readAllBytes(), StandardCharsets.UTF_8);
    }

    private static String content(Path file) throws IOException {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            return content(zip);
        }
    }

    private void settled(String... names) throws IOException {
        for (int i = 0; i < 3; i++) {
            sync(false);
        }
        for (Path folder : List.of(folder(playing), folder(closed), folder(external), hub.packs())) {
            assertEquals(List.of(names), names(folder), folder.toString());
        }
    }

    @Test
    void deletedWhileItIsOpen() throws IOException {
        try (ZipFile game = new ZipFile(folder(playing).resolve("A.zip").toFile())) {
            packs.delete(packs.list().get(0));
            for (int i = 0; i < 3; i++) {
                sync(true);
                assertEquals(List.of("B.zip"), packs.list().stream().map(Pack::name).toList());
            }
            assertTrue(names(folder(playing)).contains("A.zip"));
            assertEquals("1", content(game));
        }
        settled("B.zip");
        assertEquals(List.of("A.zip"), names(hub.deletedPacks()));
    }

    @Test
    void restoredWhileItIsOpen() throws IOException {
        try (ZipFile game = new ZipFile(folder(playing).resolve("A.zip").toFile())) {
            Packs.Deleted deleted = packs.delete(packs.list().get(0));
            sync(true);
            packs.restore(deleted);
            assertEquals(2, packs.list().size());
            sync(true);
            assertEquals("1", content(game));
        }
        settled("A.zip", "B.zip");
    }

    @Test
    void changedWhileItIsOpen() throws IOException {
        Path file = folder(external).resolve("A.zip");
        try (ZipFile game = new ZipFile(folder(playing).resolve("A.zip").toFile())) {
            Files.delete(file);
            Files.write(file, PacksTest.zip("nuevo"));
            for (int i = 0; i < 3; i++) {
                sync(true);
            }
            assertEquals("1", content(game));
            assertEquals("nuevo", content(file));
        }
        settled("A.zip", "B.zip");
        for (InstanceRecord instance : List.of(playing, closed, external)) {
            assertEquals("nuevo", content(folder(instance).resolve("A.zip")));
        }
    }

    @Test
    void renamedWhileItIsOpen() throws IOException {
        try (ZipFile game = new ZipFile(folder(playing).resolve("A.zip").toFile())) {
            Files.move(folder(external).resolve("A.zip"), folder(external).resolve("Z.zip"));
            for (int i = 0; i < 3; i++) {
                sync(true);
            }
            assertEquals("1", content(game));
            assertTrue(names(folder(external)).contains("Z.zip"));
        }
        settled("B.zip", "Z.zip");
        assertFalse(Files.exists(hub.deletedPacks()));
    }
}
