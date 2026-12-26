package dev.blizzard.gui;

import dev.blizzard.Blizzard;
import dev.blizzard.core.Module;
import dev.blizzard.core.Modules;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ScrollableLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** The menu: the modules on the left, and the options of the selected one on the right. */
public final class HubScreen extends Screen {
    private static final int SIDEBAR_WIDTH = 88;
    private static final int TABS_Y = 44;
    private static final int MARGIN = 10;
    private static final int TOP = 12;
    private static final int FOOTER_GAP = 8;
    private static final int DONE_WIDTH = 60;
    /** Keeps names and values close enough to be read together on large screens. */
    private static final int MAX_CONTENT_WIDTH = 400;
    private static final int CONTENT_X = SIDEBAR_WIDTH + MARGIN;

    private static final String VERSION = FabricLoader.getInstance().getModContainer(Blizzard.ID).orElseThrow()
            .getMetadata().getVersion().getFriendlyString().replaceFirst("\\+.*", "");

    /** Kept so that the menu reopens where it was left. */
    private static Module selected = Modules.ALL.getFirst();

    private final Screen parent;
    private final List<ModuleTab> tabs = new ArrayList<>();
    private final List<AbstractWidget> options = new ArrayList<>();
    private AbstractWidget content;
    /** Whether the mouse was used after the keyboard, so that a resting mouse does not hide what is focused. */
    private boolean pointing = true;

    public HubScreen(Screen parent) {
        super(Component.literal("Blizzard"));
        this.parent = parent;
    }

    private int contentWidth() {
        return Math.min(width - CONTENT_X - MARGIN, MAX_CONTENT_WIDTH);
    }

    private int footerY() {
        return height - TOP - Theme.ROW_HEIGHT;
    }

    @Override
    protected void init() {
        tabs.clear();
        for (Module module : Modules.ALL) {
            tabs.add(addRenderableWidget(new ModuleTab(font, 0, TABS_Y + tabs.size() * Theme.ROW_HEIGHT, SIDEBAR_WIDTH,
                    module, () -> selected == module, () -> select(module))));
        }
        FlatButton done = addRenderableWidget(new FlatButton(font, CONTENT_X + contentWidth() - DONE_WIDTH, footerY(),
                DONE_WIDTH, CommonComponents.GUI_DONE, this::onClose));
        // The Tab key reaches it after the options, which are added later.
        done.setTabOrderGroup(1);
        content = null;
        showOptions();
    }

    private void select(Module module) {
        if (module != selected) {
            selected = module;
            showOptions();
        }
    }

    private void showOptions() {
        if (content != null) {
            removeWidget(content);
        }
        OptionList list = new OptionList(font, contentWidth());
        list.toggle(Component.translatable("blizzard.enabled"), selected.description(), selected::enabled,
                selected::setEnabled);
        list.gap();
        selected.addOptions(list);

        int maxHeight = footerY() - FOOTER_GAP - TOP;
        ScrollableLayout scroll = new ScrollableLayout(minecraft, list.layout(), maxHeight,
                ScrollableLayout.ReserveStrategy.RIGHT);
        // The scroll bar, when needed, goes in the margin.
        scroll.setScrollbarSpacing(2);
        scroll.arrangeElements();
        scroll.setMaxHeight(maxHeight);
        scroll.setX(CONTENT_X);
        scroll.setY(TOP);
        scroll.visitWidgets(widget -> content = addRenderableWidget(widget));

        options.clear();
        list.layout().visitWidgets(options::add);
    }

    @Override
    protected void setInitialFocus() {
        if (minecraft.getLastInputType().isKeyboard()) {
            setInitialFocus(tabs.get(Modules.ALL.indexOf(selected)));
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(0, 0, width, height, Theme.BACKDROP);
        graphics.fill(0, 0, SIDEBAR_WIDTH, height, Theme.SIDEBAR);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.text(font, title, Theme.PADDING + 1, TOP + 1, Theme.ACCENT, false);
        graphics.text(font, VERSION, Theme.PADDING + 1, TOP + 13, Theme.LINE, false);

        List<FormattedCharSequence> lines = font.split(description(), contentWidth() - DONE_WIDTH - FOOTER_GAP);
        int y = footerY() + (Theme.ROW_HEIGHT - lines.size() * font.lineHeight) / 2 + 1;
        for (FormattedCharSequence line : lines) {
            graphics.text(font, line, CONTENT_X, y, Theme.TEXT_DIM, false);
            y += font.lineHeight;
        }
    }

    /** What the mouse points at or the keyboard has focused, whichever was used last, or else the selected module. */
    private Component description() {
        Component focused = null;
        Component hovered = null;
        List<AbstractWidget> widgets = new ArrayList<>(tabs);
        widgets.addAll(options);
        for (AbstractWidget widget : widgets) {
            if (widget instanceof Described described) {
                if (widget.isHovered()) {
                    hovered = described.description();
                }
                if (Theme.keyboardFocused(widget)) {
                    focused = described.description();
                }
            }
        }
        Component first = pointing ? hovered : focused;
        Component second = pointing ? focused : hovered;
        return first != null ? first : second != null ? second : selected.description();
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        pointing = true;
        super.mouseMoved(mouseX, mouseY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        pointing = false;
        // While typing in a text field, the key belongs to the field.
        if (options.stream().noneMatch(option -> option instanceof FlatTextField && option.isFocused())
                && Blizzard.OPEN_KEY.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void removed() {
        Modules.save();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
