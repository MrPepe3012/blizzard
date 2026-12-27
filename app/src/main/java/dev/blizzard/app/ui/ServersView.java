package dev.blizzard.app.ui;

import dev.blizzard.app.ServersModel;
import dev.blizzard.hub.Server;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

/** The servers of every folder. */
final class ServersView extends ListSection<ServersView.Item> implements ServerRow.Actions {
    /** {@code icon} is null if it has none, or if it is damaged. */
    record Item(Server server, Image icon) {
    }

    private final ServersModel model;
    /** Those that have been read, so as not to do it each time. */
    private Map<String, Image> icons = new HashMap<>();
    private List<Server> servers = List.of();

    ServersView(ServersModel model, Texts texts, FileWork files) {
        super(texts, files, "servers");
        this.model = model;
    }

    /** What the player reads in the game, where some characters give the color to those that follow. */
    static String name(Server server) {
        String name = server.name().replaceAll("§.?", "").strip();
        return name.isEmpty() ? server.address() : name;
    }

    @Override
    List<Item> read() throws IOException {
        List<Server> read = model.read();
        Map<String, Image> known = new HashMap<>();
        for (Server server : read) {
            if (server.icon() != null) {
                known.put(server.icon(), icons.containsKey(server.icon()) ? icons.get(server.icon())
                        : icon(server.icon()));
            }
        }
        icons = known;
        servers = read;
        return read.stream().map(server -> new Item(server, known.get(server.icon()))).toList();
    }

    private static Image icon(String text) {
        try {
            // Twice as large, for screens with a high density.
            Image image = new Image(new ByteArrayInputStream(Base64.getMimeDecoder().decode(text)),
                    2 * ListRow.PICTURE, 2 * ListRow.PICTURE, true, true);
            return image.isError() ? null : image;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    ListRow<Item> createRow() {
        return new ServerRow(texts, this);
    }

    @Override
    Object key(Item item) {
        return List.of(item.server().key(), item.server().name());
    }

    @Override
    boolean press(KeyEvent event, ListRow<Item> row) {
        Server server = row.item.server();
        if (event.isAltDown() && (event.getCode() == KeyCode.UP || event.getCode() == KeyCode.DOWN)) {
            move(server, event.getCode() == KeyCode.UP ? -1 : 1);
        } else if (event.getCode() == KeyCode.DELETE) {
            delete(server);
        } else if (event.getCode() == KeyCode.ENTER && row.isFocused()) {
            edit(server);
        } else {
            return false;
        }
        return true;
    }

    @Override
    void add() {
        open(new ServerDialog(texts, null, servers, server -> runAnyway(() -> {
            model.add(server);
            return null;
        }, done -> { }), closer()));
    }

    @Override
    public void edit(Server server) {
        List<Server> others = servers.stream().filter(other -> !other.equals(server)).toList();
        open(new ServerDialog(texts, server, others, changed -> runAnyway(() -> {
            model.edit(server, changed);
            return null;
        }, done -> { }), closer()));
    }

    @Override
    public void move(Server server, int places) {
        run(() -> {
            model.move(server, places);
            return null;
        }, done -> { });
    }

    @Override
    public void delete(Server server) {
        run(() -> model.delete(server), place -> offerUndo(texts.get("options.deleted", name(server)), () -> {
            model.restore(server, place);
            return null;
        }));
    }

    @Override
    void showDeleted() {
        run(model::deleted, deleted -> open(new DeletedDialog(texts, deleted.stream().map(old -> new DeletedDialog.Item(
                name(old.server()), old.server().address() + " · " + texts.day(old.time()), old.server())).toList(),
                item -> runAnyway(() -> {
                    model.restore((Server) item.value(), Integer.MAX_VALUE);
                    return null;
                }, done -> { }), closer())));
    }
}
