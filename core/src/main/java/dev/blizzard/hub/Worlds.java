package dev.blizzard.hub;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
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
        /** When it was moved to the trash. */
        Long deleted;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String RECORD = ".blizzard.json";

    private static final String LOCK = ".in-use";
    private static final String TEMP = ".tmp";
    private static final int SHORT_ID = 8;
    /** Who is using a world while it is moved or copied outside the game. */
    public static final String PROGRAM = "Blizzard";

    private final HubFolder hub;
    private final WorldFiles files;
    private final WorldBackups backups;

    public Worlds(HubFolder hub) {
        this(hub, new WorldFiles());
    }

    Worlds(HubFolder hub, WorldFiles files) {
        this.hub = hub;
        this.files = files;
        this.backups = new WorldBackups(hub, files);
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
        return find(hub.worlds(), id);
    }

    private static Optional<World> find(Path places, String id) throws IOException {
        if (!isId(id) || !Files.isDirectory(places.resolve(id))) {
            return Optional.empty();
        }
        Path place = places.resolve(id);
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

    /** Whether the game would list a folder as a world. */
    public static boolean isWorld(Path folder) {
        return WorldFiles.LEVEL.stream().anyMatch(level -> Files.isRegularFile(folder.resolve(level)));
    }

    /** The size of a world of an instance. Fails with {@link HasLinks} if it cannot be shared because of them. */
    public long size(Path world) throws IOException {
        return files.size(world);
    }

    /** The space that a shared world takes. */
    public long size(World world) throws IOException {
        return files.measure(world.folder());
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
        WorldUse use = WorldUse.take(world.name(), lock(world.id()), owner);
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
        return WorldUse.owner(lock(world.id()));
    }

    /** Next to the folder of the world, and not in it, so that it can be moved while it is locked. */
    private Path lock(String id) {
        return hub.worlds().resolve("." + id + LOCK);
    }

    // Sharing.

    /**
     * Shares a world of an instance, which must be closed, after making a copy of it. At any moment, the whole world is in one of the two
     * places, or in both.
     */
    public World share(Path world, Progress progress) throws IOException {
        long size = files.size(world);
        if (!isWorld(world)) {
            throw new IOException("Not a world: " + world);
        }
        Files.createDirectories(hub.worlds());
        String id = newId();
        try (WorldUse use = WorldUse.take(world.getFileName().toString(), lock(id), PROGRAM)) {
            boolean sameDisk = Files.getFileStore(world).equals(Files.getFileStore(hub.worlds()));
            if (!sameDisk) {
                files.needSpace(hub.worlds(), 2 * size);
            }
            try {
                try (WorldFiles.AutoLock session = files.lockSession(world)) {
                    backups.make(world, id, (done, total) -> progress.at(done, sameDisk ? total : 2 * total));
                }
                if (!hub.locked(() -> moveIn(world, id))) {
                    files.needSpace(hub.worlds(), size);
                    copyIn(world, id, sameDisk ? progress : (done, total) -> progress.at(total + done, 2 * total));
                }
            } catch (IOException e) {
                if (!Files.exists(hub.worlds().resolve(id))) {
                    try {
                        backups.forget(id);
                    } catch (IOException other) {
                        e.addSuppressed(other);
                    }
                }
                throw e;
            }
        }
        return find(id).orElseThrow(() -> new NoSuchFileException(hub.worlds().resolve(id).toString()));
    }

    /** False if it is in another disk. */
    private boolean moveIn(Path world, String id) throws IOException {
        clean();
        Path place = hub.worlds().resolve(id);
        try {
            files.createDirectory(place);
            files.write(place.resolve(RECORD), record(world));
            files.move(world, place.resolve(world.getFileName().toString()));
            return true;
        } catch (AtomicMoveNotSupportedException e) {
            files.delete(place);
            return false;
        } catch (IOException e) {
            tidy(place, e);
            throw e;
        }
    }

    private void copyIn(Path world, String id, Progress progress) throws IOException {
        Path temp = temp(id);
        try (WorldFiles.AutoLock session = files.lockSession(world)) {
            try {
                files.copy(world, temp.resolve(world.getFileName().toString()), progress);
                files.write(temp.resolve(RECORD), record(world));
                files.move(temp, hub.worlds().resolve(id));
            } catch (IOException e) {
                tidy(temp, e);
                throw e;
            }
            try {
                // First, so that the game never shows what is left of it.
                for (String level : WorldFiles.LEVEL) {
                    files.deleteFile(world.resolve(level));
                }
            } catch (IOException e) {
                if (Files.exists(world.resolve(WorldFiles.LEVEL.get(0)))) {
                    // Otherwise it would be in both places.
                    files.move(hub.worlds().resolve(id), temp);
                    tidy(temp, e);
                    throw e;
                }
            }
        }
        try {
            files.delete(world);
        } catch (IOException e) {
            // Another program has one of its files open. The game does not list what is left.
        }
    }

    private static String record(Path world) {
        Saved saved = new Saved();
        saved.folder = world.getFileName().toString();
        return GSON.toJson(saved);
    }

    /** Deletes what is not going to be used, without hiding why. */
    private void tidy(Path folder, IOException why) {
        try {
            files.delete(folder);
        } catch (IOException e) {
            why.addSuppressed(e);
        }
    }

    /** The first characters, which players may see, are not those of another one. */
    private String newId() throws IOException {
        Set<String> used = new HashSet<>();
        for (World world : list()) {
            used.add(world.id().substring(0, SHORT_ID));
        }
        String id;
        do {
            id = UUID.randomUUID().toString();
        } while (used.contains(id.substring(0, SHORT_ID)));
        return id;
    }

    /** Where a world is while it arrives or leaves. */
    private Path temp(String id) {
        return hub.worlds().resolve("." + id + TEMP);
    }

    /** Deletes what other times left because the program was stopped. The shared folder must be locked. */
    private void clean() throws IOException {
        List<Path> found = new ArrayList<>();
        try (DirectoryStream<Path> places = Files.newDirectoryStream(hub.worlds())) {
            places.forEach(found::add);
        }
        for (Path file : found) {
            String name = file.getFileName().toString();
            if (isId(name) && Files.isDirectory(file) && folder(file, null) == null) {
                files.delete(file);
            } else if (name.startsWith(".") && name.endsWith(TEMP)) {
                String id = name.substring(1, name.length() - TEMP.length());
                if (isId(id) && WorldUse.owner(lock(id)).isEmpty()) {
                    files.delete(file);
                }
            }
        }
        for (Path file : found) {
            String name = file.getFileName().toString();
            if (name.startsWith(".") && name.endsWith(LOCK)) {
                String id = name.substring(1, name.length() - LOCK.length());
                if (isId(id) && !Files.exists(hub.worlds().resolve(id)) && WorldUse.owner(file).isEmpty()) {
                    files.deleteFile(file);
                }
            }
        }
    }

    /** Stops sharing a world, which becomes one of an instance, like its copies. Returns where it is. */
    public Path giveBack(World world, Path gameDir, Progress progress) throws IOException {
        Path saves = gameDir.resolve("saves");
        try (WorldUse use = use(world, PROGRAM)) {
            Path folder = use.world().folder();
            long size = files.size(folder);
            // One level deeper than worlds are, so that the game does not show it.
            Path temp = saves.resolve(".blizzard-" + world.id() + TEMP);
            if (Files.isDirectory(saves)) {
                cleanSaves(saves, world.id());
            }
            Path target = free(saves, folder.getFileName().toString());
            try {
                files.move(folder, target);
            } catch (AtomicMoveNotSupportedException e) {
                files.needSpace(saves, size);
                Path copy = temp.resolve(folder.getFileName().toString());
                try {
                    files.copy(folder, copy, progress);
                    files.move(copy, target);
                } catch (IOException other) {
                    tidy(temp, other);
                    throw other;
                }
                try {
                    // In one step, so that there is never half a world in the list.
                    files.move(folder, temp(world.id()));
                } catch (IOException other) {
                    // Otherwise it would be in both places.
                    files.move(target, copy);
                    tidy(temp, other);
                    throw other;
                }
                files.delete(temp);
                files.delete(temp(world.id()));
            }
            hub.locked(() -> {
                leave(world.id());
                return null;
            });
            backups.giveBack(world.id(), folder.getFileName().toString(), gameDir);
            return target;
        }
    }

    private void cleanSaves(Path saves, String own) throws IOException {
        try (DirectoryStream<Path> left = Files.newDirectoryStream(saves, ".blizzard-*" + TEMP)) {
            for (Path file : left) {
                String name = file.getFileName().toString();
                String id = name.substring(".blizzard-".length(), name.length() - TEMP.length());
                if (id.equals(own) || isId(id) && WorldUse.owner(lock(id)).isEmpty()) {
                    files.delete(file);
                }
            }
        }
    }

    private static Path free(Path saves, String name) {
        Path free = saves.resolve(name);
        for (int i = 2; Files.exists(free, LinkOption.NOFOLLOW_LINKS); i++) {
            free = saves.resolve(name + " (" + i + ")");
        }
        return free;
    }

    /** Forgets a world that is no longer here, except what the game had left next to it. */
    private void leave(String id) throws IOException {
        Path place = hub.worlds().resolve(id);
        if (folder(place, null) == null) {
            files.delete(place);
        } else {
            moveToTrash(id, place);
        }
    }

    private void moveToTrash(String id, Path place) throws IOException {
        Saved saved = read(place);
        saved.deleted = System.currentTimeMillis();
        files.write(place.resolve(RECORD), GSON.toJson(saved));
        files.move(place, hub.deletedWorlds().resolve(id));
    }

    // The trash.

    /** A deleted world, which can still be restored. */
    public record Deleted(String id, String name, long size, Instant time) {
    }

    /** Moves a world to the trash. */
    public Deleted delete(World world) throws IOException {
        try (WorldUse use = use(world, PROGRAM)) {
            hub.locked(() -> {
                moveToTrash(world.id(), hub.worlds().resolve(world.id()));
                return null;
            });
        }
        return deleted(world.id()).orElseThrow(() -> new NoSuchFileException(world.name()));
    }

    /** Every deleted world, the last one first. */
    public List<Deleted> deleted() throws IOException {
        List<Deleted> deleted = new ArrayList<>();
        if (!Files.isDirectory(hub.deletedWorlds())) {
            return deleted;
        }
        try (DirectoryStream<Path> places = Files.newDirectoryStream(hub.deletedWorlds())) {
            for (Path place : places) {
                deleted(place.getFileName().toString()).ifPresent(deleted::add);
            }
        }
        deleted.sort(Comparator.comparing(Deleted::time).reversed().thenComparing(Deleted::id));
        return deleted;
    }

    private Optional<Deleted> deleted(String id) throws IOException {
        Optional<World> found = find(hub.deletedWorlds(), id);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Path place = hub.deletedWorlds().resolve(id);
        Long time = read(place).deleted;
        return Optional.of(new Deleted(id, found.get().name(), files.measure(place),
                time == null ? Files.getLastModifiedTime(place).toInstant() : Instant.ofEpochMilli(time)));
    }

    public World restore(Deleted world) throws IOException {
        return hub.locked(() -> {
            Path place = hub.deletedWorlds().resolve(world.id());
            if (find(hub.deletedWorlds(), world.id()).isEmpty()) {
                throw new NoSuchFileException(place.toString());
            }
            files.move(place, hub.worlds().resolve(world.id()));
            return find(world.id()).orElseThrow(() -> new NoSuchFileException(place.toString()));
        });
    }

    // Copies.

    /** Makes a copy of a world, which this program must be using. The last ones are kept. */
    public Path backUp(World world, Progress progress) throws IOException {
        return backups.make(world.folder(), world.id(), progress);
    }

    /** The copies of a world, the last one first. */
    public List<Backup> backups(World world) throws IOException {
        return backups.list(world.id());
    }

    /**
     * Replaces a world with one of its copies. The world goes to the trash, and the new one gets the rest of the
     * copies.
     */
    public World restore(World world, Backup backup, Progress progress) throws IOException {
        try (WorldUse use = use(world, PROGRAM)) {
            String id = newId();
            Path temp = temp(id);
            try (WorldUse next = WorldUse.take(world.name(), lock(id), PROGRAM)) {
                try {
                    Path folder = backups.extract(backup, temp, progress);
                    Saved saved = read(hub.worlds().resolve(world.id()));
                    saved.folder = folder.getFileName().toString();
                    files.write(temp.resolve(RECORD), GSON.toJson(saved));
                    // For a moment there may be two, but never none.
                    files.move(temp, hub.worlds().resolve(id));
                } catch (IOException e) {
                    tidy(temp, e);
                    throw e;
                }
                try {
                    hub.locked(() -> {
                        moveToTrash(world.id(), hub.worlds().resolve(world.id()));
                        return null;
                    });
                } catch (IOException e) {
                    // Another program has one of its files open.
                    files.move(hub.worlds().resolve(id), temp);
                    tidy(temp, e);
                    throw e;
                }
                backups.rename(world.id(), id);
            }
            return find(id).orElseThrow(() -> new NoSuchFileException(hub.worlds().resolve(id).toString()));
        }
    }

    /** Deletes forever what was deleted before a moment, with its copies. */
    public void emptyTrash(Instant before) throws IOException {
        if (!Files.isDirectory(hub.deletedWorlds())) {
            return;
        }
        for (Deleted world : deleted()) {
            if (world.time().isBefore(before)) {
                // In one step, so that half a world cannot be restored.
                files.move(hub.deletedWorlds().resolve(world.id()), hub.deletedWorlds().resolve("." + world.id()
                        + TEMP));
                backups.forget(world.id());
            }
        }
        List<Path> gone = new ArrayList<>();
        try (DirectoryStream<Path> places = Files.newDirectoryStream(hub.deletedWorlds(), ".*" + TEMP)) {
            places.forEach(gone::add);
        }
        for (Path place : gone) {
            files.delete(place);
        }
    }
}
