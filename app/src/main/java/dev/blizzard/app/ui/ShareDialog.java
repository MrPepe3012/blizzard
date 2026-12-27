package dev.blizzard.app.ui;

import java.util.function.Consumer;
import javafx.scene.control.Button;

/** Asks whether to install the mod in a folder that other versions, which would no longer open, also use. */
final class ShareDialog extends Dialog {
    ShareDialog(Texts texts, String folder, Consumer<Boolean> onAnswer, Runnable onClose) {
        super(texts.get("share.title", folder), onClose);
        Button no = button("cancel", texts.get("share.no"), () -> answer(onAnswer, false));
        no.setDefaultButton(true);
        getChildren().addAll(text(texts.get("share.help"), "dim"),
                buttons(button("confirm", texts.get("share.yes"), () -> answer(onAnswer, true)), no));
    }

    private void answer(Consumer<Boolean> onAnswer, boolean install) {
        close();
        onAnswer.accept(install);
    }
}
