package dev.blizzardmod.gui;

import dev.blizzardmod.BlizzardMod;
import dev.blizzardmod.core.Module;
import dev.blizzardmod.core.Modules;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** The whole BlizzardMod interface: modules and their switches on the left, the selected one's options on the right. */
public final class HubScreen extends Screen {
    /** Width available for a module's options. */
    public static final int CONTENT_WIDTH = 194;

    // The panel fits in 320x240, the smallest size the game's interface can have.
    private static final int SIDEBAR_WIDTH = 104;
    private static final int PADDING = 8;
    private static final int PANEL_WIDTH = SIDEBAR_WIDTH + PADDING + CONTENT_WIDTH + PADDING;
    private static final int PANEL_HEIGHT = 188;
    private static final int HEADER_HEIGHT = 22;
    private static final int TAB_HEIGHT = 22;

    /** Kept so that the menu reopens where it was left. */
    private static Module selected = Modules.ALL.getFirst();

    private final Screen parent;
    private int left;
    private int top;

    public HubScreen(Screen parent) {
        super(Component.literal("BlizzardMod"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        left = (width - PANEL_WIDTH) / 2;
        top = (height - PANEL_HEIGHT) / 2;

        int y = top + HEADER_HEIGHT;
        for (Module module : Modules.ALL) {
            // Not overlapping, so that a click on the switch does not also select the module.
            int tabWidth = SIDEBAR_WIDTH - ToggleSwitch.SWITCH_WIDTH - 5;
            addRenderableWidget(new ModuleTab(left, y, tabWidth, SIDEBAR_WIDTH, TAB_HEIGHT, module,
                    () -> selected == module, () -> select(module)));
            ToggleSwitch toggle = new ToggleSwitch(ToggleSwitch.SWITCH_WIDTH, module.name(), module::enabled,
                    module::setEnabled);
            toggle.setPosition(left + tabWidth, y + (TAB_HEIGHT - ToggleSwitch.HEIGHT) / 2);
            addRenderableWidget(toggle);
            y += TAB_HEIGHT;
        }

        Layout options = selected.createOptions(font, CONTENT_WIDTH);
        options.arrangeElements();
        options.setPosition(left + SIDEBAR_WIDTH + PADDING, top + PADDING);
        options.visitWidgets(this::addRenderableWidget);
    }

    private void select(Module module) {
        selected = module;
        rebuildWidgets();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // In a world only the panel is drawn, so that changes can be seen in the game right away.
        if (minecraft.level == null) {
            super.extractBackground(graphics, mouseX, mouseY, partialTick);
        }
        Theme.box(graphics, left - 1, top - 1, PANEL_WIDTH + 2, PANEL_HEIGHT + 2, Theme.BORDER);
        Theme.box(graphics, left, top, PANEL_WIDTH, PANEL_HEIGHT, Theme.PANEL);
        Theme.box(graphics, left, top, SIDEBAR_WIDTH, PANEL_HEIGHT, Theme.SIDEBAR);
        graphics.text(font, title, left + PADDING, top + 8, Theme.ACCENT, true);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // While typing in a text box, the key belongs to the box.
        if (!(getFocused() instanceof EditBox) && BlizzardMod.OPEN_KEY.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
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
