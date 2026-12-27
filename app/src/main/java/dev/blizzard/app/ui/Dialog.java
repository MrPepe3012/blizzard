package dev.blizzard.app.ui;

import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** A panel over a section, which cannot be used until it is closed. */
class Dialog extends VBox {
    private static final double WIDTH = 560;
    private static final double LIST_HEIGHT = 300;

    private final Runnable onClose;

    Dialog(String title, Runnable onClose) {
        this.onClose = onClose;
        setId("dialog");
        getStyleClass().add("dialog");
        setMaxWidth(WIDTH);
        setMaxHeight(USE_PREF_SIZE);
        Label heading = new Label(title);
        heading.getStyleClass().add("title");
        getChildren().add(heading);
        addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                close();
                event.consume();
            }
        });
    }

    final void close() {
        onClose.run();
    }

    final Label text(String text, String styleClass) {
        Label label = new Label(text);
        label.getStyleClass().add(styleClass);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    static Button button(String id, String text, Runnable action) {
        Button button = new Button(text);
        button.setId(id);
        button.setOnAction(event -> action.run());
        return button;
    }

    /** Something with a detail below, and what can be done with it. */
    static HBox line(String name, String detail, Node action) {
        Label below = new Label(detail);
        below.getStyleClass().add("dim");
        VBox left = new VBox(new Label(name), below);
        left.setMinWidth(0);
        HBox.setHgrow(left, Priority.ALWAYS);
        HBox line = new HBox(left, action);
        line.getStyleClass().add("location");
        return line;
    }

    /** What may not fit. */
    static ScrollPane list(Node content) {
        ScrollPane list = new ScrollPane(content);
        list.setFitToWidth(true);
        list.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        list.setMaxHeight(LIST_HEIGHT);
        return list;
    }

    static HBox buttons(Button... buttons) {
        HBox row = new HBox(buttons);
        row.getStyleClass().add("dialog-buttons");
        return row;
    }
}
