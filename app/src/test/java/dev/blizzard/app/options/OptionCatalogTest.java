package dev.blizzard.app.options;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.options.OptionCatalog.Section;
import dev.blizzard.app.options.Setting.Choice;
import dev.blizzard.app.options.Setting.Key;
import dev.blizzard.app.options.Setting.Slider;
import dev.blizzard.app.options.Setting.Toggle;
import dev.blizzard.hub.OptionsFile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

public class OptionCatalogTest {
    /** Written by the game. */
    public static OptionsFile real() throws IOException {
        try (var file = OptionCatalogTest.class.getResourceAsStream("options-26.3.txt")) {
            return OptionsFile.parse(new String(file.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static Slider slider(String name) {
        return (Slider) OptionCatalog.find(name).orElseThrow();
    }

    @Test
    void everySettingIsARealOption() throws IOException {
        Map<String, String> real = real().values();
        for (Section section : Section.values()) {
            for (Setting setting : OptionCatalog.settings(section)) {
                assertTrue(real.containsKey(setting.name()), setting.name());
                assertTrue(setting.supports(real.get(setting.name())), setting.name());
            }
        }
    }

    @Test
    void everyKeyAndVolumeCanBeEdited() throws IOException {
        List<String> missing = real().values().keySet().stream()
                .filter(name -> name.startsWith("key_") && !name.contains(".debug.") || name.startsWith("soundCategory_"))
                .filter(name -> OptionCatalog.find(name).isEmpty()).toList();
        assertEquals(List.of(), missing);
    }

    @Test
    void showsWhatTheGameShows() {
        assertEquals(90, slider("fov").position("0.5"));
        assertEquals("0.5", slider("fov").value(90));
        assertEquals("-1.0", slider("fov").value(30));
        assertEquals(50, slider("mouseSensitivity").position("0.25"));
        assertEquals("0.25", slider("mouseSensitivity").value(50));
        assertEquals("0.35", slider("mouseSensitivity").value(70));
        assertEquals(30, slider("soundCategory_music").position("0.3"), 1e-9);
        assertEquals("120", slider("maxFps").value(120));
        assertEquals("0", slider("guiScale").value(0));
        assertEquals(0, slider("mouseWheelSensitivity").position("1.0"));
        assertEquals("10.0", slider("mouseWheelSensitivity").value(100));
        assertEquals("0.01", slider("mouseWheelSensitivity").value(-200));
    }

    @Test
    void everyPositionOfASliderIsKept() {
        for (Section section : Section.values()) {
            for (Setting setting : OptionCatalog.settings(section)) {
                if (setting instanceof Slider slider) {
                    for (double at = slider.min(); at <= slider.max(); at += slider.step()) {
                        String value = slider.value(at);
                        assertTrue(slider.supports(value), slider.name() + " " + value);
                        assertEquals(at, slider.position(value), 1e-6, slider.name());
                        assertFalse(value.contains("E"), value);
                    }
                }
            }
        }
    }

    @Test
    void rejectsOtherFormats() {
        Key jump = (Key) OptionCatalog.find("key_key.jump").orElseThrow();
        for (String value : List.of("57", "-100", "", "key.keyboard.j:CONTROL", "key.keyboard.")) {
            assertFalse(jump.supports(value), value);
        }
        assertTrue(jump.supports("key.keyboard.keypad.xor"));
        for (String value : List.of("true", "", "NaN", "1.5", "-1.01", "70.0", "\"0.5\"")) {
            assertFalse(slider("fov").supports(value), value);
        }
        for (String value : List.of("12.5", "0", "9.0", "99999999999")) {
            assertFalse(slider("renderDistance").supports(value), value);
        }
        Toggle sneak = (Toggle) OptionCatalog.find("toggleCrouch").orElseThrow();
        assertTrue(sneak.supports("false"));
        assertFalse(sneak.supports("0"));
        Choice particles = (Choice) OptionCatalog.find("particles").orElseThrow();
        assertEquals(List.of("0", "1", "2"), particles.values());
        assertFalse(particles.supports("3"));
    }

    @Test
    void doesNotKnowTheOthers() {
        for (String name : Arrays.asList("lang", "key_key.debug.crash", "key_key.zoom.mod", "chatOpacity")) {
            assertTrue(OptionCatalog.find(name).isEmpty(), name);
        }
    }
}
