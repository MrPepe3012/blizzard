package dev.blizzard.app.ui;

import javafx.scene.control.Button;

/** Asks before doing something. */
final class ConfirmDialog extends Dialog {
    private final Button cancel;

    ConfirmDialog(Texts texts, String title, String text, String action, Runnable onConfirm, Runnable onClose) {
        super(title, onClose);
        cancel = button("cancel", texts.get("cancel"), this::close);
        getChildren().addAll(text(text, "dim"), buttons(cancel, button("confirm", action, () -> {
            close();
            onConfirm.run();
        })));
    }

    @Override
    public void requestFocus() {
        cancel.requestFocus();
    }
}
