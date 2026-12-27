package dev.blizzard.options;

import com.google.gson.JsonParser;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.OptionsSync;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * This instance's access to the shared options. It loads the latest ones before the game reads options.txt, so it
 * must not use any class of the game.
 */
public final class OptionsHub implements PreLaunchEntrypoint {
    static final Logger LOGGER = LoggerFactory.getLogger("Blizzard");

    private static OptionsSync sync;
    private static OptionsSync watcher;
    private static HubFolder folder;

    /** Empty if the shared folder cannot be used. The log says why. */
    public static Optional<OptionsSync> sync() {
        return Optional.ofNullable(sync);
    }

    /** Another one for the thread that watches the folder, as they cannot be shared between threads. */
    static Optional<OptionsSync> watcher() {
        return Optional.ofNullable(watcher);
    }

    /** Empty if it cannot be used. */
    public static Optional<HubFolder> folder() {
        return Optional.ofNullable(folder);
    }

    /** Whatever goes wrong here, the game must start. */
    @Override
    public void onPreLaunch() {
        try {
            HubFolder located = HubFolder.locate(System.getenv(), System.getProperty("os.name"),
                    Path.of(System.getProperty("user.home")));
            Path gameDir = FabricLoader.getInstance().getGameDir();
            sync = OptionsSync.connect(located, gameDir, gameVersion());
            watcher = OptionsSync.connect(located, gameDir, gameVersion());
            folder = located;
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Could not open the Blizzard folder; saved options are not available", e);
            return;
        }
        try {
            sync.loadOnStart().ifPresent(state -> LOGGER.info("Loaded the options saved as \"{}\" in {}", state.name(),
                    state.instanceName()));
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Could not load the latest saved options; keeping the current ones", e);
        }
    }

    /** The data version, which the game itself reads from this file. */
    private static int gameVersion() throws IOException {
        Path file = FabricLoader.getInstance().getModContainer("minecraft").orElseThrow().findPath("version.json")
                .orElseThrow(() -> new IOException("Minecraft has no version.json"));
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject().get("world_version").getAsInt();
    }
}
