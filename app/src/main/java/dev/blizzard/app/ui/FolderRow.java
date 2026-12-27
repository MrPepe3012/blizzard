package dev.blizzard.app.ui;

import dev.blizzard.app.FoldersModel.ModState;
import dev.blizzard.app.FoldersModel.Row;
import dev.blizzard.app.FoldersModel.Status;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** One folder: its name, version, place and state, and what can be done with it. */
final class FolderRow extends HBox {
    interface Actions {
        void save(Row row);

        void choose(Row row);

        void toggle(Row row, boolean value);

        void remove(Row row);
    }

    private static final double STATUS_WIDTH = 270;

    private final Texts texts;
    private final String requirement;
    private final Label name = new Label();
    private final Label version = label("dim");
    private final Label path = label("dim");
    private final Label status = new Label();
    private final Label mod = label("dim");
    private final Label note = label("dim");
    private final Button save = new Button();
    private final Button choose = new Button();
    private final CheckBox synchronize = new CheckBox();
    private final Button remove = new Button();
    private Row row;

    /** {@code requirement} is what the mod works with. */
    FolderRow(Texts texts, String requirement, Actions actions) {
        this.texts = texts;
        this.requirement = requirement;
        name.setMinWidth(0);
        version.setMinWidth(USE_PREF_SIZE);
        HBox title = new HBox(name, version);
        title.getStyleClass().add("folder-title");
        path.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
        path.getStyleClass().add("path");
        VBox left = new VBox(title, path);
        VBox right = new VBox(status, mod, note);
        right.setMinWidth(STATUS_WIDTH);
        right.setMaxWidth(STATUS_WIDTH);
        left.setMinWidth(0);
        left.setAlignment(Pos.CENTER_LEFT);
        right.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(left, Priority.ALWAYS);
        save.setText(texts.get("save"));
        save.getStyleClass().add("save");
        save.setMinWidth(USE_PREF_SIZE);
        save.setOnAction(event -> actions.save(row));
        choose.setText(texts.get("choices.choose"));
        choose.getStyleClass().add("choose");
        choose.setMinWidth(USE_PREF_SIZE);
        choose.setOnAction(event -> actions.choose(row));
        synchronize.getStyleClass().add("switch");
        synchronize.setMinWidth(USE_PREF_SIZE);
        synchronize.setOnAction(event -> actions.toggle(row, synchronize.isSelected()));
        remove.setText(texts.get("remove"));
        remove.getStyleClass().add("remove");
        remove.setMinWidth(USE_PREF_SIZE);
        remove.setOnAction(event -> actions.remove(row));
        note.managedProperty().bind(note.visibleProperty());
        mod.managedProperty().bind(mod.visibleProperty());
        getStyleClass().add("instance");
        getChildren().addAll(left, right, save, choose, synchronize, remove);
    }

    private static Label label(String styleClass) {
        Label label = new Label();
        label.getStyleClass().add(styleClass);
        return label;
    }

    void show(Row row) {
        this.row = row;
        String folder = row.folder().name();
        name.setText(folder);
        version.setText(row.folder().version().map(version -> Stream.of(version.minecraft(), version.loader())
                .filter(text -> !text.isEmpty()).collect(Collectors.joining(" · "))).orElse(""));
        path.setText(row.folder().gameDir().toString());
        boolean hasMod = row.mod() == ModState.INSTALLED;
        status.setText(switch (row.status()) {
            case OFF -> texts.get("status.off");
            case MISSING -> texts.get("status.missing");
            case UNREADABLE -> texts.get("status.unreadable");
            case WAITING -> texts.get("status.waiting");
            case NEW -> texts.get(hasMod ? "status.opening" : "status.new", row.save());
            case PENDING -> texts.get("status.pending", row.save());
            case UP_TO_DATE -> texts.get("status.upToDate");
        });
        boolean wrong = row.status() == Status.UNREADABLE || row.status() == Status.MISSING;
        status.getStyleClass().setAll("label", wrong ? "error" : row.isSynchronized() ? "on" : "dim");
        mod.setText(switch (row.mod()) {
            case INSTALLED -> texts.get("mod.installed");
            case WAITING -> texts.get("mod.waiting");
            case REMOVED -> texts.get("mod.removed");
            case OLD_LOADER -> texts.get("mod.oldLoader");
            case SHARED -> texts.get("mod.shared");
            case OTHER -> texts.get("mod.other", requirement);
            case UNKNOWN -> texts.get("mod.unknown");
        });
        mod.setVisible(row.status() != Status.MISSING);
        boolean failed = !row.error().isEmpty();
        note.setText(failed ? texts.get("error", row.error()) : Stream.of(
                row.limited() ? texts.get("limited") : "",
                row.unshared().isEmpty() ? "" : texts.get("choices.without", row.unshared().stream().sorted()
                        .map(thing -> texts.get("shared." + thing + ".short")).collect(Collectors.joining(", "))))
                .filter(text -> !text.isEmpty()).collect(Collectors.joining("\n")));
        note.getStyleClass().setAll("label", failed ? "error" : "dim");
        note.setTooltip(note.getText().isEmpty() ? null : new Tooltip(note.getText()));
        // An error can be very long.
        note.setWrapText(!failed);
        note.setMinHeight(failed ? USE_COMPUTED_SIZE : USE_PREF_SIZE);
        note.setVisible(!note.getText().isEmpty());
        save.setDisable(!row.hasOptions());
        save.setAccessibleText(texts.get("save.accessible", folder));
        choose.setAccessibleText(texts.get("choices.of", folder));
        synchronize.setSelected(row.isSynchronized());
        synchronize.setAccessibleText(texts.get("synchronize", folder));
        remove.setAccessibleText(texts.get("remove.accessible", folder));
    }
}
