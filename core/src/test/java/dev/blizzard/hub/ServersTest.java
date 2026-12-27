package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServersTest {
    @TempDir
    private Path temp;
    private HubFolder hub;
    private Servers servers;
    private InstanceRecord pvp;
    private InstanceRecord survival;

    @BeforeEach
    void setUp() throws IOException {
        hub = new HubFolder(temp.resolve("hub"));
        servers = new Servers(hub);
        pvp = instance("PvP");
        survival = instance("Survival");
    }

    private InstanceRecord instance(String name) throws IOException {
        return new Instances(hub).connect(Files.createDirectories(temp.resolve(name).resolve(".minecraft")), 5023);
    }

    private static Path file(InstanceRecord instance) {
        return Path.of(instance.path, "servers.dat");
    }

    private static Map<String, Object> entry(String address) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("name", address.toUpperCase());
        entry.put("ip", address);
        return entry;
    }

    private static void writeEntries(InstanceRecord instance, List<Map<String, Object>> entries) throws IOException {
        Files.write(file(instance), Nbt.write(Map.of("servers", new Nbt.Items((byte) 10, new ArrayList<>(entries)))));
    }

    /** Writes the list as the game does. */
    private static void write(InstanceRecord instance, String... addresses) throws IOException {
        writeEntries(instance, Stream.of(addresses).map(ServersTest::entry).toList());
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> entries(InstanceRecord instance) throws IOException {
        Nbt.Items items = (Nbt.Items) Nbt.read(Files.readAllBytes(file(instance))).get("servers");
        return items.values().stream().map(item -> (Map<String, Object>) item).toList();
    }

    private static List<String> has(InstanceRecord instance) throws IOException {
        return entries(instance).stream().map(entry -> (String) entry.get("ip")).toList();
    }

    private static List<String> addresses(List<Server> servers) {
        return servers.stream().map(Server::address).toList();
    }

    private List<String> common() throws IOException {
        return addresses(servers.list());
    }

    private List<String> deleted() throws IOException {
        return servers.deleted().stream().map(deleted -> deleted.server().address()).toList();
    }

    private void syncAll() throws IOException {
        for (int i = 0; i < 2; i++) {
            servers.sync(pvp, () -> false);
            servers.sync(survival, () -> false);
        }
    }

    private List<Path> backups() throws IOException {
        Path folder = hub.root().resolve("backups/servers");
        if (!Files.exists(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.sorted().toList();
        }
    }

    @Test
    void joinsTheLists() throws IOException {
        write(pvp, "a", "b");
        write(survival, "b", "c");
        byte[] original = Files.readAllBytes(file(survival));
        syncAll();
        assertEquals(List.of("a", "b", "c"), common());
        assertEquals(List.of("a", "b", "c"), has(pvp));
        assertEquals(List.of("a", "b", "c"), has(survival));
        assertEquals(List.of("a", "b", "c"), addresses(servers.sync(pvp, () -> false)));
        assertArrayEquals(original, Files.readAllBytes(backups().stream()
                .filter(file -> file.toString().contains("Survival")).findFirst().orElseThrow()));
    }

    @Test
    void nothingToShare() throws IOException {
        assertEquals(List.of(), servers.sync(pvp, () -> false));
        assertFalse(Files.exists(file(pvp)));
        assertEquals(List.of(), servers.list());
        assertEquals(List.of(), servers.deleted());
        write(survival, "a");
        syncAll();
        assertEquals(List.of("a"), has(pvp));
    }

    @Test
    void changesReachTheOthers() throws IOException {
        write(pvp, "a", "b", "c");
        syncAll();
        write(pvp, "c", "a", "x");
        syncAll();
        assertEquals(List.of("c", "a", "x"), has(survival));
        assertEquals(List.of("b"), deleted());
        write(survival);
        write(survival, "c", "x");
        syncAll();
        assertEquals(List.of("c", "x"), has(pvp));
    }

    @Test
    void theLastOneCanBeDeleted() throws IOException {
        write(pvp, "a");
        syncAll();
        write(pvp);
        syncAll();
        assertEquals(List.of(), has(survival));
        assertEquals(List.of("a"), deleted());
    }

    @Test
    void missingOrDamagedIsNotDeleted() throws IOException {
        write(pvp, "a", "b");
        syncAll();
        byte[] whole = Files.readAllBytes(file(pvp));
        int copies = backups().size();
        for (byte[] content : List.of(new byte[0], Arrays.copyOf(whole, whole.length / 2),
                "otra cosa".getBytes(StandardCharsets.UTF_8), Nbt.write(Map.of("other", 1)))) {
            Files.write(file(pvp), content);
            // While the game is open it stays as it is.
            servers.sync(pvp, () -> true);
            assertArrayEquals(content, Files.readAllBytes(file(pvp)));
            syncAll();
            assertEquals(List.of("a", "b"), has(pvp));
            assertEquals(List.of("a", "b"), has(survival));
            assertArrayEquals(content, Files.readAllBytes(backups().get(copies++)));
        }
        Files.delete(file(pvp));
        servers.sync(pvp, () -> true);
        assertFalse(Files.exists(file(pvp)));
        syncAll();
        assertEquals(List.of("a", "b"), has(pvp));
        assertEquals(List.of(), deleted());
    }

    @Test
    void manyAtOnceComeBack() throws IOException {
        write(pvp, "a", "b", "c", "d", "e");
        syncAll();
        write(pvp, "a", "b", "x");
        // Before the game was opened.
        Files.setLastModifiedTime(file(pvp), FileTime.from(Instant.now().minusSeconds(120)));
        servers.sync(pvp, () -> true);
        assertEquals(List.of("a", "b", "x"), has(pvp));
        assertEquals(6, common().size());
        syncAll();
        assertEquals(6, has(pvp).size());
        assertEquals(6, has(survival).size());
        assertEquals(List.of(), deleted());

        write(pvp, "a", "b", "x", "c", "d");
        syncAll();
        assertEquals(List.of("a", "b", "x", "c", "d"), has(survival));
        assertEquals(List.of("e"), deleted());
    }

    /** Without the mod, Blizzard looks from time to time, and the player may have deleted several since. */
    @Test
    void severalDeletedInAnOpenGameAreDeleted() throws IOException {
        write(pvp, "a", "b", "c", "d");
        syncAll();
        write(survival, "a", "d");
        servers.sync(survival, () -> true);
        syncAll();
        assertEquals(List.of("a", "d"), has(pvp));
        assertEquals(List.of("a", "d"), has(survival));
        assertEquals(2, servers.deleted().size());

        // Something else had changed the file before the game was opened.
        write(survival, "x");
        Files.setLastModifiedTime(file(survival), FileTime.from(Instant.now().minusSeconds(120)));
        servers.sync(survival, () -> true);
        syncAll();
        assertEquals(Set.of("a", "d", "x"), Set.copyOf(has(pvp)));
    }

    /** The first time may be long after it was added. */
    @Test
    void keepsACopyBeforeTheFirstChange() throws IOException {
        write(pvp, "a");
        servers.sync(pvp, () -> false);
        assertEquals(List.of(), backups());
        byte[] original = Files.readAllBytes(file(pvp));
        servers.add(new Server("B", "b", null, null));
        servers.sync(pvp, () -> false);
        assertEquals(1, backups().size());
        assertArrayEquals(original, Files.readAllBytes(backups().get(0)));
        servers.add(new Server("C", "c", null, null));
        servers.sync(pvp, () -> false);
        assertEquals(1, backups().size());
    }

    @Test
    void aFolderWithoutNewsReceivesManyDeletions() throws IOException {
        write(pvp, "a", "b", "c", "d");
        syncAll();
        for (Server server : servers.list().subList(1, 4)) {
            servers.delete(server);
        }
        syncAll();
        assertEquals(List.of("a"), has(pvp));
        assertEquals(List.of("a"), has(survival));
    }

    @Test
    void twoOpenGames() throws IOException {
        write(pvp, "a", "b", "c");
        syncAll();
        List<Server> pvpScreen = servers.sync(pvp, () -> false);
        List<Server> survivalScreen = servers.sync(survival, () -> false);
        write(pvp, "a", "b", "c", "x");
        servers.send(pvp, pvpScreen);
        assertEquals(List.of("a", "b", "c", "x"), common());
        // This screen has not seen the new one.
        write(survival, "c", "a", "b");
        servers.send(survival, survivalScreen);
        assertEquals(List.of("c", "x", "a", "b"), common());
        write(survival, "c", "a");
        servers.send(survival, servers.sync(survival, () -> true));
        assertEquals(List.of("c", "x", "a"), common());
        assertEquals(List.of("c", "a"), has(survival));
        syncAll();
        assertEquals(List.of("c", "x", "a"), has(survival));
        assertEquals(List.of("c", "x", "a"), has(pvp));
    }

    /** The app may look at the folder while an old screen is still open. */
    @Test
    void anOldScreenDeletesNothing() throws IOException {
        write(pvp, "a", "b");
        syncAll();
        List<Server> screen = servers.sync(pvp, () -> false);
        servers.add(new Server("X", "x", null, null));
        servers.sync(pvp, () -> false);
        assertEquals(List.of("a", "b", "x"), has(pvp));
        write(pvp, "b", "a");
        servers.send(pvp, screen);
        assertEquals(List.of("b", "x", "a"), common());
    }

    @Test
    void aScreenMayDeleteSeveral() throws IOException {
        write(pvp, "a", "b", "c");
        syncAll();
        List<Server> screen = servers.sync(pvp, () -> false);
        write(pvp, "a");
        servers.send(pvp, screen);
        syncAll();
        assertEquals(List.of("a"), has(survival));
        assertEquals(List.of("c", "b"), deleted());
    }

    @Test
    void keepsWhatIsOfEachFolder() throws IOException {
        Map<String, Object> known = entry("a");
        known.put("hidden", (byte) 0);
        known.put("icon", "pvp");
        known.put("acceptedCodeOfConduct", 7);
        known.put("fromAMod", new Nbt.Items((byte) 8, List.of("x")));
        Map<String, Object> hidden = entry("direct");
        hidden.put("hidden", (byte) 1);
        Map<String, Object> alsoHidden = entry("b");
        alsoHidden.put("hidden", (byte) 1);
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("other", 5);
        root.put("servers", new Nbt.Items((byte) 10, List.of(known, hidden, alsoHidden)));
        Files.write(file(pvp), Nbt.write(root));
        Map<String, Object> theirs = entry("a");
        theirs.put("icon", "survival");
        Map<String, Object> withIcon = entry("b");
        withIcon.put("icon", "b");
        withIcon.put("acceptTextures", (byte) 1);
        withIcon.put("acceptedCodeOfConduct", 9);
        writeEntries(survival, List.of(theirs, withIcon));
        syncAll();

        assertEquals(List.of("a", "b"), common());
        assertEquals(List.of("a", "b", "direct"), has(pvp));
        assertEquals(List.of("a", "b"), has(survival));
        assertEquals(5, Nbt.read(Files.readAllBytes(file(pvp))).get("other"));
        assertEquals(known, entries(pvp).get(0));
        assertEquals(hidden, entries(pvp).get(2));
        assertEquals("survival", entries(survival).get(0).get("icon"));
        // It arrives as shared, although it had been used in Direct Connection.
        Map<String, Object> arrived = entries(pvp).get(1);
        assertEquals("b", arrived.get("icon"));
        assertEquals((byte) 1, arrived.get("acceptTextures"));
        assertEquals((byte) 0, arrived.get("hidden"));
        assertFalse(arrived.containsKey("acceptedCodeOfConduct"));

        // Asking again also reaches the others.
        withIcon.remove("acceptTextures");
        writeEntries(survival, List.of(theirs, withIcon));
        syncAll();
        assertFalse(entries(pvp).get(1).containsKey("acceptTextures"));
    }

    @Test
    void keepsWhatArrivedWhileClosed() throws IOException {
        write(pvp, "a");
        syncAll();
        write(pvp, "a", "b");
        servers.add(new Server("C", "c", null, null));
        assertEquals(3, servers.sync(pvp, () -> false).size());
        assertEquals(3, has(pvp).size());
        assertEquals(3, common().size());
    }

    @Test
    void onlyWritesWhenItChanges() throws IOException {
        write(pvp, "a", "b");
        syncAll();
        FileTime old = FileTime.from(Instant.parse("2020-01-01T00:00:00Z"));
        List<Path> files;
        try (Stream<Path> found = Files.walk(temp)) {
            files = found.filter(path -> path.toString().endsWith(".dat")).toList();
        }
        for (Path path : files) {
            Files.setLastModifiedTime(path, old);
        }
        syncAll();
        servers.sync(pvp, () -> fail("There is nothing to write"));
        for (Path path : files) {
            assertEquals(old, Files.getLastModifiedTime(path), path.toString());
        }
        servers.add(new Server("X", "x", null, null));
        servers.sync(pvp, () -> true);
        assertEquals(old, Files.getLastModifiedTime(file(pvp)));
    }

    /** Otherwise the app would wait for each folder while another program is busy. */
    @Test
    void doesNotWaitWithoutNews() throws Exception {
        servers.sync(survival, () -> false);
        write(pvp, "a", "b");
        syncAll();
        servers.add(new Server("X", "x", null, null));
        servers.sync(survival, () -> false);
        servers.sync(pvp, () -> true);
        Thread other = new Thread(() -> {
            try {
                // It is waiting for its game to be closed.
                servers.sync(pvp, () -> true);
                servers.sync(survival, () -> false);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
        boolean done = hub.locked(() -> {
            other.start();
            try {
                other.join(3000);
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
            return !other.isAlive();
        });
        assertTrue(done);
    }

    @Test
    void turningItOnAgainDeletesNothing() throws IOException {
        write(pvp, "a", "b", "c");
        syncAll();
        servers.forget(pvp);
        write(pvp, "a", "x");
        servers.delete(servers.list().get(2));
        syncAll();
        assertEquals(List.of("a", "x", "b"), has(pvp));
        assertEquals(List.of("a", "x", "b"), has(survival));
    }

    @Test
    void survivesWithoutItsOwnFiles() throws IOException {
        write(pvp, "a", "b", "c");
        syncAll();
        Path common = hub.root().resolve("servers/servers.dat");
        Files.writeString(common, "estropeado");
        syncAll();
        assertEquals(List.of("a", "b", "c"), has(pvp));
        assertEquals(List.of("a", "b", "c"), common());
        Files.delete(common);
        assertEquals(List.of(), common());
        syncAll();
        assertEquals(List.of("a", "b", "c"), has(survival));
        assertEquals(List.of("a", "b", "c"), common());
        Files.writeString(hub.root().resolve("servers/" + pvp.id + ".dat"), "estropeado");
        Files.writeString(hub.root().resolve("servers/deleted.dat"), "estropeado");
        assertEquals(List.of(), deleted());
        syncAll();
        assertEquals(List.of("a", "b", "c"), has(pvp));
    }

    @Test
    void changesFromTheApp() throws IOException {
        write(pvp, "a", "b", "c");
        syncAll();
        Server a = servers.list().get(0);
        servers.edit(a, new Server("Nuevo", "a2", true, null));
        servers.move(servers.list().get(2), -1);
        servers.move(servers.list().get(0), -1);
        syncAll();
        assertEquals(List.of("a2", "c", "b"), has(survival));
        assertEquals("Nuevo", entries(pvp).get(0).get("name"));
        assertEquals((byte) 1, entries(pvp).get(0).get("acceptTextures"));
        assertEquals(List.of(), deleted());
        assertThrows(IOException.class, () -> servers.edit(a, a));
        assertThrows(IOException.class, () -> servers.delete(a));

        Server c = servers.list().get(1);
        int place = servers.delete(c);
        assertEquals(List.of("c"), deleted());
        syncAll();
        assertEquals(List.of("a2", "b"), has(pvp));
        servers.restore(c, place);
        syncAll();
        assertEquals(List.of("a2", "c", "b"), has(pvp));
        assertEquals(List.of(), deleted());

        servers.delete(c);
        servers.restore(servers.deleted().get(0).server(), Integer.MAX_VALUE);
        assertEquals(List.of("a2", "b", "c"), common());
        // It has been added again from the game in the meantime.
        servers.delete(c);
        servers.add(new Server("C", "C:25565", null, null));
        assertEquals(List.of(), deleted());
        servers.restore(c, 0);
        assertEquals(3, common().size());
    }

    @Test
    void undoesWithTheSameAddressTwice() throws IOException {
        servers.add(new Server("Uno", "a", null, null));
        servers.add(new Server("Dos", "a", null, null));
        Server first = servers.list().get(0);
        int place = servers.delete(first);
        assertEquals(List.of("Dos"), servers.list().stream().map(Server::name).toList());
        servers.restore(first, place);
        assertEquals(List.of("Uno", "Dos"), servers.list().stream().map(Server::name).toList());
    }

    @Test
    void emptiesTheTrash() throws IOException {
        write(pvp, "a", "b");
        syncAll();
        servers.delete(servers.list().get(0));
        servers.emptyTrash(Instant.now().minusSeconds(60));
        assertEquals(List.of("a"), deleted());
        servers.emptyTrash(Instant.now().plusSeconds(60));
        assertEquals(List.of(), deleted());
    }
}
