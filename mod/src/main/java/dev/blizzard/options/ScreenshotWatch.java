package dev.blizzard.options;

import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.InstanceRecord;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.Screenshots;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.fabricmc.loader.api.FabricLoader;

/** Brings the screenshots of this instance to the shared folder, also when the desktop app is closed. */
public final class ScreenshotWatch {
    private static final long INTERVAL_SECONDS = 2;

    private final Instances instances;
    private final Screenshots screenshots;
    private final Path gameDir = FabricLoader.getInstance().getGameDir();
    private boolean failed;

    private ScreenshotWatch(HubFolder folder) {
        instances = new Instances(folder);
        screenshots = new Screenshots(folder);
    }

    public static void register() {
        // It has its own thread because copies to another disk may take long.
        OptionsHub.folder().ifPresent(folder -> Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().daemon().name("Blizzard screenshots").factory())
                .scheduleWithFixedDelay(new ScreenshotWatch(folder)::collect, INTERVAL_SECONDS, INTERVAL_SECONDS,
                        TimeUnit.SECONDS));
    }

    private void collect() {
        try {
            Optional<InstanceRecord> instance = instances.find(gameDir);
            if (instance.isPresent() && instance.get().loadOnStart) {
                screenshots.collect(instance.get());
            }
            failed = false;
        } catch (IOException | RuntimeException e) {
            if (!failed) {
                OptionsHub.LOGGER.warn("Could not bring the screenshots to the Blizzard folder; trying again", e);
            }
            failed = true;
        }
    }
}
