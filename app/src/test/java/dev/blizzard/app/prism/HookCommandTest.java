package dev.blizzard.app.prism;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HookCommandTest {
    private static final String PROGRAM = "C:\\Users\\José & Ángel\\AppData\\Local\\Blizzard\\Blizzard Sync.exe";

    /** Commandline::splitArgs of Prism Launcher. */
    static List<String> split(String command) {
        List<String> arguments = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        char quote = 0;
        for (int i = 0; i < command.length(); i++) {
            char c = command.charAt(i);
            if (quote != 0) {
                if (c == '\\' && i + 1 < command.length()
                        && (command.charAt(i + 1) == quote || command.charAt(i + 1) == '\\')) {
                    current.append(command.charAt(++i));
                } else if (c == quote) {
                    quote = 0;
                } else {
                    current.append(c);
                }
            } else if (Character.isWhitespace(c)) {
                if (!current.isEmpty()) {
                    arguments.add(current.toString());
                    current.setLength(0);
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else {
                current.append(c);
            }
        }
        if (!current.isEmpty()) {
            arguments.add(current.toString());
        }
        return arguments;
    }

    @Test
    void doesNothingWithoutTheProgram() {
        assertEquals(List.of("cmd", "/d", "/c", "if", "exist", PROGRAM, PROGRAM, "pre", "||", "exit",
                "0"),
                split(HookCommand.add("", PROGRAM).orElseThrow()));
    }

    @Test
    void runsAfterTheCommandOfTheUser() {
        assertEquals(List.of("cmd", "/d", "/c", "call", "C:\\mis cosas\\a.exe", "uno", "&&", "if", "exist", PROGRAM,
                PROGRAM, "pre", "||", "exit", "0"), split(HookCommand.add("\"C:\\mis cosas\\a.exe\" uno", PROGRAM).orElseThrow()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "\"C:\\mis cosas\\a.exe\"", "copia.bat uno \"dos tres\"", "a.exe $INST_NAME",
            "cmd /c dir"})
    void leavesTheCommandOfTheUserAsItWas(String original) {
        String added = HookCommand.add(original, PROGRAM).orElseThrow();
        assertTrue(HookCommand.contains(added, PROGRAM));
        assertEquals(original, HookCommand.remove(added));
        assertEquals(added, HookCommand.add(added, PROGRAM).orElseThrow());
        assertEquals(original, HookCommand.remove(original));
    }

    @Test
    void replacesThatOfAnotherFolder() {
        String old = HookCommand.add("a.exe", "D:\\Blizzard\\Blizzard Sync.exe").orElseThrow();
        assertEquals(HookCommand.add("a.exe", PROGRAM), HookCommand.add(old, PROGRAM));
    }

    /** The Windows command line would give these another meaning. */
    @ParameterizedTest
    @ValueSource(strings = {"a.exe & b", "a.exe 1>2", "a.exe %x%", "a.exe a^b", "a.exe | b", "a.exe <b",
            "C:/a/b.exe x", "\"C:/a b/c.exe\""})
    void doesNotTouchCommandsThatWouldChange(String original) {
        assertTrue(HookCommand.add(original, PROGRAM).isEmpty());
    }

    @Test
    void acceptsSlashesInArguments() {
        assertTrue(HookCommand.add("cmd /c dir C:/a", PROGRAM).isPresent());
    }
}
