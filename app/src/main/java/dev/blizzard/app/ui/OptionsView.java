package dev.blizzard.app.ui;

import dev.blizzard.app.OptionsModel;
import dev.blizzard.app.OptionsModel.Snapshot;
import dev.blizzard.hub.OptionsFile;
import dev.blizzard.hub.SavedState;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** The saved options, and what can be done with each of them. */
final class OptionsView extends StackPane implements StateDetail.Actions {
    @FunctionalInterface
    private interface Action {
        void run() throws IOException;
    }

    private static final double LIST_WIDTH = 230;

    private final OptionsModel model;
    private final Texts texts;
    private final FileWork files;
    private final VBox saves = new VBox();
    private final Button automatic = new Button();
    private final VBox automaticStates = new VBox();
    private final Label empty = new Label();
    private final StateDetail detail;
    private final Label notice = new Label();
    private final Button undo = new Button();
    private final BorderPane content = new BorderPane();
    private Snapshot shown = new Snapshot(List.of(), List.of());
    private SavedState selected;

    OptionsView(OptionsModel model, Texts texts, FileWork files) {
        this.model = model;
        this.texts = texts;
        this.files = files;
        detail = new StateDetail(texts, this);
        detail.setId("detail");
        detail.setVisible(false);
        empty.setId("empty");
        empty.getStyleClass().add("dim");
        empty.setText(texts.get("options.empty"));
        empty.setWrapText(true);
        empty.setVisible(false);
        automatic.setId("automatic");
        automatic.getStyleClass().add("expander");
        automatic.setMaxWidth(Double.MAX_VALUE);
        automatic.setOnAction(event -> showAutomatic(!automaticStates.isVisible()));
        automatic.managedProperty().bind(automatic.visibleProperty());
        automaticStates.managedProperty().bind(automaticStates.visibleProperty());
        automaticStates.setVisible(false);

        notice.setId("notice");
        notice.setWrapText(true);
        undo.setId("undo");
        undo.setText(texts.get("options.undo"));
        undo.managedProperty().bind(undo.visibleProperty());
        HBox footer = new HBox(notice, undo);
        footer.getStyleClass().addAll("footer", "location");
        footer.managedProperty().bind(footer.visibleProperty());
        footer.visibleProperty().bind(notice.textProperty().isNotEmpty());
        undo.setVisible(false);

        Label title = new Label(texts.get("options.title"));
        title.getStyleClass().add("title");
        HBox header = new HBox(title);
        header.getStyleClass().add("header");
        ScrollPane list = new ScrollPane(new VBox(saves, automatic, automaticStates));
        list.getStyleClass().add("states");
        list.setFitToWidth(true);
        list.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        list.setPrefWidth(LIST_WIDTH);
        list.setMinWidth(LIST_WIDTH);
        list.visibleProperty().bind(empty.visibleProperty().not());
        list.managedProperty().bind(list.visibleProperty());
        content.setTop(header);
        content.setLeft(list);
        content.setCenter(new StackPane(detail, empty));
        content.setBottom(footer);
        getChildren().add(content);
        getStylesheets().add(OptionsView.class.getResource("blizzard.css").toExternalForm());
    }

    /** Shows what has changed on the disk. The result is done once it is on the screen. */
    Future<?> refresh() {
        return files.run(model::read, this::show, e -> showNotice(texts.error(e), true));
    }

    private void show(Snapshot snapshot) {
        List<SavedState> all = Stream.concat(snapshot.saves().stream(), snapshot.automatic().stream()).toList();
        boolean first = !empty.isVisible() && selected == null;
        if (first || !snapshot.equals(shown)) {
            shown = snapshot;
            saves.getChildren().setAll(buttons(snapshot.saves()));
            automaticStates.getChildren().setAll(buttons(snapshot.automatic()));
            showAutomatic(automaticStates.isVisible());
            automatic.setVisible(!snapshot.automatic().isEmpty());
            empty.setVisible(all.isEmpty());
        }
        SavedState current = selected == null ? null
                : all.stream().filter(state -> state.id().equals(selected.id())).findFirst().orElse(null);
        if (current == null && detail.hasChanges()) {
            // It was deleted somewhere else, but its changes can still be saved.
            return;
        }
        if (current == null) {
            current = all.isEmpty() ? null : all.getFirst();
        }
        if (current == null) {
            selected = null;
            detail.setVisible(false);
        } else if (detail.isShowing(current)) {
            selected = current;
            markSelected();
            detail.update(current, isLatest(current));
        } else {
            select(current);
        }
    }

    private List<ToggleButton> buttons(List<SavedState> states) {
        List<ToggleButton> buttons = new ArrayList<>();
        for (SavedState state : states) {
            Region dot = new Region();
            dot.getStyleClass().add("dot");
            ToggleButton button = new ToggleButton(texts.name(state), dot);
            button.getStyleClass().add("state");
            if (isLatest(state)) {
                button.getStyleClass().add("latest");
                button.setAccessibleText(texts.get("options.latest", texts.name(state)));
            }
            button.setMaxWidth(Double.MAX_VALUE);
            button.setUserData(state.id());
            button.setOnAction(event -> press(state));
            buttons.add(button);
        }
        return buttons;
    }

    private boolean isLatest(SavedState state) {
        return !shown.saves().isEmpty() && shown.saves().getFirst().id().equals(state.id());
    }

    private void showAutomatic(boolean expanded) {
        automaticStates.setVisible(expanded);
        automatic.setText(texts.get("options.automatic", shown.automatic().size()));
        automatic.getStyleClass().removeAll("expanded");
        if (expanded) {
            automatic.getStyleClass().add("expanded");
        }
    }

    private void press(SavedState state) {
        // Until it is shown, the button of the other one stays selected.
        markSelected();
        if (!detail.isShowing(state)) {
            leave(() -> select(state));
        }
    }

    /** Asks before losing changes that are not saved. */
    void leave(Runnable next) {
        if (detail.hasChanges()) {
            open(new DiscardDialog(texts, texts.name(selected), () -> {
                detail.discardChanges();
                next.run();
            }, this::closeDialog));
        } else {
            next.run();
        }
    }

    private void select(SavedState state) {
        selected = state;
        markSelected();
        files.run(() -> model.options(state), options -> {
            if (state.equals(selected)) {
                detail.show(state, options, isLatest(state));
                detail.setVisible(true);
            }
        }, e -> showNotice(texts.error(e), true));
    }

    private void markSelected() {
        Stream.concat(saves.getChildren().stream(), automaticStates.getChildren().stream())
                .map(ToggleButton.class::cast)
                .forEach(button -> button.setSelected(button.getUserData().equals(selected.id())));
    }

    private void showNotice(String text, boolean error) {
        notice.setText(text);
        notice.getStyleClass().setAll("label", error ? "error" : "on");
        undo.setVisible(false);
    }

    /** Runs an action and then says what it did. */
    private void run(Action action, Runnable onDone) {
        showNotice("", false);
        files.run(() -> {
            action.run();
            return null;
        }, done -> onDone.run(), e -> showNotice(texts.error(e), true));
        refresh();
    }

    private void open(Dialog dialog) {
        closeDialog();
        StackPane layer = new StackPane(dialog);
        layer.getStyleClass().add("dialog-layer");
        // Also for the keyboard.
        content.setDisable(true);
        getChildren().add(layer);
        dialog.requestFocus();
    }

    private void closeDialog() {
        getChildren().setAll(content);
        content.setDisable(false);
    }

    @Override
    public void loadIn(SavedState state) {
        files.run(() -> model.targets(state), targets -> open(new LoadDialog(texts, texts.name(state), targets,
                chosen -> run(() -> model.loadIn(state, chosen), () -> showNotice(texts.get("loadIn.done",
                        texts.name(state), chosen.size(), chosen.getFirst().name()), false)),
                this::closeDialog)), e -> showNotice(texts.error(e), true));
    }

    @Override
    public void compare(SavedState state) {
        files.run(() -> model.comparable(state), others -> open(new CompareDialog(texts, files, state, others,
                other -> () -> model.compare(state, other), this::closeDialog)),
                e -> showNotice(texts.error(e), true));
    }

    @Override
    public void saveAs(SavedState state, OptionsFile edited) {
        open(new SaveDialog(texts, state.name(), name -> {
            showNotice("", false);
            files.run(() -> model.saveEdited(name, state, edited), saved -> {
                detail.discardChanges();
                selected = saved;
                showNotice(texts.get("save.done", saved.name()), false);
            }, e -> showNotice(texts.error(e), true));
            refresh();
        }, this::closeDialog));
    }

    @Override
    public void rename(SavedState state, String name) {
        run(() -> model.rename(state, name), () -> { });
    }

    @Override
    public void delete(SavedState state) {
        leave(() -> run(() -> model.delete(state), () -> {
            showNotice(texts.get("options.deleted", texts.name(state)), false);
            undo.setOnAction(event -> run(() -> model.restore(state), () -> { }));
            undo.setVisible(true);
        }));
    }

    @Override
    public void useEverywhere(SavedState state) {
        run(() -> model.useEverywhere(state),
                () -> showNotice(texts.get("options.usedEverywhere", texts.name(state)), false));
    }
}
