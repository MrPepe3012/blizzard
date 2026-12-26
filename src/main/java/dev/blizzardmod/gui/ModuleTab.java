package dev.blizzardmod.gui;

import dev.blizzardmod.core.Module;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** A module in the sidebar. The small square shows whether it is enabled. */
final class ModuleTab extends AbstractButton implements Described {
    private static final int MARK = 4;

    private final Font font;
    private final Module module;
    private final BooleanSupplier selected;
    private final Runnable onPress;

    ModuleTab(Font font, int x, int y, int width, Module module, BooleanSupplier selected, Runnable onPress) {
        super(x, y, width, Theme.ROW_HEIGHT, module.name());
        this.font = font;
        this.module = module;
        this.selected = selected;
        this.onPress = onPress;
    }

    @Override
    public Component description() {
        return module.description();
    }

    @Override
    public void onPress(InputWithModifiers input) {
        onPress.run();
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        boolean open = selected.getAsBoolean();
        if (open) {
            Theme.fill(graphics, this, Theme.SELECTED);
            graphics.fill(getX(), getY(), getX() + 2, getBottom(), Theme.ACCENT);
        } else if (Theme.highlighted(this)) {
            Theme.fill(graphics, this, Theme.HIGHLIGHTED);
        }
        graphics.text(font, getMessage(), getX() + Theme.PADDING + 1, getY() + Theme.TEXT_Y,
                open ? Theme.TEXT : Theme.TEXT_DIM, false);
        if (module.enabled()) {
            int x = getRight() - Theme.PADDING - MARK;
            int y = getY() + (getHeight() - MARK) / 2;
            graphics.fill(x, y, x + MARK, y + MARK, Theme.ACCENT);
        }
        Theme.focusOutline(graphics, this);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
