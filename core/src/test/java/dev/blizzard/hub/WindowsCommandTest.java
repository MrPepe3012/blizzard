package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** The command that Prism Launcher runs before each game must not stop it when Blizzard is no longer installed. */
@EnabledOnOs(OS.WINDOWS)
class WindowsCommandTest {
    @TempDir
    private Path temp;
    private Path program;
    private Path other;

    @BeforeEach
    void setUp() throws IOException {
        program = script("José Ángel & Co/Blizzard Sync.bat", 0);
        other = script("otro programa/mío.bat", 0);
    }

    /** Leaves its arguments in a file next to it. */
    private Path script(String name, int exitCode) throws IOException {
        Path file = temp.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "@echo off\r\necho [%~1][%~2]> \"%~dp0args.txt\"\r\nexit /b " + exitCode + "\r\n");
        return file;
    }

    private static String arguments(Path program) throws IOException {
        return Files.readString(program.resolveSibling("args.txt")).strip();
    }

    private static boolean ran(Path program) {
        return Files.exists(program.resolveSibling("args.txt"));
    }

    private int run(Object... before) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of("cmd", "/d", "/c"));
        for (Object part : before) {
            command.add(part.toString());
        }
        command.addAll(List.of("if", "exist", program.toString(), program.toString(), "pre", "||", "exit", "0"));
        return new ProcessBuilder(command).inheritIO().start().waitFor();
    }

    @Test
    void runsTheProgram() throws Exception {
        assertEquals(0, run());
        assertEquals("[pre][]", arguments(program));
    }

    @Test
    void succeedsWithoutTheProgram() throws Exception {
        Files.delete(program);
        assertEquals(0, run());
    }

    @Test
    void runsAnotherCommandFirst() throws Exception {
        assertEquals(0, run("call", other, "uno", "dos tres", "&&"));
        assertEquals("[uno][dos tres]", arguments(other));
        assertTrue(ran(program));
    }

    @Test
    void anotherCommandStillRunsWithoutTheProgram() throws Exception {
        Files.delete(program);
        assertEquals(0, run("call", other, "uno", "&&"));
        assertTrue(ran(other));
    }

    @Test
    void theOtherCommandCanStillStopTheGame() throws Exception {
        other = script("otro programa/falla.bat", 3);
        assertEquals(3, run("call", other, "&&"));
        assertFalse(ran(program));
    }

    @Test
    void aFailureOfTheProgramDoesNotStopTheGame() throws Exception {
        program = script("José Ángel & Co/Blizzard Sync.bat", 3);
        assertEquals(0, run());
        assertTrue(ran(program));
        assertEquals(0, run("call", other, "uno", "&&"));
    }
}
