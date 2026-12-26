package dev.blizzardmod.core;

import dev.blizzardmod.crosshair.CrosshairModule;
import dev.blizzardmod.momentum.MomentumModule;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Every module in the hub, and their settings, saved in config/blizzardmod.json. */
public final class Modules {
    public static final CrosshairModule CROSSHAIR = new CrosshairModule();
    public static final MomentumModule MOMENTUM = new MomentumModule();

    /** Order shown in the hub. Add new modules here. */
    public static final List<Module> ALL = List.of(CROSSHAIR, MOMENTUM);

    private static final ModuleStore STORE =
            new ModuleStore(FabricLoader.getInstance().getConfigDir().resolve("blizzardmod.json"), ALL);

    private Modules() {
    }

    public static void load() {
        STORE.load();
    }

    public static void setEnabled(Module module, boolean enabled) {
        module.setEnabled(enabled);
        save();
    }

    public static void save() {
        STORE.save();
    }
}
