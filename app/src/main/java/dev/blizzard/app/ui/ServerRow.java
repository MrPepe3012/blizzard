package dev.blizzard.app.ui;

import dev.blizzard.hub.Server;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** A server and what can be done with it. */
final class ServerRow extends ListRow<ServersView.Item> {
    interface Actions {
        void edit(Server server);

        void move(Server server, int places);

        void delete(Server server);
    }

    private final Texts texts;
    private final Label name = new Label();
    private final Label address = new Label();
    private final Button up;
    private final Button down;
    private final Button edit;
    private final Button delete;

    ServerRow(Texts texts, Actions actions) {
        this.texts = texts;
        name.getStyleClass().add("name");
        address.getStyleClass().addAll("dim", "address");
        VBox left = new VBox(name, address);
        left.setMinWidth(0);
        HBox.setHgrow(left, Priority.ALWAYS);
        up = button("↑", "up", () -> actions.move(item.server(), -1));
        down = button("↓", "down", () -> actions.move(item.server(), 1));
        edit = button(texts.get("servers.edit"), "edit", () -> actions.edit(item.server()));
        delete = button(texts.get("options.delete"), "delete", () -> actions.delete(item.server()));
        getChildren().addAll(left, up, down, edit, delete);
    }

    @Override
    void show(ServersView.Item item, boolean first, boolean last) {
        String shown = ServersView.name(item.server());
        setText(name, shown);
        setText(address, item.server().address());
        picture().setImage(item.icon());
        up.setDisable(first);
        down.setDisable(last);
        setAccessibleText(shown + ", " + item.server().address());
        up.setAccessibleText(texts.get("servers.up", shown));
        down.setAccessibleText(texts.get("servers.down", shown));
        edit.setAccessibleText(texts.get("servers.edit") + " " + shown);
        delete.setAccessibleText(texts.get("options.delete") + " " + shown);
    }
}
