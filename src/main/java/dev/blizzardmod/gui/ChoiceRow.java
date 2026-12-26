package dev.blizzardmod.gui;

import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Shows the current choice by name; pressing the row moves on to the next one. */
final class ChoiceRow extends RowButton {
    private final Supplier<Component> value;
    private final Runnable next;

    ChoiceRow(Font font, Component name, Component description, Supplier<Component> value, Runnable next) {
        super(font, name, description);
        this.value = value;
        this.next = next;
    }

    @Override
    protected void change() {
        next.run();
    }

    @Override
    protected void extractValue(GuiGraphicsExtractor graphics) {
        Theme.rowValue(graphics, font, this, value.get());
    }

    @Override
    protected Component nameAndValue() {
        return CommonComponents.optionNameValue(getMessage(), value.get());
    }
}
