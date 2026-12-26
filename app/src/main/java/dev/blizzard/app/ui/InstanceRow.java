package dev.blizzard.app.ui;

import dev.blizzard.app.InstancesModel.Row;
import dev.blizzard.app.InstancesModel.Status;
import java.util.function.BiConsumer;
import javafx.geometry.Pos;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** One instance: its name, version and state, and the switch that synchronizes it. */
final class InstanceRow extends HBox {
    private static final double STATUS_WIDTH = 290;

    private final Texts texts;
    private final Label name = new Label();
    private final Label version = label("dim");
    private final Label status = new Label();
    private final Label note = label("dim");
    private final CheckBox synchronize = new CheckBox();
    private Row row;

    InstanceRow(Texts texts, BiConsumer<Row, Boolean> onToggle) {
        this.texts = texts;
        VBox left = new VBox(name, version);
        VBox right = new VBox(status, note);
        right.setMinWidth(STATUS_WIDTH);
        right.setMaxWidth(STATUS_WIDTH);
        left.setMinWidth(0);
        left.setAlignment(Pos.CENTER_LEFT);
        right.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(left, Priority.ALWAYS);
        synchronize.getStyleClass().add("switch");
        synchronize.setOnAction(event -> onToggle.accept(row, synchronize.isSelected()));
        note.managedProperty().bind(note.visibleProperty());
        getStyleClass().add("instance");
        getChildren().addAll(left, right, synchronize);
    }

    private static Label label(String styleClass) {
        Label label = new Label();
        label.getStyleClass().add(styleClass);
        return label;
    }

    void show(Row row) {
        this.row = row;
        name.setText(row.instance().name());
        String minecraft = row.instance().minecraft();
        String loader = row.instance().loader();
        version.setText((minecraft.isEmpty() ? texts.get("unknownVersion") : minecraft)
                + (loader.isEmpty() ? "" : " · " + loader));
        status.setText(switch (row.status()) {
            case OFF -> texts.get("status.off");
            case UNREADABLE -> texts.get("status.unreadable");
            case WAITING -> texts.get("status.waiting");
            case NEW -> texts.get("status.new", row.save());
            case PENDING -> texts.get("status.pending", row.save());
            case UP_TO_DATE -> texts.get("status.upToDate");
        });
        status.getStyleClass().setAll("label", row.status() == Status.UNREADABLE ? "error" : row.isSynchronized() ? "on" : "dim");
        note.setText(row.conflict() ? texts.get("conflict") : row.limited() ? texts.get("limited") : "");
        note.setVisible(!note.getText().isEmpty());
        synchronize.setSelected(row.isSynchronized());
        synchronize.setAccessibleText(texts.get("synchronize", row.instance().name()));
    }
}
