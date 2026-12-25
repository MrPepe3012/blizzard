package dev.blizzardmod.core;

import com.google.gson.JsonObject;
import dev.blizzardmod.BlizzardMod;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * One utility in the hub. A module with id "foo" uses the lang key blizzardmod.module.foo and the
 * 15x15 icon textures/gui/sprites/module/foo.png. Subclasses read and write their own options.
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
        return Component.translatable("blizzardmod.module." + id);
    }

    public final Identifier icon() {
        return BlizzardMod.id("module/" + id);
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

    /** The controls shown in the menu when this module is selected. */
    public abstract Layout createOptions(Font font, int width);

    protected void read(JsonObject saved) {
    }

    protected void write(JsonObject saved) {
    }
}
