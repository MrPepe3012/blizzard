package dev.blizzard.app.ui;

import javafx.scene.control.Button;

/** Asks before losing changes that are not saved. */
final class DiscardDialog extends Dialog {
    DiscardDialog(Texts texts, String state, Runnable onDiscard, Runnable onClose) {
        super(texts.get("discard.title"), onClose);
        Button keep = button("cancel", texts.get("discard.keep"), this::close);
        keep.setDefaultButton(true);
        getChildren().addAll(text(texts.get("discard.help", state), "dim"),
                buttons(button("confirm", texts.get("discard.confirm"), () -> {
                    close();
                    onDiscard.run();
                }), keep));
    }
}
