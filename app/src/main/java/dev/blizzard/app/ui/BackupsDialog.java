package dev.blizzard.app.ui;

import dev.blizzard.hub.Backup;
import java.util.List;
import java.util.function.Consumer;
import javafx.scene.control.Button;
import javafx.scene.layout.VBox;

/** The copies of a world, which can be restored. */
final class BackupsDialog extends Dialog {
    /** {@code reason} is why none can be restored now, or empty. */
    BackupsDialog(Texts texts, String world, List<Backup> backups, String reason, Consumer<Backup> restore,
            Runnable onClose) {
        super(texts.get("worlds.backups.title", world), onClose);
        getChildren().add(text(texts.get("worlds.backups.help"), "dim"));
        if (!reason.isEmpty()) {
            getChildren().add(text(reason, "on"));
        }
        if (backups.isEmpty()) {
            getChildren().add(text(texts.get("worlds.backups.none"), "dim"));
        } else {
            VBox rows = new VBox();
            rows.getStyleClass().add("targets");
            for (Backup backup : backups) {
                Button button = new Button(texts.get("deleted.restore"));
                button.getStyleClass().add("restore");
                button.setMinWidth(USE_PREF_SIZE);
                button.setAccessibleText(texts.get("deleted.restore") + " " + texts.day(backup.time()));
                button.setDisable(!reason.isEmpty());
                button.setOnAction(event -> {
                    close();
                    restore.accept(backup);
                });
                rows.getChildren().add(line(texts.day(backup.time()), texts.size(backup.size()), button));
            }
            getChildren().add(list(rows));
        }
        getChildren().add(buttons(button("close", texts.get("close"), this::close)));
    }

    @Override
    public void requestFocus() {
        lookup("#close").requestFocus();
    }
}
