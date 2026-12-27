package dev.blizzard.hub;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** How saved options are combined with those of an instance. */
public final class OptionsMerge {
    /** They describe the instance, not the player's preferences. */
    private static final Set<String> INSTANCE_ONLY = Set.of(OptionsFile.VERSION, "startedCleanly", "lastServer",
            OptionsMerge.PACKS, "incompatibleResourcePacks");
    private static final String PACKS = "resourcePacks";
    private static final String HIGH_CONTRAST = "highContrast";
    private static final String HIGH_CONTRAST_PACK = "high_contrast";
    private static final String FULLSCREEN = "fullscreen";
    private static final String RESOLUTION = "fullscreenResolution";
    private static final Gson GSON = new Gson();

    private static final Pattern NUMBER = Pattern.compile("-?[0-9.]+(E-?[0-9]+)?");
    /** The data version of Minecraft 1.13, which replaced the numbers of the keys with names. */
    private static final int KEY_NAMES = 1519;
    /** Those that were already written in the same way before 1.13, besides the volumes. */
    private static final Set<String> UNCHANGED_IN_1_13 = Set.of("mouseSensitivity", "invertYMouse", "fov", "gamma",
            "renderDistance", "guiScale", "maxFps", "bobView", "chatOpacity", "chatScale", "chatWidth");
    private static final String VOLUME_PREFIX = "soundCategory_";

    private enum Format {
        BOOLEAN, NUMBER, TEXT, STRUCTURE, WORD
    }

    private OptionsMerge() {
    }

    /**
     * Applies a saved state to the current options, which keep whatever the state does not mention, such as the
     * keys of mods that only this instance has. Between versions before and after 1.13 only a few options are shared:
     * the game upgrades whole files, so one with both kinds of keys would lose some of them.
     */
    public static OptionsFile apply(OptionsFile current, OptionsFile state, int gameVersion) {
        return apply(current, state, gameVersion, Shared.OPTIONS);
    }

    /** Applies only some parts of a state. */
    static OptionsFile apply(OptionsFile current, OptionsFile whole, int gameVersion, Set<Shared> parts) {
        OptionsFile state = only(whole, parts);
        if (!shareAll(current.versionOr(gameVersion), state.version())) {
            return applyUnchanged(current, state);
        }
        // The game upgrades old values, but it cannot read newer ones: those only replace options that it knows and
        // that are still written in the same way. Old ones too if some parts stay as they are, because the game
        // upgrades whole files.
        boolean newer = state.version() > gameVersion || !parts.containsAll(Shared.OPTIONS)
                && current.hasKnownVersion() && state.version() < current.version();
        Map<String, String> values = new LinkedHashMap<>();
        if (!newer && state.version() > 0) {
            values.put(OptionsFile.VERSION, Integer.toString(state.version()));
        }
        current.values().forEach(values::putIfAbsent);
        state.values().forEach((name, value) -> {
            if (isPreference(name) && (!newer || sameFormat(values.get(name), value))) {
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

    private static OptionsFile only(OptionsFile state, Set<Shared> parts) {
        if (parts.containsAll(Shared.OPTIONS)) {
            return state;
        }
        Map<String, String> values = new LinkedHashMap<>(state.values());
        values.keySet().removeIf(name -> isPreference(name) && !parts.contains(Shared.ofOption(name)));
        return new OptionsFile(values);
    }

    private static OptionsFile applyUnchanged(OptionsFile current, OptionsFile state) {
        Map<String, String> values = new LinkedHashMap<>(current.values());
        values.replaceAll((name, value) -> isUnchanged(name) ? state.values().getOrDefault(name, value) : value);
        return new OptionsFile(values);
    }

    static boolean shareAll(int oneVersion, int otherVersion) {
        return (oneVersion < KEY_NAMES) == (otherVersion < KEY_NAMES);
    }

    /** False if there is no current value. */
    private static boolean sameFormat(String current, String other) {
        return current != null && format(current) == format(other);
    }

    private static Format format(String value) {
        if (value.startsWith("\"")) {
            return Format.TEXT;
        }
        if (value.startsWith("{") || value.startsWith("[")) {
            return Format.STRUCTURE;
        }
        if (value.equals("true") || value.equals("false")) {
            return Format.BOOLEAN;
        }
        return NUMBER.matcher(value).matches() ? Format.NUMBER : Format.WORD;
    }

    private static boolean isUnchanged(String option) {
        return UNCHANGED_IN_1_13.contains(option) || option.startsWith(VOLUME_PREFIX);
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

    /** Whether an option that both have is different, other than those that are not applied. */
    static boolean differ(OptionsFile current, OptionsFile whole, Set<Shared> parts) {
        OptionsFile state = only(whole, parts);
        boolean shareAll = shareAll(current.versionOr(state.version()), state.version());
        if (shareAll && (usesCurrentResolution(current) && state.values().containsKey(RESOLUTION)
                || usesCurrentResolution(state) && current.values().containsKey(RESOLUTION))) {
            return true;
        }
        return state.values().entrySet().stream()
                .filter(option -> shareAll ? isPreference(option.getKey()) : isUnchanged(option.getKey()))
                .anyMatch(option -> sameFormat(current.values().get(option.getKey()), option.getValue())
                        && !current.values().get(option.getKey()).equals(option.getValue()));
    }

    /** An option with another value in each side, or null in the one that does not have it. */
    public record Difference(String name, String left, String right) {
    }

    /** Every option that is not equal in both, other than those that describe the instance. */
    public static List<Difference> differences(OptionsFile left, OptionsFile right) {
        Set<String> names = new LinkedHashSet<>(left.values().keySet());
        names.addAll(right.values().keySet());
        return names.stream().filter(OptionsMerge::isPreference)
                .map(name -> new Difference(name, left.values().get(name), right.values().get(name)))
                .filter(difference -> !Objects.equals(difference.left(), difference.right()))
                .toList();
    }

    /** False for the options that describe the instance, which are never applied to another one. */
    public static boolean isPreference(String option) {
        return !INSTANCE_ONLY.contains(option);
    }

    /** The options of a state that an instance cannot take because of its version. */
    static List<String> omitted(OptionsFile current, OptionsFile whole, int gameVersion, Set<Shared> parts) {
        OptionsFile state = only(whole, parts);
        Map<String, String> applied = apply(current, whole, gameVersion, parts).values();
        return state.values().entrySet().stream()
                .filter(option -> isPreference(option.getKey())
                        && !option.getValue().equals(applied.get(option.getKey())))
                .map(Map.Entry::getKey).toList();
    }

    /** Adds the keys that only the previous state has: those of mods that are missing in this instance. */
    public static OptionsFile inheritKeys(OptionsFile current, OptionsFile previous) {
        if (!shareAll(current.version(), previous.version())) {
            return current;
        }
        Map<String, String> values = new LinkedHashMap<>(current.values());
        previous.values().forEach((name, value) -> {
            if (name.startsWith(OptionsFile.KEY_PREFIX)) {
                values.putIfAbsent(name, value);
            }
        });
        return new OptionsFile(values);
    }
}
