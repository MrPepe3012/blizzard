package dev.blizzard.app.ui;

import dev.blizzard.app.AppSettings;
import dev.blizzard.app.FoldersModel;
import dev.blizzard.app.OptionsModel;
import dev.blizzard.app.PacksModel;
import dev.blizzard.app.ScreenshotsModel;
import dev.blizzard.app.ServersModel;
import dev.blizzard.app.WorldsModel;
import dev.blizzard.app.background.Autostart;
import dev.blizzard.app.background.SingleWindow;
import dev.blizzard.app.background.Tray;
import dev.blizzard.app.folders.ModInstaller;
import dev.blizzard.app.folders.OpenGames;
import dev.blizzard.app.prism.PrismCleanup;
import dev.blizzard.hub.HubFolder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.Future;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import javafx.util.Duration;

/** The window of the app, which stays next to the clock when it is closed. */
public final class App extends Application {
    private static final Duration REFRESH = Duration.seconds(2);
    /** Without the window, folders are looked at once every so many times. */
    private static final int BACKGROUND_REFRESHES = 5;
    /** The folder with the mods, which the installed program knows. */
    private static final Path MODS = Path.of(System.getProperty("blizzard.mods", "mods"));
    /** Set by the installed program. */
    private static final String PROGRAM = System.getProperty("jpackage.app-path");
    private static final int[] ICONS = {16, 32, 256};
    /** Whether the user knows that closing the window does not close the app. */
    private static final String EXPLAINED = "explained";

    private final FileWork files = new FileWork();
    private final Texts texts = new Texts(Locale.getDefault(Locale.Category.DISPLAY));
    private AppSettings settings;
    private PrismCleanup prism;
    private MainView view;
    private Stage stage;
    /** Null if this computer does not have a place for it. */
    private Tray tray;
    private boolean trayShown;
    private Future<?> reading;
    private int refreshes;

    @Override
    public void start(Stage stage) throws IOException {
        this.stage = stage;
        String system = System.getProperty("os.name");
        Path home = Path.of(System.getProperty("user.home"));
        HubFolder hub = HubFolder.locate(System.getenv(), system, home);
        boolean background = getParameters().getRaw().contains(Autostart.BACKGROUND);
        if (isOpen(hub, background)) {
            Platform.exit();
            return;
        }
        settings = new AppSettings(hub.root().resolve("app.json"));
        prism = new PrismCleanup(hub, System.getenv(), system, home);
        OpenGames games = new OpenGames();
        FoldersModel folders = new FoldersModel(hub, new ModInstaller(MODS), games);
        WorldsModel worlds = new WorldsModel(hub, folders, games);
        view = new MainView(new FoldersView(folders, texts, files),
                new OptionsView(new OptionsModel(hub, folders), texts, files),
                new PacksView(new PacksModel(hub), texts, files),
                new WorldsView(worlds, texts, files),
                new ServersView(new ServersModel(hub), texts, files),
                new ScreenshotsView(new ScreenshotsModel(hub), texts, files), folders, texts, files);
        if (PROGRAM != null && system.startsWith("Windows")) {
            Autostart autostart = new Autostart(settings, PROGRAM);
            view.addStartOption(autostart);
            files.run(() -> {
                autostart.apply();
                return null;
            }, done -> { }, e -> { });
        }

        stage.setTitle("Blizzard");
        for (int size : ICONS) {
            stage.getIcons().add(new Image(App.class.getResourceAsStream("icon-" + size + ".png")));
        }
        stage.setScene(new Scene(view, 940, 600));
        stage.setMinWidth(820);
        stage.setMinHeight(420);
        stage.setOnCloseRequest(event -> {
            event.consume();
            if (trayShown) {
                view.leave(this::close);
            } else {
                // There would be no way to open it again.
                view.quit(this::exit);
            }
        });
        if (Tray.isSupported()) {
            Platform.setImplicitExit(false);
            tray = new Tray(App.class.getResource(Tray.isLarge() ? "icon-32.png" : "icon-16.png"), texts.get("tray.open"), texts.get("tray.quit"),
                    () -> Platform.runLater(this::show), () -> Platform.runLater(this::quit));
            trayShown = tray.show();
        }
        if (!background || tray == null) {
            show();
        }

        files.run(() -> {
            new ScreenshotsModel(hub).emptyTrash();
            new ServersModel(hub).emptyTrash();
            new PacksModel(hub).emptyTrash();
            worlds.emptyTrash();
            return null;
        }, done -> { }, e -> { });
        reading = view.refresh();
        Timeline refresh = new Timeline(new KeyFrame(REFRESH, event -> refresh()));
        refresh.setCycleCount(Animation.INDEFINITE);
        refresh.play();
    }

    /** Whether the app is already open. If so, it shows its window, unless Windows is what has started this one. */
    private boolean isOpen(HubFolder hub, boolean background) {
        try {
            SingleWindow single = new SingleWindow(hub.root().resolve("app"));
            if (single.isFirst(() -> Platform.runLater(this::show))) {
                return false;
            }
            if (!background) {
                single.askToShow();
            }
            return true;
        } catch (IOException e) {
            // The window will say what is wrong with the folder.
            return false;
        }
    }

    private void refresh() {
        if (tray != null && !trayShown) {
            trayShown = tray.show();
        }
        // With a slow disk, clicks would have to wait for all of them.
        if (!reading.isDone() || refreshes++ % (stage.isShowing() ? 1 : BACKGROUND_REFRESHES) != 0) {
            return;
        }
        if (prism != null) {
            files.run(prism::run, done -> prism = done ? null : prism, e -> prism = null);
        }
        reading = stage.isShowing() ? view.refresh() : view.synchronize();
    }

    private void show() {
        stage.show();
        stage.setIconified(false);
        // Windows does not let a program put its window in front in any other way.
        stage.setAlwaysOnTop(true);
        stage.toFront();
        stage.setAlwaysOnTop(false);
        refreshes = 0;
    }

    private void close() {
        stage.hide();
        if (!settings.get(EXPLAINED, false)) {
            tray.say(texts.get("tray.explanation"));
            files.run(() -> {
                settings.set(EXPLAINED, true);
                return null;
            }, done -> { }, e -> { });
        }
    }

    /** Asks first if there are changes that are not saved, or worlds that are being copied. */
    private void quit() {
        view.quit(this::exit);
        show();
    }

    /** What is being written is finished first. */
    private void exit() {
        stage.hide();
        files.close();
        System.exit(0);
    }
}
