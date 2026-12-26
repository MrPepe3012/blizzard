package dev.blizzard.app.ui;

import dev.blizzard.app.OptionsModel.Target;
import dev.blizzard.app.OptionsModel.Targets;
import dev.blizzard.app.prism.PrismInstance;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.VBox;

/** Chooses the instances that load a state. */
final class LoadDialog extends Dialog {
    private static final double LIST_HEIGHT = 260;
    private static final double TOOLTIP_WIDTH = 420;

    private final Texts texts;
    private final Button confirm;

    LoadDialog(Texts texts, String state, Targets targets, Consumer<List<PrismInstance>> onConfirm,
            Runnable onClose) {
        super(texts.get("loadIn.title", state), onClose);
        this.texts = texts;
        List<CheckBox> boxes = targets.targets().stream().map(this::box).toList();
        confirm = button("confirm", texts.get("loadIn.confirm"), () -> {
            close();
            onConfirm.accept(chosen(boxes));
        });
        confirm.setDefaultButton(true);
        confirm.setDisable(true);
        boxes.forEach(box -> box.setOnAction(event -> confirm.setDisable(chosen(boxes).isEmpty())));

        if (boxes.isEmpty()) {
            getChildren().add(text(texts.get("loadIn.none"), "dim"));
        } else {
            VBox rows = new VBox();
            rows.getStyleClass().add("targets");
            for (int i = 0; i < boxes.size(); i++) {
                rows.getChildren().add(new VBox(boxes.get(i), note(targets.targets().get(i))));
            }
            ScrollPane list = new ScrollPane(rows);
            list.setFitToWidth(true);
            list.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            list.setMaxHeight(LIST_HEIGHT);
            getChildren().addAll(text(texts.get("loadIn.help"), "dim"), list);
        }
        if (targets.inactive() > 0) {
            getChildren().add(text(texts.get("loadIn.inactive", targets.inactive()), "dim"));
        }
        if (!targets.connected() && !boxes.isEmpty()) {
            getChildren().add(text(texts.get("help.disconnected"), "dim"));
        }
        getChildren().add(buttons(button("cancel", texts.get("cancel"), this::close), confirm));
    }

    private CheckBox box(Target target) {
        CheckBox box = new CheckBox(target.instance().name());
        box.getStyleClass().add("target");
        box.setUserData(target.instance());
        box.setDisable(target.kind() == Target.Kind.UNREADABLE);
        return box;
    }

    private Label note(Target target) {
        String text = switch (target.kind()) {
            case UNREADABLE -> texts.get("status.unreadable");
            case NEW -> texts.get("loadIn.new");
            case READY -> target.omitted().isEmpty() ? ""
                    : texts.get("loadIn.omitted", target.omitted().size(), target.omitted().stream().map(texts::option)
                            .collect(Collectors.joining(", ")));
        };
        Label note = new Label(text);
        note.getStyleClass().addAll("note", target.kind() == Target.Kind.UNREADABLE ? "error" : "dim");
        note.setManaged(!text.isEmpty());
        if (!target.omitted().isEmpty()) {
            Tooltip all = new Tooltip(text);
            all.setWrapText(true);
            all.setMaxWidth(TOOLTIP_WIDTH);
            note.setTooltip(all);
        }
        return note;
    }

    private static List<PrismInstance> chosen(List<CheckBox> boxes) {
        return boxes.stream().filter(CheckBox::isSelected).map(box -> (PrismInstance) box.getUserData()).toList();
    }
}
