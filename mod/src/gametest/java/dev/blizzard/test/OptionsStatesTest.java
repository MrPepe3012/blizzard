package dev.blizzard.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.SavedState;
import dev.blizzard.hub.StateStore;
import dev.blizzard.options.OptionsHub;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.ChatOptionsScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.options.MouseSettingsScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;

/** Saving and loading options with the game open. */
public class OptionsStatesTest implements FabricClientGameTest {
    private static final Map<String, Function<Minecraft, Screen>> SCREENS = new LinkedHashMap<>();

    static {
        SCREENS.put("options", client -> new OptionsScreen(null, client.options));
        SCREENS.put("controls", client -> new ControlsScreen(null, client.options));
        SCREENS.put("key binds", client -> new KeyBindsScreen(null, client.options));
        SCREENS.put("mouse", client -> new MouseSettingsScreen(null, client.options));
        SCREENS.put("video", client -> new VideoSettingsScreen(null, client, client.options));
        SCREENS.put("sound", client -> new SoundOptionsScreen(null, client.options));
        SCREENS.put("chat", client -> new ChatOptionsScreen(null, client.options));
        SCREENS.put("skin", client -> new SkinCustomizationScreen(null, client.options));
        SCREENS.put("language", client -> new LanguageSelectScreen(null, client.options, client.getLanguageManager()));
        SCREENS.put("accessibility", client -> new AccessibilityOptionsScreen(null, client.options));
    }

    private Client client;
    private OptionsSync sync;

    @Override
    public void runTest(ClientGameTestContext context) {
        client = new Client(context);
        sync = OptionsHub.sync().orElseThrow();
        try {
            buttonsFitEverywhere();
            saveFromControls();
            saveNeedsAName();
            saveReportsFailures();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        client.finish();
    }

    private void buttonsFitEverywhere() {
        for (String language : List.of("en_us", "es_mx")) {
            client.language(language);
            client.window(960, 720, 3);
            SCREENS.forEach((name, screen) -> {
                client.open(screen);
                AbstractWidget save = client.find("SAVE");
                AbstractWidget load = client.find("LOAD");
                client.check(language + " " + name + " has both buttons", save != null && load != null);
                if (save == null || load == null) {
                    return;
                }
                client.check(language + " " + name + " buttons are at the right", atTheRight(load));
                List<String> covered = client.direct().stream()
                        .filter(widget -> widget != save && widget != load && widget.visible)
                        .filter(widget -> overlap(widget, save) || overlap(widget, load))
                        .map(widget -> widget.getClass().getSimpleName() + ":" + widget.getMessage().getString())
                        .toList();
                client.check(language + " " + name + " buttons cover nothing at 320x240 " + covered, covered.isEmpty());
            });
            client.open(SCREENS.get("language"));
            client.context.takeScreenshot("small-language-" + language);
            client.open(SCREENS.get("video"));
            client.context.takeScreenshot("small-video-" + language);
            client.open(SCREENS.get("accessibility"));
            client.context.takeScreenshot("small-accessibility-" + language);
        }
        client.window(1280, 720, 3);
        client.context.takeScreenshot("resized");
        AbstractWidget load = client.find("LOAD");
        client.check("buttons follow the window: " + load.getRight() + " of "
                + client.get(game -> game.gui.screen().width), atTheRight(load));
        client.check("resizing does not repeat them", onePair());
        client.language("en_us");
    }

    private boolean onePair() {
        return client.widgets().stream().filter(widget -> widget.getMessage().getString().equals("SAVE")
                || widget.getMessage().getString().equals("LOAD")).count() == 2;
    }

    private boolean atTheRight(AbstractWidget button) {
        int width = client.get(game -> game.gui.screen().width);
        return button != null && button.getRight() <= width && button.getRight() >= width - 6;
    }

    private static boolean overlap(AbstractWidget a, AbstractWidget b) {
        return a.getX() < b.getRight() && b.getX() < a.getRight() && a.getY() < b.getBottom()
                && b.getY() < a.getBottom();
    }

    private void saveFromControls() throws IOException {
        int before = sync.states().size();
        client.context.runOnClient(game -> game.options.sensitivity().set(0.25));
        client.open(SCREENS.get("controls"));
        client.context.takeScreenshot("controls-en");
        client.click("SAVE");
        client.check("SAVE opens its screen: " + client.screen(), client.screen().equals("SaveStateScreen"));
        client.context.takeScreenshot("save-en");
        client.press(InputConstants.KEY_RETURN);
        client.check("saving returns to Controls: " + client.screen(), client.screen().equals("ControlsScreen"));
        client.context.takeScreenshot("saved-en");
        client.check("returning does not repeat the buttons", onePair());
        client.check("there is one more state", sync.states().size() == before + 1);
        if (sync.states().isEmpty()) {
            return;
        }
        SavedState state = sync.states().getFirst();
        client.check("its name includes the instance: " + state.name(), state.name().contains(sync.instanceName()));
        client.check("it is not automatic", !state.automatic());
        client.check("it has the new sensitivity",
                "0.25".equals(new StateStore(folder()).read(state).values().get("mouseSensitivity")));
    }

    private void saveNeedsAName() throws IOException {
        int before = sync.states().size();
        client.open(SCREENS.get("controls"));
        client.click("SAVE");
        client.context.getInput().typeChars("PvP");
        client.context.waitTicks(1);
        client.check("typing replaces the suggested name: " + name(), "PvP".equals(name()));
        for (int i = 0; i < 3; i++) {
            client.press(InputConstants.KEY_BACKSPACE);
        }
        AbstractWidget confirm = client.find("Save");
        client.check("cannot save without a name", confirm != null && !confirm.active);
        client.press(InputConstants.KEY_RETURN);
        client.check("Enter without a name does nothing", client.screen().equals("SaveStateScreen"));
        client.press(InputConstants.KEY_ESCAPE);
        client.check("Esc returns to Controls: " + client.screen(), client.screen().equals("ControlsScreen"));
        client.check("cancelling saves nothing", sync.states().size() == before);
    }

    private String name() {
        return client.widgets().stream().filter(EditBox.class::isInstance).map(box -> ((EditBox) box).getValue())
                .findFirst().orElse(null);
    }

    private void saveReportsFailures() throws IOException {
        Path root = folder().root();
        Path aside = root.resolveSibling(root.getFileName() + "-aside");
        client.open(SCREENS.get("controls"));
        client.click("SAVE");
        Files.move(root, aside);
        Files.createFile(root);
        client.press(InputConstants.KEY_RETURN);
        client.check("a failed save keeps the screen open: " + client.screen(),
                client.screen().equals("SaveStateScreen"));
        client.check("and says so", client.find("Could not save. See the game log.") != null);
        client.context.takeScreenshot("save-failed-en");
        Files.delete(root);
        Files.move(aside, root);
        client.press(InputConstants.KEY_RETURN);
        client.check("and can be repeated: " + client.screen(), client.screen().equals("ControlsScreen"));
    }

    static HubFolder folder() {
        return new HubFolder(Path.of(System.getenv("BLIZZARD_HOME")));
    }
}
