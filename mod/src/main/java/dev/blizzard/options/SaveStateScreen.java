package dev.blizzard.options;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.layouts.FrameLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Asks for the name of a new state and saves it. */
public final class SaveStateScreen extends Screen {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Component FAILED = Component.translatable("blizzard.options.save.failed")
            .withStyle(ChatFormatting.RED);
    private static final SystemToast.SystemToastId SAVED = new SystemToast.SystemToastId();
    private static final int WIDTH = 240;
    private static final int MAX_NAME = 64;

    private final Screen parent;
    private final LinearLayout layout = LinearLayout.vertical().spacing(8);
    private EditBox name;
    private Button confirm;
    private StringWidget error;

    public SaveStateScreen(Screen parent) {
        super(Component.translatable("blizzard.options.save.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        layout.defaultCellSetting().alignHorizontallyCenter();
        layout.addChild(new StringWidget(title, font));

        name = layout.addChild(new EditBox(font, WIDTH, 20, Component.translatable("blizzard.options.save.name")));
        name.setMaxLength(MAX_NAME);
        name.setValue(LocalDateTime.now().format(TIME) + " · " + OptionsButtons.sync().instanceName());
        name.setCursorPosition(name.getValue().length());
        name.setHighlightPos(0);
        name.setResponder(text -> confirm.active = !text.isBlank());

        error = layout.addChild(new StringWidget(WIDTH, 9, Component.empty(), font));

        LinearLayout buttons = layout.addChild(LinearLayout.horizontal().spacing(8));
        confirm = buttons.addChild(Button.builder(Component.translatable("blizzard.options.save.confirm"),
                button -> save()).width((WIDTH - 8) / 2).build());
        buttons.addChild(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose()).width((WIDTH - 8) / 2)
                .build());

        layout.visitWidgets(this::addRenderableWidget);
        repositionElements();
    }

    @Override
    protected void setInitialFocus() {
        setInitialFocus(name);
    }

    @Override
    protected void repositionElements() {
        layout.arrangeElements();
        FrameLayout.centerInRectangle(layout, getRectangle());
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        boolean enter = event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER;
        if (enter && getFocused() == name) {
            if (confirm.active) {
                save();
            }
            return true;
        }
        return super.keyPressed(event);
    }

    private void save() {
        String text = name.getValue().strip();
        try {
            OptionsButtons.sync().save(text);
        } catch (IOException | RuntimeException e) {
            OptionsHub.LOGGER.error("Could not save the options", e);
            error.setMessage(FAILED);
            repositionElements();
            return;
        }
        SystemToast.addOrUpdate(minecraft.gui.toastManager(), SAVED,
                Component.translatable("blizzard.options.save.done"), Component.literal(text));
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
