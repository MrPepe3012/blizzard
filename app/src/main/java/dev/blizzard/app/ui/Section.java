package dev.blizzard.app.ui;

import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;

/** A part of the app, whose dialogs are shown over it. */
abstract class Section extends StackPane {
    final BorderPane content = new BorderPane();

    Section() {
        getChildren().add(content);
        getStylesheets().add(Section.class.getResource("blizzard.css").toExternalForm());
    }

    final void open(Dialog dialog) {
        closeDialog();
        StackPane layer = new StackPane(dialog);
        layer.getStyleClass().add("dialog-layer");
        // Also for the keyboard.
        content.setDisable(true);
        getChildren().add(layer);
        dialog.requestFocus();
    }

    final void closeDialog() {
        getChildren().setAll(content);
        content.setDisable(false);
    }
}
