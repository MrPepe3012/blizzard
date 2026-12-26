package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.InstancesModel;
import dev.blizzard.app.OptionsModel;
import dev.blizzard.app.options.OptionCatalogTest;
import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.SavedState;
import dev.blizzard.hub.StateStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import org.junit.jupiter.api.Test;

/** Editing a state in the options section. */
class EditorTest extends ViewTest {
    private MainView main;
    private Path pvp;
    private String original;

    private void show(String language) throws Exception {
        Texts texts = new Texts(Locale.of(language));
        InstancesModel instances = instances(Optional.of(prism));
        FileWork files = new FileWork();
        main = open(() -> new MainView(new InstancesView(instances, texts, files),
                new OptionsView(new OptionsModel(hub, instances), texts, files), texts));
        press("nav-options");
        // Once more for the options of the selected state.
        update();
    }

    @Override
    void update() throws Exception {
        for (int i = 0; i < 2; i++) {
            main.refresh().get();
            settle();
        }
    }

    /** "Anterior" and then "Real", which has the options of a real game. */
    private void states() throws IOException {
        original = OptionCatalogTest.real().format();
        pvp = instance("PvP 26.3", "26.3", "net.fabricmc.fabric-loader", original);
        OptionsSync sync = OptionsSync.connect(hub, pvp, 5023);
        sync.save("Anterior");
        sync.save("Real");
    }

    private SavedState latest() throws IOException {
        return new StateStore(hub).latestSave().orElseThrow();
    }

    private Node row(String option) {
        return view.lookupAll(".setting").stream().filter(row -> option.equals(row.getUserData())).findFirst()
                .orElse(null);
    }

    @SuppressWarnings("unchecked")
    private <N extends Node> N control(String option, String selector) {
        Node row = row(option);
        assertNotNull(row, option);
        N control = (N) row.lookup(selector);
        assertNotNull(control, option + " " + selector);
        return control;
    }

    private void slide(String option, double position) throws Exception {
        onScreen(() -> {
            this.<Slider>control(option, ".slider").setValue(position);
            return null;
        });
    }

    private void click(String option) throws Exception {
        onScreen(() -> {
            this.<CheckBox>control(option, ".check-box").fire();
            return null;
        });
    }

    private void startCapture(String option) throws Exception {
        onScreen(() -> {
            this.<Button>control(option, ".key").fire();
            return null;
        });
    }

    private void send(String option, Event... events) throws Exception {
        onScreen(() -> {
            for (Event event : events) {
                Event.fireEvent(control(option, ".key"), event);
            }
            return null;
        });
    }

    private static KeyEvent key(EventType<KeyEvent> type, KeyCode code) {
        return new KeyEvent(type, "", "", code, false, false, false, false);
    }

    private void type(String option, KeyCode code) throws Exception {
        startCapture(option);
        send(option, key(KeyEvent.KEY_PRESSED, code), key(KeyEvent.KEY_RELEASED, code));
    }

    private static MouseEvent mouse(MouseButton button) {
        return new MouseEvent(MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, button, 1, false, false, false, false, false,
                false, false, false, false, false, false, true, null);
    }

    private String keyText(String option) throws Exception {
        return onScreen(() -> this.<Button>control(option, ".key").getText());
    }

    private String hint(String option) throws Exception {
        return onScreen(() -> String.join("|", row(option).lookupAll(".hint").stream()
                .flatMap(node -> texts(node).stream()).toList()));
    }

    private void write(String option, String value) throws Exception {
        onScreen(() -> {
            this.<TextField>control(option, ".text-field").setText(value);
            return null;
        });
    }

    private boolean isChanged() throws Exception {
        return onScreen(() -> find("changes").getParent().isVisible());
    }

    private void saveAs(String name) throws Exception {
        press("saveAs");
        onScreen(() -> {
            ((TextField) find("saveName")).setText(name);
            return null;
        });
        press("confirm");
        update();
    }

    private void select(String name) throws Exception {
        onScreen(() -> {
            view.lookupAll(".state").stream().map(ToggleButton.class::cast)
                    .filter(state -> state.getText().equals(name)).findFirst().orElseThrow().fire();
            return null;
        });
        update();
    }

    @Test
    void countsTheChanges() throws Exception {
        states();
        show("es");
        assertFalse(isChanged());
        type("key_key.jump", KeyCode.J);
        assertEquals("1 cambio", text("changes"));
        press("tab-SOUND");
        slide("soundCategory_music", 40);
        click("showSubtitles");
        assertEquals("3 cambios", text("changes"));
        slide("soundCategory_music", 0);
        assertEquals("2 cambios", text("changes"));
        press("tab-CONTROLS");
        assertEquals("J", keyText("key_key.jump"));
        type("key_key.jump", KeyCode.SPACE);
        assertEquals("1 cambio", text("changes"));
        press("discard");
        assertFalse(isChanged());
        press("tab-SOUND");
        assertFalse(onScreen(() -> this.<CheckBox>control("showSubtitles", ".check-box").isSelected()));
    }

    @Test
    void savesACopyThatIsUsedEverywhere() throws Exception {
        states();
        Path other = instance("Otra", "26.3", null, "version:5023\nfov:0.9\n");
        OptionsSync.connect(hub, other, 5023);
        show("es");
        SavedState base = latest();
        type("key_key.jump", KeyCode.J);
        press("tab-VIDEO");
        slide("fov", 90);
        saveAs("Con salto en J");

        SavedState saved = latest();
        assertEquals("Con salto en J", saved.name());
        assertEquals("PvP 26.3", saved.instanceName());
        StateStore store = new StateStore(hub);
        assertEquals(original.replace("fov:0.0\n", "fov:0.5\n")
                .replace("key_key.jump:key.keyboard.space", "key_key.jump:key.keyboard.j"), store.read(saved).format());
        assertEquals(original, store.read(base).format());
        assertEquals("Con salto en J", text("name"));
        assertFalse(isChanged());
        assertEquals("Guardado. Las instancias sincronizadas usarán «Con salto en J».", text("notice"));
        assertEquals(saved, OptionsSync.peek(hub, other).orElseThrow().pending().orElseThrow());
        assertEquals("version:5023\nfov:0.9\n", Files.readString(other.resolve("options.txt")));
    }

    @Test
    void needsAName() throws Exception {
        states();
        show("en");
        type("key_key.jump", KeyCode.J);
        press("saveAs");
        assertEquals("Real", onScreen(() -> ((TextField) find("saveName")).getText()));
        onScreen(() -> {
            ((TextField) find("saveName")).setText("  ");
            return null;
        });
        assertTrue(onScreen(() -> find("confirm").isDisabled()));
        press("cancel");
        assertEquals("1 change", text("changes"));
    }

    @Test
    void choosesKeys() throws Exception {
        states();
        show("es");
        assertEquals("Espacio", keyText("key_key.jump"));
        startCapture("key_key.jump");
        assertEquals("Pulse una tecla…", keyText("key_key.jump"));
        send("key_key.jump", key(KeyEvent.KEY_PRESSED, KeyCode.ESCAPE));
        assertEquals("Espacio", keyText("key_key.jump"));
        assertFalse(isChanged());

        startCapture("key_key.jump");
        send("key_key.jump", key(KeyEvent.KEY_PRESSED, KeyCode.UNDEFINED));
        assertEquals("Espacio", keyText("key_key.jump"));
        assertEquals("Elija esta tecla en la lista", hint("key_key.jump"));
        assertFalse(isChanged());

        startCapture("key_key.jump");
        send("key_key.jump", mouse(MouseButton.BACK));
        assertEquals("Botón 4 del ratón", keyText("key_key.jump"));
        startCapture("key_key.jump");
        send("key_key.jump", mouse(MouseButton.PRIMARY));
        assertEquals("Botón izquierdo", keyText("key_key.jump"));

        onScreen(() -> {
            this.<ComboBox<String>>control("key_key.jump", ".combo-box").setValue("key.keyboard.unknown");
            return null;
        });
        assertEquals("Ninguna", keyText("key_key.jump"));
        assertEquals("", hint("key_key.jump"));
    }

    /** Windows sends Control before AltGr. */
    @Test
    void modifiersWaitForTheirRelease() throws Exception {
        states();
        show("es");
        startCapture("key_key.jump");
        send("key_key.jump", key(KeyEvent.KEY_PRESSED, KeyCode.CONTROL));
        assertEquals("Pulse una tecla…", keyText("key_key.jump"));
        send("key_key.jump", key(KeyEvent.KEY_PRESSED, KeyCode.ALT_GRAPH));
        assertEquals("Espacio", keyText("key_key.jump"));
        assertEquals("Elija esta tecla en la lista", hint("key_key.jump"));

        type("key_key.jump", KeyCode.SHIFT);
        assertEquals("Mayús izquierda", keyText("key_key.jump"));
        assertEquals("También: Agacharse", hint("key_key.jump"));
        assertEquals("También: Saltar", hint("key_key.sneak"));
    }

    @Test
    void editsEveryOptionAsText() throws Exception {
        states();
        show("es");
        press("tab-ALL");
        assertNull(onScreen(() -> row("version")));
        assertNull(onScreen(() -> row("resourcePacks")));
        write("chatOpacity", "0.5\nfov:1");
        write("fov", "raro");
        assertEquals("2 cambios", text("changes"));
        assertEquals("0.5fov:1", onScreen(() -> this.<TextField>control("chatOpacity", ".text-field").getText()));
        onScreen(() -> {
            ((TextField) find("search")).setText("CINEMÁT");
            return null;
        });
        assertEquals(List.of("key_key.smoothCamera"), onScreen(() -> view.lookupAll(".setting").stream()
                .filter(Node::isVisible).map(Node::getUserData).toList()));
        // Its control could not show this value.
        press("tab-VIDEO");
        assertNull(onScreen(() -> row("fov")));
        assertNotNull(onScreen(() -> row("gamma")));
    }

    @Test
    void asksBeforeLosingChanges() throws Exception {
        states();
        show("es");
        type("key_key.jump", KeyCode.J);
        for (String action : List.of("useEverywhere", "loadIn", "compare")) {
            assertTrue(onScreen(() -> find(action).isDisabled()), action);
        }
        select("Anterior");
        assertEquals("Real", text("name"));
        press("cancel");
        assertEquals("J", keyText("key_key.jump"));
        assertEquals(List.of("Real"), onScreen(() -> view.lookupAll(".state").stream().map(ToggleButton.class::cast)
                .filter(ToggleButton::isSelected).map(ToggleButton::getText).toList()));

        press("nav-instances");
        assertNotNull(onScreen(() -> view.lookup("#dialog")));
        assertTrue(onScreen(() -> ((ToggleButton) find("nav-options")).isSelected()));
        press("cancel");

        boolean[] closed = {false};
        onScreen(() -> {
            main.leave(() -> closed[0] = true);
            return null;
        });
        assertFalse(closed[0]);
        press("confirm");
        assertTrue(closed[0]);
        assertFalse(isChanged());

        type("key_key.jump", KeyCode.J);
        select("Anterior");
        press("confirm");
        assertEquals("Anterior", text("name"));
        assertFalse(isChanged());
    }

    @Test
    void keepsTheChangesIfTheStateIsRenamedOrDeleted() throws Exception {
        states();
        show("es");
        type("key_key.jump", KeyCode.J);
        SavedState base = latest();
        new StateStore(hub).rename(base, "Otro nombre");
        update();
        assertEquals("Otro nombre", text("name"));
        assertEquals("1 cambio", text("changes"));
        new StateStore(hub).delete(base);
        update();
        assertEquals("1 cambio", text("changes"));
        assertEquals("J", keyText("key_key.jump"));
        saveAs("Salvado");
        assertEquals("Salvado", text("name"));
        assertEquals("key.keyboard.j", new StateStore(hub).read(latest()).values().get("key_key.jump"));
    }

    @Test
    void showsOldStatesAsText() throws Exception {
        OptionsSync.connect(hub, instance("Skyblock", "1.8.9", null, "fov:0.0\nkey_key.jump:57\nlang:es_ES\n"), 0)
                .save("Antiguo");
        show("es");
        assertNull(onScreen(() -> row("key_key.jump")));
        assertTrue(onScreen(() -> String.join("|", texts(find("settings")))).contains("Todas"));
        press("tab-ALL");
        write("key_key.jump", "36");
        saveAs("Antiguo con R Mayús");
        assertEquals("fov:0.0\nkey_key.jump:36\nlang:es_ES\n", new StateStore(hub).read(latest()).format());
    }

    @Test
    void aNewSaveMakesTheSelectedOneUsable() throws Exception {
        states();
        show("es");
        assertTrue(onScreen(() -> find("useEverywhere").isDisabled()));
        OptionsSync.connect(hub, pvp, 5023).save("Nuevo");
        update();
        assertEquals("Real", text("name"));
        assertFalse(onScreen(() -> find("useEverywhere").isDisabled()));
    }

    @Test
    void looksGood() throws Exception {
        states();
        for (String language : List.of("es", "en")) {
            show(language);
            type("key_key.jump", KeyCode.SHIFT);
            for (String tab : List.of("CONTROLS", "MOUSE", "SOUND", "VIDEO", "ALL")) {
                press("tab-" + tab);
                screenshot("editor-" + tab.toLowerCase(Locale.ROOT) + "-" + language);
            }
            press("saveAs");
            screenshot("editor-save-" + language);
        }
    }
}
