package dev.blizzard.app;

import dev.blizzard.app.FoldersModel.Folder;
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
    /** Every state, latest first. The first save is the one that the folders take. */
    public record Snapshot(List<SavedState> saves, List<SavedState> automatic) {
    }

    /** A folder that can load a state, other than the options that its version does not have. */
    public record Target(Folder folder, Kind kind, List<String> omitted) {
        public enum Kind {
            READY,
            /** It takes the state the second time that it is opened: until then, its version is unknown. */
            NEW,
            UNREADABLE
        }
    }

    private final HubFolder hub;
    private final StateStore states;
    private final FoldersModel folders;

    public OptionsModel(HubFolder hub, FoldersModel folders) {
        this.hub = hub;
        this.states = new StateStore(hub);
        this.folders = folders;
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

    /** Makes it the latest save, with the name that the user sees, which every synchronized folder loads. */
    public void useEverywhere(SavedState state, String name) throws IOException {
        // An automatic one has the name of another one.
        SavedState named = state.automatic() ? states.rename(state, name) : state;
        folders.requestEverywhere(states.useEverywhere(named));
    }

    /** Saves an edited copy of a state, even if that one no longer exists, and uses it as {@link #useEverywhere}. */
    public SavedState saveEdited(String name, SavedState base, OptionsFile edited) throws IOException {
        SavedState saved = states.saveEdited(name, base, edited);
        folders.requestEverywhere(saved);
        return saved;
    }

    public List<Target> targets(SavedState state) throws IOException {
        // Otherwise it would seem that the folders are damaged.
        states.read(state);
        List<Target> targets = new ArrayList<>();
        for (FoldersModel.Row row : folders.read()) {
            Folder folder = row.folder();
            try {
                OptionsSync sync = OptionsSync.peek(hub, folder.gameDir()).orElseThrow();
                targets.add(new Target(folder, sync.isReadyFor(state) ? Target.Kind.READY : Target.Kind.NEW,
                        sync.omitted(state)));
            } catch (IOException | RuntimeException e) {
                targets.add(new Target(folder, Target.Kind.UNREADABLE, List.of()));
            }
        }
        return targets;
    }

    /** Asks these folders to load a state as soon as they can. */
    public void loadIn(SavedState state, List<Folder> chosen) throws IOException {
        for (Folder folder : chosen) {
            Optional<OptionsSync> sync = OptionsSync.peek(hub, folder.gameDir());
            if (sync.isPresent()) {
                sync.get().requestLoad(state);
            }
        }
    }

    /** What a state can be compared with: every other state, saves first, and the folders. */
    public List<Object> comparable(SavedState state) throws IOException {
        Snapshot all = read();
        List<Object> others = new ArrayList<>(all.saves());
        others.addAll(all.automatic());
        others.removeIf(other -> ((SavedState) other).id().equals(state.id()));
        folders.read().forEach(row -> others.add(row.folder()));
        return others;
    }

    /** Compares a state with another one or with the current options of a folder. */
    public List<Difference> compare(SavedState state, Object other) throws IOException {
        OptionsFile options = other instanceof Folder folder
                ? OptionsFile.read(folder.gameDir().resolve("options.txt")) : states.read((SavedState) other);
        return OptionsMerge.differences(states.read(state), options);
    }
}
