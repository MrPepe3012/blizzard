package dev.blizzardmod.gui;

import dev.blizzardmod.core.Module;
import dev.blizzardmod.core.Modules;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.ImageWidget;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.FrameLayout;
import net.minecraft.client.gui.layouts.LayoutSettings;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The hub: one row per module, with its icon, name, description, settings and on/off button. */
public final class HubScreen extends ModScreen {
    private static final int ICON = 30;
    private static final int TEXT_WIDTH = 170;
    private static final int SETTINGS_WIDTH = 60;
    private static final int TOGGLE_WIDTH = 40;

    public HubScreen(Screen parent) {
        super(Component.literal("BlizzardMod"), parent);
    }

    @Override
    protected LinearLayout createContent() {
        LinearLayout rows = LinearLayout.vertical().spacing(12);
        for (Module module : Modules.ALL) {
            rows.addChild(row(module));
        }
        return rows;
    }

    private LinearLayout row(Module module) {
        LinearLayout row = LinearLayout.horizontal().spacing(8);
        row.addChild(ImageWidget.sprite(ICON, ICON, module.icon()), LayoutSettings::alignVerticallyMiddle);

        // The frame keeps the text column the same width in every row, so the buttons line up.
        FrameLayout column = row.addChild(new FrameLayout(TEXT_WIDTH, ICON));
        LinearLayout text = column.addChild(LinearLayout.vertical().spacing(3), LayoutSettings::alignHorizontallyLeft);
        text.addChild(new StringWidget(module.name(), font));
        text.addChild(new MultiLineTextWidget(module.description().copy().withStyle(ChatFormatting.GRAY), font)
                .setMaxWidth(TEXT_WIDTH));

        Button settings = row.addChild(Button.builder(Component.translatable("blizzardmod.settings"),
                button -> minecraft.gui.setScreen(module.createSettingsScreen(this)))
                .width(SETTINGS_WIDTH).build(), LayoutSettings::alignVerticallyMiddle);
        settings.visible = module.hasSettings();

        row.addChild(CycleButton.onOffBuilder(module.enabled())
                .displayOnlyValue()
                .create(0, 0, TOGGLE_WIDTH, 20, module.name(),
                        (button, enabled) -> Modules.setEnabled(module, enabled)),
                LayoutSettings::alignVerticallyMiddle);
        return row;
    }
}
