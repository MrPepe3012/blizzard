package dev.blizzard.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.OptionsSync;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs the program as Prism does, in a process of its own. */
class SyncCommandTest {
    private static final String OPTIONS = "version:1343\nfov:0.0\nkey_key.jump:57\n";

    @TempDir
    private Path temp;
    private HubFolder hub;
    private Path old;

    @BeforeEach
    void setUp() throws IOException {
        hub = new HubFolder(temp.resolve("hub"));
        Path recent = Files.createDirectories(temp.resolve("nueva"));
        Files.writeString(recent.resolve("options.txt"), "version:5023\nfov:0.5\nkey_key.jump:key.keyboard.j\n");
        OptionsSync.connect(hub, recent, 5023).save("nuevo");
        old = Files.createDirectories(temp.resolve("vieja 1.12/minecraft"));
        Files.writeString(old.resolve("options.txt"), OPTIONS);
    }

    private String run(Path gameDir) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
                System.getProperty("java.class.path"), "dev.blizzard.app.SyncCommand", "pre").redirectErrorStream(true);
        builder.environment().put("BLIZZARD_HOME", hub.root().toString());
        if (gameDir != null) {
            builder.environment().put("INST_MC_DIR", gameDir.toString());
        }
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes());
        assertTrue(process.waitFor(1, TimeUnit.SECONDS));
        assertEquals(0, process.exitValue(), output);
        return output;
    }

    private String options() throws IOException {
        return Files.readString(old.resolve("options.txt"));
    }

    @Test
    void loadsTheLatestSave() throws Exception {
        new Instances(hub).connect(old, 1343);
        String output = run(old);
        assertEquals("version:1343\nfov:0.5\nkey_key.jump:57\n", options());
        assertTrue(output.contains("nuevo"), output);
    }

    @Test
    void ignoresInstancesThatAreNotConnected() throws Exception {
        run(old);
        assertEquals(OPTIONS, options());
        new Instances(hub).connect(old, 1343);
        OptionsSync.open(hub, old).orElseThrow().setLoadsOnStart(false);
        run(old);
        assertEquals(OPTIONS, options());
    }

    @Test
    void succeedsWithoutAnInstance() throws Exception {
        run(null);
        run(temp.resolve("no existe"));
    }

    @Test
    void succeedsWhenTheFolderCannotBeUsed() throws Exception {
        new Instances(hub).connect(old, 1343);
        Files.move(hub.root(), temp.resolve("aside"));
        Files.writeString(hub.root(), "");
        run(old);
        assertEquals(OPTIONS, options());
    }

    @Test
    void doesNotWaitForeverForAnotherProgram() throws Exception {
        new Instances(hub).connect(old, 1343);
        try (FileChannel channel = FileChannel.open(hub.root().resolve(".lock"), StandardOpenOption.WRITE)) {
            channel.lock();
            long start = System.nanoTime();
            run(old);
            assertTrue(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(10));
        }
        assertEquals(OPTIONS, options());
    }
}
