package dev.blizzardmod.crosshair;

import dev.blizzardmod.BlizzardMod;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * The game's own crosshair, followed by the shapes of Vanilla Tweaks' "Crosshairs" category. All are white
 * 15x15 sprites that are tinted when drawn.
 */
public enum CrosshairShape {
    VANILLA, NONE, SMALLER, DOT, PLUS_DOT, CIRCLE, CIRCLE_DOT, SQUARE,
    SQUARE_DOT, SQUARE_PLUS, SQUARE_PLUS_DOT, ANGLED, ANGLED_DOT, HEART, ARROW;

    private final String id = name().toLowerCase(Locale.ROOT);
    private final Identifier sprite = name().equals("VANILLA")
            ? Identifier.withDefaultNamespace("hud/crosshair")
            : BlizzardMod.id("hud/crosshair/" + id);

    public String id() {
        return id;
    }

    /** Not to be drawn for NONE, which has no texture. */
    public Identifier sprite() {
        return sprite;
    }

    public Component label() {
        return Component.translatable("blizzardmod.crosshair.shape." + id);
    }
}
