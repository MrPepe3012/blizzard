package dev.blizzard.hub;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The worlds that several instances share. Each one is in a folder of its own, with room for those that the game
 * makes next to a world when it converts it, and with a record that can be lost.
 */
public final class Worlds {
    /** Saved as JSON, field by field. */
    private static final class Saved {
        String folder;
        Set<String> hidden = new TreeSet<>();
        World.Opened last;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String RECORD = ".blizzard.json";

    private final HubFolder hub;

    public Worlds(HubFolder hub) {
        this.hub = hub;
    }

    /** Every world, the last played one first. */
    public List<World> list() throws IOException {
        List<World> worlds = new ArrayList<>();
        if (!Files.isDirectory(hub.worlds())) {
            return worlds;
        }
        try (DirectoryStream<Path> places = Files.newDirectoryStream(hub.worlds())) {
            for (Path place : places) {
                find(place.getFileName().toString()).ifPresent(worlds::add);
            }
        }
        worlds.sort(Comparator.comparingLong((World world) -> world.info() == null ? -1 : world.info().lastPlayed())
                .reversed().thenComparing(World::name).thenComparing(World::id));
        return worlds;
    }

    public Optional<World> find(String id) throws IOException {
        if (!isId(id) || !Files.isDirectory(hub.worlds().resolve(id))) {
            return Optional.empty();
        }
        Path place = hub.worlds().resolve(id);
        Saved saved = read(place);
        Path folder = folder(place, saved.folder);
        if (folder == null) {
            return Optional.empty();
        }
        WorldInfo info;
        try {
            info = WorldInfo.read(folder);
        } catch (IOException e) {
            info = null;
        }
        return Optional.of(new World(id, folder, info, Set.copyOf(saved.hidden), saved.last));
    }

    private static boolean isId(String name) {
        try {
            return UUID.fromString(name).toString().equals(name);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Null if there is none. There are several while the game converts a world, or if that was interrupted. */
    private static Path folder(Path place, String recorded) throws IOException {
        List<Path> folders = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(place, file ->
                Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS))) {
            for (Path file : files) {
                if (file.getFileName().toString().equals(recorded)) {
                    return file;
                }
                folders.add(file);
            }
        }
        return folders.stream().max(Comparator.comparingLong(Worlds::changed)).orElse(null);
    }

    /** One without a level.dat goes before any other. */
    private static long changed(Path folder) {
        try {
            return Files.getLastModifiedTime(folder.resolve("level.dat")).toMillis();
        } catch (IOException e) {
            return Long.MIN_VALUE;
        }
    }

    /** The worlds that an instance sees. Its game needs the mod. */
    public List<World> visibleTo(InstanceRecord instance) throws IOException {
        if (!new SyncChoices(hub).shares(instance, Shared.WORLDS)) {
            return List.of();
        }
        return list().stream().filter(world -> !world.hiddenFrom().contains(instance.id)).toList();
    }

    public void setHidden(World world, String instance, boolean hidden) throws IOException {
        change(world, saved -> {
            if (hidden) {
                saved.hidden.add(instance);
            } else {
                saved.hidden.remove(instance);
            }
        });
    }

    /** Remembers how a world is being opened. */
    public void opened(World world, World.Opened how) throws IOException {
        change(world, saved -> saved.last = how);
    }

    private void change(World world, Consumer<Saved> change) throws IOException {
        hub.locked(() -> {
            World now = existing(world);
            Path place = hub.worlds().resolve(now.id());
            Saved saved = read(place);
            saved.folder = now.folder().getFileName().toString();
            change.accept(saved);
            HubFolder.write(place.resolve(RECORD), GSON.toJson(saved));
            return null;
        });
    }

    /** The world as it is now: another program may have changed or deleted it. */
    private World existing(World world) throws IOException {
        return find(world.id()).orElseThrow(() -> new NoSuchFileException(world.folder().toString()));
    }

    /** The record is only a help: without it, the world is still there. */
    private static Saved read(Path place) {
        Saved saved = null;
        try {
            saved = GSON.fromJson(Files.readString(place.resolve(RECORD)), Saved.class);
        } catch (IOException | JsonParseException e) {
            // As if it was not there.
        }
        if (saved == null) {
            saved = new Saved();
        }
        saved.hidden = saved.hidden == null ? new TreeSet<>() : new TreeSet<>(saved.hidden);
        if (saved.last != null && (saved.last.instance() == null || saved.last.name() == null
                || saved.last.version() == null || saved.last.content() == null)) {
            saved.last = null;
        } else if (saved.last != null) {
            saved.last = new World.Opened(saved.last.instance(), saved.last.name(), saved.last.dataVersion(),
                    saved.last.version(), Map.copyOf(saved.last.content()));
        }
        return saved;
    }

    /**
     * Begins to use a world, and fails with {@link InUse} if someone is using it.
     *
     * @param owner the name that the others will see
     */
    public WorldUse use(World world, String owner) throws IOException {
        if (!Files.isDirectory(hub.worlds())) {
            throw new NoSuchFileException(world.folder().toString());
        }
        WorldUse use = WorldUse.take(world, lock(world), owner);
        boolean there = false;
        try {
            // It may have been deleted while this program was waiting.
            use.update(existing(world));
            there = true;
            return use;
        } finally {
            if (!there) {
                use.close();
            }
        }
    }

    /** The name of the instance that is using a world. */
    public Optional<String> usedBy(World world) throws IOException {
        return WorldUse.owner(lock(world));
    }

    /** Next to the folder of the world, and not in it, so that it can be moved while it is locked. */
    private Path lock(World world) {
        return hub.worlds().resolve("." + world.id() + ".in-use");
    }
}
