package dev.blizzard.gui;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** A whole number chosen on a thin track. Only the track reacts to the mouse, not the rest of the row. */
final class SliderRow extends AbstractSliderButton implements Described {
    private static final int TRACK_WIDTH = 70;
    private static final int HANDLE_WIDTH = 3;
    private static final int HANDLE_HEIGHT = 9;
    private static final int GAP = 6;
    /** How far outside the track a click still counts. */
    private static final int REACH = 3;

    private final Font font;
    private final Component name;
    private final Component description;
    private final int min;
    private final int max;
    private final IntConsumer setter;
    private final IntFunction<Component> format;
    /** Room for the value, the same whatever it is, so that the track does not move. */
    private final int valueWidth;
    private boolean draggingHandle;

    SliderRow(Font font, Component name, Component description, int min, int max, int initial, IntConsumer setter,
            IntFunction<Component> format) {
        super(0, 0, 0, Theme.ROW_HEIGHT, name, (initial - min) / (double) (max - min));
        this.font = font;
        this.name = name;
        this.description = description;
        this.min = min;
        this.max = max;
        this.setter = setter;
        this.format = format;
        this.valueWidth = Math.max(font.width(format.apply(min)), font.width(format.apply(max)));
        updateMessage();
    }

    @Override
    public Component description() {
        return description;
    }

    private int number() {
        return min + (int) Math.round(value * (max - min));
    }

    private int trackX() {
        return getRight() - Theme.PADDING - valueWidth - GAP - TRACK_WIDTH;
    }

    private boolean overTrack(double mouseX) {
        return mouseX >= trackX() - REACH && mouseX < trackX() + TRACK_WIDTH + REACH;
    }

    private void setFromMouse(double mouseX) {
        setValue((mouseX - trackX()) / TRACK_WIDTH);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        draggingHandle = overTrack(event.x());
        if (draggingHandle) {
            setFromMouse(event.x());
        }
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dx, double dy) {
        if (draggingHandle) {
            setFromMouse(event.x());
        }
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        if (draggingHandle) {
            draggingHandle = false;
            super.onRelease(event);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (canChangeValue && (event.isLeft() || event.isRight())) {
            setValue((number() + (event.isLeft() ? -1 : 1) - min) / (double) (max - min));
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    protected void updateMessage() {
        setMessage(CommonComponents.optionNameValue(name, format.apply(number())));
    }

    @Override
    protected void applyValue() {
        setter.accept(number());
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        Theme.rowBackground(graphics, this);
        Theme.rowName(graphics, font, this, name);
        Theme.rowValue(graphics, font, this, format.apply(number()));

        int middle = getY() + getHeight() / 2;
        int handleX = trackX() + (int) Math.round(value * (TRACK_WIDTH - HANDLE_WIDTH));
        int handleY = middle - HANDLE_HEIGHT / 2;
        graphics.fill(trackX(), middle, trackX() + TRACK_WIDTH, middle + 1, Theme.LINE);
        // White while the arrow keys move it.
        boolean keyboardMoves = canChangeValue && Theme.keyboardFocused(this);
        graphics.fill(handleX, handleY, handleX + HANDLE_WIDTH, handleY + HANDLE_HEIGHT,
                keyboardMoves ? Theme.TEXT : Theme.ACCENT);

        Theme.focusOutline(graphics, this);
        if (draggingHandle) {
            graphics.requestCursor(CursorTypes.RESIZE_EW);
        } else if (isHovered() && overTrack(mouseX)) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        }
    }
}
