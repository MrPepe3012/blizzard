package dev.blizzard.hub;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The screenshots of every instance, in a folder for each one. They stay in the instance too: deleting one does not
 * delete the other. Not for several threads.
 */
public final class Screenshots {
    /** Puts a file in another place. */
    interface Transfer {
        void run(Path source, Path target) throws IOException;
    }

    /** What is known about the folder of an instance. Saved as JSON, field by field. */
    private static final class Album {
        String id;
        String name;
        /** Where the instance is, in case it gets another ID. */
        String path;
        /** The screenshots that have already been collected, and may have been deleted since. */
        Set<String> seen = new LinkedHashSet<>();
    }

    private record AlbumFolder(Path path, Album album) {
    }

    private record Found(Path file, FileTime time, long size) {
        String key() {
            return file.getFileName() + "|" + size;
        }
    }

    private static final Gson GSON = new Gson();
    private static final String ALBUM = ".blizzard.json";
    private static final String PNG = ".png";
    private static final String TEMP = ".tmp";
    /** Its date says when the screenshot next to it was deleted. */
    private static final String DELETED = ".deleted";
    /** So that whoever asks for them can do something else in between. */
    private static final int AT_A_TIME = 50;
    private static final int FAILURES = 10;
    /** The length, name and checksum of the part that ends every PNG file. */
    private static final ByteBuffer END = ByteBuffer.wrap(
            new byte[] {0, 0, 0, 0, 'I', 'E', 'N', 'D', (byte) 0xAE, 0x42, 0x60, (byte) 0x82}).asReadOnlyBuffer();
    /** Some disks only remember even seconds. */
    private static final Duration RECENT = Duration.ofSeconds(5);
    private static final Duration UNFINISHED = Duration.ofMinutes(1);
    private static final int MAX_NAME = 80;

    private final HubFolder folder;
    private final Instances instances;
    private final Transfer link;
    private final Transfer copy;
    /** When the folders that have nothing new had changed for the last time. */
    private final Map<Path, FileTime> unchanged = new HashMap<>();

    public Screenshots(HubFolder folder) {
        this(folder, (source, target) -> Files.createLink(target, source), Screenshots::copy);
    }

    Screenshots(HubFolder folder, Transfer link, Transfer copy) {
        this.folder = folder;
        this.instances = new Instances(folder);
        this.link = link;
        this.copy = copy;
    }

    static void copy(Path source, Path target) throws IOException {
        Files.copy(source, target, StandardCopyOption.COPY_ATTRIBUTES);
    }

    /**
     * Brings the new screenshots of an instance, the latest ones first.
     *
     * @return whether there are more
     */
    public boolean collect(InstanceRecord instance) throws IOException {
        Path gameDir = Path.of(instance.path);
        Path source = gameDir.resolve("screenshots");
        if (!Files.isDirectory(source)) {
            return false;
        }
        Path real = source.toRealPath();
        FileTime changed = Files.getLastModifiedTime(real);
        if (changed.equals(unchanged.get(real)) || !real.equals(gameDir.toRealPath().resolve("screenshots"))
                && belongsToAnother(real, instance)) {
            return false;
        }
        // Files may still arrive within the same tick of the clock of the disk.
        boolean quiet = changed.toInstant().isBefore(Instant.now().minus(RECENT));

        AlbumFolder known = find(instance);
        Set<String> seen = known == null ? Set.of() : known.album().seen;
        List<Found> found = images(real);
        List<Found> ready = new ArrayList<>();
        boolean more = false;
        for (Found image : found) {
            if (seen.contains(image.key())) {
                continue;
            }
            if (ready.size() == AT_A_TIME) {
                more = true;
                break;
            }
            if (isComplete(image.file())) {
                ready.add(image);
            } else if (image.time().toInstant().isAfter(Instant.now().minus(UNFINISHED))) {
                quiet = false;
            }
        }
        if (!ready.isEmpty() || known != null && !known.album().name.equals(instance.name)) {
            bring(instance, ready, found);
        }
        if (quiet && !more) {
            unchanged.put(real, changed);
        }
        return more;
    }

    /**
     * Some people link the same folder from several instances. The one that really has it is the one that counts or,
     * if it is not synchronized, the first of the others.
     */
    private boolean belongsToAnother(Path real, InstanceRecord instance) throws IOException {
        boolean first = true;
        for (InstanceRecord other : instances.list()) {
            if (other.id.equals(instance.id)) {
                first = false;
                continue;
            }
            Path gameDir = Path.of(other.path);
            Path screenshots = gameDir.resolve("screenshots");
            if (other.loadOnStart && Files.isDirectory(screenshots) && screenshots.toRealPath().equals(real)
                    && (first || real.equals(gameDir.toRealPath().resolve("screenshots")))) {
                return true;
            }
        }
        return false;
    }

    /** The images in a folder, latest first. */
    private static List<Found> images(Path folder) throws IOException {
        List<Found> images = new ArrayList<>();
        // Unlike other ways, on Windows it does not ask for the size and date of each file.
        Files.walkFileTree(folder, Set.of(), 1, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                if (attributes.isRegularFile()
                        && file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(PNG)) {
                    images.add(new Found(file, attributes.lastModifiedTime(), attributes.size()));
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e) throws IOException {
                if (file.equals(folder)) {
                    throw e;
                }
                return FileVisitResult.CONTINUE;
            }
        });
        images.sort(Comparator.comparing(Found::time).reversed()
                .thenComparing(image -> image.file().getFileName().toString()));
        return images;
    }

    private static boolean isComplete(Path file) {
        try (SeekableByteChannel channel = Files.newByteChannel(file)) {
            if (channel.size() <= END.capacity()) {
                return false;
            }
            ByteBuffer end = ByteBuffer.allocate(END.capacity());
            channel.position(channel.size() - end.capacity());
            while (end.hasRemaining() && channel.read(end) >= 0) {
                // The rest comes in the next turn.
            }
            return end.flip().equals(END.duplicate());
        } catch (IOException e) {
            // Gone, or not readable yet.
            return false;
        }
    }

    /** Copies may take long, so the shared folder is only locked to give them their final names. */
    private void bring(InstanceRecord instance, List<Found> images, List<Found> all) throws IOException {
        Files.createDirectories(folder.screenshots());
        Map<Found, Path> brought = new HashMap<>();
        IOException failure = null;
        int failures = 0;
        try {
            for (Found image : images) {
                try {
                    brought.put(image, bring(image.file()));
                } catch (NoSuchFileException e) {
                    // Deleted in the meantime.
                } catch (IOException e) {
                    failure = failure == null ? e : failure;
                    if (++failures == FAILURES) {
                        break;
                    }
                }
            }
            folder.locked(() -> {
                add(instance, brought, all);
                return null;
            });
        } finally {
            for (Path temp : brought.values()) {
                Files.deleteIfExists(temp);
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    private Path bring(Path file) throws IOException {
        Path temp = folder.screenshots().resolve(System.currentTimeMillis() + "-" + UUID.randomUUID() + TEMP);
        try {
            link.run(file, temp);
            return temp;
        } catch (IOException | UnsupportedOperationException e) {
            // It is on another disk, or on one without links.
        }
        try {
            copy.run(file, temp);
            return temp;
        } catch (IOException e) {
            Files.deleteIfExists(temp);
            throw e;
        }
    }

    private void add(InstanceRecord instance, Map<Found, Path> brought, List<Found> all) throws IOException {
        AlbumFolder target = find(instance);
        if (target == null) {
            target = new AlbumFolder(freeName(folder.screenshots(), folderName(instance.name), ""), new Album());
            Files.createDirectories(target.path());
        }
        Album album = target.album();
        album.id = instance.id;
        album.name = instance.name;
        album.path = instance.path;
        for (Map.Entry<Found, Path> entry : brought.entrySet()) {
            Found image = entry.getKey();
            String name = image.file().getFileName().toString();
            Path file = target.path().resolve(name);
            // Another program may have just brought it.
            if (!album.seen.contains(image.key()) && !(Files.exists(file) && Files.size(file) == image.size())) {
                String base = name.substring(0, name.length() - PNG.length());
                HubFolder.move(entry.getValue(), freeName(target.path(), base, name.substring(base.length())));
            }
            album.seen.add(image.key());
        }
        // Those that are no longer in the instance cannot come back.
        Set<String> present = new HashSet<>();
        all.forEach(image -> present.add(image.key()));
        album.seen.retainAll(present);
        HubFolder.write(target.path().resolve(ALBUM), GSON.toJson(album));
    }

    private static Path freeName(Path folder, String base, String extension) {
        Path file = folder.resolve(base + extension);
        for (int i = 2; Files.exists(file); i++) {
            file = folder.resolve(base + " (" + i + ")" + extension);
        }
        return file;
    }

    /** A name that Windows accepts for a folder. */
    static String folderName(String name) {
        String valid = name.replaceAll("[<>:\"/\\\\|?*\\x00-\\x1f]", "_");
        valid = valid.substring(0, Math.min(valid.length(), MAX_NAME)).replaceAll("[. ]+$", "").strip();
        if (valid.isEmpty()) {
            return "Minecraft";
        }
        return valid.matches("(?i)(con|prn|aux|nul|com[0-9]|lpt[0-9])(\\..*)?") ? valid + "_" : valid;
    }

    /** Null if nothing has been collected from the instance. */
    private AlbumFolder find(InstanceRecord instance) throws IOException {
        AlbumFolder samePlace = null;
        for (AlbumFolder album : albums()) {
            if (instance.id.equals(album.album().id)) {
                return album;
            }
            if (instance.path.equals(album.album().path)) {
                samePlace = album;
            }
        }
        return samePlace;
    }

    private List<AlbumFolder> albums() throws IOException {
        List<AlbumFolder> albums = new ArrayList<>();
        if (!Files.exists(folder.screenshots())) {
            return albums;
        }
        try (DirectoryStream<Path> folders = Files.newDirectoryStream(folder.screenshots(), Files::isDirectory)) {
            for (Path path : folders) {
                albums.add(new AlbumFolder(path, read(path)));
            }
        }
        return albums;
    }

    private static Album read(Path folder) throws IOException {
        Album album = null;
        try {
            album = GSON.fromJson(Files.readString(folder.resolve(ALBUM)), Album.class);
        } catch (NoSuchFileException | JsonParseException | CharacterCodingException e) {
            // The user has made the folder, or has changed the file. The images can still be seen.
        }
        if (album == null) {
            album = new Album();
        }
        if (album.name == null) {
            album.name = folder.getFileName().toString();
        }
        if (album.seen == null) {
            album.seen = new LinkedHashSet<>();
        }
        return album;
    }

    /** Every screenshot, latest first. The ID of the instance is empty if it is unknown. */
    public List<Screenshot> list() throws IOException {
        List<Screenshot> screenshots = new ArrayList<>();
        for (AlbumFolder folder : albums()) {
            Album album = folder.album();
            for (Found image : images(folder.path())) {
                screenshots.add(new Screenshot(image.file(), album.id == null ? "" : album.id, album.name,
                        image.time().toInstant()));
            }
        }
        screenshots.sort(Comparator.comparing(Screenshot::time).reversed()
                .thenComparing(screenshot -> screenshot.file().toString()));
        return screenshots;
    }

    private Path trash(Screenshot screenshot) {
        return folder.deletedScreenshots().resolve(folder.screenshots().relativize(screenshot.file()));
    }

    private static Path mark(Path deleted) {
        return deleted.resolveSibling(deleted.getFileName() + DELETED);
    }

    /** Moves a screenshot to the trash. */
    public void delete(Screenshot screenshot) throws IOException {
        folder.locked(() -> {
            if (!Files.exists(screenshot.file())) {
                throw new NoSuchFileException(screenshot.file().toString());
            }
            Path deleted = trash(screenshot);
            HubFolder.write(mark(deleted), new byte[0]);
            HubFolder.move(screenshot.file(), deleted);
            return null;
        });
    }

    /** Takes a screenshot out of the trash. */
    public void restore(Screenshot screenshot) throws IOException {
        folder.locked(() -> {
            Path deleted = trash(screenshot);
            if (!Files.exists(deleted)) {
                throw new NoSuchFileException(deleted.toString());
            }
            String name = screenshot.file().getFileName().toString();
            String base = name.substring(0, name.length() - PNG.length());
            HubFolder.move(deleted, Files.exists(screenshot.file())
                    ? freeName(screenshot.file().getParent(), base, name.substring(base.length()))
                    : screenshot.file());
            Files.deleteIfExists(mark(deleted));
            return null;
        });
    }

    /** Deletes for good what was moved to the trash before a moment, and what an interrupted copy has left. */
    public void emptyTrash(Instant before) throws IOException {
        folder.locked(() -> {
            for (Path mark : find(folder.deletedScreenshots(), 2, DELETED)) {
                if (Files.getLastModifiedTime(mark).toInstant().isBefore(before)) {
                    String name = mark.getFileName().toString();
                    Files.deleteIfExists(mark.resolveSibling(name.substring(0, name.length() - DELETED.length())));
                    Files.deleteIfExists(mark);
                }
            }
            long yesterday = System.currentTimeMillis() - Duration.ofDays(1).toMillis();
            for (Path temp : find(folder.screenshots(), 1, TEMP)) {
                String started = temp.getFileName().toString().split("-")[0];
                if (started.matches("[0-9]{1,18}") && Long.parseLong(started) < yesterday) {
                    Files.deleteIfExists(temp);
                }
            }
            return null;
        });
    }

    private static List<Path> find(Path folder, int depth, String extension) throws IOException {
        if (!Files.exists(folder)) {
            return List.of();
        }
        try (var files = Files.find(folder, depth, (file, attributes) -> attributes.isRegularFile()
                && file.toString().endsWith(extension))) {
            return files.toList();
        }
    }
}
