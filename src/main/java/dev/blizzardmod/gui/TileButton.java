package dev.blizzardmod.gui;

import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** One choice of a group, shown as a picture. The selected one is underlined. */
public final class TileButton extends AbstractButton implements Described {
    @FunctionalInterface
    public interface Picture {
        /** Draws the picture in the middle of the given area. */
        void draw(GuiGraphicsExtractor graphics, int x, int y, int width, int height);
    }

    private final BooleanSupplier selected;
    private final Runnable onPress;
    private final Picture picture;

    public TileButton(int height, Component name, BooleanSupplier selected, Runnable onPress, Picture picture) {
        super(0, 0, 0, height, name);
        this.selected = selected;
        this.onPress = onPress;
        this.picture = picture;
    }

    @Override
    public Component description() {
        return getMessage();
    }

    @Override
    public void onPress(InputWithModifiers input) {
        onPress.run();
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        Theme.fill(graphics, this, Theme.PANEL);
        if (selected.getAsBoolean()) {
            Theme.fill(graphics, this, Theme.SELECTED);
            graphics.fill(getX(), getBottom() - 1, getRight(), getBottom(), Theme.ACCENT);
        } else if (Theme.highlighted(this)) {
            Theme.fill(graphics, this, Theme.HIGHLIGHTED);
        }
        picture.draw(graphics, getX(), getY(), getWidth(), getHeight());
        Theme.focusOutline(graphics, this);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
