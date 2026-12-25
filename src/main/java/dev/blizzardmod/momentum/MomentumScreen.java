package dev.blizzardmod.momentum;

import dev.blizzardmod.core.Modules;
import dev.blizzardmod.gui.ModScreen;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class MomentumScreen extends ModScreen {
    private static final int WIDTH = 230;

    private final MomentumModule module;

    MomentumScreen(Screen parent, MomentumModule module) {
        super(module.name(), parent);
        this.module = module;
    }

    @Override
    protected LinearLayout createContent() {
        LinearLayout content = LinearLayout.vertical().spacing(6);
        content.addChild(CycleButton.booleanBuilder(
                        Component.translatable("blizzardmod.momentum.position.crosshair"),
                        Component.translatable("blizzardmod.momentum.position.corner"),
                        module.underCrosshair())
                .create(0, 0, WIDTH, 20, Component.translatable("blizzardmod.momentum.position"),
                        (button, value) -> module.setUnderCrosshair(value)));
        content.addChild(CycleButton.onOffBuilder(module.showJump())
                .create(0, 0, WIDTH, 20, Component.translatable("blizzardmod.momentum.jump"),
                        (button, value) -> module.setShowJump(value)));
        return content;
    }

    @Override
    public void removed() {
        Modules.save();
    }
}
