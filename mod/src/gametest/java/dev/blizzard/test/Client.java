package dev.blizzard.test;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.screens.Screen;

/** What a player does and sees, for the tests. */
final class Client {
    final ClientGameTestContext context;
    private final List<String> failures = new ArrayList<>();

    Client(ClientGameTestContext context) {
        this.context = context;
    }

    /** Notes a failure and goes on, as starting the game again takes much longer than the rest of the test. */
    void check(String name, boolean ok) {
        System.out.println((ok ? "CHECK ok   " : "CHECK FAIL ") + name);
        if (!ok) {
            failures.add(name);
        }
    }

    /** Returns to the title screen, where every test must end. */
    void finish() {
        open(client -> null);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " failed: " + failures);
        }
    }

    <T> T get(Function<Minecraft, T> function) {
        return context.computeOnClient(function::apply);
    }

    void open(Function<Minecraft, Screen> screen) {
        context.runOnClient(client -> client.gui.setScreen(screen.apply(client)));
        context.waitTicks(2);
    }

    String screen() {
        return get(client -> client.gui.screen() == null ? "none" : client.gui.screen().getClass().getSimpleName());
    }

    void window(int width, int height, int scale) {
        context.getInput().resizeWindow(width, height);
        context.runOnClient(client -> {
            client.options.guiScale().set(scale);
            client.resizeGui();
        });
        context.waitTicks(3);
    }

    void language(String code) {
        context.runOnClient(client -> {
            client.getLanguageManager().setSelected(code);
            client.options.languageCode = code;
            client.reloadResourcePacks();
        });
        waitForReload();
    }

    void waitForReload() {
        context.waitFor(client -> client.gui.overlay() == null, 1200);
        context.waitTicks(3);
    }

    List<AbstractWidget> widgets() {
        return get(client -> {
            List<AbstractWidget> widgets = new ArrayList<>();
            if (client.gui.screen() != null) {
                collect(client.gui.screen(), widgets);
            }
            return widgets;
        });
    }

    /** Those placed on the screen itself, leaving out the contents of lists, which are clipped. */
    List<AbstractWidget> direct() {
        return get(client -> client.gui.screen().children().stream().filter(AbstractWidget.class::isInstance)
                .map(AbstractWidget.class::cast).toList());
    }

    private static void collect(ContainerEventHandler parent, List<AbstractWidget> widgets) {
        for (var child : parent.children()) {
            if (child instanceof AbstractWidget widget) {
                widgets.add(widget);
            }
            if (child instanceof ContainerEventHandler container) {
                collect(container, widgets);
            }
        }
    }

    /** The widget with this text, or null. */
    AbstractWidget find(String text) {
        return widgets().stream().filter(widget -> widget.getMessage().getString().equals(text)).findFirst()
                .orElse(null);
    }

    void click(String text) {
        AbstractWidget widget = find(text);
        if (widget == null) {
            check("there is a \"" + text + "\" to click in " + screen(), false);
            return;
        }
        click(widget.getX() + widget.getWidth() / 2, widget.getY() + widget.getHeight() / 2);
    }

    void click(int x, int y) {
        double scale = get(client -> (double) client.getWindow().getGuiScale());
        context.getInput().setCursorPos(x * scale, y * scale);
        context.waitTicks(1);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    void press(int key) {
        context.getInput().pressKey(key);
        context.waitTicks(2);
    }
}
