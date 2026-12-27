package dev.blizzard.core;

import com.google.gson.JsonObject;
import dev.blizzard.gui.OptionList;
import net.minecraft.network.chat.Component;

/**
 * One utility in the hub. A module with id "foo" uses the lang keys blizzard.module.foo and
 * blizzard.module.foo.description. Subclasses read and write their own options.
 */
public abstract class Module {
    private final String id;
    private boolean enabled;

    public Module(String id, boolean enabledByDefault) {
        this.id = id;
        this.enabled = enabledByDefault;
    }

    public final String id() {
        return id;
    }

    public final Component name() {
        return Component.translatable("blizzard.module." + id);
    }

    public final Component description() {
        return Component.translatable("blizzard.module." + id + ".description");
    }

    public final boolean enabled() {
        return enabled;
    }

    public final void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** Registers keys, events and HUD elements. Called once at startup, whether or not the module is enabled. */
    public void initialize() {
    }

    /** Adds the module's own options to the menu, below its on/off switch. */
    public void addOptions(OptionList options) {
    }

    protected void read(JsonObject saved) {
    }

    protected void write(JsonObject saved) {
    }
}
