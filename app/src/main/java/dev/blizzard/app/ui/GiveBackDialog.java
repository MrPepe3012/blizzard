package dev.blizzard.app.ui;

import dev.blizzard.app.FoldersModel.Folder;
import dev.blizzard.hub.World;
import java.util.List;
import java.util.function.Consumer;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.VBox;

/** Chooses the folder that a world goes to. It can be one without the mod. */
final class GiveBackDialog extends Dialog {
    GiveBackDialog(Texts texts, World world, List<Folder> folders, Consumer<Folder> onConfirm, Runnable onClose) {
        super(texts.get("worlds.back.title", WorldsView.name(world)), onClose);
        ToggleGroup group = new ToggleGroup();
        Button confirm = button("confirm", texts.get("worlds.back"), () -> {
            Folder chosen = (Folder) group.getSelectedToggle().getUserData();
            close();
            onConfirm.accept(chosen);
        });
        confirm.setDefaultButton(true);
        confirm.setDisable(folders.isEmpty());
        if (folders.isEmpty()) {
            getChildren().add(text(texts.get("loadIn.none"), "dim"));
        } else {
            VBox rows = new VBox();
            rows.getStyleClass().add("targets");
            for (Folder folder : folders) {
                RadioButton button = new RadioButton(folder.name());
                button.getStyleClass().add("target");
                button.setUserData(folder);
                button.setToggleGroup(group);
                // Where it was played the last time.
                button.setSelected(world.last() != null && world.last().instance().equals(folder.id()));
                Label note = new Label(Texts.version(folder));
                note.getStyleClass().addAll("note", "dim");
                rows.getChildren().add(new VBox(button, note));
            }
            if (group.getSelectedToggle() == null) {
                group.getToggles().getFirst().setSelected(true);
            }
            String saved = world.info() == null || world.info().version().isEmpty() ? ""
                    : " " + texts.get("worlds.back.version", world.info().version());
            getChildren().addAll(text(texts.get("worlds.back.help") + saved, "dim"), list(rows));
        }
        getChildren().add(buttons(button("cancel", texts.get("cancel"), this::close), confirm));
    }
}
