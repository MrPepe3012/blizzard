package dev.blizzard.app.ui;

import dev.blizzard.hub.Screenshot;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Screen;

/** One screenshot, as large as fits. */
final class ScreenshotViewer extends BorderPane {
    /** What can be done with the screenshot. */
    interface Actions {
        void copy(Screenshot screenshot);

        void showInFolder(Screenshot screenshot);

        void delete(Screenshot screenshot);

        void previous();

        void next();

        void close();
    }

    private final Texts texts;
    private final Thumbnails<Screenshot> images;
    private final Label title = new Label();
    private final ImageView image = new ImageView();
    private final Label damaged = new Label();
    private final Button previous;
    private final Button next;
    /** Also read by the thread that loads the images. */
    private volatile Screenshot shown;

    ScreenshotViewer(Texts texts, Thumbnails<Screenshot> images, Actions actions) {
        this.texts = texts;
        this.images = images;
        setId("viewer");
        getStyleClass().add("viewer");
        setFocusTraversable(true);
        title.setId("viewed");
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox bar = new HBox(title, space,
                button("copy", texts.get("screenshots.copy"), () -> actions.copy(shown)),
                button("reveal", texts.get("screenshots.reveal"), () -> actions.showInFolder(shown)),
                button("delete", texts.get("screenshots.delete"), () -> actions.delete(shown)),
                button("closeViewer", texts.get("close"), actions::close));
        bar.getStyleClass().addAll("header", "viewer-bar");
        previous = arrow("previous", "‹", texts.get("screenshots.previous"), actions::previous);
        next = arrow("next", "›", texts.get("screenshots.next"), actions::next);

        image.setId("image");
        image.setPreserveRatio(true);
        damaged.getStyleClass().add("dim");
        StackPane frame = new StackPane(damaged, image);
        frame.setMinSize(0, 0);
        image.fitWidthProperty().bind(frame.widthProperty());
        image.fitHeightProperty().bind(frame.heightProperty());
        setTop(bar);
        setLeft(previous);
        setCenter(frame);
        setRight(next);
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            Runnable action = keyAction(event.getCode(), actions);
            if (action != null) {
                action.run();
                event.consume();
            }
        });
    }

    private Runnable keyAction(KeyCode key, Actions actions) {
        return switch (key) {
            case LEFT -> previous::fire;
            case RIGHT -> next::fire;
            case ESCAPE -> actions::close;
            default -> null;
        };
    }

    private static Button button(String id, String text, Runnable action) {
        return Dialog.button(id, text, action);
    }

    private static Button arrow(String id, String text, String name, Runnable action) {
        Button arrow = button(id, text, action);
        arrow.setAccessibleText(name);
        arrow.getStyleClass().add("arrow");
        arrow.setMaxHeight(Double.MAX_VALUE);
        // The keyboard has its own arrows. Without the focus, it is not lost at the first and the last one.
        arrow.setFocusTraversable(false);
        return arrow;
    }

    Screenshot shown() {
        return shown;
    }

    void show(Screenshot screenshot, boolean first, boolean last) {
        title.setText(screenshot.instanceName() + " · " + texts.day(screenshot.time()));
        previous.setDisable(first);
        next.setDisable(last);
        if (screenshot.equals(shown)) {
            return;
        }
        shown = screenshot;
        damaged.setText("");
        // The small one, until the other one is ready.
        image.setImage(images.kept(screenshot));
        Rectangle2D screen = Screen.getPrimary().getBounds();
        double scale = Screen.getPrimary().getOutputScaleX();
        images.load(screenshot, screen.getWidth() * scale, screen.getHeight() * scale,
                () -> screenshot.equals(shown), loaded -> {
                    image.setImage(loaded);
                    damaged.setText(loaded == null ? screenshot.file().getFileName().toString() : "");
                });
    }

    /** Forgets the image, which takes a lot of memory. */
    void clear() {
        shown = null;
        image.setImage(null);
    }
}
