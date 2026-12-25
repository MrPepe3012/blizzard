package dev.blizzardmod.crosshair;

import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

final class OpacitySlider extends AbstractSliderButton {
    private static final int RANGE = CrosshairModule.MAX_OPACITY - CrosshairModule.MIN_OPACITY;

    private final CrosshairModule module;

    OpacitySlider(int width, int height, CrosshairModule module) {
        super(0, 0, width, height, Component.empty(),
                (module.opacity() - CrosshairModule.MIN_OPACITY) / (double) RANGE);
        this.module = module;
        updateMessage();
    }

    @Override
    protected void updateMessage() {
        setMessage(Component.translatable("blizzardmod.crosshair.opacity", module.opacity()));
    }

    @Override
    protected void applyValue() {
        module.setOpacity(CrosshairModule.MIN_OPACITY + (int) Math.round(value * RANGE));
    }
}
