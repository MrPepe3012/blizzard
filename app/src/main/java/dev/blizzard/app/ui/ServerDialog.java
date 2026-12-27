package dev.blizzard.app.ui;

import dev.blizzard.hub.Server;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

/** Asks for a new server, or changes one. */
final class ServerDialog extends Dialog {
    /** What to do with the resource pack of the server. */
    private record Choice(Boolean accepts, String name) {
        @Override
        public String toString() {
            return name;
        }
    }

    private final TextField name;
    private final TextField address;

    /** {@code server} is null for a new one. */
    ServerDialog(Texts texts, Server server, List<Server> others, Consumer<Server> onSave, Runnable onClose) {
        super(texts.get(server == null ? "servers.new" : "servers.change"), onClose);
        name = new TextField(server == null ? "" : server.name());
        name.setId("serverName");
        address = new TextField(server == null ? "" : server.address());
        address.setId("serverAddress");
        address.setPromptText("play.example.com");
        ComboBox<Choice> pack = new ComboBox<>();
        pack.setId("acceptsPack");
        pack.getItems().addAll(new Choice(null, texts.get("servers.pack.ask")),
                new Choice(true, texts.get("servers.pack.yes")), new Choice(false, texts.get("servers.pack.no")));
        pack.getSelectionModel().select(pack.getItems().stream()
                .filter(choice -> server != null && Objects.equals(choice.accepts(), server.acceptsPack()))
                .findFirst().orElse(pack.getItems().getFirst()));
        Label known = text("", "dim");
        known.setId("known");
        known.managedProperty().bind(known.textProperty().isNotEmpty());
        known.textProperty().bind(address.textProperty().map(text -> others.stream()
                .filter(other -> other.key().equals(new Server("", text, null, null).key())).findFirst()
                .map(other -> texts.get("servers.known", ServersView.name(other))).orElse("")));
        Button confirm = button("confirm", texts.get("save.confirm"), () -> {
            String where = address.getText().strip();
            String called = name.getText().isBlank() ? where : name.getText().strip();
            close();
            onSave.accept(new Server(called, where, pack.getValue().accepts(), server == null ? null : server.icon()));
        });
        confirm.setDefaultButton(true);
        confirm.disableProperty().bind(address.textProperty().map(text -> !text.strip().matches("\\S+")));
        getChildren().addAll(text(texts.get("servers.name"), "dim"), name, text(texts.get("servers.address"), "dim"),
                address, known, text(texts.get("servers.pack"), "dim"), pack,
                buttons(button("cancel", texts.get("cancel"), this::close), confirm));
    }

    @Override
    public void requestFocus() {
        name.requestFocus();
        name.selectAll();
    }
}
