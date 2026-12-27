package dev.blizzard.app;

import dev.blizzard.app.folders.GameFolder;
import dev.blizzard.app.folders.GameVersion;
import dev.blizzard.app.folders.ModInstaller;
import dev.blizzard.app.folders.ModInstaller.Support;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.InstanceRecord;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.OptionsFile;
import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.Packs;
import dev.blizzard.hub.SavedState;
import dev.blizzard.hub.Screenshots;
import dev.blizzard.hub.Servers;
import dev.blizzard.hub.StateStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** The Minecraft folders that the user has added, and what is done with them. */
public final class FoldersModel {
    /** Which options a folder has. */
    public enum Status {
        /** It does not take the saved options. */
        OFF,
        /** The folder is not where it was. */
        MISSING,
        /** Its options cannot be read. */
        UNREADABLE,
        /** Nobody has saved any options yet. */
        WAITING,
        /** The game has to write its options before it can take any, unless it has the mod. */
        NEW,
        /** It will load a state when its game is closed, or at once if the user asked for it and it has the mod. */
        PENDING,
        UP_TO_DATE
    }

    /** Whether a folder has the mod, or why it does not. */
    public enum ModState {
        INSTALLED,
        /** It will be installed as soon as possible. */
        WAITING,
        /** The user has removed it, or it is off. */
        REMOVED,
        OLD_LOADER,
        SHARED,
        OTHER,
        UNKNOWN
    }

    public enum Added {
        NOT_MINECRAFT,
        DONE,
        /** The mod would stop other versions that use the same folder from opening: the user has to decide. */
        ASK
    }

    /** The version is empty if it is unknown. */
    public record Folder(String id, Path gameDir, String name, Optional<GameVersion> version) {
    }

    /**
     * One folder.
     *
     * @param isSynchronized whether it takes the saved options
     * @param save           the name of the state that it will load, or empty
     * @param limited        whether it can only take a few options, because of its version
     * @param hasOptions     whether there is anything to save
     * @param error          what went wrong the last time that something was done with it, or empty
     */
    public record Row(Folder folder, boolean isSynchronized, Status status, String save, boolean limited,
            ModState mod, boolean hasOptions, String error) {
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss");
    private static final String OPTIONS = "options.txt";

    private final HubFolder hub;
    private final Instances instances;
    private final StateStore states;
    private final ModInstaller installer;
    private final Predicate<Path> isOpen;
    private final GameFolder reader = new GameFolder();
    private final Map<String, String> errors = new HashMap<>();
    private final Servers servers;
    private final Map<String, String> serverErrors = new HashMap<>();
    private final Screenshots screenshots;
    private final Map<String, String> screenshotErrors = new ConcurrentHashMap<>();
    private final Packs packs;
    private final Map<String, String> packErrors = new ConcurrentHashMap<>();

    /** {@code isOpen} tells whether the game of a folder is open. */
    public FoldersModel(HubFolder hub, ModInstaller installer, Predicate<Path> isOpen) {
        this.hub = hub;
        this.instances = new Instances(hub);
        this.states = new StateStore(hub);
        this.servers = new Servers(hub);
        this.screenshots = new Screenshots(hub);
        this.packs = new Packs(hub);
        this.installer = installer;
        this.isOpen = isOpen;
    }

    public List<Row> read() throws IOException {
        Optional<SavedState> save = states.latestSave();
        List<Row> rows = new ArrayList<>();
        for (InstanceRecord record : instances.list()) {
            rows.add(row(record, save));
        }
        return rows;
    }

    private Row row(InstanceRecord record, Optional<SavedState> save) {
        Path gameDir = Path.of(record.path);
        boolean on = record.loadOnStart;
        List<GameVersion> versions = reader.versions(gameDir);
        Folder folder = new Folder(record.id, gameDir, record.name, versions.stream().findFirst());
        String error = Stream.of(errors, serverErrors, screenshotErrors, packErrors).map(map -> map.get(record.id))
                .filter(Objects::nonNull).findFirst().orElse("");
        if (!Files.isDirectory(gameDir)) {
            return new Row(folder, on, Status.MISSING, "", false, ModState.UNKNOWN, false, error);
        }
        boolean hasOptions = Files.isRegularFile(gameDir.resolve(OPTIONS));
        ModState mod = modState(gameDir, on, versions);
        try {
            Optional<OptionsSync> known = OptionsSync.peek(hub, gameDir);
            if (known.isEmpty()) {
                // It is about to be repaired.
                return new Row(folder, on, on ? Status.WAITING : Status.OFF, "", false, mod, hasOptions, error);
            }
            OptionsSync sync = known.get();
            Optional<SavedState> next = sync.next(save);
            if (next.isEmpty()) {
                boolean limited = on && save.isPresent() && !sync.sharesEverything(save.get());
                return new Row(folder, on, !on ? Status.OFF : save.isEmpty() ? Status.WAITING : Status.UP_TO_DATE, "",
                        limited, mod, hasOptions, error);
            }
            boolean ready = sync.isReadyFor(next.get());
            return new Row(folder, on, ready ? Status.PENDING : Status.NEW, next.get().name(),
                    ready && !sync.sharesEverything(next.get()), mod, hasOptions, error);
        } catch (IOException | RuntimeException e) {
            // The others can still be used.
            return new Row(folder, on, Status.UNREADABLE, "", false, mod, hasOptions, error);
        }
    }

    private ModState modState(Path gameDir, boolean on, List<GameVersion> versions) {
        try {
            if (installer.installed(gameDir).isPresent()) {
                return ModState.INSTALLED;
            }
        } catch (IOException e) {
            return ModState.UNKNOWN;
        }
        Support support = installer.support(versions);
        if (on && canInstall(gameDir, support)) {
            return ModState.WAITING;
        }
        return switch (support) {
            case READY -> ModState.REMOVED;
            case OLD_LOADER -> ModState.OLD_LOADER;
            case SHARED -> ModState.SHARED;
            case OTHER -> ModState.OTHER;
            case UNKNOWN -> ModState.UNKNOWN;
        };
    }

    /** What the mod works with, such as "Fabric 26.3". */
    public String requirement() {
        return installer.requirement();
    }

    /** The folder in the list that was added by choosing this one. */
    public Optional<Folder> find(Path chosen) throws IOException {
        Path gameDir = GameFolder.locate(chosen).orElse(chosen).toAbsolutePath().normalize();
        return read().stream().map(Row::folder).filter(folder -> folder.gameDir().equals(gameDir)).findFirst();
    }

    static String backupName(Path gameDir) {
        Path parent = gameDir.toAbsolutePath().getParent();
        return parent == null || parent.getFileName() == null ? "" : parent.getFileName().toString();
    }

    /** Adds the chosen folder, or that of the game inside it, after a copy of its options. */
    public Added add(Path chosen) throws IOException {
        Optional<Path> located = GameFolder.locate(chosen);
        if (located.isEmpty()) {
            return Added.NOT_MINECRAFT;
        }
        Path gameDir = located.get();
        Path options = gameDir.resolve(OPTIONS);
        int version = 0;
        if (Files.exists(options)) {
            HubFolder.write(hub.root().resolve("backups/options").resolve(TIME.format(LocalDateTime.now()) + " "
                    + backupName(gameDir) + ".txt"), Files.readAllBytes(options));
            version = OptionsFile.read(options).version();
        }
        InstanceRecord record = instances.connect(gameDir, version);
        return turnOn(record);
    }

    private Added turnOn(InstanceRecord record) throws IOException {
        instances.update(record, changed -> changed.loadOnStart = true);
        Path gameDir = Path.of(record.path);
        if (installer.installed(gameDir).isPresent()) {
            return Added.DONE;
        }
        installer.forget(gameDir);
        return installer.support(reader.versions(gameDir)) == Support.SHARED ? Added.ASK : Added.DONE;
    }

    /** Turning it off must not depend on its options, which may be damaged. */
    public Added setSynchronized(Folder folder, boolean value) throws IOException {
        InstanceRecord record = record(folder);
        if (value) {
            return turnOn(record);
        }
        instances.update(record, changed -> changed.loadOnStart = false);
        return Added.DONE;
    }

    private InstanceRecord record(Folder folder) throws IOException {
        return instances.list().stream().filter(record -> record.id.equals(folder.id())).findFirst()
                .orElseThrow(() -> new IOException("It is no longer in the list: " + folder.gameDir()));
    }

    /** Installs the mod although other versions use the same folder. */
    public void install(Folder folder) throws IOException {
        installer.install(folder.gameDir(), true);
    }

    public void decline(Folder folder) throws IOException {
        installer.decline(folder.gameDir());
    }

    /** Removes a folder from the list, and the mod from the folder. False if its game has to be closed first. */
    public boolean remove(Folder folder) throws IOException {
        if (Files.isDirectory(folder.gameDir())) {
            if (installer.installed(folder.gameDir()).isPresent() && isOpen.test(folder.gameDir())) {
                return false;
            }
            installer.uninstall(folder.gameDir());
        }
        InstanceRecord record = record(folder);
        // First, so that nothing that is still working on it can remember it again.
        instances.remove(record);
        servers.forget(record);
        packs.forget(record);
        errors.remove(folder.id());
        serverErrors.remove(folder.id());
        screenshotErrors.remove(folder.id());
        packErrors.remove(folder.id());
        return true;
    }

    /** Saves the options that a folder has now, as the button of the mod does. */
    public void save(Folder folder, String name) throws IOException {
        OptionsSync.open(hub, folder.gameDir()).orElseThrow(() -> new IOException("It is no longer in the list: "
                + folder.gameDir())).save(name);
    }

    /** Asks every synchronized folder to load a state, which those with the mod do at once if they are open. */
    void requestEverywhere(SavedState state) throws IOException {
        for (InstanceRecord record : instances.list()) {
            try {
                Optional<OptionsSync> sync = OptionsSync.peek(hub, Path.of(record.path));
                if (sync.isPresent() && sync.get().loadsOnStart()) {
                    sync.get().requestLoad(state);
                }
            } catch (IOException | RuntimeException e) {
                // It is also the latest save, so this folder still takes it.
            }
        }
    }

    /**
     * Does whatever is pending: installs, updates or removes the mod, loads options where the game is closed, and
     * shares the servers.
     */
    public void synchronize() throws IOException {
        Optional<SavedState> save = states.latestSave();
        for (InstanceRecord record : instances.list()) {
            try {
                if (Files.isDirectory(Path.of(record.path)) && isCurrent(record)) {
                    synchronize(record, Path.of(record.path), save);
                }
                errors.remove(record.id);
            } catch (IOException | RuntimeException e) {
                errors.put(record.id, describe(e));
            }
            try {
                shareServers(record);
                serverErrors.remove(record.id);
            } catch (IOException | RuntimeException e) {
                serverErrors.put(record.id, describe(e));
            }
        }
    }

    private void shareServers(InstanceRecord known) throws IOException {
        Path gameDir = Path.of(known.path);
        // It may have been repaired just now, with another ID.
        Optional<InstanceRecord> record = instances.find(gameDir);
        if (record.isEmpty()) {
            return;
        }
        if (record.get().loadOnStart) {
            servers.sync(record.get(), () -> isOpen.test(gameDir));
        } else {
            servers.forget(record.get());
        }
    }

    /**
     * Brings the new screenshots and resource packs of the synchronized folders, and shares the packs. It may take long, so it can run at the same time as
     * everything else, but only once.
     *
     * @return whether there are more
     */
    public boolean bringFiles() throws IOException {
        boolean more = false;
        for (InstanceRecord record : instances.list()) {
            more |= bring(record, screenshotErrors, () -> record.loadOnStart && screenshots.collect(record));
            more |= bring(record, packErrors, () -> {
                if (!record.loadOnStart) {
                    packs.forget(record);
                    return false;
                }
                return packs.sync(record, () -> isOpen.test(Path.of(record.path)));
            });
        }
        return more;
    }

    /** Returns whether there are more. If it fails, they can wait for the next time. */
    private static boolean bring(InstanceRecord record, Map<String, String> errors, HubFolder.Action<Boolean> action) {
        try {
            boolean more = action.run();
            errors.remove(record.id);
            return more;
        } catch (IOException | RuntimeException e) {
            errors.put(record.id, describe(e));
            return false;
        }
    }

    private static String describe(Exception e) {
        String type = e.getClass().getSimpleName();
        return e.getMessage() == null ? type : e.getMessage() + " (" + type + ")";
    }

    /** Someone may have deleted the ID in the folder, and the mod may have given it another one since. */
    private boolean isCurrent(InstanceRecord record) throws IOException {
        Path gameDir = Path.of(record.path);
        Optional<InstanceRecord> found = instances.find(gameDir);
        if (found.filter(other -> other.id.equals(record.id)).isPresent()) {
            return true;
        }
        if (found.isEmpty()) {
            InstanceRecord renewed = instances.connect(gameDir, record.gameVersion);
            instances.update(renewed, changed -> {
                changed.loadOnStart = record.loadOnStart;
                changed.lastState = record.lastState;
                changed.lastOrder = record.lastOrder;
                changed.pendingState = record.pendingState;
                changed.pendingOrder = record.pendingOrder;
            });
        }
        instances.remove(record);
        return false;
    }

    private boolean canInstall(Path gameDir, Support support) {
        return installer.isNew(gameDir)
                && (support == Support.READY || support == Support.SHARED && installer.isAccepted(gameDir));
    }

    private void synchronize(InstanceRecord record, Path gameDir, Optional<SavedState> save) throws IOException {
        List<GameVersion> versions = reader.versions(gameDir);
        Support support = installer.support(versions);
        if (installer.isInTheWay(gameDir, versions)) {
            if (!isOpen.test(gameDir)) {
                installer.withdraw(gameDir, versions);
            }
        } else if (installer.installed(gameDir).isPresent()) {
            boolean update = installer.isOutdated(gameDir) || installer.isUnfinished(gameDir);
            if (update && support != Support.OLD_LOADER && !isOpen.test(gameDir)) {
                // If it is shared, either the user has accepted it or the mod was already theirs.
                installer.install(gameDir, support == Support.SHARED);
            }
        } else if (record.loadOnStart && canInstall(gameDir, support)) {
            installer.install(gameDir);
        }
        OptionsSync sync = OptionsSync.peek(hub, gameDir).orElseThrow();
        Optional<SavedState> next = sync.next(save);
        if (next.isPresent() && sync.isReadyFor(next.get()) && !isOpen.test(gameDir)) {
            sync.loadOnStart();
        }
    }
}
