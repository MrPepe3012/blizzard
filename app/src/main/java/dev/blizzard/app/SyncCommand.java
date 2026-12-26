package dev.blizzard.app;

import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.SavedState;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Loads the latest saved options into the instance that Prism Launcher is about to open. Prism does not open it if
 * this fails, so it always succeeds and never takes long.
 */
public final class SyncCommand {
    private static final long TIMEOUT_MS = 9000;

    private SyncCommand() {
    }

    public static void main(String[] args) {
        Thread work = Thread.ofPlatform().daemon().start(SyncCommand::sync);
        try {
            work.join(TIMEOUT_MS);
        } catch (InterruptedException e) {
            // It ends either way.
        }
        if (work.isAlive()) {
            System.out.println("Blizzard: took too long; the options may not be the latest ones");
        }
        Runtime.getRuntime().halt(0);
    }

    /** Prism adds what this prints to the log of the game. */
    private static void sync() {
        String gameDir = System.getenv("INST_MC_DIR");
        if (gameDir == null || gameDir.isBlank()) {
            System.out.println("Blizzard: this program is run by Prism Launcher");
            return;
        }
        try {
            HubFolder hub = HubFolder.locate(System.getenv(), System.getProperty("os.name"),
                    Path.of(System.getProperty("user.home")));
            Optional<OptionsSync> instance = OptionsSync.open(hub, Path.of(gameDir));
            if (instance.isEmpty()) {
                System.out.println("Blizzard: this instance is not synchronized");
                return;
            }
            Optional<SavedState> loaded = instance.get().loadOnStart();
            System.out.println("Blizzard: " + loaded.map(state -> "loaded the options saved as \"" + state.name()
                    + "\" in " + state.instanceName()).orElse("no new options"));
        } catch (IOException | RuntimeException e) {
            System.out.println("Blizzard: could not load the latest options: " + e);
        }
    }
}
