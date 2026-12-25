package dev.blizzardmod.crosshair;

import java.util.Locale;
import java.util.OptionalInt;
import net.minecraft.network.chat.Component;

/**
 * VANILLA inverts what is behind the crosshair, as the game does. The rest are Valorant's crosshair colors,
 * plus CUSTOM, whose value is kept in CrosshairModule.
 */
public enum CrosshairColor {
    VANILLA(0xFFFFFF), WHITE(0xFFFFFF), GREEN(0x00FF00), YELLOW_GREEN(0x7FFF00), GREEN_YELLOW(0xDFFF00),
    YELLOW(0xFFFF00), CYAN(0x00FFFF), PINK(0xFF00FF), RED(0xFF0000), CUSTOM(0xFFFFFF);

    private final String id = name().toLowerCase(Locale.ROOT);
    private final int rgb;

    CrosshairColor(int rgb) {
        this.rgb = rgb;
    }

    public String id() {
        return id;
    }

    public int rgb() {
        return rgb;
    }

    public Component label() {
        return Component.translatable("blizzardmod.crosshair.color." + id);
    }

    /** Reads an HTML color: RRGGBB or RGB, with or without the leading #. */
    public static OptionalInt parseHtml(String text) {
        String hex = text.strip();
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        }
        if (hex.matches("[0-9a-fA-F]{3}")) {
            hex = hex.replaceAll("(.)", "$1$1");
        }
        return hex.matches("[0-9a-fA-F]{6}") ? OptionalInt.of(Integer.parseInt(hex, 16)) : OptionalInt.empty();
    }

    public static String toHtml(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb);
    }
}
