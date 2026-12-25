package dev.blizzardmod.gui;

import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/** A slider for a whole number between min and max, shown with its unit. */
public final class ValueSlider extends AbstractSliderButton {
    private static final int HEIGHT = 20;
    private static final int TRACK_Y = 14;
    private static final int KNOB_WIDTH = 4;
    private static final int KNOB_HEIGHT = 8;

    private final Component name;
    private final int min;
    private final int max;
    private final String unit;
    private final IntConsumer setter;

    public ValueSlider(int width, Component name, int min, int max, String unit, int initial, IntConsumer setter) {
        super(0, 0, width, HEIGHT, Component.empty(), (initial - min) / (double) (max - min));
        this.name = name;
        this.min = min;
        this.max = max;
        this.unit = unit;
        this.setter = setter;
        updateMessage();
    }

    private int number() {
        return min + (int) Math.round(value * (max - min));
    }

    @Override
    protected void updateMessage() {
        setMessage(Component.empty().append(name).append(": " + number() + unit));
    }

    @Override
    protected void applyValue() {
        setter.accept(number());
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;
        int x = getX();
        int y = getY();
        String text = number() + unit;
        graphics.text(font, name, x, y, Theme.TEXT_DIM, true);
        graphics.text(font, text, x + width - font.width(text), y, Theme.TEXT, true);

        int knobX = x + (int) Math.round(value * (width - KNOB_WIDTH));
        graphics.fill(x, y + TRACK_Y, x + width, y + TRACK_Y + 2, Theme.BORDER);
        graphics.fill(x, y + TRACK_Y, knobX, y + TRACK_Y + 2, Theme.ACCENT);
        graphics.fill(knobX, y + TRACK_Y + 1 - KNOB_HEIGHT / 2, knobX + KNOB_WIDTH, y + TRACK_Y + 1 + KNOB_HEIGHT / 2,
                isHoveredOrFocused() ? Theme.KNOB : Theme.ACCENT);
    }
}
