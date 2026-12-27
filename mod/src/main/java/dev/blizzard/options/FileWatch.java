package dev.blizzard.options;

import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.InstanceRecord;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.Packs;
import dev.blizzard.hub.Screenshots;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Brings the screenshots of this instance to the shared folder, and shares its resource packs, also when the desktop
 * app is closed.
 */
public final class FileWatch {
    private static final long INTERVAL_SECONDS = 2;

    private interface Work {
        void run(InstanceRecord instance) throws IOException;
    }

    private final Instances instances;
    private final Path gameDir = FabricLoader.getInstance().getGameDir();
    private final String name;
    private final Work work;
    private boolean failed;

    private FileWatch(HubFolder folder, String name, Work work) {
        instances = new Instances(folder);
        this.name = name;
        this.work = work;
    }

    public static void register() {
        OptionsHub.folder().ifPresent(folder -> {
            Screenshots screenshots = new Screenshots(folder);
            start(new FileWatch(folder, "screenshots", instance -> {
                if (instance.loadOnStart) {
                    screenshots.collect(instance);
                }
            }));
            Packs packs = new Packs(folder);
            start(new FileWatch(folder, "resource packs", instance -> {
                if (instance.loadOnStart) {
                    // The game is open, so what it may be using has to wait.
                    packs.sync(instance, () -> true);
                } else {
                    packs.forget(instance);
                }
            }));
        });
    }

    /** Each one has its own thread because copies to another disk may take long. */
    private static void start(FileWatch watch) {
        Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().daemon().name("Blizzard " + watch.name).factory())
                .scheduleWithFixedDelay(watch::run, INTERVAL_SECONDS, INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    private void run() {
        try {
            Optional<InstanceRecord> instance = instances.find(gameDir);
            if (instance.isPresent()) {
                work.run(instance.get());
            }
            failed = false;
        } catch (IOException | RuntimeException e) {
            if (!failed) {
                OptionsHub.LOGGER.warn("Could not share the {} with the Blizzard folder; trying again", name, e);
            }
            failed = true;
        }
    }
}
