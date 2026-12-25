package dev.blizzard.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.blizzard.Blizzard;
import dev.blizzard.crosshair.CrosshairModule;
import dev.blizzard.momentum.MomentumModule;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Every module in the hub, and their settings, saved in config/blizzard.json. */
public final class Modules {
    public static final CrosshairModule CROSSHAIR = new CrosshairModule();
    public static final MomentumModule MOMENTUM = new MomentumModule();

    /** Order shown in the hub. Add new modules here. */
    public static final List<Module> ALL = List.of(CROSSHAIR, MOMENTUM);

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("blizzard.json");
    /** Where the settings were saved while the mod was called BlizzardMod. */
    private static final Path OLD_FILE = FILE.resolveSibling("blizzardmod.json");

    private Modules() {
    }

    public static void load() {
        copyOldSettings();
        if (!Files.exists(FILE)) {
            return;
        }
        try {
            JsonObject root = GSON.fromJson(Files.readString(FILE), JsonObject.class);
            if (root == null) {
                return;
            }
            for (Module module : ALL) {
                if (root.get(module.id()) instanceof JsonObject saved) {
                    if (saved.has("enabled")) {
                        module.setEnabled(saved.get("enabled").getAsBoolean());
                    }
                    module.read(saved);
                }
            }
        } catch (IOException | RuntimeException e) {
            Blizzard.LOGGER.warn("Could not read {}; using defaults", FILE, e);
        }
    }

    /** Keeps the old file, and never replaces settings already saved under the new name. */
    private static void copyOldSettings() {
        if (Files.exists(FILE) || !Files.exists(OLD_FILE)) {
            return;
        }
        try {
            Files.copy(OLD_FILE, FILE);
            Blizzard.LOGGER.info("Copied the settings in {} to {}", OLD_FILE, FILE);
        } catch (IOException e) {
            Blizzard.LOGGER.warn("Could not copy the settings in {} to {}", OLD_FILE, FILE, e);
        }
    }

    public static void save() {
        JsonObject root = new JsonObject();
        for (Module module : ALL) {
            JsonObject saved = new JsonObject();
            saved.addProperty("enabled", module.enabled());
            module.write(saved);
            root.add(module.id(), saved);
        }
        try {
            Files.createDirectories(FILE.getParent());
            Path temp = FILE.resolveSibling("blizzard.json.tmp");
            Files.writeString(temp, GSON.toJson(root));
            Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Blizzard.LOGGER.error("Could not save {}", FILE, e);
        }
    }
}
