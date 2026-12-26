package dev.blizzard.app;

import dev.blizzard.app.prism.PrismInstance;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.OptionsFile;
import dev.blizzard.hub.OptionsMerge;
import dev.blizzard.hub.OptionsMerge.Difference;
import dev.blizzard.hub.OptionsSync;
import dev.blizzard.hub.SavedState;
import dev.blizzard.hub.StateStore;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** What the options section shows and does. */
public final class OptionsModel {
    /** Every state, latest first. The first save is the one that the instances take when they are opened. */
    public record Snapshot(List<SavedState> saves, List<SavedState> automatic) {
    }

    /** An instance that can load a state, other than the options that its version does not have. */
    public record Target(PrismInstance instance, Kind kind, List<String> omitted) {
        public enum Kind {
            READY,
            /** It takes the state the second time that it is opened: until then, its version is unknown. */
            NEW,
            UNREADABLE
        }
    }

    /**
     * @param inactive  how many instances have never been synchronized, and so have no copy of their options
     * @param connected whether instances without the mod can load anything
     */
    public record Targets(List<Target> targets, int inactive, boolean connected) {
    }

    private final HubFolder hub;
    private final StateStore states;
    private final InstancesModel instances;

    public OptionsModel(HubFolder hub, InstancesModel instances) {
        this.hub = hub;
        this.states = new StateStore(hub);
        this.instances = instances;
    }

    public Snapshot read() throws IOException {
        List<SavedState> all = states.list();
        return new Snapshot(all.stream().filter(state -> !state.automatic()).toList(),
                all.stream().filter(SavedState::automatic).toList());
    }

    public OptionsFile options(SavedState state) throws IOException {
        return states.read(state);
    }

    public void rename(SavedState state, String name) throws IOException {
        states.rename(state, name);
    }

    public void delete(SavedState state) throws IOException {
        states.delete(state);
    }

    public void restore(SavedState state) throws IOException {
        states.restore(state.id());
    }

    /** Makes it the latest save, which instances load when they open, and asks those that are open to load it now. */
    public void useEverywhere(SavedState state) throws IOException {
        instances.requestEverywhere(states.useEverywhere(state));
    }

    /** Saves an edited copy of a state, even if that one no longer exists, and uses it as {@link #useEverywhere}. */
    public SavedState saveEdited(String name, SavedState base, OptionsFile edited) throws IOException {
        SavedState saved = states.saveEdited(name, base, edited);
        instances.requestEverywhere(saved);
        return saved;
    }

    public Targets targets(SavedState state) throws IOException {
        // Otherwise it would seem that the instances are damaged.
        states.read(state);
        InstancesModel.Snapshot snapshot = instances.read();
        List<Target> targets = new ArrayList<>();
        int inactive = 0;
        for (InstancesModel.Row row : snapshot.rows()) {
            PrismInstance instance = row.instance();
            try {
                Optional<OptionsSync> sync = OptionsSync.peek(hub, instance.gameDir());
                if (sync.isEmpty()) {
                    inactive++;
                } else {
                    targets.add(new Target(instance, sync.get().isReadyFor(state) ? Target.Kind.READY
                            : Target.Kind.NEW, sync.get().omitted(state)));
                }
            } catch (IOException | RuntimeException e) {
                targets.add(new Target(instance, Target.Kind.UNREADABLE, List.of()));
            }
        }
        return new Targets(targets, inactive, snapshot.connected());
    }

    /** Asks these instances to load a state: at once if they are open with the mod, or else when they are opened. */
    public void loadIn(SavedState state, List<PrismInstance> chosen) throws IOException {
        for (PrismInstance instance : chosen) {
            Optional<OptionsSync> sync = OptionsSync.peek(hub, instance.gameDir());
            if (sync.isPresent()) {
                sync.get().requestLoad(state);
            }
        }
    }

    /** What a state can be compared with: every other state, saves first, and the instances that are in use. */
    public List<Object> comparable(SavedState state) throws IOException {
        Snapshot all = read();
        List<Object> others = new ArrayList<>(all.saves());
        others.addAll(all.automatic());
        others.removeIf(other -> ((SavedState) other).id().equals(state.id()));
        targets(state).targets().forEach(target -> others.add(target.instance()));
        return others;
    }

    /** Compares a state with another one or with the current options of an instance. */
    public List<Difference> compare(SavedState state, Object other) throws IOException {
        OptionsFile options = other instanceof PrismInstance instance
                ? OptionsFile.read(instance.gameDir().resolve("options.txt")) : states.read((SavedState) other);
        return OptionsMerge.differences(states.read(state), options);
    }
}
