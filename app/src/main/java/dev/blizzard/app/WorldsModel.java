package dev.blizzard.app;

import dev.blizzard.app.FoldersModel.Folder;
import dev.blizzard.app.FoldersModel.ModState;
import dev.blizzard.app.FoldersModel.Row;
import dev.blizzard.app.FoldersModel.Status;
import dev.blizzard.hub.Backup;
import dev.blizzard.hub.HasLinks;
import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.Progress;
import dev.blizzard.hub.Shared;
import dev.blizzard.hub.SyncChoices;
import dev.blizzard.hub.World;
import dev.blizzard.hub.WorldInfo;
import dev.blizzard.hub.Worlds;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** What the worlds section shows and does. */
public class WorldsModel {
    private static final Duration IN_THE_TRASH = Duration.ofDays(30);

    /** The size of a world that has been in use since the program began. */
    public static final long UNKNOWN = -1;

    /** Why a folder does not see the shared worlds, or why one of its worlds cannot be shared. */
    public enum Reason {
        NO_MOD,
        /** The user has turned them off for this folder, or the folder itself. */
        OFF,
        /** Its game is open. */
        OPEN,
        /** Some of the files of the world are elsewhere. */
        LINKS
    }

    /** A picture, which is another one if it changes. */
    public record Icon(Path file, long changed) {
    }

    /**
     * A shared world.
     *
     * @param size   or {@link #UNKNOWN}
     * @param user   the name of the folder that is using it, or null
     * @param seenBy the names of the folders whose game shows it
     * @param icon   null if it has none
     */
    public record Item(World world, long size, String user, List<String> seenBy, Icon icon) {
    }

    /** A folder of the list. {@code reason} is null if it sees the shared worlds. */
    public record Place(Folder folder, Reason reason) {
    }

    /** A world of a folder. {@code reason} is null if it can be shared. */
    public record Candidate(Folder folder, Path world, String name, long lastPlayed, long size, Reason reason) {
    }

    /** A world cannot be shared now, although it could when it was chosen. */
    public static final class Refused extends IOException {
        private static final long serialVersionUID = 1;

        private final Reason reason;

        Refused(Reason reason) {
            super(reason.name());
            this.reason = reason;
        }

        public Reason reason() {
            return reason;
        }
    }

    /** What a world was when it was measured, which takes time. */
    private record Measured(WorldInfo info, Path folder, long size) {
    }

    private final Worlds worlds;
    private final FoldersModel folders;
    private final Predicate<Path> isOpen;
    private final ScreenshotsModel.Explorer explorer;
    private Map<String, Measured> sizes = new HashMap<>();

    /** {@code isOpen} tells whether the game of a folder is open. */
    public WorldsModel(HubFolder hub, FoldersModel folders, Predicate<Path> isOpen) {
        this(hub, folders, isOpen, FileExplorer::show);
    }

    public WorldsModel(HubFolder hub, FoldersModel folders, Predicate<Path> isOpen,
            ScreenshotsModel.Explorer explorer) {
        this.worlds = new Worlds(hub);
        this.folders = folders;
        this.isOpen = isOpen;
        this.explorer = explorer;
    }

    public final List<Item> read() throws IOException {
        List<World> found = worlds.list();
        List<Place> places = found.isEmpty() ? List.of() : places();
        Map<String, Measured> known = new HashMap<>();
        List<Item> items = new ArrayList<>();
        for (World world : found) {
            try {
                String user = worlds.usedBy(world).orElse(null);
                Measured measured = sizes.get(world.id());
                if (user != null) {
                    // Files that are open here could not be moved by the one that uses them.
                    if (measured == null) {
                        measured = new Measured(null, world.folder(), UNKNOWN);
                    }
                } else if (measured == null || !measured.folder().equals(world.folder())
                        || measured.info() == null || !measured.info().equals(world.info())) {
                    measured = new Measured(world.info(), world.folder(), worlds.size(world));
                }
                known.put(world.id(), measured);
                List<String> seenBy = places.stream().filter(place -> place.reason() == null
                        && !world.hiddenFrom().contains(place.folder().id())).map(place -> place.folder().name())
                        .toList();
                items.add(new Item(world, measured.size(), user, seenBy,
                        icon(world.folder().resolve("icon.png"))));
            } catch (NoSuchFileException e) {
                // It has just been deleted, or given back.
            }
        }
        sizes = known;
        return items;
    }

    private static Icon icon(Path file) {
        try {
            return new Icon(file, Files.getLastModifiedTime(file).toMillis());
        } catch (IOException e) {
            return null;
        }
    }

    /** Every folder that is where it was. */
    public final List<Place> places() throws IOException {
        boolean damaged = false;
        try {
            folders.choices().off();
        } catch (SyncChoices.Damaged e) {
            // Nothing is shared until the user chooses again.
            damaged = true;
        }
        List<Place> places = new ArrayList<>();
        for (Row row : folders.read()) {
            if (row.status() != Status.MISSING) {
                places.add(new Place(row.folder(), row.mod() != ModState.INSTALLED ? Reason.NO_MOD
                        : damaged || !row.isSynchronized() || row.unshared().contains(Shared.WORLDS) ? Reason.OFF
                        : null));
            }
        }
        return places;
    }

    /** The worlds of every folder, with the last played ones of each folder first. */
    public final List<Candidate> candidates() throws IOException {
        // Several folders can have the same saves, with a link.
        Map<Path, Candidate> found = new LinkedHashMap<>();
        for (Place place : places()) {
            Path saves = place.folder().gameDir().resolve("saves");
            if (!Files.isDirectory(saves)) {
                continue;
            }
            Reason reason = place.reason() == null && isOpen.test(place.folder().gameDir()) ? Reason.OPEN
                    : place.reason();
            List<Candidate> here = new ArrayList<>();
            try (DirectoryStream<Path> each = Files.newDirectoryStream(saves, Worlds::isWorld)) {
                for (Path world : each) {
                    here.add(candidate(place.folder(), world, reason));
                }
            }
            here.sort(Comparator.comparingLong(Candidate::lastPlayed).reversed().thenComparing(Candidate::name));
            for (Candidate candidate : here) {
                Path real = candidate.world().toRealPath();
                Candidate other = found.get(real);
                if (other == null || other.reason() == null && candidate.reason() != null) {
                    found.put(real, candidate);
                }
            }
        }
        return List.copyOf(found.values());
    }

    private Candidate candidate(Folder folder, Path world, Reason reason) throws IOException {
        String name = world.getFileName().toString();
        long lastPlayed = 0;
        try {
            WorldInfo info = WorldInfo.read(world);
            name = info.name();
            lastPlayed = info.lastPlayed();
        } catch (IOException e) {
            // It is damaged, but it can still be moved.
        }
        try {
            return new Candidate(folder, world, name, lastPlayed, worlds.size(world), reason);
        } catch (HasLinks e) {
            return new Candidate(folder, world, name, lastPlayed, 0, reason == null ? Reason.LINKS : reason);
        } catch (IOException e) {
            // Sharing it will say why.
            return new Candidate(folder, world, name, lastPlayed, 0, reason);
        }
    }

    /** Copies may take long, so this, {@link #giveBack} and the restoring of copies can run together with the rest. */
    public World share(Candidate candidate, Progress progress) throws IOException {
        if (isOpen.test(candidate.folder().gameDir())) {
            throw new Refused(Reason.OPEN);
        }
        return worlds.share(candidate.world(), progress);
    }

    /** Stops sharing a world, which goes to a folder. */
    public Path giveBack(World world, Folder folder, Progress progress) throws IOException {
        return worlds.giveBack(world, folder.gameDir(), progress);
    }

    /** Hides a world from some folders, and shows it in others. */
    public final void hide(World world, Set<String> hidden, Set<String> visible) throws IOException {
        for (String id : hidden) {
            worlds.setHidden(world, id, true);
        }
        for (String id : visible) {
            worlds.setHidden(world, id, false);
        }
    }

    public final List<Backup> backups(World world) throws IOException {
        return worlds.backups(world);
    }

    public World restore(World world, Backup backup, Progress progress) throws IOException {
        return worlds.restore(world, backup, progress);
    }

    public final Worlds.Deleted delete(World world) throws IOException {
        return worlds.delete(world);
    }

    public final List<Worlds.Deleted> deleted() throws IOException {
        return worlds.deleted();
    }

    public final void restore(Worlds.Deleted deleted) throws IOException {
        worlds.restore(deleted);
    }

    /** Opens the folder of a world. */
    public final void showInFolder(World world) throws IOException {
        if (!Files.exists(world.folder())) {
            throw new NoSuchFileException(world.folder().toString());
        }
        Path level = world.folder().resolve("level.dat");
        explorer.show(Files.exists(level) ? level : world.folder());
    }

    /** Deletes for good those that were deleted a month ago, and what was left if the program was stopped. */
    public final void emptyTrash() throws IOException {
        worlds.cleanUp();
        worlds.emptyTrash(Instant.now().minus(IN_THE_TRASH));
    }
}
