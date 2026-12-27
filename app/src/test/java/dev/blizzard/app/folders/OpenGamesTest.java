package dev.blizzard.app.folders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class OpenGamesTest {
    /** Like Minecraft, which runs in its folder and keeps its log open. */
    public static final class Game {
        public static void main(String[] args) throws Exception {
            Files.createDirectories(Path.of("logs"));
            try (RandomAccessFile log = new RandomAccessFile("logs/latest.log", "rw")) {
                log.writeBytes("Loading Minecraft 1.20.1 with Fabric Loader 0.15.0\n");
                System.out.println("ready");
                System.in.read();
            }
        }
    }

    @TempDir
    private Path temp;

    public static Process open(Path gameDir) throws IOException {
        Process process = new ProcessBuilder(ProcessHandle.current().info().command().orElseThrow(), "-cp",
                System.getProperty("java.class.path"), Game.class.getName()).directory(gameDir.toFile()).start();
        assertEquals("ready", process.inputReader().readLine());
        return process;
    }

    @Test
    void knowsWhichGameIsOpen() throws Exception {
        Path one = Files.createDirectories(temp.resolve("uno/.minecraft"));
        Path other = Files.createDirectories(temp.resolve("otro/.minecraft/logs")).getParent();
        Files.writeString(other.resolve("logs/latest.log"), "x");
        OpenGames games = new OpenGames();
        Process process = open(one);
        try {
            assertTrue(games.isOpen(one));
            assertFalse(games.isOpen(other));
        } finally {
            process.getOutputStream().close();
            process.waitFor();
        }
        assertFalse(games.isOpen(one));
        assertFalse(games.isOpen(temp.resolve("no existe")));
        assertEquals("x", Files.readString(other.resolve("logs/latest.log")));
    }
}
