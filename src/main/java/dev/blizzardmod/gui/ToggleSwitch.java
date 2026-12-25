package dev.blizzardmod.gui;

import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** An on/off switch at the right end of its area, with its name on the left when there is room for it. */
public final class ToggleSwitch extends AbstractButton {
    @FunctionalInterface
    public interface Setter {
        void set(boolean value);
    }

    public static final int SWITCH_WIDTH = 18;
    public static final int HEIGHT = 16;

    private static final int SWITCH_HEIGHT = 10;
    private static final int KNOB = 6;

    private final BooleanSupplier value;
    private final Setter setter;

    public ToggleSwitch(int width, Component name, BooleanSupplier value, Setter setter) {
        super(0, 0, width, HEIGHT, name);
        this.value = value;
        this.setter = setter;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        setter.set(!value.getAsBoolean());
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        boolean on = value.getAsBoolean();
        if (width > SWITCH_WIDTH) {
            graphics.text(Minecraft.getInstance().font, getMessage(), getX(), getY() + 4,
                    isHoveredOrFocused() ? Theme.KNOB : Theme.TEXT, true);
        }
        int x = getX() + width - SWITCH_WIDTH;
        int y = getY() + (height - SWITCH_HEIGHT) / 2;
        int track = on ? Theme.ACCENT : isHoveredOrFocused() ? Theme.CONTROL_HOVERED : Theme.BORDER;
        Theme.box(graphics, x, y, SWITCH_WIDTH, SWITCH_HEIGHT, track);
        int knobX = on ? x + SWITCH_WIDTH - KNOB - 2 : x + 2;
        Theme.box(graphics, knobX, y + 2, KNOB, KNOB, on ? Theme.SIDEBAR : Theme.TEXT_DIM);
    }

    @Override
    protected MutableComponent createNarrationMessage() {
        return CommonComponents.optionStatus(getMessage(), value.getAsBoolean());
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
