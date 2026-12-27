package dev.blizzard.hub;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The saved options. Each state is an options.txt, with its description in a JSON file next to it. */
public final class StateStore {
    private static final int AUTOMATIC_STATES = 10;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final HubFolder folder;

    public StateStore(HubFolder folder) {
        this.folder = folder;
    }

    public SavedState save(String name, InstanceRecord instance, OptionsFile options, boolean automatic)
            throws IOException {
        return save(name, instance, options, automatic, Set.of());
    }

    SavedState save(String name, InstanceRecord instance, OptionsFile options, boolean automatic,
            Set<Shared> unshared) throws IOException {
        return save(name, instance.id, instance.name, options, automatic, unshared);
    }

    /** Saves an edited copy of a state, which may no longer exist. */
    public SavedState saveEdited(String name, SavedState base, OptionsFile options) throws IOException {
        return save(name, base.instanceId(), base.instanceName(), options, false, Set.of());
    }

    private SavedState save(String name, String instanceId, String instanceName, OptionsFile options,
            boolean automatic, Set<Shared> unshared) throws IOException {
        return folder.locked(() -> {
            SavedState state = new SavedState(UUID.randomUUID().toString(), name, instanceId, instanceName,
                    Instant.ofEpochMilli(System.currentTimeMillis()), nextOrder(), automatic, unshared);
            // The description goes last: a state without it does not exist.
            HubFolder.write(optionsFile(state.id()), options.format());
            writeDescription(state);
            if (automatic) {
                deleteOldAutomaticStates(instanceId);
            }
            return state;
        });
    }

    /** Based on the time so that it also exceeds the order of states that no longer exist. */
    private long nextOrder() throws IOException {
        List<SavedState> states = list();
        return Math.max(System.currentTimeMillis(), states.isEmpty() ? 0 : states.get(0).order() + 1);
    }

    private void writeDescription(SavedState state) throws IOException {
        HubFolder.write(descriptionFile(state.id()), GSON.toJson(describe(state)));
    }

    /** Makes a state the latest save, the one that every synchronized instance takes. */
    public SavedState useEverywhere(SavedState state) throws IOException {
        return folder.locked(() -> {
            SavedState save = existing(state).asSave(nextOrder());
            writeDescription(save);
            return save;
        });
    }

    public SavedState rename(SavedState state, String name) throws IOException {
        return folder.locked(() -> {
            SavedState renamed = existing(state).withName(name);
            writeDescription(renamed);
            return renamed;
        });
    }

    /** Moves a state to the trash. */
    public void delete(SavedState state) throws IOException {
        folder.locked(() -> {
            existing(state);
            for (Path file : List.of(descriptionFile(state.id()), optionsFile(state.id()))) {
                HubFolder.move(file, folder.deletedOptions().resolve(file.getFileName()));
            }
            return null;
        });
    }

    /** Brings a state back from the trash. */
    public void restore(String id) throws IOException {
        folder.locked(() -> {
            for (Path file : List.of(optionsFile(id), descriptionFile(id))) {
                HubFolder.move(folder.deletedOptions().resolve(file.getFileName()), file);
            }
            return null;
        });
    }

    /** The state as it is now: another program may have changed or deleted it. */
    private SavedState existing(SavedState state) throws IOException {
        return find(state.id()).orElseThrow(() -> new NoSuchFileException(optionsFile(state.id()).toString()));
    }

    private void deleteOldAutomaticStates(String instanceId) throws IOException {
        List<SavedState> automatic = list().stream()
                .filter(state -> state.automatic() && state.instanceId().equals(instanceId))
                .toList();
        for (SavedState old : automatic.subList(Math.min(AUTOMATIC_STATES, automatic.size()), automatic.size())) {
            Files.deleteIfExists(descriptionFile(old.id()));
            Files.deleteIfExists(optionsFile(old.id()));
        }
    }

    /** Every readable state, latest first. */
    public List<SavedState> list() throws IOException {
        List<SavedState> states = new ArrayList<>();
        if (!Files.isDirectory(folder.options())) {
            return states;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder.options(), "*.json")) {
            for (Path file : files) {
                readDescription(file).ifPresent(states::add);
            }
        }
        states.sort(Comparator.comparingLong(SavedState::order).reversed());
        return states;
    }

    /** The latest state saved by the player. */
    public Optional<SavedState> latestSave() throws IOException {
        return list().stream().filter(state -> !state.automatic()).findFirst();
    }

    public Optional<SavedState> find(String id) throws IOException {
        return list().stream().filter(state -> state.id().equals(id)).findFirst();
    }

    public OptionsFile read(SavedState state) throws IOException {
        return read(state.id());
    }

    private OptionsFile read(String id) throws IOException {
        return OptionsFile.parse(Files.readString(optionsFile(id)));
    }

    private Path optionsFile(String id) {
        return folder.options().resolve(id + ".txt");
    }

    private Path descriptionFile(String id) {
        return folder.options().resolve(id + ".json");
    }

    private static Set<Shared> unshared(JsonObject json) {
        Set<String> names = new HashSet<>();
        if (json.has("unshared")) {
            json.getAsJsonArray("unshared").forEach(part -> names.add(part.getAsString()));
        }
        return Shared.known(names);
    }

    private static JsonObject describe(SavedState state) {
        JsonObject json = new JsonObject();
        json.addProperty("name", state.name());
        json.addProperty("instanceId", state.instanceId());
        json.addProperty("instanceName", state.instanceName());
        json.addProperty("time", state.time().toString());
        json.addProperty("order", state.order());
        json.addProperty("automatic", state.automatic());
        if (!state.unshared().isEmpty()) {
            JsonArray unshared = new JsonArray();
            state.unshared().stream().sorted().forEach(part -> unshared.add(part.name()));
            json.add("unshared", unshared);
        }
        return json;
    }

    /** Empty if the state is damaged or incomplete, so that it does not hide the others. */
    private Optional<SavedState> readDescription(Path file) {
        String id = file.getFileName().toString().replaceFirst("\\.json$", "");
        try {
            if (read(id).values().isEmpty()) {
                return Optional.empty();
            }
            JsonObject json = GSON.fromJson(Files.readString(file), JsonObject.class);
            return Optional.of(new SavedState(id, json.get("name").getAsString(), json.get("instanceId").getAsString(),
                    json.get("instanceName").getAsString(), Instant.parse(json.get("time").getAsString()),
                    json.get("order").getAsLong(), json.get("automatic").getAsBoolean(), unshared(json)));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }
}
