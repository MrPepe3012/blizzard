package dev.blizzardmod;

import com.mojang.blaze3d.platform.InputConstants;
import dev.blizzardmod.core.Module;
import dev.blizzardmod.core.Modules;
import dev.blizzardmod.gui.HubScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BlizzardMod implements ClientModInitializer {
    public static final String ID = "blizzardmod";
    public static final Logger LOGGER = LoggerFactory.getLogger("BlizzardMod");

    public static final KeyMapping.Category KEY_CATEGORY = KeyMapping.Category.register(id("main"));

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(ID, path);
    }

    @Override
    public void onInitializeClient() {
        Modules.load();
        Modules.ALL.forEach(Module::initialize);

        KeyMapping openHub = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.blizzardmod.open", InputConstants.KEY_RSHIFT, KEY_CATEGORY));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openHub.consumeClick()) {
                client.gui.setScreen(new HubScreen(null));
            }
        });
    }
}
