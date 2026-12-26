package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StateStoreTest {
    private static final OptionsFile OPTIONS = OptionsFile.parse("version:5023\nfov:0.5\n");

    @TempDir
    private Path root;
    private StateStore store;
    private InstanceRecord a;
    private InstanceRecord b;

    @BeforeEach
    void setUp() {
        store = new StateStore(new HubFolder(root));
        a = instance("a", "Instancia A");
        b = instance("b", "Instancia B");
    }

    private static InstanceRecord instance(String id, String name) {
        InstanceRecord record = new InstanceRecord();
        record.id = id;
        record.name = name;
        return record;
    }

    @Test
    void readsBackWhatWasSaved() throws IOException {
        SavedState saved = store.save("PvP «ñ»", a, OPTIONS, false);
        SavedState found = store.find(saved.id()).orElseThrow();
        assertEquals(saved, found);
        assertEquals("PvP «ñ»", found.name());
        assertEquals("Instancia A", found.instanceName());
        assertEquals(OPTIONS, store.read(found));
    }

    @Test
    void ordersSavesEvenWithTheSameTime() throws IOException {
        SavedState first = store.save("1", a, OPTIONS, false);
        SavedState second = store.save("2", a, OPTIONS, false);
        assertTrue(second.order() > first.order());
        assertEquals(List.of(second, first), store.list());
    }

    @Test
    void aSaveIsNewerThanADeletedOne() throws IOException {
        SavedState deleted = store.save("1", a, OPTIONS, false);
        Files.delete(root.resolve("options/" + deleted.id() + ".json"));
        Files.delete(root.resolve("options/" + deleted.id() + ".txt"));
        assertTrue(store.save("2", a, OPTIONS, false).order() >= deleted.order());
        assertTrue(store.save("3", a, OPTIONS, false).order() > deleted.order());
    }

    @Test
    void skipsDamagedStates() throws IOException {
        SavedState good = store.save("bueno", a, OPTIONS, false);
        SavedState cut = store.save("cortado", a, OPTIONS, false);
        SavedState incomplete = store.save("sin opciones", a, OPTIONS, false);
        Files.writeString(root.resolve("options/" + cut.id() + ".json"), "{\"id\": \"x");
        Files.delete(root.resolve("options/" + incomplete.id() + ".txt"));
        Files.writeString(root.resolve("options/empty.json"), "{}");
        Files.writeString(root.resolve("options/empty.txt"), "");
        assertEquals(List.of(good), store.list());
    }

    @Test
    void keepsTenAutomaticStatesPerInstance() throws IOException {
        SavedState save = store.save("mío", a, OPTIONS, false);
        SavedState other = store.save("de B", b, OPTIONS, true);
        List<SavedState> automatic = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            automatic.add(0, store.save("auto " + i, a, OPTIONS, true));
        }
        List<SavedState> expected = new ArrayList<>(automatic.subList(0, 10));
        expected.add(other);
        expected.add(save);
        assertEquals(expected, store.list());
        try (var files = Files.list(root.resolve("options"))) {
            assertEquals(24, files.count());
        }
    }

    @Test
    void latestSaveIgnoresAutomaticStates() throws IOException {
        assertTrue(store.latestSave().isEmpty());
        SavedState save = store.save("mío", a, OPTIONS, false);
        store.save("auto", a, OPTIONS, true);
        assertEquals(save, store.latestSave().orElseThrow());
    }

    @Test
    void concurrentSavesGetDifferentOrders() throws Exception {
        try (var threads = Executors.newFixedThreadPool(8)) {
            List<Future<SavedState>> saves = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                String name = "hilo " + i;
                saves.add(threads.submit(() -> new StateStore(new HubFolder(root)).save(name, a, OPTIONS, false)));
            }
            for (Future<SavedState> save : saves) {
                save.get();
            }
        }
        assertEquals(8, store.list().stream().map(SavedState::order).distinct().count());
    }

    @Test
    void skipsStatesWhoseOptionsCannotBeRead() throws IOException {
        SavedState good = store.save("bueno", a, OPTIONS, false);
        SavedState empty = store.save("vacío", a, OPTIONS, false);
        SavedState garbled = store.save("ilegible", a, OPTIONS, false);
        Files.writeString(root.resolve("options/" + empty.id() + ".txt"), "");
        Files.write(root.resolve("options/" + garbled.id() + ".txt"), new byte[] {(byte) 0xFF, (byte) 0xFE, ':', 0});
        assertEquals(List.of(good), store.list());
        assertEquals(good, store.latestSave().orElseThrow());
    }
}
