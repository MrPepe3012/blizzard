package dev.blizzard.app.ui;

import dev.blizzard.app.WorldsModel.Place;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

/** Chooses the folders that see a world. */
final class WorldFoldersDialog extends Dialog {
    /** {@code onConfirm} gets the folders that no longer see it, and those that now do. */
    WorldFoldersDialog(Texts texts, String world, List<Place> places, Set<String> hiddenFrom,
            BiConsumer<Set<String>, Set<String>> onConfirm, Runnable onClose) {
        super(texts.get("worlds.folders.title", world), onClose);
        VBox rows = new VBox();
        rows.getStyleClass().add("targets");
        List<CheckBox> boxes = places.stream().map(place -> {
            CheckBox box = new CheckBox(place.folder().name());
            box.getStyleClass().add("target");
            box.setUserData(place.folder().id());
            box.setDisable(place.reason() != null);
            box.setSelected(place.reason() == null && !hiddenFrom.contains(place.folder().id()));
            Label note = new Label(Stream.of(Texts.version(place.folder()),
                    place.reason() == null ? "" : texts.get("worlds.folders." + place.reason()))
                    .filter(text -> !text.isEmpty()).collect(Collectors.joining(" · ")));
            note.getStyleClass().addAll("note", "dim");
            rows.getChildren().add(new VBox(box, note));
            return box;
        }).toList();
        Button confirm = button("confirm", texts.get("choices.confirm"), () -> {
            Set<String> hidden = new HashSet<>();
            Set<String> visible = new HashSet<>();
            for (CheckBox box : boxes) {
                String id = (String) box.getUserData();
                if (!box.isDisabled() && box.isSelected() == hiddenFrom.contains(id)) {
                    (box.isSelected() ? visible : hidden).add(id);
                }
            }
            close();
            onConfirm.accept(hidden, visible);
        });
        confirm.setDefaultButton(true);
        getChildren().addAll(text(texts.get("worlds.folders.help"), "dim"), list(rows),
                buttons(button("cancel", texts.get("cancel"), this::close), confirm));
    }
}
