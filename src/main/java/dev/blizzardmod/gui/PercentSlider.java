package dev.blizzardmod.gui;

import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/** A slider for a whole percentage between min and 100. */
public final class PercentSlider extends AbstractSliderButton {
    private static final int HEIGHT = 20;
    private static final int TRACK_Y = 14;
    private static final int KNOB_WIDTH = 4;
    private static final int KNOB_HEIGHT = 8;

    private final Component name;
    private final int min;
    private final IntConsumer setter;

    public PercentSlider(int width, Component name, int min, int initial, IntConsumer setter) {
        super(0, 0, width, HEIGHT, Component.empty(), (initial - min) / (double) (100 - min));
        this.name = name;
        this.min = min;
        this.setter = setter;
        updateMessage();
    }

    private int percent() {
        return min + (int) Math.round(value * (100 - min));
    }

    @Override
    protected void updateMessage() {
        setMessage(Component.empty().append(name).append(": " + percent() + "%"));
    }

    @Override
    protected void applyValue() {
        setter.accept(percent());
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;
        int x = getX();
        int y = getY();
        String percent = percent() + "%";
        graphics.text(font, name, x, y, Theme.TEXT_DIM, true);
        graphics.text(font, percent, x + width - font.width(percent), y, Theme.TEXT, true);

        int knobX = x + (int) Math.round(value * (width - KNOB_WIDTH));
        graphics.fill(x, y + TRACK_Y, x + width, y + TRACK_Y + 2, Theme.BORDER);
        graphics.fill(x, y + TRACK_Y, knobX, y + TRACK_Y + 2, Theme.ACCENT);
        graphics.fill(knobX, y + TRACK_Y + 1 - KNOB_HEIGHT / 2, knobX + KNOB_WIDTH, y + TRACK_Y + 1 + KNOB_HEIGHT / 2,
                isHoveredOrFocused() ? Theme.KNOB : Theme.ACCENT);
    }
}
