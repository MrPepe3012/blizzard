package dev.blizzardmod.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModuleStoreTest {
    private static final class NumberModule extends Module {
        private int number = 1;

        NumberModule(String id) {
            super(id, true);
        }

        @Override
        protected void read(JsonObject saved) {
            number = saved.get("number").getAsInt();
        }

        @Override
        protected void write(JsonObject saved) {
            saved.addProperty("number", number);
        }
    }

    @TempDir
    private Path directory;
    private Path file;
    private Path backup;
    private final NumberModule first = new NumberModule("first");
    private final NumberModule second = new NumberModule("second");
    private ModuleStore store;

    @BeforeEach
    void createStore() {
        file = directory.resolve("settings.json");
        backup = directory.resolve("settings.json.bak");
        store = new ModuleStore(file, List.of(first, second));
    }

    @Test
    void restoresWhatWasSaved() {
        first.number = 7;
        second.setEnabled(false);
        store.save();
        first.number = 1;
        second.setEnabled(true);

        store.load();

        assertEquals(7, first.number);
        assertFalse(second.enabled());
        assertFalse(Files.exists(backup));
    }

    @Test
    void anInvalidModuleDoesNotAffectTheNextOnes() throws IOException {
        Files.writeString(file, """
                {"first": {"number": "many"}, "second": {"enabled": false, "number": 9}}""");

        store.load();

        assertEquals(1, first.number);
        assertEquals(9, second.number);
        assertFalse(second.enabled());
    }

    @Test
    void keepsACopyWhenAModuleIsInvalid() throws IOException {
        String text = """
                {"first": {"number": "many"}, "second": {"number": 9}}""";
        assertCopyIsKept(text);
    }

    @Test
    void keepsACopyWhenAModuleIsNotAnObject() throws IOException {
        assertCopyIsKept("""
                {"first": 5, "second": {"number": 9}}""");
    }

    @Test
    void keepsACopyWhenTheFileIsNotJson() throws IOException {
        assertCopyIsKept("{\"first\": {\"number\": 7");
    }

    private void assertCopyIsKept(String text) throws IOException {
        Files.writeString(file, text);

        store.load();
        store.save();

        assertEquals(text, Files.readString(backup));
    }
}
