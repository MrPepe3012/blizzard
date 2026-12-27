package dev.blizzard.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.VideoMode;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.OptionsFile;
import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.SavedState;
import dev.blizzard.hub.StateStore;
import dev.blizzard.options.LiveOptions;
import dev.blizzard.options.OptionsHub;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.ChatOptionsScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.options.MouseSettingsScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.PlayerModelPart;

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
            loadWithoutStates();
            buttonsFitEverywhere();
            saveFromControls();
            saveNeedsAName();
            saveReportsFailures();
            loadFromControls();
            loadGraphicsPresets();
            loadKeepsResourcePacks();
            loadBringsHighContrast();
            loadChangesTheFullscreenResolution();
            loadOnStartCanBeDisabled();
            loadReportsFailures();
            unknownScreensReturnToOptions();
            // For the tests that come after this one.
            sync.setLoadsOnStart(true);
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

    private void loadWithoutStates() {
        client.window(960, 720, 3);
        client.open(SCREENS.get("controls"));
        client.click("LOAD");
        client.check("LOAD opens its screen: " + client.screen(), client.screen().equals("LoadStateScreen"));
        client.check("it says that there is nothing to load",
                client.find("There are no saved options yet. Use SAVE to create the first ones.") != null);
        AbstractWidget confirm = client.find("Load");
        client.check("and does not let load it", confirm != null && !confirm.active);
        client.context.takeScreenshot("load-empty-en");
        client.press(InputConstants.KEY_ESCAPE);
        client.check("Esc returns from LOAD: " + client.screen(), client.screen().equals("ControlsScreen"));
    }

    /** Opens Controls from Options, as a player does, presses LOAD and loads the state with this name. */
    private void load(String name) {
        client.open(game -> new ControlsScreen(new OptionsScreen(null, game.options), game.options));
        client.click("LOAD");
        clickState(name);
        client.click(client.get(game -> Component.translatable("blizzard.options.load.confirm").getString()));
        client.waitForReload();
    }

    private void clickState(String name) {
        int[] position = client.get(game -> {
            for (var child : game.gui.screen().children()) {
                if (child instanceof ObjectSelectionList<?> list) {
                    for (int i = 0; i < list.children().size(); i++) {
                        if (list.children().get(i).getNarration().getString().contains(name)) {
                            return new int[] {list.getRowLeft() + 20, list.getRowTop(i) + 8};
                        }
                    }
                }
            }
            return null;
        });
        client.check("there is a state called " + name, position != null);
        if (position != null) {
            client.click(position[0], position[1]);
        }
    }

    private void save(String name) throws IOException {
        client.context.runOnClient(game -> game.options.save());
        sync.save(name);
    }

    private static Map<String, String> file() throws IOException {
        Path file = FabricLoader.getInstance().getGameDir().resolve("options.txt");
        return new LinkedHashMap<>(OptionsFile.parse(Files.readString(file)).values());
    }

    private void loadFromControls() throws IOException {
        client.language("es_mx");
        set(0.25, InputConstants.KEY_J, 0.3, false, 90);
        save("Todo");
        client.language("en_us");
        set(0.5, InputConstants.KEY_SPACE, 1.0, true, 70);
        client.context.runOnClient(game -> game.options.save());

        load("Todo");
        client.context.takeScreenshot("loaded-es");
        client.check("loading returns to Controls: " + client.screen(), client.screen().equals("ControlsScreen"));
        client.check("sensitivity", client.get(game -> game.options.sensitivity().get() == 0.25));
        client.check("key", client.get(game -> game.options.keyJump.saveString().equals("key.keyboard.j")));
        client.check("volume", client.get(game ->
                Math.abs(game.options.getSoundSourceOptionInstance(SoundSource.MASTER).get() - 0.3) < 0.001));
        client.check("skin", client.get(game -> !game.options.isModelPartEnabled(PlayerModelPart.CAPE)));
        client.check("language", client.get(game -> game.getLanguageManager().getSelected().equals("es_mx")));
        client.check("its texts are translated", client.widgets().stream()
                .noneMatch(widget -> widget.getMessage().getString().equals("Done")));
        client.press(InputConstants.KEY_ESCAPE);
        client.check("the screens behind show the new values too", client.screen().equals("OptionsScreen")
                && client.widgets().stream().anyMatch(widget -> widget.getMessage().getString().contains("90")));

        client.open(SCREENS.get("controls"));
        client.click("LOAD");
        client.context.takeScreenshot("load-es");
        client.check("the unsaved options are in the list", client.get(game -> game.gui.screen().children().stream()
                .filter(ObjectSelectionList.class::isInstance)
                .flatMap(list -> ((ObjectSelectionList<?>) list).children().stream())
                .anyMatch(entry -> entry.getNarration().getString().contains("Antes de cargar «Todo»"))));
        client.window(1280, 720, 3);
        client.context.takeScreenshot("load-large-es");
        client.window(960, 720, 3);
        client.context.takeScreenshot("load-small-es");
        client.press(InputConstants.KEY_ESCAPE);
        client.language("en_us");
        client.context.takeScreenshot("load-back-en");
    }

    private void set(double sensitivity, int jump, double volume, boolean cape, int fov) {
        client.context.runOnClient(game -> {
            game.options.sensitivity().set(sensitivity);
            game.options.keyJump.setKey(InputConstants.Type.KEYBOARD.getOrCreate(jump));
            game.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(volume);
            game.options.setModelPart(PlayerModelPart.CAPE, cape);
            game.options.fov().set(fov);
        });
    }

    /** Choosing a preset changes other options, and changing those options changes the preset. */
    private void loadGraphicsPresets() throws IOException {
        client.context.runOnClient(game -> {
            game.options.graphicsPreset().set(GraphicsPreset.FANCY);
            game.options.applyGraphicsPreset(GraphicsPreset.FANCY);
        });
        save("Preajuste");
        Map<String, String> preset = file();
        client.check("the preset was saved: " + preset.get("graphicsPreset"),
                "\"fancy\"".equals(preset.get("graphicsPreset")));
        client.context.runOnClient(game -> {
            game.options.renderDistance().set(5);
            game.options.entityShadows().set(!game.options.entityShadows().get());
            game.options.biomeBlendRadius().set(0);
        });
        save("Personalizado");
        Map<String, String> custom = file();
        client.check("the changes were saved as custom: " + custom.get("graphicsPreset"),
                "\"custom\"".equals(custom.get("graphicsPreset")));

        load("Preajuste");
        client.check("a preset is loaded as it was saved: " + differences(preset), differences(preset).isEmpty());
        load("Personalizado");
        client.check("custom graphics are loaded as they were saved: " + differences(custom),
                differences(custom).isEmpty());
    }

    private static Map<String, String> differences(Map<String, String> expected) throws IOException {
        Map<String, String> actual = file();
        Map<String, String> differences = new LinkedHashMap<>();
        expected.forEach((name, value) -> {
            if (!value.equals(actual.get(name))) {
                differences.put(name, value + " -> " + actual.get(name));
            }
        });
        return differences;
    }

    private void loadKeepsResourcePacks() throws IOException {
        save("Sin packs");
        client.context.runOnClient(game -> game.options.resourcePacks.add("programmer_art"));
        load("Sin packs");
        client.check("resource packs stay as they were: " + file().get("resourcePacks"),
                file().get("resourcePacks").contains("programmer_art"));
        client.context.runOnClient(game -> game.options.resourcePacks.remove("programmer_art"));
    }

    private void loadBringsHighContrast() throws IOException {
        save("Contraste normal");
        client.context.runOnClient(game -> game.options.highContrast().set(true));
        client.waitForReload();
        save("Contraste alto");
        load("Contraste normal");
        client.check("high contrast is turned off with its pack: " + file().get("resourcePacks"), !hasHighContrast());
        load("Contraste alto");
        client.check("high contrast is turned on with its pack: " + file().get("resourcePacks"), hasHighContrast());
        load("Contraste normal");
    }

    private boolean hasHighContrast() throws IOException {
        boolean option = client.get(game -> game.options.highContrast().get());
        boolean selected = client.get(game -> game.getResourcePackRepository().getSelectedIds().contains("high_contrast"));
        boolean written = file().get("resourcePacks").contains("high_contrast");
        client.check("the option, the pack and the file agree", option == selected && selected == written);
        return option;
    }

    private void loadChangesTheFullscreenResolution() throws IOException {
        VideoMode mode = new VideoMode(800, 600, 8, 8, 8, 60);
        save("Resolución actual");
        client.context.runOnClient(game -> game.getWindow().setPreferredFullscreenVideoMode(Optional.of(mode)));
        save("800x600");
        load("Resolución actual");
        client.check("the current resolution is loaded: " + file().get("fullscreenResolution"),
                client.get(game -> game.getWindow().getPreferredFullscreenVideoMode().isEmpty())
                        && !file().containsKey("fullscreenResolution"));
        load("800x600");
        client.check("another resolution is loaded: " + file().get("fullscreenResolution"),
                client.get(game -> game.getWindow().getPreferredFullscreenVideoMode().equals(Optional.of(mode)))
                        && mode.write().equals(file().get("fullscreenResolution")));
        client.context.runOnClient(game -> game.getWindow().setPreferredFullscreenVideoMode(Optional.empty()));
    }

    private void loadOnStartCanBeDisabled() {
        client.open(SCREENS.get("controls"));
        client.click("LOAD");
        String label = "Load the latest SAVE on start";
        client.check("instances load on start by default", client.find(label) instanceof Checkbox box && box.selected());
        AbstractWidget box = client.find(label);
        client.click(box.getX() + 5, box.getY() + 5);
        client.press(InputConstants.KEY_ESCAPE);
        client.click("LOAD");
        client.check("it can be disabled", !sync.loadsOnStart()
                && client.find(label) instanceof Checkbox again && !again.selected());
        client.press(InputConstants.KEY_ESCAPE);
    }

    private void loadReportsFailures() throws IOException {
        Path options = folder().root().resolve("options");
        Path aside = options.resolveSibling("aside");
        client.open(SCREENS.get("controls"));
        client.click("LOAD");
        Files.move(options, aside);
        client.click("Load");
        client.check("a failed load keeps the screen open: " + client.screen(),
                client.screen().equals("LoadStateScreen"));
        client.check("and says so", client.find("Could not load. See the game log.") != null);
        client.context.takeScreenshot("load-failed-en");
        Files.move(aside, options);
    }

    private void unknownScreensReturnToOptions() {
        client.check("a screen of another mod is replaced by Options", client.get(game -> LiveOptions.reopen(
                new OptionsSubScreen(null, game.options, Component.empty()) {
                    @Override
                    protected void addOptions() {
                    }
                }) instanceof OptionsScreen));
    }

    static HubFolder folder() {
        return new HubFolder(Path.of(System.getenv("BLIZZARD_HOME")));
    }
}
