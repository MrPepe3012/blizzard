package dev.blizzard.app.ui;

import dev.blizzard.app.prism.PrismInstance;
import dev.blizzard.hub.OptionsMerge.Difference;
import dev.blizzard.hub.SavedState;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Function;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.util.StringConverter;

/** Shows what is different between a state and another one, or an instance. */
final class CompareDialog extends Dialog {
    private static final double LIST_HEIGHT = 320;
    private static final double[] COLUMNS = {40, 30, 30};

    private final Texts texts;
    private final FileWork files;
    private final String state;
    private final ComboBox<Object> other = new ComboBox<>();
    private final GridPane differences = new GridPane();

    /** The others are either saved states or instances. */
    CompareDialog(Texts texts, FileWork files, SavedState state, List<Object> others,
            Function<Object, Callable<List<Difference>>> compare, Runnable onClose) {
        super(texts.get("compare.title", texts.name(state)), onClose);
        this.texts = texts;
        this.files = files;
        this.state = texts.name(state);
        other.setId("other");
        other.setMaxWidth(Double.MAX_VALUE);
        other.setConverter(new StringConverter<>() {
            @Override
            public String toString(Object item) {
                return item == null ? "" : name(item);
            }

            @Override
            public Object fromString(String text) {
                throw new UnsupportedOperationException();
            }
        });
        other.getItems().setAll(others);
        differences.setId("differences");
        differences.getStyleClass().add("differences");
        for (double width : COLUMNS) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(width);
            differences.getColumnConstraints().add(column);
        }
        ScrollPane list = new ScrollPane(differences);
        list.setFitToWidth(true);
        list.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        list.setPrefHeight(LIST_HEIGHT);
        list.setMinHeight(0);
        if (others.isEmpty()) {
            getChildren().add(text(texts.get("compare.none"), "dim"));
        } else {
            getChildren().addAll(other, list);
        }
        getChildren().add(buttons(button("close", texts.get("close"), this::close)));
        other.setOnAction(event -> show(other.getValue(), compare.apply(other.getValue())));
        other.getSelectionModel().selectFirst();
    }

    private String name(Object item) {
        return item instanceof PrismInstance instance ? texts.get("compare.instance", instance.name())
                : texts.name((SavedState) item);
    }

    private void show(Object item, Callable<List<Difference>> compare) {
        files.run(compare, found -> {
            if (item == other.getValue()) {
                show(found, name(item));
            }
        }, e -> {
            if (item == other.getValue()) {
                showOnly(text(texts.error(e), "error"));
            }
        });
    }

    private void show(List<Difference> found, String name) {
        if (found.isEmpty()) {
            showOnly(text(texts.get("compare.equal"), "dim"));
            return;
        }
        differences.getChildren().clear();
        differences.addRow(0, text(texts.get("compare.option"), "dim"), text(state, "dim"), text(name, "dim"));
        for (Difference difference : found) {
            differences.addRow(differences.getRowCount(), text(texts.option(difference.name()), "name"),
                    text(texts.value(difference.name(), difference.left()), "value"),
                    text(texts.value(difference.name(), difference.right()), "value"));
        }
    }

    private void showOnly(Label label) {
        differences.getChildren().setAll(label);
        GridPane.setColumnSpan(label, COLUMNS.length);
    }
}
