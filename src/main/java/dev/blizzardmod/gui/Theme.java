package dev.blizzardmod.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/** Colors, sizes and drawing shared by every part of the menu. */
final class Theme {
    static final int ACCENT = 0xFFA8DCF5;
    static final int TEXT = 0xFFFFFFFF;
    static final int TEXT_VALUE = 0xFFC3CAD2;
    static final int TEXT_DIM = 0xFFA9B1BA;
    static final int LINE = 0xFF7D8792;
    static final int INVALID = 0xFFFF5555;
    /** Darkens the whole background, so that text can be read over the hotbar and bright skies. */
    static final int BACKDROP = 0x70080C12;
    static final int SIDEBAR = 0x66000000;
    static final int PANEL = 0x73000000;
    static final int PANEL_HIGHLIGHTED = 0xAD000000;
    static final int SELECTED = 0x24FFFFFF;
    static final int HIGHLIGHTED = 0x12FFFFFF;

    static final int ROW_HEIGHT = 18;
    static final int PADDING = 7;
    /** Offset that centers a line of text in a row. */
    static final int TEXT_Y = 5;

    private Theme() {
    }

    /** Whether the widget has the keyboard's focus. A mouse click also gives focus, but should leave no mark. */
    static boolean keyboardFocused(AbstractWidget widget) {
        return widget.isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard();
    }

    static boolean highlighted(AbstractWidget widget) {
        return widget.isHovered() || keyboardFocused(widget);
    }

    static void fill(GuiGraphicsExtractor graphics, AbstractWidget widget, int color) {
        graphics.fill(widget.getX(), widget.getY(), widget.getRight(), widget.getBottom(), color);
    }

    static void rowBackground(GuiGraphicsExtractor graphics, AbstractWidget widget) {
        fill(graphics, widget, highlighted(widget) ? PANEL_HIGHLIGHTED : PANEL);
    }

    static void focusOutline(GuiGraphicsExtractor graphics, AbstractWidget widget) {
        if (keyboardFocused(widget)) {
            graphics.outline(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight(), ACCENT);
        }
    }

    static void rowName(GuiGraphicsExtractor graphics, Font font, AbstractWidget row, Component name) {
        graphics.text(font, name, row.getX() + PADDING, row.getY() + TEXT_Y, TEXT, false);
    }

    static void rowValue(GuiGraphicsExtractor graphics, Font font, AbstractWidget row, Component value) {
        graphics.text(font, value, row.getRight() - PADDING - font.width(value), row.getY() + TEXT_Y, TEXT_VALUE, false);
    }
}
