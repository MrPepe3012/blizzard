package dev.blizzardmod.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** An option in a full-width row, with its name on the left and its value on the right. Pressing it changes the value. */
abstract class RowButton extends AbstractButton implements Described {
    protected final Font font;
    private final Component description;

    RowButton(Font font, Component name, Component description) {
        super(0, 0, 0, Theme.ROW_HEIGHT, name);
        this.font = font;
        this.description = description;
    }

    protected abstract void change();

    protected abstract void extractValue(GuiGraphicsExtractor graphics);

    protected abstract Component nameAndValue();

    @Override
    public final Component description() {
        return description;
    }

    @Override
    public final void onPress(InputWithModifiers input) {
        change();
    }

    @Override
    protected final void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        Theme.rowBackground(graphics, this);
        Theme.rowName(graphics, font, this, getMessage());
        extractValue(graphics);
        Theme.focusOutline(graphics, this);
    }

    @Override
    protected final MutableComponent createNarrationMessage() {
        return wrapDefaultNarrationMessage(nameAndValue());
    }

    @Override
    protected final void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
