package dev.blizzard.hub;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Saves and loads the options of one instance. It works on its options.txt, whether or not the game is open. */
public final class OptionsSync {
    private static final String OPTIONS = "options.txt";

    private final HubFolder folder;
    private final StateStore states;
    private final Instances instances;
    private final Path file;
    private InstanceRecord record;

    private OptionsSync(HubFolder folder, Instances instances, Path file, InstanceRecord record) {
        this.folder = folder;
        this.states = new StateStore(folder);
        this.instances = instances;
        this.file = file;
        this.record = record;
    }

    /** Opens an instance, and registers it if it is new. */
    public static OptionsSync connect(HubFolder folder, Path gameDir, int gameVersion) throws IOException {
        Instances instances = new Instances(folder);
        return new OptionsSync(folder, instances, gameDir.resolve(OPTIONS), instances.connect(gameDir, gameVersion));
    }

    /**
     * Opens an instance from outside its game, only if it is registered. Its version is then the one that last wrote
     * its options.
     */
    public static Optional<OptionsSync> open(HubFolder folder, Path gameDir) throws IOException {
        Optional<OptionsSync> known = peek(folder, gameDir);
        return known.isEmpty() ? known : Optional.of(connect(folder, gameDir, known.get().record.gameVersion));
    }

    /** Like {@link #open}, but only to look at it: this updates nothing in the folder. */
    public static Optional<OptionsSync> peek(HubFolder folder, Path gameDir) throws IOException {
        Instances instances = new Instances(folder);
        Optional<InstanceRecord> known = instances.find(gameDir);
        if (known.isEmpty()) {
            return Optional.empty();
        }
        Path file = gameDir.resolve(OPTIONS);
        if (Files.exists(file)) {
            known.get().gameVersion = OptionsFile.read(file).versionOr(known.get().gameVersion);
        }
        return Optional.of(new OptionsSync(folder, instances, file, known.get()));
    }

    /** Whether it has already loaded this save, or a later one. */
    public boolean hasTaken(SavedState save) {
        return save.order() <= record.lastOrder;
    }

    /**
     * False if the game has to write its options first. Until then there is no telling which ones its version has, and
     * only some of the saved ones could be applied.
     */
    public boolean isReadyFor(SavedState save) throws IOException {
        if (current().hasKnownVersion()) {
            return true;
        }
        int saved = states.read(save).version();
        return record.gameVersion > 0 && record.gameVersion >= saved
                && OptionsMerge.shareAll(record.gameVersion, saved);
    }

    /** False if the version of this instance only shares a few options with that of the save. */
    public boolean sharesEverything(SavedState save) throws IOException {
        return OptionsMerge.shareAll(record.gameVersion, states.read(save).version());
    }

    public String instanceName() {
        return record.name;
    }

    /** Every state, latest first. An automatic one is named after the state that was loaded over it. */
    public List<SavedState> states() throws IOException {
        return states.list();
    }

    public boolean loadsOnStart() {
        try {
            record = instances.latest(record);
        } catch (IOException e) {
            // The last known value is good enough to show it.
        }
        return record.loadOnStart;
    }

    public void setLoadsOnStart(boolean value) throws IOException {
        record = instances.update(record, changed -> changed.loadOnStart = value);
    }

    /** Loads the latest save if this instance has not had it yet. To be called before the game reads its options. */
    public Optional<SavedState> loadOnStart() throws IOException {
        if (!record.loadOnStart) {
            return Optional.empty();
        }
        Optional<SavedState> latest = states.latestSave().filter(state -> state.order() > record.lastOrder);
        if (latest.isEmpty() || !isReadyFor(latest.get())) {
            return Optional.empty();
        }
        load(latest.get());
        return latest;
    }

    public SavedState save(String name) throws IOException {
        if (!Files.exists(file)) {
            throw new NoSuchFileException(file.toString());
        }
        return folder.locked(() -> {
            OptionsFile options = current();
            Optional<SavedState> previous = states.latestSave();
            if (previous.isPresent()) {
                options = OptionsMerge.inheritKeys(options, states.read(previous.get()));
            }
            SavedState state = states.save(name, record, options, false);
            remember(state, state.order());
            return state;
        });
    }

    /** Applies a state to options.txt, and keeps the options that had not been saved in an automatic state. */
    public void load(SavedState state) throws IOException {
        folder.locked(() -> {
            OptionsFile current = current();
            OptionsFile merged = OptionsMerge.apply(current, states.read(state), record.gameVersion);
            // Also skips saves that are later than an older state chosen by the player.
            long order = Math.max(state.order(), states.latestSave().map(SavedState::order).orElse(0L));
            if (hasUnsavedChanges(current)) {
                states.save(state.name(), record, current, true);
            }
            HubFolder.write(file, merged.format().getBytes(charset()));
            remember(state, order);
            return null;
        });
    }

    private boolean hasUnsavedChanges(OptionsFile current) throws IOException {
        if (current.values().isEmpty()) {
            return false;
        }
        Optional<SavedState> last = record.lastState == null ? Optional.empty() : states.find(record.lastState);
        return last.isEmpty() || OptionsMerge.differ(current, states.read(last.get()));
    }

    private OptionsFile current() throws IOException {
        return Files.exists(file) ? OptionsFile.read(file) : new OptionsFile(Map.of());
    }

    private Charset charset() throws IOException {
        return Files.exists(file) ? OptionsFile.charset(Files.readAllBytes(file)) : StandardCharsets.UTF_8;
    }

    private void remember(SavedState state, long order) throws IOException {
        record = instances.update(record, changed -> {
            changed.lastState = state.id();
            changed.lastOrder = Math.max(changed.lastOrder, order);
        });
    }
}
