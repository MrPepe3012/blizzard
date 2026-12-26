package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HubFolderTest {
    @TempDir
    private Path temp;

    @Test
    void isInApplicationDataOnWindows() throws IOException {
        Map<String, String> env = Map.of("APPDATA", temp.toString());
        assertEquals(temp.resolve("Blizzard"), HubFolder.locate(env, "Windows 11", temp.resolve("home")).root());
    }

    @Test
    void isInTheUsersDataOnLinux() throws IOException {
        assertEquals(temp.resolve(".local/share/blizzard"), HubFolder.locate(Map.of(), "Linux", temp).root());
    }

    @Test
    void canBeMovedElsewhere() throws IOException {
        Path elsewhere = temp.resolve("otro disco");
        HubFolder.write(temp.resolve(".local/share/blizzard/location.txt"), elsewhere + "\n");
        assertEquals(elsewhere, HubFolder.locate(Map.of(), "Linux", temp).root());
    }

    @Test
    void environmentVariableWins() throws IOException {
        HubFolder.write(temp.resolve(".local/share/blizzard/location.txt"), temp.resolve("otro").toString());
        Map<String, String> env = Map.of("BLIZZARD_HOME", temp.resolve("pruebas").toString());
        assertEquals(temp.resolve("pruebas"), HubFolder.locate(env, "Linux", temp).root());
    }

    @Test
    void writingReplacesTheFileAndLeavesNothingElse() throws IOException {
        Path file = temp.resolve("a/b.txt");
        HubFolder.write(file, "uno");
        HubFolder.write(file, "dós");
        assertEquals("dós", Files.readString(file));
        try (var files = Files.list(file.getParent())) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void failsInsteadOfWritingWhereAFileIsInTheWay() throws IOException {
        Path file = Files.writeString(temp.resolve("archivo"), "");
        assertThrows(IOException.class, () -> new HubFolder(file).locked(() -> null));
    }

    @Test
    void theFileIsNeverMissingWhileItIsReplaced() throws Exception {
        Path file = temp.resolve("options.txt");
        HubFolder.write(file, "uno");
        AtomicBoolean writing = new AtomicBoolean(true);
        try (ExecutorService reader = Executors.newSingleThreadExecutor()) {
            Future<Integer> missing = reader.submit(() -> {
                int count = 0;
                while (writing.get()) {
                    if (Files.notExists(file)) {
                        count++;
                    }
                }
                return count;
            });
            for (int i = 0; i < 500; i++) {
                HubFolder.write(file, "dos");
            }
            writing.set(false);
            assertEquals(0, missing.get());
        }
    }
}
