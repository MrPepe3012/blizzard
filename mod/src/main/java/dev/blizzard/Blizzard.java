package dev.blizzard;

import com.mojang.blaze3d.platform.InputConstants;
import dev.blizzard.core.Module;
import dev.blizzard.core.Modules;
import dev.blizzard.gui.HubScreen;
import dev.blizzard.options.FileWatch;
import dev.blizzard.options.OptionsButtons;
import dev.blizzard.options.PendingLoads;
import dev.blizzard.worlds.WorldListWatch;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Blizzard implements ClientModInitializer {
    public static final String ID = "blizzard";
    public static final Logger LOGGER = LoggerFactory.getLogger("Blizzard");

    /** The mod's only key: everything else is an option in the menu it opens. */
    public static final KeyMapping OPEN_KEY = new KeyMapping("key.blizzard.menu", InputConstants.KEY_HOME,
            KeyMapping.Category.register(id("main")));

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(ID, path);
    }

    @Override
    public void onInitializeClient() {
        Modules.load();
        Modules.ALL.forEach(Module::initialize);
        OptionsButtons.register();
        PendingLoads.register();
        FileWatch.register();
        WorldListWatch.register();

        KeyMappingHelper.registerKeyMapping(OPEN_KEY);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (OPEN_KEY.consumeClick()) {
                client.gui.setScreen(new HubScreen(null));
            }
        });
    }
}
