package dev.blizzardmod.core;

import com.google.gson.JsonObject;
import dev.blizzardmod.BlizzardMod;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * One utility in the hub. A module with id "foo" uses the lang keys blizzardmod.module.foo and
 * blizzardmod.module.foo.description, and the icon textures/gui/sprites/module/foo.png.
 * Subclasses override read, write and the settings methods when they have options of their own.
 */
public class Module {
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

    public final Component description() {
        return Component.translatable("blizzardmod.module." + id + ".description");
    }

    public final Identifier icon() {
        return BlizzardMod.id("module/" + id);
    }

    public final boolean enabled() {
        return enabled;
    }

    final void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** Registers keys, events and HUD elements. Called once at startup, whether or not the module is enabled. */
    public void initialize() {
    }

    public boolean hasSettings() {
        return false;
    }

    public Screen createSettingsScreen(Screen parent) {
        return parent;
    }

    protected void read(JsonObject saved) {
    }

    protected void write(JsonObject saved) {
    }
}
