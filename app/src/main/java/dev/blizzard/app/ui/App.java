package dev.blizzard.app.ui;

import dev.blizzard.app.FoldersModel;
import dev.blizzard.app.OptionsModel;
import dev.blizzard.app.folders.ModInstaller;
import dev.blizzard.app.folders.OpenGames;
import dev.blizzard.hub.HubFolder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.Future;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import javafx.util.Duration;

/** The window of the app. */
public final class App extends Application {
    private static final Duration REFRESH = Duration.seconds(2);

    /** The folder with the mods, which the installed program knows. */
    private static final Path MODS = Path.of(System.getProperty("blizzard.mods", "mods"));

    private Future<?> reading;

    @Override
    public void start(Stage stage) throws IOException {
        String system = System.getProperty("os.name");
        Path home = Path.of(System.getProperty("user.home"));
        HubFolder hub = HubFolder.locate(System.getenv(), system, home);
        FoldersModel folders = new FoldersModel(hub, new ModInstaller(MODS), new OpenGames());
        Texts texts = new Texts(Locale.getDefault(Locale.Category.DISPLAY));
        FileWork files = new FileWork();
        MainView view = new MainView(new FoldersView(folders, texts, files),
                new OptionsView(new OptionsModel(hub, folders), texts, files), folders, texts, files);

        stage.setTitle("Blizzard");
        stage.getIcons().add(new Image(App.class.getResourceAsStream("icon.png")));
        stage.setScene(new Scene(view, 940, 600));
        stage.setMinWidth(820);
        stage.setMinHeight(420);
        stage.setOnCloseRequest(event -> {
            event.consume();
            view.leave(stage::close);
        });
        stage.show();

        reading = view.refresh();
        Timeline refresh = new Timeline(new KeyFrame(REFRESH, event -> {
            // With a slow disk, clicks would have to wait for all of them.
            if (reading.isDone()) {
                reading = view.refresh();
            }
        }));
        refresh.setCycleCount(Animation.INDEFINITE);
        refresh.play();
    }

}
