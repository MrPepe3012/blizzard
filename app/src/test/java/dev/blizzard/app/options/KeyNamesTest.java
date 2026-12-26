package dev.blizzard.app.options;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import org.junit.jupiter.api.Test;

class KeyNamesTest {
    private final KeyNames english = new KeyNames(Locale.ENGLISH);
    private final KeyNames spanish = new KeyNames(Locale.of("es"));

    @Test
    void namesTheKeysInBothLanguages() {
        assertEquals("Espacio", spanish.name("key.keyboard.space"));
        assertEquals("Space", english.name("key.keyboard.space"));
        assertEquals("J", spanish.name("key.keyboard.j"));
        assertEquals("F11", english.name("key.keyboard.f11"));
        assertEquals("Mayús izquierda", spanish.name("key.keyboard.left.shift"));
        assertEquals("Ñ (US ;)", spanish.name("key.keyboard.semicolon"));
        assertEquals(";", english.name("key.keyboard.semicolon"));
        assertEquals("Num 7", spanish.name("key.keyboard.keypad.7"));
        assertEquals("Botón 4 del ratón", spanish.name("key.mouse.4"));
        assertEquals("Ninguna", spanish.name("key.keyboard.unknown"));
    }

    @Test
    void namesEveryKeyThatTheGameUses() throws IOException {
        for (KeyNames names : List.of(english, spanish)) {
            for (String value : OptionCatalogTest.real().values().values()) {
                if (value.startsWith("key.")) {
                    assertTrue(KeyNames.all().contains(value), value);
                    assertFalse(names.name(value).startsWith("key"), value);
                }
            }
        }
    }

    /** Two keys with the same name could not be told apart in the list. */
    @Test
    void everyNameIsDifferent() {
        for (KeyNames names : List.of(english, spanish)) {
            assertEquals(KeyNames.all().size(),
                    new HashSet<>(KeyNames.all().stream().map(names::name).toList()).size());
        }
        assertEquals("key.keyboard.unknown", KeyNames.all().getFirst());
    }

    @Test
    void rareKeysKeepTheNameOfTheGame() {
        assertEquals("keypad.xor", spanish.name("key.keyboard.keypad.xor"));
    }

    @Test
    void recognizesWhatIsPressed() {
        assertEquals(Optional.of("key.keyboard.j"), KeyNames.of(KeyCode.J));
        assertEquals(Optional.of("key.keyboard.7"), KeyNames.of(KeyCode.DIGIT7));
        assertEquals(Optional.of("key.keyboard.keypad.7"), KeyNames.of(KeyCode.NUMPAD7));
        assertEquals(Optional.of("key.keyboard.keypad.8"), KeyNames.of(KeyCode.KP_UP));
        assertEquals(Optional.of("key.keyboard.left.shift"), KeyNames.of(KeyCode.SHIFT));
        assertEquals(Optional.of("key.keyboard.page.up"), KeyNames.of(KeyCode.PAGE_UP));
        assertEquals("key.mouse.left", KeyNames.of(MouseButton.PRIMARY).orElseThrow());
        assertEquals("key.mouse.4", KeyNames.of(MouseButton.BACK).orElseThrow());
        assertEquals("key.mouse.5", KeyNames.of(MouseButton.FORWARD).orElseThrow());
        assertTrue(KeyNames.of(MouseButton.NONE).isEmpty());
    }

    /** They are in another place in each keyboard, and the game names them by their place. */
    @Test
    void doesNotGuessTheOthers() {
        for (KeyCode code : List.of(KeyCode.UNDEFINED, KeyCode.SEMICOLON, KeyCode.PLUS, KeyCode.MINUS, KeyCode.COMMA,
                KeyCode.QUOTE, KeyCode.DEAD_ACUTE, KeyCode.LESS, KeyCode.ALT_GRAPH)) {
            assertEquals(Optional.empty(), KeyNames.of(code), code.name());
        }
    }

    @Test
    void everyRecognizedKeyIsInTheList() {
        for (KeyCode code : KeyCode.values()) {
            KeyNames.of(code).ifPresent(key -> assertTrue(KeyNames.all().contains(key), key));
        }
    }
}
