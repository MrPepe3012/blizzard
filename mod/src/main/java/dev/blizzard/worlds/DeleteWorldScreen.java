package dev.blizzard.worlds;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.FrameLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Asks from where a shared world is deleted. */
public final class DeleteWorldScreen extends Screen {
    private static final int MARGIN = 25;
    private static final int MAX_WIDTH = 400;
    private static final int BUTTON_WIDTH = 200;

    private final Component message;
    private final Runnable hide;
    private final Runnable delete;
    private final Runnable cancel;
    private LinearLayout layout;

    public DeleteWorldScreen(String name, Runnable hide, Runnable delete, Runnable cancel) {
        super(Component.translatable("blizzard.world.delete.title", name));
        message = Component.translatable("blizzard.world.delete.message");
        this.hide = hide;
        this.delete = delete;
        this.cancel = cancel;
    }

    @Override
    protected void init() {
        layout = LinearLayout.vertical().spacing(4);
        layout.defaultCellSetting().alignHorizontallyCenter();
        layout.addChild(new StringWidget(title, font));
        layout.addChild(new MultiLineTextWidget(message, font).setMaxWidth(Math.min(width - 2 * MARGIN, MAX_WIDTH))
                .setCentered(true), settings -> settings.paddingVertical(8));
        addButton(Component.translatable("blizzard.world.delete.hide"), hide);
        addButton(Component.translatable("blizzard.world.delete.everywhere"), delete);
        addButton(CommonComponents.GUI_CANCEL, cancel);
        layout.visitWidgets(this::addRenderableWidget);
        repositionElements();
    }

    private void addButton(Component text, Runnable action) {
        layout.addChild(Button.builder(text, button -> action.run()).width(BUTTON_WIDTH).build());
    }

    @Override
    protected void repositionElements() {
        layout.arrangeElements();
        FrameLayout.centerInRectangle(layout, getRectangle());
    }

    @Override
    public Component getNarrationMessage() {
        return CommonComponents.joinForNarration(title, message);
    }

    @Override
    public void onClose() {
        cancel.run();
    }
}
