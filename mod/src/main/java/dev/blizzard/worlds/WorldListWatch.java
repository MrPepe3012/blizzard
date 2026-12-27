package dev.blizzard.worlds;

import dev.blizzard.Blizzard;
import dev.blizzard.hub.World;
import dev.blizzard.mixin.SelectWorldScreenAccessor;
import dev.blizzard.mixin.WorldSelectionListAccessor;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.world.level.storage.LevelSummary;

/** Keeps the open list of worlds up to date with what the other instances do. */
public final class WorldListWatch {
    private static final long INTERVAL_SECONDS = 2;

    private static volatile boolean open;
    /** Those of the last time that they were read, to know when one is saved. */
    private static List<World> last;

    private WorldListWatch() {
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(SharedWorlds::opened);
        ClientTickEvents.END_CLIENT_TICK.register(client ->
                open = client.gui.screen() instanceof SelectWorldScreen);
        Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("Blizzard worlds").factory())
                .scheduleWithFixedDelay(WorldListWatch::check, INTERVAL_SECONDS, INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    private static void check() {
        if (!open) {
            last = null;
            return;
        }
        try {
            List<World> worlds = SharedWorlds.visible();
            Map<String, String> users = new HashMap<>();
            for (World world : worlds) {
                users.put(SharedWorlds.levelId(world), SharedWorlds.user(world.folder()).orElse(null));
            }
            boolean changed = last != null && !worlds.equals(last);
            last = worlds;
            Minecraft client = Minecraft.getInstance();
            client.execute(() -> update(client, users, changed));
        } catch (RuntimeException e) {
            Blizzard.LOGGER.warn("Could not update the list of worlds", e);
        }
    }

    private static void update(Minecraft client, Map<String, String> users, boolean changed) {
        if (!(client.gui.screen() instanceof SelectWorldScreen screen)) {
            return;
        }
        WorldSelectionList list = ((SelectWorldScreenAccessor) screen).blizzard$list();
        List<LevelSummary> levels = list == null ? null : ((WorldSelectionListAccessor) list).blizzard$levels();
        // If it is still loading, it is about to be up to date.
        if (levels != null && (changed || !users.equals(shown(levels)))) {
            list.reloadWorldList();
        }
    }

    private static Map<String, String> shown(List<LevelSummary> levels) {
        Map<String, String> users = new HashMap<>();
        for (LevelSummary level : levels) {
            if (SharedWorlds.isShared(level.getIcon().getParent())) {
                users.put(level.getLevelId(), ((SummaryUser) level).blizzard$user());
            }
        }
        return users;
    }
}
