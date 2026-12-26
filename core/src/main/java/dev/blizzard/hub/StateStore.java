package dev.blizzard.hub;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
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
        return folder.locked(() -> {
            List<SavedState> states = list();
            Instant now = Instant.now();
            // Based on the time so that it also exceeds the order of states that no longer exist.
            long order = Math.max(now.toEpochMilli(), states.isEmpty() ? 0 : states.get(0).order() + 1);
            SavedState state = new SavedState(UUID.randomUUID().toString(), name, instance.id, instance.name,
                    Instant.ofEpochMilli(now.toEpochMilli()), order, automatic);
            // The description goes last: a state without it does not exist.
            HubFolder.write(optionsFile(state.id()), options.format());
            HubFolder.write(descriptionFile(state.id()), GSON.toJson(describe(state)));
            if (automatic) {
                deleteOldAutomaticStates(instance.id);
            }
            return state;
        });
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

    private static JsonObject describe(SavedState state) {
        JsonObject json = new JsonObject();
        json.addProperty("name", state.name());
        json.addProperty("instanceId", state.instanceId());
        json.addProperty("instanceName", state.instanceName());
        json.addProperty("time", state.time().toString());
        json.addProperty("order", state.order());
        json.addProperty("automatic", state.automatic());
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
                    json.get("order").getAsLong(), json.get("automatic").getAsBoolean()));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }
}
