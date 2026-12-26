package dev.blizzardmod.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Keeps the settings of some modules in a JSON file, with one object per module. */
final class ModuleStore {
    private static final Logger LOGGER = LoggerFactory.getLogger("BlizzardMod");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private final List<? extends Module> modules;

    ModuleStore(Path file, List<? extends Module> modules) {
        this.file = file;
        this.modules = modules;
    }

    void load() {
        if (!Files.exists(file)) {
            return;
        }
        JsonObject root;
        try {
            root = GSON.fromJson(Files.readString(file), JsonObject.class);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read {}; using defaults", file, e);
            backUp();
            return;
        }
        if (root == null) {
            return;
        }
        boolean valid = true;
        for (Module module : modules) {
            if (root.has(module.id())) {
                try {
                    read(module, root.getAsJsonObject(module.id()));
                } catch (RuntimeException e) {
                    LOGGER.warn("Could not read all the settings of {} in {}", module.id(), file, e);
                    valid = false;
                }
            }
        }
        if (!valid) {
            backUp();
        }
    }

    private static void read(Module module, JsonObject saved) {
        if (saved.has("enabled")) {
            module.setEnabled(saved.get("enabled").getAsBoolean());
        }
        module.read(saved);
    }

    /** Keeps a copy of a file that could not be read completely, because the next save replaces it. */
    private void backUp() {
        Path backup = file.resolveSibling(file.getFileName() + ".bak");
        try {
            Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            LOGGER.warn("Kept a copy of the original settings in {}", backup);
        } catch (IOException e) {
            LOGGER.error("Could not copy {} to {}", file, backup, e);
        }
    }

    void save() {
        JsonObject root = new JsonObject();
        for (Module module : modules) {
            JsonObject saved = new JsonObject();
            saved.addProperty("enabled", module.enabled());
            module.write(saved);
            root.add(module.id(), saved);
        }
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(root));
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOGGER.error("Could not save {}", file, e);
        }
    }
}
