package dev.blizzard.hub;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** The contents of an options.txt: one "name:value" per line, in the order in which the game wrote them. */
public record OptionsFile(Map<String, String> values) {
    static final String VERSION = "version";

    public OptionsFile {
        values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    /** Skips lines without a value, as the game does. */
    public static OptionsFile parse(String text) {
        Map<String, String> values = new LinkedHashMap<>();
        text.lines().forEach(line -> {
            int colon = line.indexOf(':');
            if (colon >= 0) {
                values.put(line.substring(0, colon), line.substring(colon + 1));
            }
        });
        return new OptionsFile(values);
    }

    public String format() {
        StringBuilder text = new StringBuilder();
        values.forEach((name, value) -> text.append(name).append(':').append(value).append('\n'));
        return text.toString();
    }

    /** The data version of the game that wrote the options, or 0 if unknown. */
    public int version() {
        try {
            return Integer.parseInt(values.getOrDefault(VERSION, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
