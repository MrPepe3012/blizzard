package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.prism.PrismFolder;
import dev.blizzard.hub.OptionsSync;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import javafx.scene.control.CheckBox;
import org.junit.jupiter.api.Test;

/** Uses the real window with a sample folder of Prism Launcher. */
class InstancesViewTest extends ViewTest {
    private InstancesView instances;

    private void show(String language) throws Exception {
        show(language, Optional.of(prism));
    }

    private void show(String language, Optional<PrismFolder> byDefault) throws Exception {
        instances = open(() -> new InstancesView(instances(byDefault), new Texts(Locale.of(language)), new FileWork()));
        update();
    }

    @Override
    void update() throws Exception {
        instances.refresh().get();
        onScreen(() -> null);
    }

    /** What one instance shows, from left to right. */
    private String row(int index) throws Exception {
        return onScreen(() -> texts(view.lookupAll(".instance").stream().toList().get(index)).stream()
                .collect(Collectors.joining("|")));
    }

    private void toggle(int index) throws Exception {
        onScreen(() -> {
            ((CheckBox) view.lookupAll(".instance").stream().toList().get(index).lookup(".check-box")).fire();
            return null;
        });
        update();
    }

    @Test
    void showsEveryInstance() throws Exception {
        samples();
        show("es");
        assertEquals("PvP 26.3|26.3 · Fabric|Al día", row(1));
        assertEquals("Pruebas|1.20.1|No sincroniza", row(0));
        assertEquals("Skyblock|1.8.9 · Forge|No sincroniza", row(2));
        screenshot("disconnected-es");
    }

    @Test
    void turnsInstancesOnAndOff() throws Exception {
        samples();
        show("es");
        toggle(0);
        toggle(2);
        assertEquals("Pruebas|1.20.1|Al abrirla: «Mis controles»", row(0));
        assertEquals("Skyblock|1.8.9 · Forge|Al abrirla: «Mis controles»|Solo ratón, sonido y vídeo básico", row(2));
        assertTrue(OptionsSync.open(hub, prism.root().resolve("instances/Pruebas/minecraft")).orElseThrow()
                .loadsOnStart());
        try (var copies = Files.list(hub.root().resolve("backups/options"))) {
            assertEquals(2, copies.count());
        }
        screenshot("some-on-es");

        toggle(0);
        toggle(1);
        assertEquals("Pruebas|1.20.1|No sincroniza", row(0));
        assertEquals("PvP 26.3|26.3 · Fabric|No sincroniza", row(1));
    }

    @Test
    void connectsAndDisconnects() throws Exception {
        samples();
        show("en");
        assertEquals("Prism Launcher is not connected", text("connection"));
        assertEquals("Connect", text("connect"));
        press("connect");
        assertEquals("Connected to Prism Launcher", text("connection"));
        assertEquals("Disconnect", text("connect"));
        assertTrue(Files.readString(prism.config()).contains("Blizzard Sync.exe"));
        screenshot("connected-en");
        press("connect");
        assertEquals("Prism Launcher is not connected", text("connection"));
    }

    @Test
    void waitsUntilPrismIsClosed() throws Exception {
        prismOpen = true;
        show("es");
        assertTrue(onScreen(() -> find("connect").isDisabled()));
        assertEquals("Cierre Prism Launcher para continuar", text("hint"));
        prismOpen = false;
        update();
        assertFalse(onScreen(() -> find("connect").isDisabled()));
        assertFalse(onScreen(() -> find("hint").isVisible()));
    }

    @Test
    void letsChooseTheFolder() throws Exception {
        samples();
        show("es", Optional.empty());
        assertEquals("No se encuentra Prism Launcher", text("connection"));
        assertEquals("Elegir carpeta…", text("connect"));
        screenshot("not-found-es");
        onScreen(() -> {
            instances.choose(temp);
            return null;
        });
        update();
        assertEquals("En esa carpeta no está prismlauncher.cfg.", text("message"));
        onScreen(() -> {
            instances.choose(prism.root());
            return null;
        });
        update();
        assertEquals("Prism Launcher sin conectar", text("connection"));
        assertEquals("PvP 26.3|26.3 · Fabric|Al día", row(1));
    }

    @Test
    void namesTheInstancesWithAnIncompatibleCommand() throws Exception {
        samples();
        Files.writeString(prism.root().resolve("instances/PvP 26.3/instance.cfg"),
                HEADER + "name=PvP 26.3\nOverrideCommands=true\nPreLaunchCommand=a & b\n");
        show("es");
        assertEquals("PvP 26.3|26.3 · Fabric|Al día|Tiene un comando al que no se puede añadir Blizzard", row(1));
    }

    @Test
    void saysThatThereAreNoInstances() throws Exception {
        show("es");
        assertEquals("Prism Launcher aún no tiene instancias.", text("empty"));
        screenshot("empty-es");
    }

    @Test
    void showsErrors() throws Exception {
        samples();
        show("es");
        Files.move(hub.root(), temp.resolve("aside"));
        Files.writeString(hub.root(), "");
        toggle(0);
        assertTrue(text("message").startsWith("Algo ha fallado: "), text("message"));
        assertEquals("Pruebas|1.20.1|No sincroniza", row(0));
        assertFalse(onScreen(() -> ((CheckBox) view.lookupAll(".instance").stream().toList().get(0)
                .lookup(".check-box")).isSelected()));
    }

    @Test
    void scrollsThroughManyInstances() throws Exception {
        for (int i = 0; i < 40; i++) {
            instance("Una instancia con un nombre bastante largo, la número " + (i + 10), "1.21.%d".formatted(i),
                    "net.neoforged", "version:4000\n");
        }
        show("es");
        toggle(0);
        assertEquals(40, onScreen(() -> view.lookupAll(".instance").size()));
        screenshot("many-es");
    }

    /** As Minecraft 1.8 writes it on Windows. */
    @Test
    void optionsThatAreNotInUtf8AreUsedToo() throws Exception {
        samples();
        Files.write(prism.root().resolve("instances/Skyblock/minecraft/options.txt"),
                "fov:0.0\nkey_key.jump:57\nresourcePacks:[\"\u00a7bPvP.zip\"]\n".getBytes(StandardCharsets.ISO_8859_1));
        show("es");
        toggle(2);
        assertEquals("Skyblock|1.8.9 · Forge|Al abrirla: «Mis controles»|Solo ratón, sonido y vídeo básico", row(2));
        toggle(2);
        assertEquals("Skyblock|1.8.9 · Forge|No sincroniza", row(2));
    }

    @Test
    void oneUnreadableInstanceDoesNotHideTheOthers() throws Exception {
        samples();
        show("es");
        toggle(0);
        Path options = prism.root().resolve("instances/Pruebas/minecraft/options.txt");
        Files.delete(options);
        Files.createDirectory(options);
        update();
        assertEquals("Pruebas|1.20.1|No se pueden leer sus opciones", row(0));
        assertEquals("PvP 26.3|26.3 · Fabric|Al día", row(1));
        toggle(0);
        assertEquals("Pruebas|1.20.1|No sincroniza", row(0));
    }

    @Test
    void explainsThatNewInstancesHaveToStartOnce() throws Exception {
        samples();
        instance("Nueva", "26.3", null, null);
        show("es");
        toggle(0);
        assertEquals("Nueva|26.3|Tras abrirla una vez: «Mis controles»", row(0));
    }

    @Test
    void changesToAnotherFolder() throws Exception {
        samples();
        PrismFolder old = new PrismFolder(Files.createDirectories(temp.resolve("viejo")));
        Files.writeString(old.config(), HEADER);
        show("es", Optional.of(old));
        assertEquals(old.root().toString(), text("folder"));
        assertTrue(onScreen(() -> find("change").isVisible()));
        onScreen(() -> {
            instances.choose(prism.root());
            return null;
        });
        update();
        assertEquals(prism.root().toString(), text("folder"));
        assertEquals("PvP 26.3|26.3 · Fabric|Al día", row(1));
    }

    @Test
    void explainsWhyItCannotConnect() throws Exception {
        samples();
        Files.writeString(prism.config(), HEADER + "PreLaunchCommand=a & b\n");
        show("es");
        press("connect");
        assertEquals("Prism Launcher sin conectar", text("connection"));
        assertEquals("Prism Launcher ya ejecuta otro comando antes de cada partida, y Blizzard no se le puede añadir: a & b",
                text("problem"));
        assertEquals("PvP 26.3|26.3 · Fabric|Al día", row(1));
        screenshot("conflict-es");
    }

    @Test
    void errorsDisappearOnceSolved() throws Exception {
        show("es");
        broken = true;
        update();
        assertTrue(text("problem").startsWith("Algo ha fallado: "), text("problem"));
        broken = false;
        update();
        assertFalse(onScreen(() -> find("problem").isVisible()));
    }
}
