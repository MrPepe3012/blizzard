package dev.blizzard.options;

import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.InstanceRecord;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.Server;
import dev.blizzard.hub.Servers;
import dev.blizzard.hub.Shared;
import dev.blizzard.hub.SyncChoices;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;

/** Shares the list of servers whenever the game reads it or saves it. Whatever goes wrong, the game goes on. */
public final class ServerSync {
    @FunctionalInterface
    private interface Action {
        List<Server> run(Servers servers, InstanceRecord instance) throws IOException;
    }

    private ServerSync() {
    }

    /**
     * Brings the changes of the other instances to the file that the game is about to read.
     *
     * @return what the game will read, or empty if it is not shared
     */
    public static Optional<List<Server>> beforeLoading() {
        return run((servers, instance) -> servers.sync(instance, () -> false));
    }

    /**
     * Sends the file that the game has just saved.
     *
     * @param loaded what the list that has been saved had before
     * @return what it has now, or empty if it could not be sent
     */
    public static Optional<List<Server>> afterSaving(List<Server> loaded) {
        return run((servers, instance) -> servers.send(instance, loaded));
    }

    private static Optional<List<Server>> run(Action action) {
        Optional<HubFolder> folder = OptionsHub.folder();
        if (folder.isEmpty()) {
            return Optional.empty();
        }
        try {
            Optional<InstanceRecord> instance = new Instances(folder.get()).find(gameDir());
            if (instance.isEmpty()) {
                return Optional.empty();
            }
            Servers servers = new Servers(folder.get());
            if (!new SyncChoices(folder.get()).shares(instance.get(), Shared.SERVERS)) {
                servers.forget(instance.get());
                return Optional.empty();
            }
            return Optional.of(action.run(servers, instance.get()));
        } catch (IOException | RuntimeException e) {
            OptionsHub.LOGGER.warn("Could not share the servers; this instance keeps its own list", e);
            return Optional.empty();
        }
    }

    private static Path gameDir() {
        return FabricLoader.getInstance().getGameDir();
    }
}
