package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class OptionsFileTest {
    @Test
    void writesWhatItReadInTheSameOrder() {
        String text = "version:5023\nfov:0.0\nao:true\nsoundDevice:\"\"\nlastServer:\n";
        assertEquals(text, OptionsFile.parse(text).format());
    }

    @Test
    void valuesMayContainColons() {
        assertEquals("a:b", OptionsFile.parse("lastServer:a:b\n").values().get("lastServer"));
    }

    @Test
    void skipsLinesWithoutAValueAndWindowsLineEnds() {
        assertEquals("fov:0.5\n", OptionsFile.parse("nonsense\r\n\r\nfov:0.5\r\n").format());
    }

    @Test
    void versionIsZeroWhenMissingOrInvalid() {
        assertEquals(5023, OptionsFile.parse("version:5023\n").version());
        assertEquals(0, OptionsFile.parse("fov:0.5\n").version());
        assertEquals(0, OptionsFile.parse("version:x\n").version());
    }
}
