package dev.blizzard.hub;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** How saved options are combined with those of an instance. */
public final class OptionsMerge {
    /** They describe the instance, not the player's preferences. */
    private static final Set<String> INSTANCE_ONLY = Set.of(OptionsFile.VERSION, "startedCleanly", "lastServer",
            "resourcePacks", "incompatibleResourcePacks");
    private static final String KEY_PREFIX = "key_";

    private OptionsMerge() {
    }

    /**
     * Applies a saved state to the current options, which keep whatever the state does not mention, such as the
     * keys of mods that only this instance has.
     */
    public static OptionsFile apply(OptionsFile current, OptionsFile state, int gameVersion) {
        // The game upgrades old values, but it cannot read newer ones: those only replace options it knows.
        boolean newer = state.version() > gameVersion;
        Map<String, String> values = new LinkedHashMap<>();
        if (!newer && state.version() > 0) {
            values.put(OptionsFile.VERSION, Integer.toString(state.version()));
        }
        current.values().forEach(values::putIfAbsent);
        state.values().forEach((name, value) -> {
            if (!INSTANCE_ONLY.contains(name) && (!newer || values.containsKey(name))) {
                values.put(name, value);
            }
        });
        return new OptionsFile(values);
    }

    /** Whether an option that both have is different, other than those that are never applied. */
    static boolean differ(OptionsFile current, OptionsFile state) {
        return state.values().entrySet().stream()
                .filter(option -> !INSTANCE_ONLY.contains(option.getKey()))
                .anyMatch(option -> current.values().containsKey(option.getKey())
                        && !current.values().get(option.getKey()).equals(option.getValue()));
    }

    /** Adds the keys that only the previous state has: those of mods that are missing in this instance. */
    public static OptionsFile inheritKeys(OptionsFile current, OptionsFile previous) {
        Map<String, String> values = new LinkedHashMap<>(current.values());
        previous.values().forEach((name, value) -> {
            if (name.startsWith(KEY_PREFIX)) {
                values.putIfAbsent(name, value);
            }
        });
        return new OptionsFile(values);
    }
}
