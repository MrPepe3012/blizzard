package dev.blizzardmod.gui;

import dev.blizzardmod.core.Module;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.renderer.RenderPipelines;

/** A module in the sidebar. Clicking it shows the module's options. */
final class ModuleTab extends AbstractButton {
    private static final int ICON = 15;

    private final int rowWidth;
    private final Module module;
    private final BooleanSupplier selected;
    private final Runnable onPress;

    /** rowWidth is how far the highlight reaches: it also covers the switch next to the tab. */
    ModuleTab(int x, int y, int width, int rowWidth, int height, Module module, BooleanSupplier selected,
            Runnable onPress) {
        super(x, y, width, height, module.name());
        this.rowWidth = rowWidth;
        this.module = module;
        this.selected = selected;
        this.onPress = onPress;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        onPress.run();
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        int x = getX();
        int y = getY();
        if (selected.getAsBoolean()) {
            graphics.fill(x, y, x + rowWidth, y + height, Theme.CONTROL);
            graphics.fill(x, y, x + 2, y + height, Theme.ACCENT);
        } else if (isHoveredOrFocused()) {
            graphics.fill(x, y, x + rowWidth, y + height, Theme.CONTROL);
        }
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, module.icon(), x + 5, y + (height - ICON) / 2, ICON, ICON);
        graphics.text(Minecraft.getInstance().font, getMessage(), x + 24, y + (height - 8) / 2,
                module.enabled() ? Theme.TEXT : Theme.TEXT_DIM, true);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
