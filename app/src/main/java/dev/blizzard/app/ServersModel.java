package dev.blizzard.app;

import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.Server;
import dev.blizzard.hub.Servers;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** What the servers section shows and does. */
public final class ServersModel {
    private static final Duration IN_THE_TRASH = Duration.ofDays(30);

    private final Servers servers;

    public ServersModel(HubFolder hub) {
        servers = new Servers(hub);
    }

    public List<Server> read() throws IOException {
        return servers.list();
    }

    public void add(Server server) throws IOException {
        servers.add(server);
    }

    public void edit(Server server, Server changed) throws IOException {
        servers.edit(server, changed);
    }

    public void move(Server server, int places) throws IOException {
        servers.move(server, places);
    }

    /** Deletes a server from every folder, and says where it was. */
    public int delete(Server server) throws IOException {
        return servers.delete(server);
    }

    public List<Servers.Deleted> deleted() throws IOException {
        return servers.deleted();
    }

    public void restore(Server server, int place) throws IOException {
        servers.restore(server, place);
    }

    /** Deletes for good those that were deleted a month ago. */
    public void emptyTrash() throws IOException {
        servers.emptyTrash(Instant.now().minus(IN_THE_TRASH));
    }
}
