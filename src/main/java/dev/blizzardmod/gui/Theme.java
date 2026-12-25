package dev.blizzardmod.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Colors and shapes shared by every part of the BlizzardMod interface. */
public final class Theme {
    public static final int PANEL = 0xFF121820;
    public static final int SIDEBAR = 0xFF0C1118;
    public static final int CONTROL = 0xFF1E2731;
    public static final int CONTROL_HOVERED = 0xFF2B3744;
    public static final int BORDER = 0xFF2F3C4A;
    public static final int ACCENT = 0xFF7DD3FC;
    public static final int KNOB = 0xFFF0F9FF;
    public static final int TEXT = 0xFFE6EDF3;
    public static final int TEXT_DIM = 0xFF8B9AA8;
    public static final int TEXT_INVALID = 0xFFFF6B6B;

    private Theme() {
    }

    /** A filled rectangle without its four corner pixels, which makes it look slightly rounded. */
    public static void box(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int color) {
        graphics.fill(x + 1, y, x + width - 1, y + 1, color);
        graphics.fill(x, y + 1, x + width, y + height - 1, color);
        graphics.fill(x + 1, y + height - 1, x + width - 1, y + height, color);
    }
}
