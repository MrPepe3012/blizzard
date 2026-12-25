package dev.blizzardmod.gui;

import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** A small square button that shows a picture, with an outline while it is the selected choice. */
public final class TileButton extends AbstractButton {
    @FunctionalInterface
    public interface Picture {
        void draw(GuiGraphicsExtractor graphics, int x, int y);
    }

    private static final int BACKGROUND = 0xC0202830;
    private static final int BACKGROUND_HOVERED = 0xC0485868;
    private static final int BORDER = 0xFF606870;
    private static final int BORDER_SELECTED = 0xFF55FFFF;

    private final BooleanSupplier selected;
    private final Runnable onPress;
    private final Picture picture;

    public TileButton(int width, int height, Component name, BooleanSupplier selected, Runnable onPress,
            Picture picture) {
        super(0, 0, width, height, name);
        this.selected = selected;
        this.onPress = onPress;
        this.picture = picture;
        setTooltip(Tooltip.create(name));
    }

    @Override
    public void onPress(InputWithModifiers input) {
        onPress.run();
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        int x = getX();
        int y = getY();
        graphics.fill(x, y, x + width, y + height, isHoveredOrFocused() ? BACKGROUND_HOVERED : BACKGROUND);
        picture.draw(graphics, x, y);
        graphics.outline(x, y, width, height, selected.getAsBoolean() ? BORDER_SELECTED : BORDER);
        if (selected.getAsBoolean()) {
            graphics.outline(x + 1, y + 1, width - 2, height - 2, BORDER_SELECTED);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
