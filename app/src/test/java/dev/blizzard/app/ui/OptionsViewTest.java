package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.OptionsModel;
import dev.blizzard.hub.OptionsFile;
import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.SavedState;
import dev.blizzard.hub.StateStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javafx.event.ActionEvent;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.Test;

class OptionsViewTest extends ViewTest {
    private OptionsView options;
    private Path pvp;

    private void show(String language) throws Exception {
        options = open(() -> new OptionsView(new OptionsModel(hub, folders),
                new Texts(Locale.of(language)), new FileWork()));
        update();
    }

    @Override
    void update() throws Exception {
        // The second time also waits for the options of the selected state.
        for (int i = 0; i < 2; i++) {
            options.refresh().get();
            settle();
        }
    }

    /** Three saves, the last one "Mis controles", and an automatic state. */
    private void states() throws IOException {
        pvp = added("PvP 26.3", "26.3", FABRIC, "version:5023\nfov:0.1\n");
        OptionsSync sync = OptionsSync.connect(hub, pvp, 5023);
        sync.save("Para grabar");
        Files.writeString(pvp.resolve("options.txt"), "version:5023\nfov:0.2\n");
        SavedState second = sync.save("Antes del torneo");
        Files.writeString(pvp.resolve("options.txt"), "version:5023\nfov:0.3\n");
        sync.load(second);
        Files.writeString(pvp.resolve("options.txt"), "version:5023\nfov:0.4\n");
        sync.save("Mis controles");
    }

    private List<ToggleButton> stateButtons() {
        return view.lookupAll(".state").stream().filter(state -> state.getParent().isVisible()).map(ToggleButton.class::cast).toList();
    }

    private List<String> names() throws Exception {
        return onScreen(() -> stateButtons().stream()
                .map(state -> (state.getStyleClass().contains("latest") ? "● " : "") + state.getText()).toList());
    }

    private SavedState select(String name) throws Exception {
        onScreen(() -> {
            stateButtons().stream().filter(state -> state.getText().equals(name)).findFirst().orElseThrow().fire();
            return null;
        });
        update();
        return new StateStore(hub).list().stream().filter(state -> !state.automatic() && state.name().equals(name)).findFirst()
                .orElseThrow();
    }

    private void type(String id, String text) throws Exception {
        onScreen(() -> {
            TextField field = (TextField) find(id);
            field.setText(text);
            field.fireEvent(new ActionEvent());
            return null;
        });
        update();
    }

    private Optional<SavedState> latest() throws IOException {
        return new StateStore(hub).latestSave();
    }

    @Test
    void listsTheSaves() throws Exception {
        states();
        show("es");
        assertEquals(List.of("● Mis controles", "Antes del torneo", "Para grabar"), names());
        assertEquals("Mis controles", text("name"));
        assertTrue(text("origin").endsWith(" · PvP 26.3"), text("origin"));
        screenshot("options-es");

        assertEquals("Automáticos (1)", text("automatic"));
        press("automatic");
        assertEquals(List.of("● Mis controles", "Antes del torneo", "Para grabar", "Antes de cargar «Antes del torneo»"),
                names());
        press("automatic");
        assertEquals(3, names().size());
    }

    @Test
    void explainsHowToStart() throws Exception {
        show("es");
        assertEquals("Aún no hay opciones guardadas. Pulse SAVE en las opciones de Minecraft, o en una carpeta de esta aplicación.",
                text("empty"));
        assertFalse(onScreen(() -> find("detail").isVisible()));
        screenshot("options-empty-es");
    }

    @Test
    void renamesAState() throws Exception {
        states();
        show("en");
        select("Para grabar");
        press("rename");
        type("newName", "Vídeos");
        assertEquals(List.of("● Mis controles", "Antes del torneo", "Vídeos"), names());
        assertEquals("Vídeos", text("name"));
        press("rename");
        type("newName", "  ");
        assertEquals("Vídeos", text("name"));
    }

    @Test
    void deletesAndRestoresAState() throws Exception {
        states();
        show("es");
        select("Antes del torneo");
        press("delete");
        assertEquals(List.of("● Mis controles", "Para grabar"), names());
        assertEquals("Se ha eliminado «Antes del torneo».", text("notice"));
        assertEquals("Mis controles", text("name"));
        press("undo");
        assertEquals(List.of("● Mis controles", "Antes del torneo", "Para grabar"), names());
        assertFalse(onScreen(() -> find("undo").isVisible()));
    }

    @Test
    void usesAStateEverywhere() throws Exception {
        states();
        Path other = added("Otra", "26.3", null, "version:5023\nfov:0.9\n");
        Path off = added("Apagada", "26.3", null, "version:5023\nfov:0.9\n");
        OptionsSync.connect(hub, other, 5023);
        OptionsSync.connect(hub, off, 5023).setLoadsOnStart(false);
        show("es");
        select("Para grabar");
        press("useEverywhere");
        assertEquals(List.of("● Para grabar", "Mis controles", "Antes del torneo"), names());
        assertEquals("Las carpetas activadas usarán «Para grabar».", text("notice"));
        assertTrue(onScreen(() -> find("useEverywhere").isDisabled()));
        SavedState used = latest().orElseThrow();
        for (Path instance : List.of(pvp, other)) {
            assertEquals(used, OptionsSync.peek(hub, instance).orElseThrow().pending().orElseThrow());
        }
        assertTrue(OptionsSync.peek(hub, off).orElseThrow().next().isEmpty());
    }

    /** Otherwise there would be two with the same name. */
    @Test
    void anAutomaticStateKeepsTheNameThatIsShown() throws Exception {
        states();
        OptionsSync sync = OptionsSync.connect(hub, pvp, 5023);
        Files.writeString(pvp.resolve("options.txt"), "version:5023\nfov:0.77\n");
        sync.load(latest().orElseThrow());
        show("es");
        SavedState automatic = new StateStore(hub).list().stream().filter(SavedState::automatic).findFirst()
                .orElseThrow();
        new OptionsModel(hub, folders).useEverywhere(automatic, "Antes de cargar «Mis controles»");
        update();
        assertEquals("● Antes de cargar «Mis controles»", names().getFirst());
    }

    @Test
    void showsNewSavesWithoutChangingTheSelection() throws Exception {
        states();
        show("es");
        select("Para grabar");
        OptionsSync.connect(hub, pvp, 5023).save("Recién hecho");
        update();
        assertEquals(List.of("● Recién hecho", "Mis controles", "Antes del torneo", "Para grabar"), names());
        assertEquals("Para grabar", text("name"));
    }

    /** Deleted from the game, for example. */
    @Test
    void saysThatAStateIsGone() throws Exception {
        states();
        show("es");
        SavedState shown = select("Antes del torneo");
        new StateStore(hub).delete(shown);
        press("useEverywhere");
        assertTrue(text("notice").startsWith("Algo ha fallado: "), text("notice"));
        assertEquals(List.of("● Mis controles", "Para grabar"), names());
        assertEquals("Mis controles", text("name"));
    }

    @Test
    void scrollsThroughManyStates() throws Exception {
        added("PvP", "26.3", null, "version:5023\nfov:0.1\n");
        OptionsSync sync = OptionsSync.connect(hub, gameDir("PvP"), 5023);
        for (int i = 0; i < 60; i++) {
            sync.save("Un estado con un nombre bastante largo " + i);
        }
        show("es");
        assertEquals(60, names().size());
        screenshot("options-many-es");
    }

    /** What the open dialog says, without its buttons. */
    private String dialog(String id) throws Exception {
        return onScreen(() -> String.join("|", texts(find(id))));
    }

    private void loadableFolders() throws IOException {
        states();
        added("Antigua", "1.12.2", null, "version:1343\nfov:0.9\nbobView:false\nkey_key.jump:57\n");
        added("Otra", "26.3", null, "version:5023\nfov:0.9\n");
        added("Rota", "26.3", null, "version:5023\n");
        added("Nunca abierta", "26.3", null, null);
        Files.delete(gameDir("Rota").resolve("options.txt"));
        Files.createDirectory(gameDir("Rota").resolve("options.txt"));
        SavedState save = OptionsSync.connect(hub, gameDir("PvP 26.3"), 5023).save("Todo");
        Files.writeString(hub.root().resolve("options/" + save.id() + ".txt"),
                "version:5023\nfov:0.4\nkey_key.jump:key.keyboard.j\nbobView:true\n");
    }

    private void choose(String instance) throws Exception {
        onScreen(() -> {
            view.lookupAll(".target").stream().map(CheckBox.class::cast)
                    .filter(target -> target.getText().equals(instance)).findFirst().orElseThrow().fire();
            return null;
        });
    }

    @Test
    void loadsAStateInSomeFolders() throws Exception {
        loadableFolders();
        show("es");
        press("loadIn");
        assertEquals(List.of("Antigua", "Nunca abierta", "Otra", "PvP 26.3", "Rota"), onScreen(() -> view.lookupAll(".target").stream()
                .map(target -> ((CheckBox) target).getText()).toList()));
        assertTrue(onScreen(() -> find("confirm").isDisabled()));
        assertTrue(dialog("dialog").contains("Lo cargará después de abrirla una vez"), dialog("dialog"));
        assertTrue(dialog("dialog").contains("No admite 1 opción: Saltar"), dialog("dialog"));
        assertTrue(dialog("dialog").contains("No se pueden leer sus opciones"), dialog("dialog"));
        choose("Antigua");
        choose("Otra");
        screenshot("options-load-in-es");
        press("confirm");
        assertEquals("«Todo» se cargará en 2 carpetas.", text("notice"));
        assertNull(onScreen(() -> view.lookup("#dialog")));
        for (String name : List.of("Antigua", "Otra")) {
            assertEquals("Todo", OptionsSync.peek(hub, gameDir(name)).orElseThrow().pending().orElseThrow().name());
        }
        assertTrue(OptionsSync.peek(hub, gameDir("PvP 26.3")).orElseThrow().pending().isEmpty());
    }

    @Test
    void canBeCancelled() throws Exception {
        loadableFolders();
        show("en");
        press("loadIn");
        choose("Otra");
        press("cancel");
        assertNull(onScreen(() -> view.lookup("#dialog")));
        assertTrue(OptionsSync.peek(hub, gameDir("Otra")).orElseThrow().pending().isEmpty());
    }

    @Test
    void explainsThatThereAreNoFolders() throws Exception {
        SavedState state = new StateStore(hub).saveEdited("Suelto",
                new SavedState("a", "b", "c", "Borrada", Instant.EPOCH, 1, false, Set.of()),
                new OptionsFile(Map.of("fov", "0.0")));
        show("es");
        assertEquals(state.name(), text("name"));
        press("loadIn");
        assertTrue(dialog("dialog").contains("Agregue antes alguna en Carpetas"), dialog("dialog"));
    }

    private void compareWith(String other) throws Exception {
        onScreen(() -> {
            @SuppressWarnings("unchecked")
            ComboBox<Object> box = (ComboBox<Object>) find("other");
            box.setValue(box.getItems().stream().filter(item -> box.getConverter().toString(item).equals(other))
                    .findFirst().orElseThrow());
            return null;
        });
        update();
    }

    @Test
    void comparesStatesAndFolders() throws Exception {
        loadableFolders();
        show("es");
        press("compare");
        compareWith("Para grabar");
        assertEquals("Opción|Todo|Para grabar|Campo de visión|86°|74°|Saltar|J|—|Balanceo al andar|Sí|—", dialog("differences"));
        screenshot("options-compare-es");
        compareWith("PvP 26.3 (carpeta)");
        assertEquals("Opción|Todo|PvP 26.3 (carpeta)|Saltar|J|—|Balanceo al andar|Sí|—", dialog("differences"));
        compareWith("Rota (carpeta)");
        assertTrue(dialog("differences").startsWith("Algo ha fallado: "), dialog("differences"));
        Files.writeString(gameDir("Otra").resolve("options.txt"),
                "version:9\nlastServer:x\nfov:0.4\nbobView:true\nkey_key.jump:key.keyboard.j\n");
        compareWith("Otra (carpeta)");
        assertEquals("Son iguales", dialog("differences"));
        press("close");
        assertNull(onScreen(() -> view.lookup("#dialog")));
    }
}
