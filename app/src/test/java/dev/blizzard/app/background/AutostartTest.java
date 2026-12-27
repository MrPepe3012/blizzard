package dev.blizzard.app.background;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.AppSettings;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AutostartTest {
    private static final String KEY = "Windows Registry Editor Version 5.00\r\n\r\n"
            + "[HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Run]\r\n";
    private static final String ON = KEY
            + "\"Blizzard\"=\"\\\"C:\\\\José Ángel\\\\Blizzard.exe\\\" --background\"\r\n";
    private static final String OFF = KEY + "\"Blizzard\"=-\r\n";

    @TempDir
    private Path temp;
    private final List<String> imported = new ArrayList<>();

    private Autostart autostart() {
        return new Autostart(new AppSettings(temp.resolve("app.json")), "C:\\José Ángel\\Blizzard.exe", imported::add);
    }

    @Test
    void isOnUntilTheUserTurnsItOff() throws IOException {
        assertTrue(autostart().isOn());
        autostart().apply();
        assertEquals(List.of(ON), imported);
        autostart().set(false);
        assertEquals(List.of(ON, OFF), imported);
        assertFalse(autostart().isOn());
        autostart().apply();
        assertEquals(List.of(ON, OFF), imported);
        autostart().set(true);
        assertTrue(autostart().isOn());
        assertEquals(List.of(ON, OFF, ON), imported);
    }

    @Test
    void remembersNothingIfItFails() {
        Autostart broken = new Autostart(new AppSettings(temp.resolve("app.json")), "x", text -> {
            throw new IOException("no");
        });
        assertThrows(IOException.class, () -> broken.set(false));
        assertTrue(broken.isOn());
    }
}
