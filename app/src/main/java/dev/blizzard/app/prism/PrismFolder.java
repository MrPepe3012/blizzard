package dev.blizzard.app.prism;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** The folder where Prism Launcher keeps its settings and, unless told otherwise, its instances. */
public record PrismFolder(Path root) {
    private static final String CONFIG = "prismlauncher.cfg";
    private static final String MINECRAFT = "net.minecraft";
    private static final Map<String, String> LOADERS = Map.of(
            "net.fabricmc.fabric-loader", "Fabric",
            "org.quiltmc.quilt-loader", "Quilt",
            "net.neoforged", "NeoForge",
            "net.minecraftforge", "Forge");

    /** The folder that Prism uses by default. A portable one has to be chosen by the user. */
    public static Optional<PrismFolder> locate(Map<String, String> env, String osName, Path home) {
        String override = env.get("PRISMLAUNCHER_DATA_DIR");
        String appData = env.get("APPDATA");
        Path root;
        if (override != null && !override.isBlank()) {
            root = Path.of(override);
        } else if (osName.toLowerCase(Locale.ROOT).startsWith("windows") && appData != null) {
            root = Path.of(appData, "PrismLauncher");
        } else {
            root = home.resolve(".local/share/PrismLauncher");
        }
        return Optional.of(new PrismFolder(root)).filter(PrismFolder::exists);
    }

    public boolean exists() {
        return Files.isRegularFile(config());
    }

    public Path config() {
        return root.resolve(CONFIG);
    }

    /** Every instance that can be read, by name. */
    public List<PrismInstance> instances() throws IOException {
        List<PrismInstance> instances = new ArrayList<>();
        for (Path folder : instanceFolders()) {
            if (!Files.isDirectory(folder)) {
                continue;
            }
            try (DirectoryStream<Path> children = Files.newDirectoryStream(folder)) {
                for (Path child : children) {
                    readInstance(child).ifPresent(instances::add);
                }
            } catch (IOException e) {
                // For example, a disk that is not connected.
            }
        }
        instances.sort(Comparator.comparing(PrismInstance::name, String.CASE_INSENSITIVE_ORDER));
        return instances;
    }

    private List<Path> instanceFolders() throws IOException {
        IniFile config = new IniFile(Files.readAllBytes(config()));
        List<String> names = new ArrayList<>();
        names.add(config.get("InstanceDir").filter(name -> !name.isBlank()).orElse("instances"));
        try {
            JsonArray others = new Gson().fromJson(config.get("AdditionalInstanceDirs").orElse("[]"), JsonArray.class);
            if (others != null) {
                others.forEach(other -> names.add(other.getAsString()));
            }
        } catch (JsonParseException | IllegalStateException | UnsupportedOperationException e) {
            // The main folder is still useful.
        }
        List<Path> folders = new ArrayList<>();
        for (String name : names) {
            try {
                Path folder = root.resolve(name).normalize();
                if (!folders.contains(folder)) {
                    folders.add(folder);
                }
            } catch (InvalidPathException e) {
                // Such a folder cannot exist.
            }
        }
        return folders;
    }

    private static Optional<PrismInstance> readInstance(Path root) {
        try {
            IniFile config = new IniFile(Files.readAllBytes(root.resolve("instance.cfg")));
            Path plain = root.resolve("minecraft");
            Path hidden = root.resolve(".minecraft");
            Map<String, String> components = readComponents(root.resolve("mmc-pack.json"));
            String loader = components.keySet().stream().filter(LOADERS::containsKey).map(LOADERS::get).findFirst()
                    .orElse("");
            return Optional.of(new PrismInstance(root,
                    Files.exists(hidden) && !Files.exists(plain) ? hidden : plain,
                    config.get("name").filter(name -> !name.isBlank()).orElse(root.getFileName().toString()),
                    components.getOrDefault(MINECRAFT, ""), loader));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /** The versions of the enabled components, by ID. Empty if they cannot be read. */
    private static Map<String, String> readComponents(Path file) {
        Map<String, String> versions = new LinkedHashMap<>();
        try {
            for (JsonElement element : new Gson().fromJson(Files.readString(file), JsonObject.class)
                    .getAsJsonArray("components")) {
                JsonObject component = element.getAsJsonObject();
                boolean disabled = component.has("disabled") && component.get("disabled").getAsBoolean();
                if (!disabled) {
                    versions.put(component.get("uid").getAsString(),
                            component.has("version") ? component.get("version").getAsString() : "");
                }
            }
        } catch (IOException | RuntimeException e) {
            return Map.of();
        }
        return versions;
    }
}
