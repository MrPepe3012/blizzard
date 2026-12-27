package dev.blizzard.hub;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Saves and loads the options of one instance. It works on its options.txt, whether or not the game is open. */
public final class OptionsSync {
    private static final String OPTIONS = "options.txt";

    private final HubFolder folder;
    private final StateStore states;
    private final Instances instances;
    private final SyncChoices choices;
    private final Path file;
    private InstanceRecord record;

    private OptionsSync(HubFolder folder, Instances instances, Path file, InstanceRecord record) {
        this.folder = folder;
        this.states = new StateStore(folder);
        this.instances = instances;
        this.choices = new SyncChoices(folder);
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
            refresh();
        } catch (IOException e) {
            // The last known value is good enough to show it.
        }
        return record.loadOnStart;
    }

    public void setLoadsOnStart(boolean value) throws IOException {
        record = instances.update(record, changed -> changed.loadOnStart = value);
    }

    /** Another program may have changed the record, but not the version of the game. */
    private void refresh() throws IOException {
        int gameVersion = record.gameVersion;
        record = instances.latest(record);
        record.gameVersion = gameVersion;
    }

    /** Loads what this instance has not had yet. To be called before the game reads its options. */
    public Optional<SavedState> loadOnStart() throws IOException {
        Optional<SavedState> next = next();
        if (next.isEmpty() || !isReadyFor(next.get())) {
            return Optional.empty();
        }
        load(next.get());
        return next;
    }

    /** The state that this instance has to load next: the one that the player asked for or a new save. */
    public Optional<SavedState> next() throws IOException {
        return next(states.latestSave());
    }

    /** Like {@link #next()}, for many instances: finding the latest save means reading every state. */
    public Optional<SavedState> next(Optional<SavedState> latestSave) throws IOException {
        Optional<SavedState> pending = pending();
        return pending.isPresent() || !takesOptions() ? pending : latestSave.filter(state -> !hasTaken(state));
    }

    /** The state that the player has asked this instance to load, unless there is a later save. */
    public Optional<SavedState> pending() throws IOException {
        refresh();
        if (record.pendingState == null || takesOptions()
                && states.latestSave().filter(save -> save.order() > record.pendingOrder).isPresent()) {
            return Optional.empty();
        }
        return states.find(record.pendingState);
    }

    /** Whether it takes any of the options that others save. */
    public boolean takesOptions() throws IOException {
        return choices.shared(record).stream().anyMatch(Shared.OPTIONS::contains);
    }

    /**
     * The parts of a state that this instance takes. All of them if it saved the state itself, so that the player can
     * always go back, or if it does not share any, as only the player can have asked for it.
     */
    private Set<Shared> wanted(SavedState state) throws IOException {
        if (isOwn(state)) {
            return Shared.OPTIONS;
        }
        Set<Shared> wanted = EnumSet.copyOf(Shared.OPTIONS);
        wanted.retainAll(choices.chosen(record.id));
        return wanted.isEmpty() ? Shared.OPTIONS : wanted;
    }

    private boolean isOwn(SavedState state) {
        return state.instanceId().equals(record.id);
    }

    /**
     * Where each part comes from. For those that the instance that saved the state does not share, that is the save
     * before it that did share them, if it is later than an order.
     */
    private Map<SavedState, Set<Shared>> sources(SavedState state, Set<Shared> wanted, long after)
            throws IOException {
        Map<SavedState, Set<Shared>> sources = new LinkedHashMap<>();
        Set<Shared> present = EnumSet.copyOf(wanted);
        if (!isOwn(state)) {
            for (Shared part : state.unshared()) {
                if (!present.remove(part)) {
                    continue;
                }
                states.list().stream().filter(other -> !other.automatic() && other.order() < state.order()
                        && other.order() > after && !other.unshared().contains(part)).findFirst()
                        .ifPresent(other -> sources.computeIfAbsent(other, key -> EnumSet.noneOf(Shared.class))
                                .add(part));
            }
        }
        // Last, because its version is that of the file.
        sources.put(state, present);
        return sources;
    }

    /** Asks this instance to load a state as soon as it can: now if its game has the mod, or before it opens. */
    public void requestLoad(SavedState state) throws IOException {
        long latest = states.latestSave().map(SavedState::order).orElse(0L);
        record = instances.update(record, changed -> {
            changed.pendingState = state.id();
            changed.pendingOrder = latest;
        });
    }

    /** The options of a state that this instance cannot take because of its version. */
    public List<String> omitted(SavedState state) throws IOException {
        return isReadyFor(state) ? OptionsMerge.omitted(current(), states.read(state), record.gameVersion,
                wanted(state)) : List.of();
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
            SavedState state = states.save(name, record, options, false, unshared());
            remember(state, state.order());
            return state;
        });
    }

    private Set<Shared> unshared() throws IOException {
        Set<Shared> unshared = EnumSet.copyOf(Shared.OPTIONS);
        unshared.retainAll(choices.off(record.id));
        return unshared;
    }

    /** Applies a state to options.txt, and keeps the options that had not been saved in an automatic state. */
    public void load(SavedState state) throws IOException {
        folder.locked(() -> {
            OptionsFile current = current();
            OptionsFile merged = current;
            Set<Shared> changing = EnumSet.noneOf(Shared.class);
            for (Map.Entry<SavedState, Set<Shared>> source : sources(state, wanted(state), record.lastOrder)
                    .entrySet()) {
                merged = OptionsMerge.apply(merged, states.read(source.getKey()), record.gameVersion,
                        source.getValue());
                changing.addAll(source.getValue());
            }
            // Also skips saves that are later than an older state chosen by the player.
            long order = Math.max(state.order(), states.latestSave().map(SavedState::order).orElse(0L));
            if (hasUnsavedChanges(current, changing)) {
                states.save(state.name(), record, current, true);
            }
            HubFolder.write(file, merged.format().getBytes(charset()));
            remember(state, order);
            return null;
        });
    }

    /** Whether loading some parts would lose any of their options. */
    private boolean hasUnsavedChanges(OptionsFile current, Set<Shared> parts) throws IOException {
        if (current.values().isEmpty()) {
            return false;
        }
        Optional<SavedState> last = record.lastState == null ? Optional.empty() : states.find(record.lastState);
        if (last.isEmpty()) {
            return true;
        }
        Set<Shared> known = EnumSet.noneOf(Shared.class);
        for (Map.Entry<SavedState, Set<Shared>> source : sources(last.get(), parts, 0).entrySet()) {
            if (OptionsMerge.differ(current, states.read(source.getKey()), source.getValue())) {
                return true;
            }
            known.addAll(source.getValue());
        }
        return !known.containsAll(parts);
    }

    private OptionsFile current() throws IOException {
        return Files.exists(file) ? OptionsFile.read(file) : new OptionsFile(Map.of());
    }

    private Charset charset() throws IOException {
        return Files.exists(file) ? OptionsFile.charset(Files.readAllBytes(file)) : StandardCharsets.UTF_8;
    }

    private void remember(SavedState state, long order) throws IOException {
        String known = record.pendingState;
        record = instances.update(record, changed -> {
            changed.lastState = state.id();
            changed.lastOrder = Math.max(changed.lastOrder, order);
            // Otherwise the player has asked for another one in the meantime.
            if (state.id().equals(changed.pendingState) || Objects.equals(known, changed.pendingState)) {
                changed.pendingState = null;
            }
        });
    }
}
