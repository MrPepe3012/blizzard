package dev.blizzardmod.gui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ScrollableLayout;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Common frame for BlizzardMod screens: title, scrollable content and a Done button. */
public abstract class ModScreen extends Screen {
    private final Screen parent;
    private HeaderAndFooterLayout layout;
    private ScrollableLayout scroll;

    protected ModScreen(Component title, Screen parent) {
        super(title);
        this.parent = parent;
    }

    protected abstract LinearLayout createContent();

    @Override
    protected void init() {
        layout = new HeaderAndFooterLayout(this);
        layout.addTitleHeader(title.copy().withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD), font);
        scroll = layout.addToContents(new ScrollableLayout(minecraft, createContent(), layout.getContentHeight()));
        layout.addToFooter(Button.builder(CommonComponents.GUI_DONE, button -> onClose()).width(200).build());
        layout.arrangeElements();
        layout.visitWidgets(this::addRenderableWidget);
        repositionElements();
    }

    @Override
    protected void repositionElements() {
        // setMaxHeight sizes the scroll area from its content, so the content must be arranged already.
        scroll.setMaxHeight(layout.getContentHeight());
        layout.arrangeElements();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
