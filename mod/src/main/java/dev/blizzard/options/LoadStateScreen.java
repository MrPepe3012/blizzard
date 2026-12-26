package dev.blizzard.options;

import dev.blizzard.hub.SavedState;
import java.io.IOException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Lists the saved states, latest first, and loads the chosen one. */
public final class LoadStateScreen extends Screen {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());
    private static final SystemToast.SystemToastId LOADED = new SystemToast.SystemToastId();
    private static final int HEADER_HEIGHT = 36;
    private static final int FOOTER_HEIGHT = 56;
    private static final int BUTTON_WIDTH = 116;
    private static final int ROW_WIDTH = 270;
    private static final int ROW_HEIGHT = 26;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFFA0A0A0;
    private static final int DARK_GRAY = 0xFF808080;

    private final Screen parent;
    private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this, HEADER_HEIGHT, FOOTER_HEIGHT);
    private StringWidget error;
    private StateList list;
    private Button confirm;

    public LoadStateScreen(Screen parent) {
        super(Component.translatable("blizzard.options.load.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        LinearLayout header = layout.addToHeader(LinearLayout.vertical().spacing(4));
        header.defaultCellSetting().alignHorizontallyCenter();
        header.addChild(new StringWidget(title, font));
        error = header.addChild(new StringWidget(Component.empty(), font));

        List<SavedState> states = readStates();
        if (states.isEmpty()) {
            layout.addToContents(new MultiLineTextWidget(Component.translatable("blizzard.options.load.empty"), font)
                    .setMaxWidth(ROW_WIDTH).setCentered(true));
        } else {
            list = layout.addToContents(new StateList(minecraft, states));
        }

        LinearLayout footer = layout.addToFooter(LinearLayout.vertical().spacing(6));
        footer.defaultCellSetting().alignHorizontallyCenter();
        footer.addChild(Checkbox.builder(Component.translatable("blizzard.options.load.on_start"), font)
                .selected(OptionsButtons.sync().loadsOnStart())
                .onValueChange((checkbox, value) -> setLoadsOnStart(value)).build());
        LinearLayout buttons = footer.addChild(LinearLayout.horizontal().spacing(8));
        confirm = buttons.addChild(Button.builder(Component.translatable("blizzard.options.load.confirm"),
                button -> load()).width(BUTTON_WIDTH).build());
        confirm.active = !states.isEmpty();
        buttons.addChild(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose()).width(BUTTON_WIDTH).build());

        layout.visitWidgets(this::addRenderableWidget);
        repositionElements();
    }

    private List<SavedState> readStates() {
        try {
            return OptionsButtons.sync().states();
        } catch (IOException | RuntimeException e) {
            OptionsHub.LOGGER.error("Could not read the saved options", e);
            showError("blizzard.options.load.failed");
            return List.of();
        }
    }

    @Override
    protected void repositionElements() {
        layout.arrangeElements();
        if (list != null) {
            list.updateSize(width, layout);
        }
    }

    private void setLoadsOnStart(boolean value) {
        try {
            OptionsButtons.sync().setLoadsOnStart(value);
        } catch (IOException | RuntimeException e) {
            OptionsHub.LOGGER.error("Could not save whether to load options on start", e);
            showError("blizzard.options.load.setting_failed");
        }
    }

    private void load() {
        if (list == null || list.getSelected() == null) {
            return;
        }
        StateList.Entry entry = list.getSelected();
        try {
            LiveOptions.apply(minecraft, entry.state);
        } catch (IOException | RuntimeException e) {
            OptionsHub.LOGGER.error("Could not load the options saved as \"{}\"", entry.state.name(), e);
            showError("blizzard.options.load.failed");
            return;
        }
        SystemToast.addOrUpdate(minecraft.gui.toastManager(), LOADED,
                Component.translatable("blizzard.options.load.done"), entry.name);
        minecraft.gui.setScreen(LiveOptions.reopen(parent));
    }

    private void showError(String key) {
        error.setMessage(Component.translatable(key).withStyle(ChatFormatting.RED));
        layout.arrangeElements();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    private final class StateList extends ObjectSelectionList<StateList.Entry> {
        private StateList(Minecraft client, List<SavedState> states) {
            super(client, LoadStateScreen.this.width, layout.getContentHeight(), layout.getHeaderHeight(), ROW_HEIGHT);
            states.forEach(state -> addEntry(new Entry(state)));
            setSelected(children().getFirst());
        }

        @Override
        public int getRowWidth() {
            return ROW_WIDTH;
        }

        private final class Entry extends ObjectSelectionList.Entry<Entry> {
            private final SavedState state;
            private final Component name;
            private final Component details;

            private Entry(SavedState state) {
                this.state = state;
                this.name = state.automatic()
                        ? Component.translatable("blizzard.options.load.automatic", state.name())
                        : Component.literal(state.name());
                this.details = Component.literal(state.instanceName() + " · " + TIME.format(state.time()));
            }

            @Override
            public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered,
                    float partialTick) {
                graphics.text(font, fit(name), getContentX(), getContentY() + 1, state.automatic() ? GRAY : WHITE);
                graphics.text(font, fit(details), getContentX(), getContentY() + 12, DARK_GRAY);
            }

            private String fit(Component text) {
                if (font.width(text) <= getContentWidth()) {
                    return text.getString();
                }
                String ellipsis = CommonComponents.ELLIPSIS.getString();
                return font.substrByWidth(text, getContentWidth() - font.width(ellipsis)).getString() + ellipsis;
            }

            @Override
            public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
                setSelected(this);
                if (doubleClick) {
                    load();
                }
                return super.mouseClicked(event, doubleClick);
            }

            @Override
            public boolean keyPressed(KeyEvent event) {
                if (event.isSelection()) {
                    setSelected(this);
                    load();
                    return true;
                }
                return super.keyPressed(event);
            }

            @Override
            public Component getNarration() {
                return Component.translatable("narrator.select", CommonComponents.joinForNarration(name, details));
            }
        }
    }
}
