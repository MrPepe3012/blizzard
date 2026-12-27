package dev.blizzard.hub;

import java.util.EnumSet;
import java.util.Set;

/** What the instances can share. The player chooses which of these, for all of them and for each one. */
public enum Shared {
    CONTROLS, SOUND, VIDEO, OTHER_OPTIONS, SERVERS, PACKS, SCREENSHOTS, WORLDS;

    /** The parts of the options, which are saved and loaded together. */
    public static final Set<Shared> OPTIONS = Set.of(CONTROLS, SOUND, VIDEO, OTHER_OPTIONS);

    private static final Set<String> CONTROL_NAMES = Set.of("mouseSensitivity", "mouseWheelSensitivity",
            "invertXMouse", "invertYMouse", "discrete_mouse_scroll", "rawMouseInput", "touchscreen", "toggleCrouch",
            "toggleSprint", "toggleAttack", "toggleUse", "sprintWindow", "autoJump", "rotateWithMinecart",
            "operatorItemsTab", "allowCursorChanges", "quitShortcuts", "ctrlClickEmulatesRightClick");
    private static final Set<String> SOUND_NAMES = Set.of("showSubtitles", "directionalAudio", "soundDevice",
            "musicToast", "musicFrequency");
    private static final Set<String> VIDEO_NAMES = Set.of("ao", "anaglyph3d", "attackIndicator", "biomeBlendRadius",
            "bobView", "chunkSectionFadeInTime", "cloudRange", "clouds", "cutoutLeaves", "damageTiltStrength",
            "darknessEffectScale", "debugGuiScale", "enableVsync", "entityDistanceScaling", "entityShadows",
            "exclusiveFullscreen", "fancyGraphics", "fboEnable", "fov", "fovEffectScale", "fullscreen",
            "fullscreenResolution", "gamma", "glDebugVerbosity", "glintSpeed", "glintStrength", "graphicsMode",
            "graphicsPreset", "guiScale", "improvedTransparency", "inactivityFpsLimit", "macFullscreenMenuVisibility",
            "maxAnisotropyBit", "maxFps", "menuBackgroundBlurriness", "mipmapLevels", "overrideHeight",
            "overrideWidth", "particles", "preferredGraphicsBackend", "prioritizeChunkUpdates", "renderClouds",
            "renderDistance", "screenEffectScale", "simulationDistance", "textureFiltering", "useVbo", "vignette",
            "weatherRadius");

    /** The part that an option of the game belongs to, in any version. */
    public static Shared ofOption(String name) {
        if (name.startsWith(OptionsFile.KEY_PREFIX) || CONTROL_NAMES.contains(name)) {
            return CONTROLS;
        }
        if (name.startsWith("soundCategory_") || SOUND_NAMES.contains(name)) {
            return SOUND;
        }
        return VIDEO_NAMES.contains(name) ? VIDEO : OTHER_OPTIONS;
    }

    /** Ignores the names that this version does not know. Null is none. */
    static EnumSet<Shared> known(Set<String> names) {
        EnumSet<Shared> things = EnumSet.noneOf(Shared.class);
        for (Shared thing : values()) {
            if (names != null && names.contains(thing.name())) {
                things.add(thing);
            }
        }
        return things;
    }
}
