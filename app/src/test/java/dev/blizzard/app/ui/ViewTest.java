package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import dev.blizzard.app.FoldersModel;
import dev.blizzard.app.OptionsModel;
import dev.blizzard.app.PacksModel;
import dev.blizzard.app.ScreenshotsModel;
import dev.blizzard.app.ServersModel;
import dev.blizzard.app.WorldsModel;
import dev.blizzard.app.folders.TestMods;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.OptionsSync;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Labeled;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/** The real window, with sample folders. */
abstract class ViewTest {
    static final int WIDTH = 920;
    static final int HEIGHT = 580;
    static final String FABRIC = "net.fabricmc.fabric-loader";

    @TempDir
    Path temp;
    HubFolder hub;
    FoldersModel folders;
    /** The folders whose game is open. */
    final Set<Path> open = new HashSet<>();
    Parent view;
    private Stage stage;

    @BeforeAll
    static void startJavaFx() {
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException e) {
            // Another test class has already started it.
        }
        Platform.setImplicitExit(false);
    }

    @BeforeEach
    void setUp() throws IOException {
        hub = new HubFolder(temp.resolve("hub"));
        folders = new FoldersModel(hub, TestMods.installer(temp.resolve("bundle")), open::contains);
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

    /** Every section, as the app has them. */
    MainView everything(FoldersView section, Texts texts, FileWork files) {
        return new MainView(section, new OptionsView(new OptionsModel(hub, folders), texts, files),
                new PacksView(new PacksModel(hub), texts, files),
                new WorldsView(new WorldsModel(hub, folders, open::contains), texts, files),
                new ServersView(new ServersModel(hub), texts, files),
                new ScreenshotsView(new ScreenshotsModel(hub), texts, files), folders, texts, files);
    }

    static <T> T onScreen(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get();
    }

    Path gameDir(String name) {
        return temp.resolve("instances").resolve(name).resolve("minecraft");
    }

    /** A folder as Prism Launcher makes them, which is not in the list yet. */
    Path instance(String name, String version, String loader, String options) throws IOException {
        Path gameDir = Files.createDirectories(gameDir(name));
        Files.writeString(gameDir.resolveSibling("instance.cfg"), "[General]\nname=" + name + "\n");
        Files.writeString(gameDir.resolveSibling("mmc-pack.json"), "{\"components\":[{\"uid\":\"net.minecraft\","
                + "\"version\":\"" + version + "\"}" + (loader == null ? "" : ",{\"uid\":\"" + loader
                + "\",\"version\":\"1\"}") + "]}");
        if (options != null) {
            Files.writeString(gameDir.resolve("options.txt"), options);
        }
        return gameDir;
    }

    /** One that is in the list. */
    Path added(String name, String version, String loader, String options) throws IOException {
        Path gameDir = instance(name, version, loader, options);
        folders.add(gameDir);
        return gameDir;
    }

    /** "PvP 26.3", which has saved "Mis controles", "Pruebas" and "Skyblock". Their games are open. */
    void samples() throws IOException {
        Path recent = added("PvP 26.3", "26.3", FABRIC, "version:5023\nfov:0.5\n");
        OptionsSync.connect(hub, recent, 5023).save("Mis controles");
        open.add(added("Pruebas", "1.20.1", null, "version:3465\nfov:0.0\n"));
        open.add(added("Skyblock", "1.8.9", "net.minecraftforge", "fov:0.0\nkey_key.jump:57\n"));
    }

    /** Reads the folders again and waits until the result is on the screen. */
    abstract void update() throws Exception;

    /** Waits until what was shown has its place in the window: until then, it cannot be found in it. */
    void settle() throws Exception {
        onScreen(() -> {
            view.applyCss();
            view.layout();
            return null;
        });
    }

    <T extends Parent> T open(Callable<T> create) throws Exception {
        T created = onScreen(() -> {
            T parent = create.call();
            stage = new Stage();
            stage.setScene(new Scene(parent, WIDTH, HEIGHT));
            stage.show();
            return parent;
        });
        view = created;
        return created;
    }

    void press(String id) throws Exception {
        onScreen(() -> {
            ((ButtonBase) find(id)).fire();
            return null;
        });
        update();
    }

    Node find(String id) {
        Node node = view.lookup("#" + id);
        assertNotNull(node, id);
        return node;
    }

    String text(String id) throws Exception {
        return onScreen(() -> ((Labeled) find(id)).getText());
    }

    static List<String> texts(Node node) {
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

    void screenshot(String name) throws Exception {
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
}
