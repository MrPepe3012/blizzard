package dev.blizzardmod.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

final class FlatButton extends AbstractButton {
    private final Font font;
    private final Runnable onPress;

    FlatButton(Font font, int x, int y, int width, Component name, Runnable onPress) {
        super(x, y, width, Theme.ROW_HEIGHT, name);
        this.font = font;
        this.onPress = onPress;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        onPress.run();
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        Theme.rowBackground(graphics, this);
        graphics.text(font, getMessage(), getX() + (getWidth() - font.width(getMessage())) / 2,
                getY() + Theme.TEXT_Y, Theme.TEXT, false);
        Theme.focusOutline(graphics, this);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
