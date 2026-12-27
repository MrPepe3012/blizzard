package dev.blizzard.app.ui;

import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;

/** Something in a list with a picture and buttons, which can be chosen with the keyboard. */
abstract class ListRow<T> extends HBox {
    static final double PICTURE = 32;

    private final ImageView picture = new ImageView();
    T item;

    ListRow() {
        picture.setFitWidth(PICTURE);
        picture.setFitHeight(PICTURE);
        picture.setPreserveRatio(true);
        picture.getStyleClass().add("icon");
        StackPane frame = new StackPane(picture);
        frame.getStyleClass().add("icon-frame");
        frame.setMinSize(PICTURE, PICTURE);
        frame.setMaxSize(PICTURE, PICTURE);
        getChildren().add(frame);
        getStyleClass().addAll("instance", "entry");
        setFocusTraversable(true);
        setOnMousePressed(event -> requestFocus());
    }

    /** {@code first} and {@code last} tell whether it cannot go further up or down. */
    abstract void show(T item, boolean first, boolean last);

    final ImageView picture() {
        return picture;
    }

    static Button button(String text, String styleClass, Runnable action) {
        Button button = new Button(text);
        button.getStyleClass().addAll("remove", styleClass);
        button.setMinWidth(USE_PREF_SIZE);
        button.setOnAction(event -> action.run());
        return button;
    }

    /** Puts a text that may not fit. */
    static void setText(Label label, String text) {
        label.setText(text);
        label.setTooltip(new Tooltip(text));
    }

    /** The part of the row that has the focus, or -1 if it is the row itself. */
    final int focusedPart() {
        for (int i = 0; i < getChildren().size(); i++) {
            if (getChildren().get(i).isFocused()) {
                return i;
            }
        }
        return -1;
    }

    final void focus(int part) {
        Node node = part < 0 ? this : getChildren().get(part);
        (node.isDisabled() ? this : node).requestFocus();
    }
}
