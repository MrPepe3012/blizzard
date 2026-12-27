package dev.blizzard.worlds;

import dev.blizzard.Blizzard;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.InstanceRecord;
import dev.blizzard.hub.Instances;
import dev.blizzard.hub.Progress;
import dev.blizzard.hub.World;
import dev.blizzard.hub.WorldUse;
import dev.blizzard.hub.Worlds;
import dev.blizzard.options.OptionsHub;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * The shared worlds, for the code of the game that lists, opens and deletes worlds. That code names each world after
 * its folder, so a shared one is named {@code <folder>.<the first characters of its id>}: the game never gives a name
 * with a dot to a new one.
 */
public final class SharedWorlds {
    private static final int SHORT_ID = 8;
    private static final Pattern LEVEL_ID = Pattern.compile(".+\\.[0-9a-f]{" + SHORT_ID + "}", Pattern.DOTALL);

    private SharedWorlds() {
    }

    /** Where the worlds that this instance sees are. Whatever goes wrong, the game goes on with its own ones. */
    public static List<Path> folders() {
        return visible().stream().map(World::folder).toList();
    }

    static List<World> visible() {
        Optional<HubFolder> hub = OptionsHub.folder();
        if (hub.isEmpty()) {
            return List.of();
        }
        try {
            Optional<InstanceRecord> instance = instance(hub.get());
            return instance.isEmpty() ? List.of() : new Worlds(hub.get()).visibleTo(instance.get());
        } catch (IOException | RuntimeException e) {
            Blizzard.LOGGER.warn("Could not read the shared worlds; only those of this instance are available", e);
            return List.of();
        }
    }

    private static Optional<InstanceRecord> instance(HubFolder hub) throws IOException {
        return new Instances(hub).find(FabricLoader.getInstance().getGameDir());
    }

    static String levelId(World world) {
        return levelId(world.folder(), world.id());
    }

    private static String levelId(Path folder, String id) {
        return folder.getFileName() + "." + id.substring(0, SHORT_ID);
    }

    /** The name that the game gives to a world, or empty if it is not a shared one. It does not read any file. */
    public static Optional<String> levelId(Path folder) {
        return id(folder).map(id -> levelId(folder, id));
    }

    public static boolean isShared(Path folder) {
        return id(folder).isPresent();
    }

    private static Optional<String> id(Path folder) {
        Path place = folder.toAbsolutePath().normalize().getParent();
        if (OptionsHub.folder().isEmpty() || place == null || !OptionsHub.folder().get().worlds().toAbsolutePath()
                .normalize().equals(place.getParent())) {
            return Optional.empty();
        }
        String id = place.getFileName().toString();
        try {
            return UUID.fromString(id).toString().equals(id) ? Optional.of(id) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Whether a shared world could have this name. */
    public static boolean isLevelId(String levelId) {
        return LEVEL_ID.matcher(levelId).matches();
    }

    /** Where a shared world is, if this instance sees it. */
    public static Optional<Path> folder(String levelId) {
        return visible().stream().filter(world -> levelId(world).equals(levelId)).map(World::folder).findFirst();
    }

    /** Who is using a shared world, which may be this instance. The name may be empty. */
    public static Optional<String> user(Path folder) {
        try {
            return worlds().usedBy(world(folder));
        } catch (IOException | RuntimeException e) {
            Blizzard.LOGGER.warn("Could not see who is using {}", folder, e);
            return Optional.empty();
        }
    }

    /** Takes a shared world for this instance. */
    public static WorldUse use(Path folder) throws IOException {
        return worlds().use(world(folder), instance(hub()).map(instance -> instance.name).orElse("Minecraft"));
    }

    /** Stops showing a shared world in this instance. */
    public static void hide(Path folder) throws IOException {
        InstanceRecord instance = instance(hub()).orElseThrow(() -> new NoSuchFileException("This instance"));
        worlds().setHidden(world(folder), instance.id, true);
    }

    /** The caller must be using it. */
    static void backUp(World world, Progress progress) throws IOException {
        worlds().backUp(world, progress);
    }

    /**
     * Asks before a shared world changes because it is opened here.
     *
     * @param play   continues, with a copy made
     * @param cancel must release the world
     * @return whether there is something to ask
     */
    public static boolean warn(Path folder, Runnable play, Runnable cancel) {
        if (!isShared(folder)) {
            return false;
        }
        try {
            World world = world(folder);
            WorldChanges changes = WorldChanges.between(world,
                    SharedConstants.getCurrentVersion().dataVersion().version(),
                    instance(hub()).map(instance -> instance.id).orElse(""),
                    ModContent::isHere);
            if (changes.isEmpty()) {
                return false;
            }
            Minecraft.getInstance().gui.setScreen(new WorldWarningScreen(world, changes, play, cancel));
            return true;
        } catch (IOException | RuntimeException e) {
            Blizzard.LOGGER.warn("Could not see what will change in {}", folder, e);
            return false;
        }
    }

    /** Moves a shared world to the trash of Blizzard. Nobody may be using it, not even this instance. */
    public static void delete(Path folder) throws IOException {
        worlds().delete(world(folder));
    }

    /** Remembers with what the world of a server is being played. */
    static void opened(MinecraftServer server) {
        Path folder = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        if (!isShared(folder)) {
            return;
        }
        try {
            InstanceRecord instance = instance(hub()).orElseThrow(() -> new NoSuchFileException("This instance"));
            worlds().opened(world(folder), new World.Opened(instance.id, instance.name,
                    SharedConstants.getCurrentVersion().dataVersion().version(),
                    SharedConstants.getCurrentVersion().name(), ModContent.of(server)));
        } catch (IOException | RuntimeException e) {
            Blizzard.LOGGER.warn("Could not remember how {} is being played", folder, e);
        }
    }

    private static World world(Path folder) throws IOException {
        Optional<String> id = id(folder);
        return (id.isEmpty() ? Optional.<World>empty() : worlds().find(id.get()))
                .orElseThrow(() -> new NoSuchFileException(folder.toString()));
    }

    private static Worlds worlds() throws IOException {
        return new Worlds(hub());
    }

    private static HubFolder hub() throws IOException {
        return OptionsHub.folder().orElseThrow(() -> new IOException("The Blizzard folder is not available"));
    }
}
