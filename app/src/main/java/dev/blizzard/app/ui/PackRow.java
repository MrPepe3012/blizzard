package dev.blizzard.app.ui;

import dev.blizzard.app.PacksModel.Item;
import dev.blizzard.hub.Pack;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** A resource pack and what can be done with it. */
final class PackRow extends ListRow<Item> {
    interface Actions {
        void reveal(Pack pack);

        void delete(Item item);
    }

    private final Texts texts;
    private final Thumbnails<Pack> pictures;
    private final Label name = new Label();
    private final Label detail = new Label();
    private final Button reveal;
    private final Button delete;
    /** The one whose picture has been asked for. */
    private Pack shown;

    PackRow(Texts texts, Thumbnails<Pack> pictures, Actions actions) {
        this.texts = texts;
        this.pictures = pictures;
        name.getStyleClass().add("name");
        detail.getStyleClass().addAll("dim", "detail");
        VBox left = new VBox(name, detail);
        left.setMinWidth(0);
        HBox.setHgrow(left, Priority.ALWAYS);
        reveal = button(texts.get("screenshots.reveal"), "reveal", () -> actions.reveal(item.pack()));
        delete = button(texts.get("options.delete"), "delete", () -> actions.delete(item));
        getChildren().addAll(left, reveal, delete);
    }

    @Override
    void show(Item item, boolean first, boolean last) {
        Pack pack = item.pack();
        String called = PacksView.name(pack.name());
        String size = texts.size(pack.size());
        setText(name, called);
        setText(detail, size + " · " + (item.activeIn().isEmpty() ? texts.get("packs.inactive")
                : texts.get("packs.active", String.join(", ", item.activeIn()))));
        setAccessibleText(called + ", " + detail.getText());
        reveal.setAccessibleText(texts.get("screenshots.reveal") + " " + called);
        delete.setAccessibleText(texts.get("options.delete") + " " + called);
        if (pack.equals(shown)) {
            return;
        }
        shown = pack;
        Image known = pictures.kept(pack);
        picture().setImage(known);
        if (known == null) {
            pictures.load(pack, () -> pack.equals(shown), picture()::setImage);
        }
    }
}
