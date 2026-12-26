package dev.blizzard.hub;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** How saved options are combined with those of an instance. */
public final class OptionsMerge {
    /** They describe the instance, not the player's preferences. */
    private static final Set<String> INSTANCE_ONLY = Set.of(OptionsFile.VERSION, "startedCleanly", "lastServer",
            OptionsMerge.PACKS, "incompatibleResourcePacks");
    private static final String KEY_PREFIX = "key_";
    private static final String PACKS = "resourcePacks";
    private static final String HIGH_CONTRAST = "highContrast";
    private static final String HIGH_CONTRAST_PACK = "high_contrast";
    private static final String FULLSCREEN = "fullscreen";
    private static final String RESOLUTION = "fullscreenResolution";
    private static final Gson GSON = new Gson();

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
        if (usesCurrentResolution(state)) {
            values.remove(RESOLUTION);
        }
        if (state.values().containsKey(HIGH_CONTRAST) && values.containsKey(HIGH_CONTRAST)) {
            applyHighContrastPack(values);
        }
        return new OptionsFile(values);
    }

    /** The game omits the resolution when it is that of the desktop. */
    private static boolean usesCurrentResolution(OptionsFile options) {
        return options.values().containsKey(FULLSCREEN) && !options.values().containsKey(RESOLUTION);
    }

    /** The game makes high contrast work by selecting this pack, but does not do so when it reads the option. */
    private static void applyHighContrastPack(Map<String, String> values) {
        boolean wanted = values.get(HIGH_CONTRAST).equals("true");
        JsonArray packs;
        try {
            packs = GSON.fromJson(values.getOrDefault(PACKS, "[]"), JsonArray.class);
        } catch (JsonParseException e) {
            return;
        }
        JsonPrimitive pack = new JsonPrimitive(HIGH_CONTRAST_PACK);
        if (packs == null || packs.contains(pack) == wanted) {
            return;
        }
        if (wanted) {
            packs.add(pack);
        } else {
            packs.remove(pack);
        }
        values.put(PACKS, GSON.toJson(packs));
    }

    /** Whether an option that both have is different, other than those that are never applied. */
    static boolean differ(OptionsFile current, OptionsFile state) {
        if (usesCurrentResolution(current) && state.values().containsKey(RESOLUTION)
                || usesCurrentResolution(state) && current.values().containsKey(RESOLUTION)) {
            return true;
        }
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
