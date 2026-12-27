package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
}
