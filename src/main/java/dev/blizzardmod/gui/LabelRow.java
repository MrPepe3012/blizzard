package dev.blizzardmod.gui;

import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** A name and a value that cannot be pressed: the heading of a group of tiles, or the background of a text field. */
final class LabelRow extends AbstractWidget implements Described {
    private final Font font;
    private final Component description;
    private final Supplier<Component> value;

    LabelRow(Font font, Component name, Component description, Supplier<Component> value) {
        super(0, 0, 0, Theme.ROW_HEIGHT, name);
        this.font = font;
        this.description = description;
        this.value = value;
        // Inactive widgets let clicks through to whatever is on top of them, and are skipped by the narrator.
        active = false;
    }

    @Override
    public Component description() {
        return description;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        Theme.fill(graphics, this, Theme.PANEL);
        Theme.rowName(graphics, font, this, getMessage());
        Theme.rowValue(graphics, font, this, value.get());
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
    }
}
