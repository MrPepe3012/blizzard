package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.TestWorlds;
import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.Progress;
import dev.blizzard.hub.Shared;
import dev.blizzard.hub.StateStore;
import dev.blizzard.hub.Worlds;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.Test;

/** Uses the real window with sample folders. */
class FoldersViewTest extends ViewTest {
    private MainView main;
    private FoldersView section;

    private void show(String language) throws Exception {
        Texts texts = new Texts(Locale.of(language));
        FileWork files = new FileWork();
        main = open(() -> {
            section = new FoldersView(folders, texts, files);
            return everything(section, texts, files);
        });
        update();
    }

    @Override
    void update() throws Exception {
        main.refresh().get();
        settle();
    }

    private Node node(int index) {
        return view.lookupAll(".instance").stream().toList().get(index);
    }

    /** What one folder says about its state. */
    private String row(int index) throws Exception {
        return onScreen(() -> texts(node(index)).stream()
                .filter(text -> !List.of("SAVE", "Elegir", "Quitar").contains(text) && !text.startsWith(temp.toString()))
                .collect(Collectors.joining("|")));
    }

    private void press(int index, String button) throws Exception {
        onScreen(() -> {
            ((ButtonBase) node(index).lookup(button)).fire();
            return null;
        });
        update();
    }

    private void toggle(int index) throws Exception {
        press(index, ".check-box");
    }

    private void add(Path folder) throws Exception {
        onScreen(() -> {
            section.add(folder);
            return null;
        });
        update();
    }

    @Test
    void showsEveryFolder() throws Exception {
        samples();
        show("es");
        assertEquals("Pruebas|1.20.1|Al cerrar Minecraft: «Mis controles»|Sin el mod: es para Fabric 26.3", row(0));
        assertEquals("PvP 26.3|26.3 · Fabric|Al día|Con el mod", row(1));
        assertEquals("Skyblock|1.8.9 · Forge|Al cerrar Minecraft: «Mis controles»|Sin el mod: es para Fabric 26.3"
                + "|Solo ratón, sonido y vídeo básico", row(2));
        screenshot("folders-es");
        open.clear();
        update();
        assertEquals("Pruebas|1.20.1|Al día|Sin el mod: es para Fabric 26.3", row(0));
    }

    @Test
    void addsAFolderAndInstallsTheMod() throws Exception {
        show("es");
        assertTrue(text("empty").startsWith("Agregue las carpetas"), text("empty"));
        screenshot("folders-empty-es");
        Path folder = instance("PvP", "26.3", FABRIC, "version:5023\n");
        add(folder.getParent());
        update();
        assertEquals("PvP|26.3 · Fabric|Esperando el primer SAVE|Con el mod", row(0));
        assertTrue(Files.exists(folder.resolve("mods/Blizzard-1.7.0+26.3.jar")));
        assertFalse(onScreen(() -> find("empty").isVisible()));
    }

    @Test
    void explainsWhatIsNotAMinecraftFolder() throws Exception {
        show("es");
        Path photos = Files.createDirectories(temp.resolve("fotos"));
        add(photos);
        assertEquals(photos + " no es una carpeta de Minecraft. Elija la que contiene options.txt o mods.",
                text("message"));
        assertEquals(0, onScreen(() -> view.lookupAll(".instance").size()));
    }

    private Path shared() throws IOException {
        Path folder = Files.createDirectories(temp.resolve("Roaming/.minecraft"));
        for (String version : List.of("26.3", "1.20.1")) {
            Files.createDirectories(folder.resolve("versions/f" + version));
            Files.writeString(folder.resolve("versions/f" + version + "/f" + version + ".json"), "{\"inheritsFrom\":\""
                    + version + "\",\"libraries\":[{\"name\":\"net.fabricmc:fabric-loader:0.19.5\"}]}");
        }
        return folder;
    }

    @Test
    void asksAboutAFolderWithSeveralVersions() throws Exception {
        show("es");
        Path folder = shared();
        add(folder);
        assertEquals("¿Instalar el mod en «Minecraft»?", onScreen(() -> texts(find("dialog")).getFirst()));
        screenshot("folders-shared-es");
        press("cancel");
        update();
        assertNull(onScreen(() -> view.lookup("#dialog")));
        assertEquals("Minecraft|26.3 · Fabric|Esperando el primer SAVE|Sin el mod, por las demás versiones", row(0));
        toggle(0);
        toggle(0);
        press("confirm");
        update();
        assertEquals("Minecraft|26.3 · Fabric|Esperando el primer SAVE|Con el mod", row(0));
    }

    @Test
    void turnsFoldersOnAndOff() throws Exception {
        samples();
        show("es");
        toggle(0);
        assertEquals("Pruebas|1.20.1|No sincroniza|Sin el mod: es para Fabric 26.3", row(0));
        assertFalse(OptionsSync.open(hub, gameDir("Pruebas")).orElseThrow().loadsOnStart());
        toggle(0);
        assertTrue(OptionsSync.open(hub, gameDir("Pruebas")).orElseThrow().loadsOnStart());
    }

    @Test
    void savesTheOptionsOfAFolder() throws Exception {
        samples();
        show("es");
        press(0, ".save");
        assertTrue(onScreen(() -> ((TextField) find("saveName")).getText().endsWith(" · Pruebas")));
        screenshot("folders-save-es");
        onScreen(() -> {
            ((TextField) find("saveName")).setText("De Pruebas");
            return null;
        });
        press("confirm");
        assertEquals("Guardado. Las carpetas activadas usarán «De Pruebas».", text("message"));
        assertEquals("De Pruebas", new StateStore(hub).latestSave().orElseThrow().name());
        assertEquals("PvP 26.3|26.3 · Fabric|Al día|Con el mod", row(1));
    }

    /** Those of a folder without the mod, or without any worlds, are as before. */
    @Test
    void warnsAboutWorlds() throws Exception {
        samples();
        Path pvp = gameDir("PvP 26.3");
        folders.synchronize();
        new Worlds(hub).share(TestWorlds.create(pvp, "Casa", 1, 10), Progress.NONE);
        show("es");
        toggle(0);
        assertNull(onScreen(() -> view.lookup("#dialog")));
        assertTrue(row(0).contains("No sincroniza"), row(0));

        toggle(1);
        assertEquals("¿Apagar «PvP 26.3»?|Dejará de ver 1 mundo compartido, que sigue en Blizzard. Si lo quiere en esta "
                + "carpeta, use antes Devolver en Mundos.|Cancelar|Apagar",
                onScreen(() -> String.join("|", texts(find("dialog")))));
        screenshot("folders-worlds-es");
        press("cancel");
        assertTrue(onScreen(() -> ((CheckBox) node(1).lookup(".check-box")).isSelected()));
        assertTrue(folders.read().get(1).isSynchronized());
        toggle(1);
        press("confirm");
        assertFalse(folders.read().get(1).isSynchronized());
        toggle(1);
        assertNull(onScreen(() -> view.lookup("#dialog")));

        press(1, ".remove");
        assertEquals("¿Quitar «PvP 26.3»?", onScreen(() -> texts(find("dialog")).getFirst()));
        press("confirm");
        assertEquals(2, folders.read().size());
        assertEquals(1, new Worlds(hub).list().size());
    }

    @Test
    void removesAFolder() throws Exception {
        samples();
        show("es");
        open.add(gameDir("PvP 26.3"));
        press(1, ".remove");
        assertEquals("Cierre antes el Minecraft de «PvP 26.3».", text("message"));
        assertEquals(3, onScreen(() -> view.lookupAll(".instance").size()));
        open.clear();
        press(1, ".remove");
        assertEquals("«PvP 26.3» ya no se sincroniza.", text("message"));
        assertEquals(2, onScreen(() -> view.lookupAll(".instance").size()));
        assertFalse(Files.exists(gameDir("PvP 26.3").resolve("mods/Blizzard-1.7.0+26.3.jar")));
    }

    @Test
    void showsErrors() throws Exception {
        samples();
        show("es");
        Files.move(hub.root(), temp.resolve("aside"));
        Files.writeString(hub.root(), "");
        toggle(0);
        assertTrue(text("message").startsWith("Algo ha fallado: "), text("message"));
    }

    @Test
    void saysWhatFailedInAFolder() throws Exception {
        Path folder = added("PvP", "26.3", FABRIC, "version:5023\n");
        Files.writeString(folder.resolve("mods"), "");
        show("es");
        assertTrue(row(0).contains("|Algo ha fallado: "), row(0));
        screenshot("folders-error-es");
    }

    @Test
    void saysThatAFolderIsMissing() throws Exception {
        Path folder = added("PvP", "26.3", FABRIC, "version:5023\n");
        Files.move(folder.getParent(), temp.resolve("aside"));
        show("es");
        assertEquals("PvP|No se encuentra la carpeta", row(0));
        assertTrue(onScreen(() -> node(0).lookup(".save").isDisabled()));
        press(0, ".remove");
        assertTrue(onScreen(() -> find("empty").isVisible()));
    }

    @Test
    void scrollsThroughManyFolders() throws Exception {
        for (int i = 0; i < 40; i++) {
            added("Una carpeta con un nombre bastante largo, la número " + (i + 10), "1.21." + i, "net.neoforged",
                    "version:4000\n");
        }
        show("en");
        assertEquals(40, onScreen(() -> view.lookupAll(".instance").size()));
        screenshot("folders-many-en");
    }

    /** As Minecraft 1.8 writes it on Windows. */
    @Test
    void optionsThatAreNotInUtf8AreUsedToo() throws Exception {
        samples();
        Path options = gameDir("Skyblock").resolve("options.txt");
        Files.write(options, "fov:0.0\nkey_key.jump:57\nresourcePacks:[\"\u00a7bPvP.zip\"]\n".getBytes(StandardCharsets.ISO_8859_1));
        open.clear();
        show("es");
        assertEquals("fov:0.5\nkey_key.jump:57\nresourcePacks:[\"\u00a7bPvP.zip\"]\n",
                Files.readString(options, StandardCharsets.ISO_8859_1));
        assertTrue(row(2).startsWith("Skyblock|1.8.9 · Forge|Al día"), row(2));
    }

    @Test
    void oneUnreadableFolderDoesNotHideTheOthers() throws Exception {
        samples();
        Path options = gameDir("Pruebas").resolve("options.txt");
        Files.delete(options);
        Files.createDirectory(options);
        show("es");
        assertTrue(row(0).startsWith("Pruebas|1.20.1|No se pueden leer sus opciones"), row(0));
        assertEquals("PvP 26.3|26.3 · Fabric|Al día|Con el mod", row(1));
        toggle(0);
        assertFalse(onScreen(() -> ((CheckBox) node(0).lookup(".check-box")).isSelected()));
    }

    @Test
    void explainsThatNewFoldersHaveToOpenOnce() throws Exception {
        samples();
        added("Nueva", "1.21", null, null);
        show("es");
        assertEquals("Nueva|1.21|Tras abrirla una vez: «Mis controles»|Sin el mod: es para Fabric 26.3", row(0));
        assertTrue(onScreen(() -> node(0).lookup(".save").isDisabled()));
        // The mod knows the version of its game, even before there are any options.
        added("Nueva con mod", "26.3", FABRIC, null);
        update();
        assertEquals("Nueva con mod|26.3 · Fabric|Al abrirla: «Mis controles»|Con el mod", row(1));
    }

    @Test
    void errorsDisappearOnceSolved() throws Exception {
        samples();
        show("es");
        Path instances = hub.root().resolve("instances");
        Files.move(instances, temp.resolve("aside"));
        Files.createDirectories(instances.resolve("x.json"));
        update();
        assertTrue(text("problem").startsWith("Algo ha fallado: "), text("problem"));
        Files.delete(instances.resolve("x.json"));
        update();
        assertFalse(onScreen(() -> find("problem").isVisible()));
    }

    private void choose(Shared thing) throws Exception {
        onScreen(() -> {
            ((CheckBox) find("share-" + thing)).fire();
            return null;
        });
    }

    @Test
    void choosesWhatIsSynchronized() throws Exception {
        samples();
        show("es");
        press("choices");
        assertEquals("Qué se sincroniza en todas las carpetas", onScreen(() -> texts(find("dialog")).getFirst()));
        choose(Shared.VIDEO);
        screenshot("folders-choices-es");
        press("cancel");
        assertEquals(Set.of(), folders.choices().off());
        press("choices");
        choose(Shared.VIDEO);
        press("confirm");
        assertEquals(Set.of(Shared.VIDEO), folders.choices().off());
        assertTrue(row(1).endsWith("|Sin sincronizar: vídeo"), row(1));

        press(1, ".choose");
        assertEquals("Qué se sincroniza en «PvP 26.3»", onScreen(() -> texts(find("dialog")).getFirst()));
        assertTrue(onScreen(() -> find("share-VIDEO").isDisabled()));
        assertFalse(onScreen(() -> ((CheckBox) find("share-VIDEO")).isSelected()));
        assertFalse(onScreen(() -> find("share-PACKS").isDisabled()));
        choose(Shared.PACKS);
        choose(Shared.WORLDS);
        screenshot("folders-choices-one-es");
        press("confirm");
        String id = folders.find(gameDir("PvP 26.3")).orElseThrow().id();
        assertEquals(Set.of(Shared.PACKS, Shared.WORLDS), folders.choices().off(id));
        assertEquals(Set.of(Shared.VIDEO), folders.choices().off());
        assertTrue(row(1).endsWith("|Sin sincronizar: vídeo, resource packs, mundos"), row(1));
        screenshot("folders-unshared-es");

        // One that was off for the folder stays so while it is off for all of them.
        folders.choices().turnOff(id, Set.of(Shared.VIDEO));
        press(1, ".choose");
        choose(Shared.SOUND);
        press("confirm");
        assertEquals(Set.of(Shared.VIDEO, Shared.SOUND), folders.choices().off(id));
    }

    @Test
    void choosesAgainIfTheChoicesAreDamaged() throws Exception {
        samples();
        Files.writeString(hub.root().resolve("sync.json"), "{");
        show("es");
        press("choices");
        assertFalse(onScreen(() -> ((CheckBox) find("share-PACKS")).isSelected()));
        choose(Shared.PACKS);
        press("confirm");
        assertEquals(EnumSet.complementOf(EnumSet.of(Shared.PACKS)), folders.choices().off());
    }

    @Test
    void choosesInEnglish() throws Exception {
        samples();
        show("en");
        press("choices");
        assertEquals("What is synchronized in every folder", onScreen(() -> texts(find("dialog")).getFirst()));
        screenshot("folders-choices-en");
    }
}
