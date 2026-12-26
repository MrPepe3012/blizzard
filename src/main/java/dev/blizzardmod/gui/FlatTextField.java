package dev.blizzardmod.gui;

import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** An underlined text field, as wide as its initial text, that turns red while the text is not valid. */
final class FlatTextField extends EditBox implements Described {
    static final int HEIGHT = 9;

    private final Component description;

    FlatTextField(Font font, Component name, Component description, String initial, Predicate<String> isValid,
            Consumer<String> onValid) {
        super(font, font.width(initial), HEIGHT, name);
        this.description = description;
        setBordered(false);
        setTextShadow(false);
        setTextColor(Theme.TEXT_VALUE);
        setMaxLength(initial.length());
        setValue(initial);
        // Set after the initial value, so that opening the menu does not count as typing.
        setResponder(text -> {
            boolean valid = isValid.test(text);
            setTextColor(valid ? Theme.TEXT_VALUE : Theme.INVALID);
            if (valid) {
                onValid.accept(text);
            }
        });
    }

    @Override
    public Component description() {
        return description;
    }

    /** Takes clicks in the full height of the row, not just on the line of text. */
    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        int top = getY() - Theme.TEXT_Y;
        return isActive() && mouseX >= getX() && mouseX < getRight() && mouseY >= top && mouseY < top + Theme.ROW_HEIGHT;
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(getX(), getBottom(), getRight(), getBottom() + 1, isFocused() ? Theme.ACCENT : Theme.LINE);
        super.extractWidgetRenderState(graphics, mouseX, mouseY, partialTick);
    }
}
