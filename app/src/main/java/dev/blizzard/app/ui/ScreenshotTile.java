package dev.blizzard.app.ui;

import dev.blizzard.hub.Screenshot;
import java.util.function.Consumer;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** A small screenshot, with its folder and its date. */
final class ScreenshotTile extends Button {
    private static final double RATIO = 9.0 / 16;

    private final Texts texts;
    private final Thumbnails<Screenshot> thumbnails;
    private final ImageView image = new ImageView();
    private final Label damaged = new Label();
    private final StackPane frame = new StackPane(damaged, image);
    private final Label folder = new Label();
    private final Label time = new Label();
    /** Also read by the thread that loads the images. */
    private volatile Screenshot shown;

    ScreenshotTile(Texts texts, Thumbnails<Screenshot> thumbnails, Consumer<Screenshot> onOpen) {
        this.texts = texts;
        this.thumbnails = thumbnails;
        getStyleClass().setAll("shot");
        image.getStyleClass().add("thumbnail");
        image.setPreserveRatio(true);
        damaged.getStyleClass().add("dim");
        damaged.setVisible(false);
        frame.getStyleClass().add("frame");
        time.getStyleClass().addAll("dim", "path");
        VBox content = new VBox(frame, folder, time);
        content.setAlignment(Pos.CENTER_LEFT);
        setGraphic(content);
        setOnAction(event -> onOpen.accept(shown));
    }

    void resize(double width) {
        double height = Math.floor(width * RATIO);
        image.setFitWidth(width);
        image.setFitHeight(height);
        frame.setMinSize(width, height);
        frame.setMaxSize(width, height);
        folder.setMaxWidth(width);
        damaged.setMaxWidth(width);
    }

    Screenshot shown() {
        return shown;
    }

    /** Shows a screenshot, or nothing if it is null. */
    void show(Screenshot screenshot) {
        setVisible(screenshot != null);
        if (screenshot == null) {
            shown = null;
            image.setImage(null);
            return;
        }
        folder.setText(screenshot.instanceName());
        time.setText(texts.day(screenshot.time()));
        setAccessibleText(folder.getText() + ", " + time.getText());
        if (screenshot.equals(shown)) {
            return;
        }
        shown = screenshot;
        damaged.setVisible(false);
        Image known = thumbnails.kept(screenshot);
        image.setImage(known);
        if (known == null) {
            thumbnails.load(screenshot, () -> screenshot.equals(shown), loaded -> {
                image.setImage(loaded);
                damaged.setText(screenshot.file().getFileName().toString());
                damaged.setVisible(loaded == null);
            });
        }
    }
}
