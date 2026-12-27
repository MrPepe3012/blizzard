package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InstancesTest {
    @TempDir
    private Path temp;
    private Instances instances;

    @BeforeEach
    void setUp() {
        instances = new Instances(new HubFolder(temp.resolve("hub")));
    }

    private Path gameDir(String instance, String config) throws IOException {
        Path gameDir = Files.createDirectories(temp.resolve(instance).resolve("minecraft"));
        if (config != null) {
            Files.writeString(temp.resolve(instance).resolve("instance.cfg"), config);
        }
        return gameDir;
    }

    @Test
    void usesTheNameInPrism() throws IOException {
        assertEquals("PvP 26.3",
                instances.connect(gameDir("carpeta", "[General]\niconKey=x\nname=PvP 26.3\n"), 5023).name);
    }

    @Test
    void readsQuotedAndEscapedNames() throws IOException {
        assertEquals("PvP, \"ñu\"",
                instances.connect(gameDir("carpeta", "[General]\nname=\"PvP, \\\"\\xf1u\\\"\"\n"), 5023).name);
    }

    @Test
    void usesTheFolderNameWithoutPrism() throws IOException {
        assertEquals("carpeta", instances.connect(gameDir("carpeta", null), 5023).name);
        assertEquals("mi juego", instances.connect(Files.createDirectories(temp.resolve("x/mi juego")), 5023).name);
    }

    @Test
    void reconnectingKeepsTheRecord() throws IOException {
        Path gameDir = gameDir("a", null);
        InstanceRecord record = instances.connect(gameDir, 5023);
        assertTrue(record.loadOnStart);
        record.lastOrder = 7;
        record.lastState = "s";
        record.loadOnStart = false;
        instances.save(record);

        InstanceRecord again = instances.connect(gameDir, 5100);
        assertEquals(record.id, again.id);
        assertEquals(7, again.lastOrder);
        assertEquals("s", again.lastState);
        assertEquals(false, again.loadOnStart);
        assertEquals(5100, again.gameVersion);
    }

    @Test
    void movedInstanceKeepsTheRecord() throws IOException {
        InstanceRecord record = instances.connect(gameDir("a", null), 5023);
        record.lastOrder = 7;
        instances.save(record);
        Files.move(temp.resolve("a"), temp.resolve("b"));

        InstanceRecord moved = instances.connect(temp.resolve("b/minecraft"), 5023);
        assertEquals(record.id, moved.id);
        assertEquals(7, moved.lastOrder);
        assertEquals("b", moved.name);
    }

    @Test
    void copiedInstanceGetsItsOwnId() throws IOException {
        Path original = gameDir("a", null);
        InstanceRecord record = instances.connect(original, 5023);
        record.lastOrder = 7;
        instances.save(record);
        Path copy = gameDir("b", null);
        Files.createDirectories(copy.resolve("config"));
        Files.copy(original.resolve("config/blizzard-instance.json"), copy.resolve("config/blizzard-instance.json"));

        InstanceRecord copied = instances.connect(copy, 5023);
        assertNotEquals(record.id, copied.id);
        assertEquals(0, copied.lastOrder);
        assertEquals(copied.id, instances.connect(copy, 5023).id);
        assertEquals(7, instances.connect(original, 5023).lastOrder);
    }

    @Test
    void replacesADamagedRecord() throws IOException {
        Path gameDir = gameDir("a", null);
        InstanceRecord record = instances.connect(gameDir, 5023);
        Files.writeString(temp.resolve("hub/instances/" + record.id + ".json"), "{");
        assertEquals(record.id, instances.connect(gameDir, 5023).id);
        Files.writeString(temp.resolve("hub/instances/" + record.id + ".json"), "{\"path\": \"" + temp + "\"}");
        assertEquals(record.id, instances.connect(gameDir, 5023).id);
        Files.writeString(gameDir.resolve("config/blizzard-instance.json"), "{\"id\": \"../../fuera\"}");
        assertNotEquals("../../fuera", instances.connect(gameDir, 5023).id);
    }

    @Test
    void findingDoesNotRegister() throws IOException {
        Path gameDir = gameDir("a", null);
        assertTrue(instances.find(gameDir).isEmpty());
        assertFalse(Files.exists(gameDir.resolve("config")));
        assertFalse(Files.exists(temp.resolve("hub")));
        String id = instances.connect(gameDir, 5023).id;
        assertEquals(id, instances.find(gameDir).orElseThrow().id);
    }

    @Test
    void aCopyIsNotFound() throws IOException {
        Path original = gameDir("a", null);
        instances.connect(original, 5023);
        Path copy = gameDir("b", null);
        Files.createDirectories(copy.resolve("config"));
        Files.copy(original.resolve("config/blizzard-instance.json"), copy.resolve("config/blizzard-instance.json"));
        assertTrue(instances.find(copy).isEmpty());
    }

    @Test
    void updatesWhatIsInTheFile() throws IOException {
        InstanceRecord stale = instances.connect(gameDir("a", null), 5023);
        instances.update(stale, record -> record.lastOrder = 7);
        InstanceRecord updated = instances.update(stale, record -> record.loadOnStart = false);
        assertEquals(7, updated.lastOrder);
        assertFalse(updated.loadOnStart);
    }

    @Test
    void unreadableSecondaryFilesAreIgnored() throws IOException {
        Path gameDir = gameDir("a", null);
        Files.createDirectories(gameDir.resolve("config"));
        Files.write(gameDir.resolve("config/blizzard-instance.json"), new byte[] {(byte) 0xFF});
        Files.createDirectories(temp.resolve("a/instance.cfg"));
        assertEquals("a", instances.connect(gameDir, 5023).name);
    }

    @Test
    void listsAndRemovesInstances() throws IOException {
        InstanceRecord one = instances.connect(gameDir("uno", null), 5023);
        InstanceRecord two = instances.connect(gameDir("Dos", null), 5023);
        Files.writeString(temp.resolve("hub/instances/dañado.json"), "{");
        Files.writeString(temp.resolve("hub/instances/vacío.json"), "{}");
        assertEquals(List.of("Dos", "uno"), instances.list().stream().map(known -> known.name).toList());
        instances.remove(one);
        assertEquals(List.of(two.id), instances.list().stream().map(known -> known.id).toList());
        assertTrue(instances.find(temp.resolve("uno/minecraft")).isEmpty());
        assertTrue(Files.exists(temp.resolve("uno/minecraft")));
        instances.remove(one);
    }

    @Test
    void namesTheFolderOfTheOfficialLauncher() throws IOException {
        assertEquals("Minecraft", instances.connect(
                Files.createDirectories(temp.resolve("AppData/Roaming/.minecraft")), 5023).name);
    }
}
