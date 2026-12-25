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

    /** The mod's only key: everything else is an option in the menu it opens. */
    public static final KeyMapping OPEN_KEY = new KeyMapping("key.blizzardmod.menu", InputConstants.KEY_HOME,
            KeyMapping.Category.register(id("main")));

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(ID, path);
    }

    @Override
    public void onInitializeClient() {
        Modules.load();
        Modules.ALL.forEach(Module::initialize);

        KeyMappingHelper.registerKeyMapping(OPEN_KEY);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (OPEN_KEY.consumeClick()) {
                client.gui.setScreen(new HubScreen(null));
            }
        });
    }
}
