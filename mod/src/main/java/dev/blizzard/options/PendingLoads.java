package dev.blizzard.options;

import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.SavedState;
import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;

/** Loads the states that the desktop app asks for while the game is open. */
public final class PendingLoads {
    private static final long INTERVAL_SECONDS = 2;

    /** Found by the thread that looks for them, and not yet loaded. */
    private static volatile boolean found;
    /** The last one that failed, which is not tried again. */
    private static String failed;

    private PendingLoads() {
    }

    public static void register() {
        Optional<OptionsSync> watcher = OptionsHub.watcher();
        if (watcher.isEmpty()) {
            return;
        }
        Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("Blizzard").factory())
                .scheduleWithFixedDelay(() -> look(watcher.get()), INTERVAL_SECONDS, INTERVAL_SECONDS,
                        TimeUnit.SECONDS);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (found && isReady(client)) {
                found = false;
                load(client);
            }
        });
    }

    private static void look(OptionsSync watcher) {
        try {
            found = watcher.pending().isPresent();
        } catch (IOException | RuntimeException e) {
            // The folder may be in use. The next time will do.
        }
    }

    /** False while something else would be interrupted, such as loading a world or choosing a key. */
    private static boolean isReady(Minecraft client) {
        Screen screen = client.gui.screen();
        return client.gui.overlay() == null
                && !(screen instanceof LevelLoadingScreen || screen instanceof ConnectScreen
                || screen instanceof GenericMessageScreen || screen instanceof ProgressScreen
                || screen instanceof SaveStateScreen || screen instanceof LoadStateScreen
                || screen instanceof KeyBindsScreen keys && keys.selectedKey != null);
    }

    private static void load(Minecraft client) {
        SavedState state = null;
        try {
            // Asked again, because it may have been loaded since it was found.
            state = OptionsButtons.sync().pending().orElse(null);
            if (state == null || state.id().equals(failed)) {
                return;
            }
            Screen screen = client.gui.screen();
            if (screen != null) {
                OptionsButtons.applyPending(client, screen);
            }
            LiveOptions.apply(client, state);
            LiveOptions.showLoaded(client, state);
            Screen reopened = LiveOptions.reopen(screen);
            if (reopened != screen) {
                client.gui.setScreen(reopened);
            }
        } catch (IOException | RuntimeException e) {
            failed = state == null ? null : state.id();
            OptionsHub.LOGGER.error("Could not load the options that the app asked for", e);
        }
    }
}
