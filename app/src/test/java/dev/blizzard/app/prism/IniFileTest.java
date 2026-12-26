package dev.blizzard.app.prism;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class IniFileTest {
    private static IniFile parse(String text) {
        return new IniFile(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String text(IniFile file) {
        return new String(file.bytes(), StandardCharsets.UTF_8);
    }

    @Test
    void readsWhatPrismWrites() {
        IniFile file = parse("[General]\nConfigVersion=1.3\nInstanceDir=D:/Juegos/Mis instancias\n"
                + "PreLaunchCommand=\"\\\"C:\\\\Program Files\\\\a.exe\\\" x;y\"\nname=A\\xf1o \\x65e5\nutf=ñu\n\n"
                + "[UI]\nname=otro\n");
        assertEquals(Optional.of("D:/Juegos/Mis instancias"), file.get("InstanceDir"));
        assertEquals(Optional.of("\"C:\\Program Files\\a.exe\" x;y"), file.get("PreLaunchCommand"));
        assertEquals(Optional.of("Año 日"), file.get("name"));
        assertEquals(Optional.of("ñu"), file.get("utf"));
        assertEquals(Optional.empty(), file.get("PostExitCommand"));
    }

    @Test
    void readsBackWhatItWrites() {
        for (String value : new String[] {"", "a b", "\"C:\\\\José Ángel\\\\x.exe\" pre", "a;b,c=d#e", "ñe日f", "\\x41"}) {
            for (String start : new String[] {"[General]\nConfigVersion=1.3\n", "InstanceType=OneSix\n"}) {
                assertEquals(Optional.of(value), parse(start).with("PreLaunchCommand", value).get("PreLaunchCommand"),
                        start);
            }
        }
    }

    /** Qt takes every hexadecimal digit that follows. */
    @Test
    void escapesDigitsAfterAnEscape() {
        assertEquals("[General]\nConfigVersion=1.3\na=\"\\xf1\\x65z\"\n",
                text(parse("[General]\nConfigVersion=1.3\n").with("a", "ñez")));
    }

    @Test
    void changesOneLineOnly() {
        String before = "[General]\r\nConfigVersion=1.3\r\nPreLaunchCommand=viejo\r\nraro=@ByteArray(\\0\\x1)\r\n\r\n[UI]\r\n"
                + "PreLaunchCommand=otro\r\n";
        assertEquals(before.replace("=viejo", "=\"nuevo\""),
                text(parse(before).with("PreLaunchCommand", "nuevo")));
        assertEquals(before.replace("PreLaunchCommand=viejo\r\n", ""), text(parse(before).without("PreLaunchCommand")));
        assertEquals(before, text(parse(before).without("noExiste")));
    }

    @Test
    void addsMissingKeysToTheGeneralSection() {
        assertEquals("[General]\r\nConfigVersion=1.3\r\nb=\"2\"\r\n\r\n[UI]\r\nc=3\r\n",
                text(parse("[General]\r\nConfigVersion=1.3\r\n\r\n[UI]\r\nc=3\r\n").with("b", "2")));
        assertEquals("[General]\nConfigVersion=1.3\nb=\"2\"\n",
                text(parse("[General]\nConfigVersion=1.3").with("b", "2")));
        assertEquals("b=2\n[UI]\nc=3\n", text(parse("[UI]\nc=3\n").with("b", "2")));
    }

    @Test
    void keepsBytesThatAreNotText() {
        byte[] before = {'a', '=', (byte) 0xFF, '\n', 'b', '=', '1', '\n'};
        byte[] after = {'a', '=', (byte) 0xFF, '\n'};
        assertArrayEquals(after, new IniFile(before).without("b").bytes());
    }
}
