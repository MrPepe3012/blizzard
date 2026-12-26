package dev.blizzard.core;

import dev.blizzard.Blizzard;
import dev.blizzard.crosshair.CrosshairModule;
import dev.blizzard.momentum.MomentumModule;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Every module in the hub, and their settings, saved in config/blizzard.json. */
public final class Modules {
    public static final CrosshairModule CROSSHAIR = new CrosshairModule();
    public static final MomentumModule MOMENTUM = new MomentumModule();

    /** Order shown in the hub. Add new modules here. */
    public static final List<Module> ALL = List.of(CROSSHAIR, MOMENTUM);

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("blizzard.json");
    /** Where the settings were saved while the mod was called BlizzardMod. */
    private static final Path OLD_FILE = FILE.resolveSibling("blizzardmod.json");
    private static final ModuleStore STORE = new ModuleStore(FILE, ALL);

    private Modules() {
    }

    public static void load() {
        copyOldSettings();
        STORE.load();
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
        STORE.save();
    }
}
