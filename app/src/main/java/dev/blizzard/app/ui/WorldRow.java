package dev.blizzard.app.ui;

import dev.blizzard.app.WorldsModel;
import dev.blizzard.app.WorldsModel.Icon;
import dev.blizzard.app.WorldsModel.Item;
import dev.blizzard.hub.World;
import dev.blizzard.hub.Worlds;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** A shared world and what can be done with it. */
final class WorldRow extends ListRow<Item> {
    interface Actions {
        void backups(Item item);

        void folders(Item item);

        void giveBack(Item item);

        void reveal(Item item);

        void delete(Item item);
    }

    private final Texts texts;
    private final Thumbnails<Icon> pictures;
    private final Label name = new Label();
    private final Label detail = new Label();
    private final List<Button> buttons = new ArrayList<>();
    private final Button back;
    private final Button delete;
    private static final String SEPARATOR = " · ";
    /** The one whose picture has been asked for. */
    private Icon shown;

    WorldRow(Texts texts, Thumbnails<Icon> pictures, Actions actions) {
        this.texts = texts;
        this.pictures = pictures;
        name.getStyleClass().add("name");
        VBox left = new VBox(name, detail);
        left.setMinWidth(0);
        HBox.setHgrow(left, Priority.ALWAYS);
        getChildren().add(left);
        add("worlds.backups", "backups", actions::backups);
        add("worlds.folders", "folders", actions::folders);
        back = add("worlds.back", "back", actions::giveBack);
        add("worlds.open", "reveal", actions::reveal);
        delete = add("options.delete", "delete", actions::delete);
    }

    private Button add(String text, String styleClass, Consumer<Item> action) {
        Button button = button(texts.get(text), styleClass, () -> action.accept(item));
        buttons.add(button);
        getChildren().add(button);
        return button;
    }

    @Override
    void show(Item item, boolean first, boolean last) {
        String called = WorldsView.name(item.world());
        setText(name, called);
        String details = detail(item);
        setText(detail, item.size() != WorldsModel.UNKNOWN ? texts.size(item.size()) + details
                : details.substring(Math.min(SEPARATOR.length(), details.length())));
        boolean damaged = item.world().info() == null;
        detail.getStyleClass().setAll("label", "detail", item.user() != null ? "on" : damaged ? "error" : "dim");
        setAccessibleText(called + ", " + detail.getText());
        buttons.forEach(button -> button.setAccessibleText(button.getText() + " " + called));
        // The reason is in the detail.
        back.setDisable(item.user() != null);
        delete.setDisable(item.user() != null);
        if (Objects.equals(item.icon(), shown)) {
            return;
        }
        Icon icon = item.icon();
        shown = icon;
        Image known = icon == null ? null : pictures.kept(icon);
        picture().setImage(known);
        if (icon != null && known == null) {
            pictures.load(icon, () -> icon.equals(shown), picture()::setImage);
        }
    }

    /** What goes after the size. */
    private String detail(Item item) {
        World world = item.world();
        if (item.user() != null) {
            return SEPARATOR + (item.user().equals(Worlds.PROGRAM) ? texts.get("worlds.copying")
                    : texts.get("worlds.inUse", item.user()));
        }
        if (world.info() == null) {
            return SEPARATOR + texts.get("worlds.damaged");
        }
        String played = (world.last() == null || world.info().lastPlayed() == 0 ? ""
                : SEPARATOR + texts.get("worlds.playedIn", world.last().name()))
                + (world.info().lastPlayed() == 0 ? ""
                        : SEPARATOR + texts.day(Instant.ofEpochMilli(world.info().lastPlayed())));
        return played + (item.seenBy().isEmpty() ? SEPARATOR + texts.get("worlds.unseen") : "");
    }
}
