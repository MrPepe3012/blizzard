package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.blizzard.app.InstancesModel;
import dev.blizzard.app.PrismLocation;
import dev.blizzard.app.prism.LaunchHook;
import dev.blizzard.app.prism.PrismFolder;
import dev.blizzard.app.prism.TestHooks;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.OptionsSync;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.stream.Collectors;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Labeled;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Uses the real window with a sample folder of Prism Launcher. */
class InstancesViewTest {
    private static final String HEADER = "[General]\nConfigVersion=1.3\n";

    @TempDir
    private Path temp;
    private HubFolder hub;
    private PrismFolder prism;
    private boolean prismOpen;
    private boolean broken;
    private InstancesView view;
    private Stage stage;

    @BeforeAll
    static void startJavaFx() {
        Platform.startup(() -> { });
        Platform.setImplicitExit(false);
    }

    @BeforeEach
    void setUp() throws IOException {
        hub = new HubFolder(temp.resolve("hub"));
        prism = new PrismFolder(Files.createDirectories(temp.resolve("prism")));
        Files.writeString(prism.config(), HEADER);
    }

    @AfterEach
    void close() throws Exception {
        if (stage != null) {
            onScreen(() -> {
                stage.close();
                return null;
            });
        }
    }

    private static <T> T onScreen(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get();
    }

    private Path instance(String name, String version, String loader, String options) throws IOException {
        Path root = Files.createDirectories(prism.root().resolve("instances").resolve(name));
        Files.writeString(root.resolve("instance.cfg"), HEADER + "name=" + name + "\n");
        Files.writeString(root.resolve("mmc-pack.json"), "{\"components\":[{\"uid\":\"net.minecraft\",\"version\":\""
                + version + "\"}" + (loader == null ? "" : ",{\"uid\":\"" + loader + "\",\"version\":\"1\"}") + "]}");
        Path gameDir = Files.createDirectories(root.resolve("minecraft"));
        if (options != null) {
            Files.writeString(gameDir.resolve("options.txt"), options);
        }
        return gameDir;
    }

    private void samples() throws IOException {
        Path recent = instance("PvP 26.3", "26.3", "net.fabricmc.fabric-loader", "version:5023\nfov:0.5\n");
        OptionsSync.connect(hub, recent, 5023).save("Mis controles");
        instance("Pruebas", "1.20.1", null, "version:3465\nfov:0.0\n");
        instance("Skyblock", "1.8.9", "net.minecraftforge", "fov:0.0\nkey_key.jump:57\n");
    }

    private void show(String language) throws Exception {
        show(language, Optional.of(prism));
    }

    private void show(String language, Optional<PrismFolder> byDefault) throws Exception {
        view = onScreen(() -> {
            InstancesModel model = new InstancesModel(hub, new PrismLocation(hub, byDefault), this::hook);
            InstancesView created = new InstancesView(model, new Texts(Locale.of(language)));
            stage = new Stage();
            stage.setScene(new Scene(created, 760, 460));
            stage.show();
            return created;
        });
        update();
    }

    private LaunchHook hook(PrismFolder folder) {
        if (broken) {
            throw new IllegalStateException("disk");
        }
        return TestHooks.create(folder, hub, () -> prismOpen);
    }

    private void update() throws Exception {
        view.refresh().get();
        onScreen(() -> null);
    }

    private void press(String id) throws Exception {
        onScreen(() -> {
            ((ButtonBase) find(id)).fire();
            return null;
        });
        update();
    }

    private Node find(String id) {
        Node node = view.lookup("#" + id);
        assertNotNull(node, id);
        return node;
    }

    private String text(String id) throws Exception {
        return onScreen(() -> ((Labeled) find(id)).getText());
    }

    /** What one instance shows, from left to right. */
    private String row(int index) throws Exception {
        return onScreen(() -> texts(view.lookupAll(".instance").stream().toList().get(index)).stream()
                .collect(Collectors.joining("|")));
    }

    private static List<String> texts(Node node) {
        if (!node.isVisible()) {
            return List.of();
        }
        if (node instanceof Labeled labeled) {
            return labeled.getText().isEmpty() ? List.of() : List.of(labeled.getText());
        }
        return node instanceof Parent parent
                ? parent.getChildrenUnmodifiable().stream().flatMap(child -> texts(child).stream()).toList()
                : List.of();
    }

    private void toggle(int index) throws Exception {
        onScreen(() -> {
            ((CheckBox) view.lookupAll(".instance").stream().toList().get(index).lookup(".check-box")).fire();
            return null;
        });
        update();
    }

    private void screenshot(String name) throws Exception {
        WritableImage image = onScreen(() -> view.getScene().snapshot(null));
        BufferedImage copy = new BufferedImage((int) image.getWidth(), (int) image.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < copy.getHeight(); y++) {
            for (int x = 0; x < copy.getWidth(); x++) {
                copy.setRGB(x, y, image.getPixelReader().getArgb(x, y));
            }
        }
        File folder = new File(System.getProperty("blizzard.screenshots"));
        folder.mkdirs();
        ImageIO.write(copy, "png", new File(folder, name + ".png"));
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
            view.choose(temp);
            return null;
        });
        update();
        assertEquals("En esa carpeta no está prismlauncher.cfg.", text("message"));
        onScreen(() -> {
            view.choose(prism.root());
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
            view.choose(prism.root());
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
