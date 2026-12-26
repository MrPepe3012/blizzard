package dev.blizzard.app.options;

import dev.blizzard.app.options.Setting.Choice;
import dev.blizzard.app.options.Setting.Key;
import dev.blizzard.app.options.Setting.Scale;
import dev.blizzard.app.options.Setting.Slider;
import dev.blizzard.app.options.Setting.Toggle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/** The options that have their own control, with the names and the ranges of Minecraft 26.3. */
public final class OptionCatalog {
    public enum Section {
        CONTROLS, MOUSE, SOUND, VIDEO
    }

    private static final String KEY_PREFIX = "key_key.";
    private static final int HOTBAR_SLOTS = 9;
    private static final Map<Section, List<Setting>> SETTINGS = new EnumMap<>(Map.of(
            Section.CONTROLS, controls(),
            Section.MOUSE, List.of(
                    new Slider("mouseSensitivity", 0, 200, 1, Scale.DOUBLE_PERCENT),
                    new Slider("mouseWheelSensitivity", -200, 100, 1, Scale.LOGARITHM),
                    new Toggle("invertXMouse"), new Toggle("invertYMouse"), new Toggle("discrete_mouse_scroll")),
            Section.SOUND, sound(),
            Section.VIDEO, List.of(
                    new Slider("fov", 30, 110, 1, Scale.FIELD_OF_VIEW), percent("gamma"),
                    new Slider("guiScale", 0, 10, 1, Scale.WHOLE),
                    new Slider("renderDistance", 2, 32, 1, Scale.WHOLE),
                    new Slider("simulationDistance", 5, 32, 1, Scale.WHOLE),
                    new Slider("maxFps", 10, 260, 10, Scale.WHOLE),
                    new Toggle("enableVsync"), new Toggle("fullscreen"), new Toggle("bobView"),
                    new Toggle("entityShadows"), new Choice("particles", List.of("0", "1", "2")),
                    percent("fovEffectScale"), percent("screenEffectScale"))));

    private OptionCatalog() {
    }

    private static List<Setting> controls() {
        List<Setting> settings = new ArrayList<>();
        Stream.of("forward", "back", "left", "right", "jump", "sneak", "sprint", "attack", "use", "pickItem", "drop",
                "swapOffhand", "inventory").map(OptionCatalog::key).forEach(settings::add);
        for (int slot = 1; slot <= HOTBAR_SLOTS; slot++) {
            settings.add(key("hotbar." + slot));
        }
        Stream.of("chat", "command", "playerlist", "socialInteractions", "friends", "quickActions", "advancements",
                "screenshot", "togglePerspective", "smoothCamera", "toggleGui", "fullscreen", "saveToolbarActivator",
                "loadToolbarActivator", "spectatorOutlines", "spectatorHotbar", "toggleSpectatorShaderEffects")
                .map(OptionCatalog::key).forEach(settings::add);
        Stream.of("toggleCrouch", "toggleSprint", "toggleAttack", "toggleUse", "autoJump").map(Toggle::new)
                .forEach(settings::add);
        return List.copyOf(settings);
    }

    private static List<Setting> sound() {
        List<Setting> settings = new ArrayList<>();
        Stream.of("master", "music", "record", "weather", "block", "hostile", "neutral", "player", "ambient", "voice",
                "ui").map(category -> percent("soundCategory_" + category)).forEach(settings::add);
        settings.add(new Toggle("showSubtitles"));
        settings.add(new Toggle("directionalAudio"));
        return List.copyOf(settings);
    }

    private static Setting key(String action) {
        return new Key(KEY_PREFIX + action);
    }

    private static Setting percent(String name) {
        return new Slider(name, 0, 100, 1, Scale.PERCENT);
    }

    public static List<Setting> settings(Section section) {
        return SETTINGS.get(section);
    }

    public static Optional<Setting> find(String name) {
        return SETTINGS.values().stream().flatMap(List::stream).filter(setting -> setting.name().equals(name))
                .findFirst();
    }
}
