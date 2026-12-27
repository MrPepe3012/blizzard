package dev.blizzard.app.ui;

import java.util.List;
import java.util.function.Consumer;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** What has been deleted lately, which can be restored. */
final class DeletedDialog extends Dialog {
    /** {@code value} is what it is for whoever opens the dialog. */
    record Item(String name, String detail, Object value) {
    }

    private static final double LIST_HEIGHT = 300;

    private final Texts texts;
    private final VBox rows = new VBox();
    private final Label none;

    DeletedDialog(Texts texts, List<Item> items, Consumer<Item> restore, Runnable onClose) {
        super(texts.get("deleted"), onClose);
        this.texts = texts;
        rows.getStyleClass().add("targets");
        for (Item item : items) {
            rows.getChildren().add(row(item, restore));
        }
        ScrollPane list = new ScrollPane(rows);
        list.setFitToWidth(true);
        list.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        list.setMaxHeight(LIST_HEIGHT);
        list.managedProperty().bind(list.visibleProperty());
        list.setVisible(!items.isEmpty());
        none = text(texts.get("deleted.none"), "dim");
        none.setId("none");
        none.managedProperty().bind(none.visibleProperty());
        none.visibleProperty().bind(list.visibleProperty().not());
        getChildren().addAll(text(texts.get("deleted.help"), "dim"), list, none,
                buttons(button("close", texts.get("close"), this::close)));
        rows.getChildren().addListener((javafx.beans.InvalidationListener) change ->
                list.setVisible(!rows.getChildren().isEmpty()));
    }

    private HBox row(Item item, Consumer<Item> restore) {
        Label name = new Label(item.name());
        Label detail = new Label(item.detail());
        detail.getStyleClass().add("dim");
        VBox left = new VBox(name, detail);
        left.setMinWidth(0);
        HBox.setHgrow(left, Priority.ALWAYS);
        HBox row = new HBox(left);
        row.getStyleClass().add("location");
        Button button = new Button(texts.get("deleted.restore"));
        button.getStyleClass().add("restore");
        button.setMinWidth(USE_PREF_SIZE);
        button.setAccessibleText(texts.get("deleted.restore") + " " + item.name());
        button.setOnAction(event -> {
            rows.getChildren().remove(row);
            restore.accept(item);
        });
        row.getChildren().add(button);
        return row;
    }

    @Override
    public void requestFocus() {
        lookup("#close").requestFocus();
    }
}
