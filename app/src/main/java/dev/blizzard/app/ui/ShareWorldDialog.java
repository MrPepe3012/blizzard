package dev.blizzard.app.ui;

import dev.blizzard.app.FoldersModel.Folder;
import dev.blizzard.app.WorldsModel.Candidate;
import dev.blizzard.app.WorldsModel.Reason;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

/** Chooses the worlds of the folders that are going to be shared. */
final class ShareWorldDialog extends Dialog {
    private final Texts texts;
    private final List<CheckBox> boxes = new ArrayList<>();

    ShareWorldDialog(Texts texts, List<Candidate> candidates, Consumer<List<Candidate>> onConfirm, Runnable onClose) {
        super(texts.get("worlds.add.title"), onClose);
        this.texts = texts;
        Button confirm = button("confirm", texts.get("worlds.add.confirm"), () -> {
            List<Candidate> chosen = chosen();
            close();
            onConfirm.accept(chosen);
        });
        confirm.setDefaultButton(true);
        confirm.setDisable(true);
        if (candidates.isEmpty()) {
            getChildren().add(text(texts.get("worlds.add.none"), "dim"));
        } else {
            VBox rows = new VBox();
            rows.getStyleClass().add("targets");
            Folder folder = null;
            for (Candidate candidate : candidates) {
                if (!candidate.folder().equals(folder)) {
                    folder = candidate.folder();
                    rows.getChildren().add(heading(candidate));
                }
                rows.getChildren().add(world(candidate));
            }
            boxes.forEach(box -> box.setOnAction(event -> confirm.setDisable(chosen().isEmpty())));
            getChildren().addAll(text(texts.get("worlds.add.help"), "dim"), list(rows));
        }
        getChildren().add(buttons(button("cancel", texts.get("cancel"), this::close), confirm));
    }

    /** The folder and, if none of its worlds can be shared, why. */
    private VBox heading(Candidate first) {
        Label name = new Label(Stream.of(first.folder().name(), Texts.version(first.folder()))
                .filter(text -> !text.isEmpty()).collect(Collectors.joining(" · ")));
        name.getStyleClass().add("group");
        VBox heading = new VBox(name);
        if (first.reason() != null && first.reason() != Reason.LINKS) {
            heading.getChildren().add(text(texts.get("worlds.not." + first.reason()), "dim"));
        }
        return heading;
    }

    private VBox world(Candidate candidate) {
        CheckBox box = new CheckBox(WorldsView.name(candidate.name(), candidate.world().getFileName().toString()));
        box.getStyleClass().add("target");
        box.setUserData(candidate);
        box.setDisable(candidate.reason() != null);
        boxes.add(box);
        Label note = new Label(candidate.reason() == Reason.LINKS ? texts.get("worlds.not.LINKS")
                : texts.size(candidate.size()) + (candidate.lastPlayed() == 0 ? ""
                        : " · " + texts.day(Instant.ofEpochMilli(candidate.lastPlayed()))));
        note.getStyleClass().addAll("note", "dim");
        return new VBox(box, note);
    }

    private List<Candidate> chosen() {
        return boxes.stream().filter(CheckBox::isSelected).map(box -> (Candidate) box.getUserData()).toList();
    }
}
