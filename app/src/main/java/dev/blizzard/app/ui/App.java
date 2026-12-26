package dev.blizzard.app.ui;

import dev.blizzard.app.InstancesModel;
import dev.blizzard.app.OptionsModel;
import dev.blizzard.app.PrismLocation;
import dev.blizzard.app.prism.HookCommand;
import dev.blizzard.app.prism.LaunchHook;
import dev.blizzard.app.prism.PrismFolder;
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

    private Future<?> reading;

    @Override
    public void start(Stage stage) throws IOException {
        String system = System.getProperty("os.name");
        Path home = Path.of(System.getProperty("user.home"));
        HubFolder hub = HubFolder.locate(System.getenv(), system, home);
        PrismLocation location = new PrismLocation(hub, PrismFolder.locate(System.getenv(), system, home));
        InstancesModel instances = new InstancesModel(hub, location,
                prism -> new LaunchHook(prism, hub, syncProgram()));
        Texts texts = new Texts(Locale.getDefault(Locale.Category.DISPLAY));
        FileWork files = new FileWork();
        MainView view = new MainView(new InstancesView(instances, texts, files),
                new OptionsView(new OptionsModel(hub, instances), texts, files), texts);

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

    /** It is installed next to this program. */
    private static Path syncProgram() {
        String program = System.getProperty("jpackage.app-path",
                ProcessHandle.current().info().command().orElse("."));
        return Path.of(program).toAbsolutePath().resolveSibling(HookCommand.PROGRAM_NAME);
    }
}
