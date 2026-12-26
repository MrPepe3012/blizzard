package dev.blizzard.hub;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The instances that have used Blizzard. Each one keeps its ID in its config folder. */
public final class Instances {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String ID_FILE = "config/blizzard-instance.json";
    private static final Pattern ESCAPED = Pattern.compile("\\\\(?:x([0-9a-fA-F]{1,4})|(.))");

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

    public void save(InstanceRecord record) throws IOException {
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
        } catch (JsonParseException e) {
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
        } catch (RuntimeException e) {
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
    private static String name(Path gameDir) throws IOException {
        Path parent = gameDir.getParent();
        if (parent == null) {
            return gameDir.toString();
        }
        Path config = parent.resolve("instance.cfg");
        if (Files.exists(config)) {
            // Decodes any file, as only the name matters.
            for (String line : new String(Files.readAllBytes(config), StandardCharsets.UTF_8).lines().toList()) {
                if (line.startsWith("name=") && line.length() > "name=".length()) {
                    return unescape(line.substring("name=".length()));
                }
            }
        }
        String folder = gameDir.getFileName().toString();
        boolean generic = folder.equals("minecraft") || folder.equals(".minecraft");
        return generic && parent.getFileName() != null ? parent.getFileName().toString() : folder;
    }

    /** Undoes how Qt writes text in its configuration files. */
    private static String unescape(String value) {
        String text = value.length() > 1 && value.startsWith("\"") && value.endsWith("\"")
                ? value.substring(1, value.length() - 1)
                : value;
        return ESCAPED.matcher(text).replaceAll(match -> Matcher.quoteReplacement(match.group(1) != null
                ? Character.toString((char) Integer.parseInt(match.group(1), 16))
                : match.group(2)));
    }
}
