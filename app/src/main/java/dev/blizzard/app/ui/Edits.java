package dev.blizzard.app.ui;

import dev.blizzard.hub.OptionsFile;
import java.util.LinkedHashMap;
import java.util.Map;

/** The changes to the options of a state, which stays as it was. */
final class Edits {
    private final OptionsFile original;
    private final Map<String, String> changes = new LinkedHashMap<>();

    Edits(OptionsFile original) {
        this.original = original;
    }

    /** Null if the state does not have this option. */
    String get(String option) {
        return changes.getOrDefault(option, original.values().get(option));
    }

    String original(String option) {
        return original.values().get(option);
    }

    /** Setting the original value again undoes the change. */
    void set(String option, String value) {
        if (value.equals(original(option))) {
            changes.remove(option);
        } else {
            changes.put(option, value);
        }
    }

    boolean isChanged(String option) {
        return changes.containsKey(option);
    }

    int count() {
        return changes.size();
    }

    void discard() {
        changes.clear();
    }

    /** The options that were not changed are the same, and in the same order. */
    OptionsFile edited() {
        Map<String, String> values = new LinkedHashMap<>(original.values());
        values.putAll(changes);
        return new OptionsFile(values);
    }
}
