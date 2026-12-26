package dev.blizzard.app.ui;

import java.util.function.Consumer;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;

/** Asks for the name of an edited state. */
final class SaveDialog extends Dialog {
    private final TextField name;

    SaveDialog(Texts texts, String suggested, Consumer<String> onSave, Runnable onClose) {
        super(texts.get("save.title"), onClose);
        name = new TextField(suggested);
        name.setId("saveName");
        Button confirm = button("confirm", texts.get("save.confirm"), () -> {
            close();
            onSave.accept(name.getText().strip());
        });
        confirm.setDefaultButton(true);
        confirm.disableProperty().bind(name.textProperty().map(String::isBlank));
        getChildren().addAll(name, text(texts.get("save.help"), "dim"),
                buttons(button("cancel", texts.get("cancel"), this::close), confirm));
    }

    @Override
    public void requestFocus() {
        name.requestFocus();
        name.selectAll();
    }
}
