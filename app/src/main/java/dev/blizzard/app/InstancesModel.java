package dev.blizzard.app;

import dev.blizzard.app.prism.LaunchHook;
import dev.blizzard.app.prism.PrismFolder;
import dev.blizzard.app.prism.PrismInstance;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.OptionsFile;
import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.SavedState;
import dev.blizzard.hub.StateStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/** What the instances section shows and does. */
public final class InstancesModel {
    public enum Status {
        /** It does not take the saved options. */
        OFF,
        /** Nobody has saved any options yet. */
        WAITING,
        /** It will take the latest save when it is opened. */
        PENDING,
        UP_TO_DATE
    }

    /**
     * One instance.
     *
     * @param save     the name of the latest save, or empty
     * @param limited  whether it can only take a few options, because of its version
     * @param conflict whether Prism cannot run Blizzard before it, because of a command that it already has
     */
    public record Row(PrismInstance instance, Status status, String save, boolean limited, boolean conflict) {
        public boolean isSynchronized() {
            return status != Status.OFF;
        }
    }

    /** Everything that is shown, as it was at one moment. */
    public record Snapshot(boolean found, boolean connected, boolean prismOpen, List<Row> rows) {
        static final Snapshot NOT_FOUND = new Snapshot(false, false, false, List.of());
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss");

    private final HubFolder hub;
    private final PrismLocation location;
    private final Function<PrismFolder, LaunchHook> hooks;

    public InstancesModel(HubFolder hub, PrismLocation location, Function<PrismFolder, LaunchHook> hooks) {
        this.hub = hub;
        this.location = location;
        this.hooks = hooks;
    }

    public Snapshot read() throws IOException {
        Optional<PrismFolder> prism = location.find();
        if (prism.isEmpty()) {
            return Snapshot.NOT_FOUND;
        }
        LaunchHook hook = hooks.apply(prism.get());
        Set<PrismInstance> conflicts = new HashSet<>(hook.conflicts());
        Optional<SavedState> save = new StateStore(hub).latestSave();
        List<Row> rows = new ArrayList<>();
        for (PrismInstance instance : prism.get().instances()) {
            rows.add(row(instance, save, conflicts.contains(instance)));
        }
        return new Snapshot(true, hook.isInstalled(), hook.isPrismOpen(), rows);
    }

    private Row row(PrismInstance instance, Optional<SavedState> save, boolean conflict) throws IOException {
        Optional<OptionsSync> sync = OptionsSync.peek(hub, instance.gameDir()).filter(OptionsSync::loadsOnStart);
        String name = save.map(SavedState::name).orElse("");
        if (sync.isEmpty()) {
            return new Row(instance, Status.OFF, name, false, false);
        }
        Status status = save.isEmpty() ? Status.WAITING
                : sync.get().hasTaken(save.get()) ? Status.UP_TO_DATE : Status.PENDING;
        return new Row(instance, status, name, save.isPresent() && !sync.get().sharesEverything(save.get()), conflict);
    }

    public void setSynchronized(PrismInstance instance, boolean value) throws IOException {
        Path gameDir = instance.gameDir();
        Optional<OptionsSync> known = OptionsSync.open(hub, gameDir);
        if (known.isPresent()) {
            known.get().setLoadsOnStart(value);
        } else if (value) {
            Path options = gameDir.resolve("options.txt");
            int version = 0;
            if (Files.exists(options)) {
                byte[] content = Files.readAllBytes(options);
                HubFolder.write(hub.root().resolve("backups/options").resolve(TIME.format(LocalDateTime.now()) + " "
                        + instance.root().getFileName() + ".txt"), content);
                version = OptionsFile.parse(new String(content, StandardCharsets.UTF_8)).version();
            }
            new Instances(hub).connect(gameDir, version);
        }
    }

    public void connect() throws IOException {
        hook().install();
    }

    public void disconnect() throws IOException {
        hook().uninstall();
    }

    private LaunchHook hook() throws IOException {
        return hooks.apply(location.find().orElseThrow(() -> new IOException("Prism Launcher was not found")));
    }

    /** False if Prism Launcher does not use this folder. */
    public boolean choose(Path folder) throws IOException {
        return location.choose(folder);
    }
}
