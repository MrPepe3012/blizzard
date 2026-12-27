package dev.blizzard.hub;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/** The instances that have used Blizzard. Each one keeps its ID in its config folder. */
public final class Instances {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String ID_FILE = "config/blizzard-instance.json";

    private final HubFolder folder;

    public Instances(HubFolder folder) {
        this.folder = folder;
    }

    /** Finds the record of an instance, or creates it, and updates its name, path and version. */
    public InstanceRecord connect(Path gameDir, int gameVersion) throws IOException {
        Path dir = gameDir.toAbsolutePath().normalize();
        return folder.locked(() -> {
            String id = readId(dir);
            InstanceRecord record = id == null ? null : read(id);
            if (record != null && isCopy(id, record, dir)) {
                id = null;
                record = null;
            }
            if (id == null) {
                id = UUID.randomUUID().toString();
                JsonObject json = new JsonObject();
                json.addProperty("id", id);
                HubFolder.write(dir.resolve(ID_FILE), GSON.toJson(json));
            }
            if (record == null) {
                record = new InstanceRecord();
            }
            record.id = id;
            record.name = name(dir);
            record.path = dir.toString();
            record.gameVersion = gameVersion;
            save(record);
            return record;
        });
    }

    /** The record of an instance that has been connected before. Unlike connecting it, this changes nothing. */
    public Optional<InstanceRecord> find(Path gameDir) throws IOException {
        Path dir = gameDir.toAbsolutePath().normalize();
        String id = readId(dir);
        InstanceRecord record = id == null ? null : read(id);
        return record == null || isCopy(id, record, dir) ? Optional.empty() : Optional.of(record);
    }

    /** Every instance, by name. */
    public List<InstanceRecord> list() throws IOException {
        List<InstanceRecord> records = new ArrayList<>();
        if (!Files.isDirectory(folder.instances())) {
            return records;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder.instances(), "*.json")) {
            for (Path file : files) {
                InstanceRecord record = read(file.getFileName().toString().replaceFirst("\\.json$", ""));
                if (record != null && record.id != null && record.path != null && record.name != null) {
                    records.add(record);
                }
            }
        }
        records.sort(Comparator.comparing(record -> record.name, String.CASE_INSENSITIVE_ORDER));
        return records;
    }

    /**
     * Some people link the same folder from several instances. The one that really has it is the one that counts or,
     * if it does not share it, the first of the others.
     */
    boolean belongsToAnother(Path real, String folder, Shared thing, InstanceRecord instance) throws IOException {
        boolean first = true;
        SyncChoices choices = new SyncChoices(this.folder);
        for (InstanceRecord other : list()) {
            if (other.id.equals(instance.id)) {
                first = false;
                continue;
            }
            Path gameDir = Path.of(other.path);
            Path linked = gameDir.resolve(folder);
            if (choices.shares(other, thing) && Files.isDirectory(linked) && linked.toRealPath().equals(real)
                    && (first || real.equals(gameDir.toRealPath().resolve(folder)))) {
                return true;
            }
        }
        return false;
    }

    /** Forgets an instance, which stays as it is. If its game has the mod, it comes back when it is opened. */
    public void remove(InstanceRecord known) throws IOException {
        folder.locked(() -> {
            Files.deleteIfExists(file(known.id));
            return null;
        });
    }

    /** Changes the saved record, which another program may have changed since this one was read. */
    public InstanceRecord update(InstanceRecord known, Consumer<InstanceRecord> change) throws IOException {
        return folder.locked(() -> {
            InstanceRecord record = latest(known);
            change.accept(record);
            save(record);
            return record;
        });
    }

    /** The record as it is now in the folder. */
    InstanceRecord latest(InstanceRecord known) throws IOException {
        InstanceRecord record = read(known.id);
        if (record == null) {
            record = known.copy();
        }
        record.id = known.id;
        return record;
    }

    void save(InstanceRecord record) throws IOException {
        HubFolder.write(file(record.id), GSON.toJson(record));
    }

    private Path file(String id) {
        return folder.instances().resolve(id + ".json");
    }

    /** Null if the record is missing or damaged. */
    private InstanceRecord read(String id) throws IOException {
        if (!Files.exists(file(id))) {
            return null;
        }
        try {
            return GSON.fromJson(Files.readString(file(id)), InstanceRecord.class);
        } catch (JsonParseException | CharacterCodingException e) {
            return null;
        }
    }

    /** Null if the instance has no valid ID. */
    private static String readId(Path gameDir) throws IOException {
        Path file = gameDir.resolve(ID_FILE);
        if (!Files.exists(file)) {
            return null;
        }
        try {
            return UUID.fromString(GSON.fromJson(Files.readString(file), JsonObject.class).get("id").getAsString())
                    .toString();
        } catch (RuntimeException | CharacterCodingException e) {
            return null;
        }
    }

    /** Copying an instance also copies its ID. The copy is the one that is not where the record says. */
    private static boolean isCopy(String id, InstanceRecord record, Path gameDir) throws IOException {
        if (record.path == null) {
            return false;
        }
        try {
            Path original = Path.of(record.path);
            return Files.exists(original) && !Files.isSameFile(original, gameDir)
                    && id.equals(readId(original));
        } catch (InvalidPathException e) {
            return false;
        }
    }

    /** The name in Prism Launcher or, without it, that of the folder. */
    private static String name(Path gameDir) {
        Path parent = gameDir.getParent();
        if (parent == null) {
            return gameDir.toString();
        }
        // Decodes any file, as only the name matters.
        for (String line : new String(readIfPossible(parent.resolve("instance.cfg")), StandardCharsets.UTF_8).lines()
                .toList()) {
            if (line.startsWith("name=") && line.length() > "name=".length()) {
                return QtText.decode(line.substring("name=".length()));
            }
        }
        String folder = gameDir.getFileName().toString();
        if (folder.equals(".minecraft") && parent.endsWith("Roaming")) {
            return "Minecraft";
        }
        boolean generic = folder.equals("minecraft") || folder.equals(".minecraft");
        return generic && parent.getFileName() != null ? parent.getFileName().toString() : folder;
    }

    private static byte[] readIfPossible(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            return new byte[0];
        }
    }
}
