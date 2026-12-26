package dev.blizzard.options;

import dev.blizzard.hub.OptionsSync;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

/** The SAVE and LOAD buttons at the top right of the game's options screens. */
public final class OptionsButtons {
    private static final Component SAVE = Component.literal("SAVE");
    private static final Component LOAD = Component.literal("LOAD");
    /** Small enough to stay above the search field of the language screen. */
    private static final int WIDTH = 34;
    private static final int HEIGHT = 13;
    private static final int MARGIN = 3;
    private static final int GAP = 2;

    private OptionsButtons() {
    }

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof OptionsScreen || screen instanceof OptionsSubScreen) {
                addTo(client, screen);
            }
        });
    }

    /** Also called when a screen is shown again or its window changes, and then it keeps its widgets. */
    private static void addTo(Minecraft client, Screen screen) {
        AbstractWidget save = find(screen, SAVE);
        AbstractWidget load = find(screen, LOAD);
        if (save == null || load == null) {
            save = button(client, screen, SAVE, "save", SaveStateScreen::new);
            load = button(client, screen, LOAD, "load", LoadStateScreen::new);
            Screens.getWidgets(screen).add(save);
            Screens.getWidgets(screen).add(load);
        }
        load.setPosition(screen.width - MARGIN - WIDTH, MARGIN);
        save.setPosition(load.getX() - GAP - WIDTH, MARGIN);
    }

    private static AbstractWidget find(Screen screen, Component label) {
        for (AbstractWidget widget : Screens.getWidgets(screen)) {
            if (widget.getMessage() == label) {
                return widget;
            }
        }
        return null;
    }

    private static Button button(Minecraft client, Screen screen, Component label, String key,
            Function<Screen, Screen> opened) {
        boolean available = OptionsHub.sync().isPresent();
        Button button = Button.builder(label, pressed -> {
            applyPending(client, screen);
            client.gui.setScreen(opened.apply(screen));
        }).size(WIDTH, HEIGHT).tooltip(Tooltip.create(Component.translatable(
                available ? "blizzard.options." + key + ".tooltip" : "blizzard.options.unavailable"))).build();
        button.active = available;
        return button;
    }

    /** Writes options.txt, including the sliders whose value the game only applies on closing the screen. */
    static void applyPending(Minecraft client, Screen screen) {
        screen.children().forEach(child -> {
            if (child instanceof OptionsList options) {
                options.applyUnsavedChanges();
            }
        });
        client.options.save();
    }

    /** Only for the screens that the buttons open, which are disabled without it. */
    static OptionsSync sync() {
        return OptionsHub.sync().orElseThrow();
    }
}
