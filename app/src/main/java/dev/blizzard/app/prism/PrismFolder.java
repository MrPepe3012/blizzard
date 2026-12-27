package dev.blizzard.app.prism;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** The folder where Prism Launcher keeps its settings and, unless told otherwise, its instances. */
public record PrismFolder(Path root) {
    private static final String CONFIG = "prismlauncher.cfg";

    /** The folder that Prism uses by default. The user may have chosen another one. */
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

    /** The files with the general settings and with those of each instance. */
    List<Path> settings() throws IOException {
        List<Path> files = new ArrayList<>(List.of(config()));
        for (Path folder : instanceFolders()) {
            if (!Files.isDirectory(folder)) {
                continue;
            }
            try (DirectoryStream<Path> children = Files.newDirectoryStream(folder)) {
                for (Path child : children) {
                    if (Files.isRegularFile(child.resolve("instance.cfg"))) {
                        files.add(child.resolve("instance.cfg"));
                    }
                }
            } catch (IOException e) {
                // For example, a disk that is not connected.
            }
        }
        return files;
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
}
