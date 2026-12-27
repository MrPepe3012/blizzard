package dev.blizzard.app.ui;

import dev.blizzard.hub.Shared;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.layout.GridPane;

/** Chooses what is synchronized. Nothing changes until it is confirmed. */
final class ChoicesDialog extends Dialog {
    private static final int ROWS = 4;

    /**
     * @param fixed what cannot be chosen here, because it is off for every folder
     * @param off   what is off now, which may include some of those
     */
    ChoicesDialog(Texts texts, String title, String help, Set<Shared> fixed, Set<Shared> off,
            Consumer<Set<Shared>> onConfirm, Runnable onClose) {
        super(title, onClose);
        Map<Shared, CheckBox> boxes = new EnumMap<>(Shared.class);
        GridPane grid = new GridPane();
        grid.getStyleClass().add("choices");
        for (Shared thing : Shared.values()) {
            CheckBox box = new CheckBox(texts.get("shared." + thing));
            box.setId("share-" + thing);
            box.getStyleClass().add("target");
            box.setDisable(fixed.contains(thing));
            box.setSelected(!fixed.contains(thing) && !off.contains(thing));
            boxes.put(thing, box);
            grid.add(box, thing.ordinal() / ROWS, thing.ordinal() % ROWS);
        }
        Button confirm = button("confirm", texts.get("choices.confirm"), () -> {
            Set<Shared> chosen = EnumSet.noneOf(Shared.class);
            boxes.forEach((thing, box) -> {
                if (box.isDisabled() ? off.contains(thing) : !box.isSelected()) {
                    chosen.add(thing);
                }
            });
            close();
            onConfirm.accept(chosen);
        });
        confirm.setDefaultButton(true);
        getChildren().addAll(grid, text(help, "dim"),
                buttons(button("cancel", texts.get("cancel"), this::close), confirm));
    }
}
