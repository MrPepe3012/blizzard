package dev.blizzard.app;

import dev.blizzard.app.prism.LaunchHook;
import dev.blizzard.app.prism.PrismFolder;
import dev.blizzard.app.prism.PrismInstance;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.InstanceRecord;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.OptionsFile;
import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.SavedState;
import dev.blizzard.hub.StateStore;
import java.io.IOException;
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
        /** Its options cannot be read. */
        UNREADABLE,
        /** Nobody has saved any options yet. */
        WAITING,
        /** The game has to write its options before it can take the latest save. */
        NEW,
        /** It will take the latest save when it is opened. */
        PENDING,
        UP_TO_DATE
    }

    /**
     * One instance.
     *
     * @param isSynchronized whether it takes the saved options
     * @param save           the name of the state that it will load, or empty
     * @param limited        whether it can only take a few options, because of its version
     * @param conflict whether Prism cannot run Blizzard before it, because of a command that it already has
     */
    public record Row(PrismInstance instance, boolean isSynchronized, Status status, String save, boolean limited,
            boolean conflict) {
    }

    /**
     * Everything that is shown, as it was at one moment.
     *
     * @param folder   that of Prism Launcher, if it was found
     * @param conflict the command for every instance, if Blizzard cannot be added to it
     */
    public record Snapshot(Optional<Path> folder, boolean connected, boolean prismOpen, Optional<String> conflict,
            List<Row> rows) {
        static final Snapshot NOT_FOUND = new Snapshot(Optional.empty(), false, false, Optional.empty(), List.of());

        public boolean found() {
            return folder.isPresent();
        }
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
        return new Snapshot(Optional.of(prism.get().root()), hook.isInstalled(), hook.isPrismOpen(),
                hook.generalConflict(), rows);
    }

    private Row row(PrismInstance instance, Optional<SavedState> save, boolean conflict) {
        boolean on = false;
        try {
            Optional<InstanceRecord> record = new Instances(hub).find(instance.gameDir());
            on = record.filter(known -> known.loadOnStart).isPresent();
            if (!on && (record.isEmpty() || record.get().pendingState == null)) {
                return new Row(instance, false, Status.OFF, "", false, false);
            }
            OptionsSync sync = OptionsSync.peek(hub, instance.gameDir()).orElseThrow();
            Optional<SavedState> next = sync.next(save);
            if (next.isEmpty()) {
                boolean limited = on && save.isPresent() && !sync.sharesEverything(save.get());
                Status status = !on ? Status.OFF : save.isEmpty() ? Status.WAITING : Status.UP_TO_DATE;
                return new Row(instance, on, status, "", limited, on && conflict);
            }
            boolean ready = sync.isReadyFor(next.get());
            return new Row(instance, on, ready ? Status.PENDING : Status.NEW, next.get().name(),
                    ready && !sync.sharesEverything(next.get()), conflict);
        } catch (IOException | RuntimeException e) {
            // The others can still be used.
            return new Row(instance, on, Status.UNREADABLE, "", false, conflict);
        }
    }

    /** Asks every synchronized instance to load a state, which those with the mod do at once if they are open. */
    void requestEverywhere(SavedState state) throws IOException {
        Optional<PrismFolder> prism = location.find();
        if (prism.isEmpty()) {
            return;
        }
        for (PrismInstance instance : prism.get().instances()) {
            try {
                Optional<OptionsSync> sync = OptionsSync.peek(hub, instance.gameDir());
                if (sync.isPresent() && sync.get().loadsOnStart()) {
                    sync.get().requestLoad(state);
                }
            } catch (IOException | RuntimeException e) {
                // It is also the latest save, so this instance still takes it when it is opened.
            }
        }
    }

    /** Turning it off must not depend on its options, which may be damaged. */
    public void setSynchronized(PrismInstance instance, boolean value) throws IOException {
        Path gameDir = instance.gameDir();
        Instances instances = new Instances(hub);
        Optional<InstanceRecord> known = instances.find(gameDir);
        if (known.isPresent()) {
            instances.update(known.get(), record -> record.loadOnStart = value);
        } else if (value) {
            Path options = gameDir.resolve("options.txt");
            int version = 0;
            if (Files.exists(options)) {
                HubFolder.write(hub.root().resolve("backups/options").resolve(TIME.format(LocalDateTime.now()) + " "
                        + instance.root().getFileName() + ".txt"), Files.readAllBytes(options));
                version = OptionsFile.read(options).version();
            }
            instances.connect(gameDir, version);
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
