package dev.blizzard.app.options;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.stream.Stream;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;

/** The keys as the game writes them, and what the player calls them. */
public final class KeyNames {
    public static final String NONE = "key.keyboard.unknown";

    private static final String PREFIX = "key.";
    private static final String KEYBOARD = "key.keyboard.";
    private static final int FUNCTION_KEYS = 24;
    private static final List<String> ALL = list();
    /** Those that are in the same place in every keyboard, other than letters, numbers and function keys. */
    private static final Map<KeyCode, String> CODES = Map.ofEntries(
            Map.entry(KeyCode.SPACE, "space"), Map.entry(KeyCode.ENTER, "enter"), Map.entry(KeyCode.TAB, "tab"),
            Map.entry(KeyCode.BACK_SPACE, "backspace"), Map.entry(KeyCode.CAPS, "caps.lock"),
            // There is no telling left from right. The left ones are more common, and AltGr has its own code.
            Map.entry(KeyCode.SHIFT, "left.shift"), Map.entry(KeyCode.CONTROL, "left.control"),
            Map.entry(KeyCode.ALT, "left.alt"), Map.entry(KeyCode.WINDOWS, "left.win"),
            Map.entry(KeyCode.CONTEXT_MENU, "application"),
            Map.entry(KeyCode.UP, "up"), Map.entry(KeyCode.DOWN, "down"),
            Map.entry(KeyCode.LEFT, "left"), Map.entry(KeyCode.RIGHT, "right"),
            Map.entry(KeyCode.INSERT, "insert"), Map.entry(KeyCode.DELETE, "delete"),
            Map.entry(KeyCode.HOME, "home"), Map.entry(KeyCode.END, "end"),
            Map.entry(KeyCode.PAGE_UP, "page.up"), Map.entry(KeyCode.PAGE_DOWN, "page.down"),
            Map.entry(KeyCode.PRINTSCREEN, "print.screen"), Map.entry(KeyCode.SCROLL_LOCK, "scroll.lock"),
            Map.entry(KeyCode.PAUSE, "pause"), Map.entry(KeyCode.NUM_LOCK, "num.lock"),
            Map.entry(KeyCode.KP_UP, "keypad.8"), Map.entry(KeyCode.KP_DOWN, "keypad.2"),
            Map.entry(KeyCode.KP_LEFT, "keypad.4"), Map.entry(KeyCode.KP_RIGHT, "keypad.6"),
            Map.entry(KeyCode.ADD, "keypad.add"), Map.entry(KeyCode.SUBTRACT, "keypad.subtract"),
            Map.entry(KeyCode.MULTIPLY, "keypad.multiply"), Map.entry(KeyCode.DIVIDE, "keypad.divide"),
            Map.entry(KeyCode.DECIMAL, "keypad.period"));

    private final ResourceBundle bundle;

    public KeyNames(Locale locale) {
        bundle = ResourceBundle.getBundle("dev.blizzard.app.options.keys", locale,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
    }

    private static List<String> list() {
        List<String> keys = new ArrayList<>(List.of("keyboard.unknown", "mouse.left", "mouse.right", "mouse.middle",
                "mouse.4", "mouse.5", "mouse.6", "mouse.7", "mouse.8"));
        for (char letter = 'a'; letter <= 'z'; letter++) {
            keys.add("keyboard." + letter);
        }
        for (int number = 0; number <= 9; number++) {
            keys.add("keyboard." + number);
        }
        Stream.of("space", "enter", "tab", "backspace", "escape", "caps.lock", "left.shift", "right.shift",
                "left.control", "right.control", "left.alt", "right.alt", "left.win", "right.win", "application",
                "up", "down", "left", "right", "insert", "delete", "home", "end", "page.up", "page.down",
                "semicolon", "comma", "period", "slash", "apostrophe", "left.bracket", "right.bracket", "backslash",
                "minus", "equal", "grave.accent", "world.1").map("keyboard."::concat).forEach(keys::add);
        for (int number = 1; number <= FUNCTION_KEYS; number++) {
            keys.add("keyboard.f" + number);
        }
        for (int number = 0; number <= 9; number++) {
            keys.add("keyboard.keypad." + number);
        }
        Stream.of("keypad.add", "keypad.subtract", "keypad.multiply", "keypad.divide", "keypad.period",
                "keypad.enter", "keypad.equal", "num.lock", "print.screen", "scroll.lock", "pause")
                .map("keyboard."::concat).forEach(keys::add);
        return keys.stream().map(PREFIX::concat).toList();
    }

    /** The common keys, in the order in which they are offered. */
    public static List<String> all() {
        return ALL;
    }

    /** Uncommon keys, which only some keyboards have, keep the name that the game gives them. */
    public String name(String key) {
        String id = key.startsWith(PREFIX) ? key.substring(PREFIX.length()) : key;
        if (bundle.containsKey(id)) {
            return bundle.getString(id);
        }
        String last = key.startsWith(KEYBOARD) ? key.substring(KEYBOARD.length()) : id;
        return ALL.contains(key) ? last.toUpperCase(Locale.ROOT) : last;
    }

    /**
     * Empty if the key is not in the same place in every keyboard, such as ñ, or cannot be told from another. The
     * game names keys by their place in the keyboard of the United States.
     */
    public static Optional<String> of(KeyCode code) {
        if (code.isLetterKey() || code.isFunctionKey() || code.isDigitKey() && !code.isKeypadKey()) {
            String key = KEYBOARD + code.getName().toLowerCase(Locale.ROOT);
            return ALL.contains(key) ? Optional.of(key) : Optional.empty();
        }
        if (code.isDigitKey()) {
            String name = code.getName();
            return Optional.of(KEYBOARD + "keypad." + name.charAt(name.length() - 1));
        }
        return Optional.ofNullable(CODES.get(code)).map(KEYBOARD::concat);
    }

    public static Optional<String> of(MouseButton button) {
        return switch (button) {
            case PRIMARY -> Optional.of("key.mouse.left");
            case SECONDARY -> Optional.of("key.mouse.right");
            case MIDDLE -> Optional.of("key.mouse.middle");
            case BACK -> Optional.of("key.mouse.4");
            case FORWARD -> Optional.of("key.mouse.5");
            case NONE -> Optional.empty();
        };
    }
}
