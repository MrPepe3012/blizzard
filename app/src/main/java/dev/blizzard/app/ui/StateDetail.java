package dev.blizzard.app.ui;

import dev.blizzard.hub.OptionsFile;
import dev.blizzard.hub.SavedState;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** One saved state. */
final class StateDetail extends BorderPane {
    interface Actions {
        void rename(SavedState state, String name);

        void delete(SavedState state);

        void useEverywhere(SavedState state);

        void loadIn(SavedState state);

        void compare(SavedState state);

        void saveAs(SavedState state, OptionsFile edited);
    }

    private final Texts texts;
    private final Actions actions;
    private final Label name = new Label();
    private final TextField newName = new TextField();
    private final Label origin = new Label();
    private final Button useEverywhere;
    private final Button loadIn;
    private final Button compare;
    private final Editor editor;
    private SavedState state;
    private boolean latest;

    StateDetail(Texts texts, Actions actions) {
        this.texts = texts;
        this.actions = actions;
        name.setId("name");
        name.getStyleClass().add("title");
        newName.setId("newName");
        newName.setVisible(false);
        newName.setOnAction(event -> finishRenaming());
        newName.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                showRenaming(false);
                event.consume();
            }
        });
        name.managedProperty().bind(name.visibleProperty());
        newName.managedProperty().bind(newName.visibleProperty());
        origin.setId("origin");
        origin.getStyleClass().add("dim");
        Button rename = button("rename", () -> showRenaming(true));
        Button delete = button("delete", () -> actions.delete(state));
        useEverywhere = button("useEverywhere", () -> actions.useEverywhere(state));
        loadIn = button("loadIn", () -> actions.loadIn(state));
        compare = button("compare", () -> actions.compare(state));
        editor = new Editor(texts, this::showActions, () -> actions.saveAs(state, editedOptions()));

        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox.setHgrow(newName, Priority.SOMETIMES);
        name.setMinWidth(0);
        rename.setMinWidth(USE_PREF_SIZE);
        delete.setMinWidth(USE_PREF_SIZE);
        HBox title = new HBox(name, newName, space, rename, delete);
        HBox buttons = new HBox(useEverywhere, loadIn, compare);
        title.getStyleClass().add("actions");
        buttons.getStyleClass().add("actions");
        VBox top = new VBox(title, origin, buttons);
        top.getStyleClass().add("detail-top");
        setTop(top);
        setCenter(editor);
    }

    private Button button(String id, Runnable action) {
        Button button = new Button(texts.get("options." + id));
        button.setId(id);
        button.setOnAction(event -> action.run());
        return button;
    }

    boolean isShowing(SavedState other) {
        return state != null && state.id().equals(other.id());
    }

    boolean hasChanges() {
        return editor.hasChanges();
    }

    void discardChanges() {
        editor.discard();
    }

    private OptionsFile editedOptions() {
        return editor.edited();
    }

    /** They use the saved state, which would be a surprise while there are changes. */
    private void showActions() {
        boolean changed = editor.hasChanges();
        useEverywhere.setDisable(latest || changed);
        loadIn.setDisable(changed);
        compare.setDisable(changed);
    }

    void show(SavedState state, OptionsFile options, boolean latest) {
        update(state, latest);
        showRenaming(false);
        editor.show(options);
    }

    /** Its options never change, but its name can, and so can which one is the latest. */
    void update(SavedState state, boolean latest) {
        this.state = state;
        this.latest = latest;
        name.setText(texts.name(state));
        origin.setText(texts.time(state.time()) + " · " + state.instanceName());
        showActions();
    }

    private void showRenaming(boolean renaming) {
        name.setVisible(!renaming);
        newName.setVisible(renaming);
        if (renaming) {
            newName.setText(state.name());
            newName.requestFocus();
            newName.selectAll();
        }
    }

    private void finishRenaming() {
        String text = newName.getText().strip();
        showRenaming(false);
        if (!text.isEmpty() && !text.equals(state.name())) {
            actions.rename(state, text);
        }
    }
}
