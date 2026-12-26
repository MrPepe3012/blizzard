package dev.blizzardmod.gui;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

final class ToggleRow extends RowButton {
    private static final int BOX = 10;
    private static final int MARK_INSET = 3;

    private final BooleanSupplier getter;
    private final BooleanConsumer setter;

    ToggleRow(Font font, Component name, Component description, BooleanSupplier getter, BooleanConsumer setter) {
        super(font, name, description);
        this.getter = getter;
        this.setter = setter;
    }

    @Override
    protected void change() {
        setter.accept(!getter.getAsBoolean());
    }

    @Override
    protected void extractValue(GuiGraphicsExtractor graphics) {
        boolean on = getter.getAsBoolean();
        int x = getRight() - Theme.PADDING - BOX;
        int y = getY() + (getHeight() - BOX) / 2;
        graphics.outline(x, y, BOX, BOX, on ? Theme.ACCENT : Theme.LINE);
        if (on) {
            graphics.fill(x + MARK_INSET, y + MARK_INSET, x + BOX - MARK_INSET, y + BOX - MARK_INSET, Theme.ACCENT);
        }
    }

    @Override
    protected Component nameAndValue() {
        return CommonComponents.optionStatus(getMessage(), getter.getAsBoolean());
    }
}
