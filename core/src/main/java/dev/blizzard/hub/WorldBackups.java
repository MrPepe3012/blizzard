package dev.blizzard.hub;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** The copies of each shared world, which have the same form as those of the game: a folder with the world. */
final class WorldBackups {
    private static final int KEPT = 3;
    private static final int BUFFER = 1 << 20;
    /** The same as the game. */
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final String END = ".zip";
    /** Of a file next to the copies of a world that is not shared yet. */
    private static final String UNFINISHED = ".sharing";

    private final HubFolder hub;
    private final WorldFiles files;

    WorldBackups(HubFolder hub, WorldFiles files) {
        this.hub = hub;
        this.files = files;
    }

    private Path folder(String id) {
        return hub.worldBackups().resolve(id);
    }

    /** Those of a world, the last one first. */
    List<Backup> list(String id) throws IOException {
        List<Backup> backups = new ArrayList<>();
        if (!Files.isDirectory(folder(id))) {
            return backups;
        }
        try (DirectoryStream<Path> found = Files.newDirectoryStream(folder(id), "*" + END)) {
            for (Path file : found) {
                backups.add(new Backup(file, Files.getLastModifiedTime(file).toInstant(), Files.size(file)));
            }
        }
        backups.sort(Comparator.comparing(Backup::time).thenComparing(backup -> backup.file().getFileName().toString())
                .reversed());
        return backups;
    }

    /** Copies a world that nobody else can use meanwhile. Only then is the oldest copy deleted. */
    Path make(Path world, String id, Progress progress) throws IOException {
        files.needSpace(folder(id), files.size(world));
        files.createDirectory(folder(id));
        cleanUp(id);
        Path file = free(folder(id), TIME.format(LocalDateTime.now()), END);
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            files.zip(world, temp, progress);
            files.move(temp, file);
        } catch (IOException | CancellationException e) {
            try {
                files.deleteFile(temp);
            } catch (IOException other) {
                e.addSuppressed(other);
            }
            throw e;
        }
        List<Backup> all = list(id);
        for (Backup old : all.subList(Math.min(KEPT, all.size()), all.size())) {
            files.deleteFile(old.file());
        }
        return file;
    }

    /** Notes that those of a world are of no use until it is shared. */
    void begin(String id) throws IOException {
        files.createDirectory(hub.worldBackups());
        files.write(unfinished(id), "");
    }

    void finish(String id) throws IOException {
        files.deleteFile(unfinished(id));
    }

    private Path unfinished(String id) {
        return hub.worldBackups().resolve("." + id + UNFINISHED);
    }

    /** The worlds that were being shared, or that still are. */
    List<String> unfinished() throws IOException {
        List<String> found = new ArrayList<>();
        if (Files.isDirectory(hub.worldBackups())) {
            try (DirectoryStream<Path> notes = Files.newDirectoryStream(hub.worldBackups(), ".*" + UNFINISHED)) {
                for (Path note : notes) {
                    String name = note.getFileName().toString();
                    found.add(name.substring(1, name.length() - UNFINISHED.length()));
                }
            }
        }
        return found;
    }

    /** What was left when the program was stopped. */
    private void cleanUp(String id) throws IOException {
        try (DirectoryStream<Path> left = Files.newDirectoryStream(folder(id), "*.tmp")) {
            for (Path file : left) {
                try {
                    files.deleteFile(file);
                } catch (IOException e) {
                    // Another program has it open. The next time.
                }
            }
        }
    }

    private static Path free(Path folder, String name, String end) {
        Path free = folder.resolve(name + end);
        for (int i = 2; Files.exists(free); i++) {
            free = folder.resolve(name + "_" + i + end);
        }
        return free;
    }

    /** Deletes those of a world that no longer exists. */
    void forget(String id) throws IOException {
        files.delete(folder(id));
    }

    /** Gives those of a world to another one. */
    void rename(String id, String newId) throws IOException {
        if (Files.isDirectory(folder(id))) {
            files.move(folder(id), folder(newId));
        }
    }

    /** The space that those of a world take. */
    long size(String id) throws IOException {
        return list(id).stream().mapToLong(Backup::size).sum();
    }

    /** Moves those of a world to where the game has its own. Those that cannot go stay. */
    void giveBack(String id, String world, Path gameDir, Progress progress) throws IOException {
        IOException failure = null;
        long total = size(id);
        long done = 0;
        for (Backup backup : list(id)) {
            try {
                long before = done;
                long[] copied = new long[1];
                giveBack(backup, world, gameDir.resolve("backups"), bytes -> {
                    copied[0] += bytes;
                    progress.at(Math.min(before + copied[0], total), total);
                });
            } catch (IOException e) {
                failure = e;
            }
            done += backup.size();
        }
        if (failure != null) {
            throw failure;
        }
        forget(id);
    }

    private void giveBack(Backup backup, String world, Path folder, WorldFiles.Copied copied) throws IOException {
        Path target = free(folder, TIME.format(LocalDateTime.ofInstant(backup.time(), ZoneId.systemDefault())) + "_"
                + world, END);
        files.createDirectory(folder);
        try {
            files.move(backup.file(), target);
        } catch (AtomicMoveNotSupportedException e) {
            Path temp = target.resolveSibling(target.getFileName() + ".tmp");
            files.deleteFile(temp);
            try {
                files.copyChecked(backup.file(), temp, copied);
                Files.setLastModifiedTime(temp, FileTime.from(backup.time()));
                files.move(temp, target);
            } catch (IOException other) {
                try {
                    files.deleteFile(temp);
                } catch (IOException another) {
                    other.addSuppressed(another);
                }
                throw other;
            }
            files.deleteFile(backup.file());
        }
    }

    /** Writes what a copy has in a folder that does not exist, and returns the world. */
    Path extract(Backup backup, Path target, Progress progress) throws IOException {
        try (ZipFile zip = new ZipFile(backup.file().toFile())) {
            List<ZipEntry> entries = new ArrayList<>();
            zip.stream().forEach(entries::add);
            String world = null;
            long total = 0;
            for (ZipEntry entry : entries) {
                String name = safe(entry.getName());
                String first = name.substring(0, name.indexOf('/'));
                if (world != null && !world.equals(first)) {
                    throw new ZipException("Not a copy of one world: " + backup.file());
                }
                world = first;
                total += Math.max(0, entry.getSize());
            }
            if (world == null || zip.getEntry(world + "/level.dat") == null
                    && zip.getEntry(world + "/level.dat_old") == null) {
                throw new ZipException("Not a copy of a world: " + backup.file());
            }
            files.needSpace(target, total);
            long done = 0;
            for (ZipEntry entry : entries) {
                Path file = target.resolve(entry.getName());
                files.createDirectory(entry.isDirectory() ? file : file.getParent());
                if (!entry.isDirectory()) {
                    long before = done;
                    long all = total;
                    long[] written = new long[1];
                    files.extractFile(zip, entry, file, bytes -> {
                        written[0] += bytes;
                        progress.at(Math.min(before + written[0], all), all);
                    });
                    done += written[0];
                }
            }
            return target.resolve(world);
        }
    }

    /** Fails if a file would be outside, or if its name means something else on Windows. */
    private static String safe(String name) throws IOException {
        boolean inside = name.indexOf('/') > 0 && !name.contains("\\") && !name.contains(":");
        for (String part : name.split("/")) {
            inside &= !part.isEmpty() && !part.equals(".") && !part.equals("..");
        }
        if (!inside) {
            throw new ZipException("Not a file of a world: " + name);
        }
        return name;
    }

    /** Writes a world in a file until it is on the disk. */
    static void write(Path file, String world, List<WorldFiles.Item> items, Path from, Progress progress)
            throws IOException {
        long total = items.stream().mapToLong(WorldFiles.Item::size).sum();
        long done = 0;
        byte[] buffer = new byte[BUFFER];
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            ZipOutputStream zip = new ZipOutputStream(Channels.newOutputStream(channel));
            // What takes space in a world is already compressed.
            zip.setLevel(Deflater.BEST_SPEED);
            for (WorldFiles.Item item : items) {
                String path = item.path().toString().replace('\\', '/');
                String name = path.isEmpty() ? world : world + "/" + path;
                ZipEntry entry = new ZipEntry(item.isFolder() ? name + "/" : name);
                if (!item.isFolder()) {
                    entry.setLastModifiedTime(item.changed());
                }
                zip.putNextEntry(entry);
                if (!item.isFolder()) {
                    try (InputStream in = Files.newInputStream(from.resolve(item.path().toString()))) {
                        for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                            zip.write(buffer, 0, read);
                            done += read;
                            progress.at(Math.min(done, total), total);
                        }
                    }
                }
                zip.closeEntry();
            }
            zip.finish();
            channel.force(true);
        }
    }

    static void extract(ZipFile zip, ZipEntry entry, Path file, WorldFiles.Copied copied) throws IOException {
        CRC32 checksum = new CRC32();
        byte[] buffer = new byte[BUFFER];
        long size = 0;
        try (InputStream in = zip.getInputStream(entry);
                FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            OutputStream out = Channels.newOutputStream(channel);
            for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                size += read;
                if (size > entry.getSize()) {
                    throw new ZipException("Damaged file: " + entry.getName());
                }
                checksum.update(buffer, 0, read);
                out.write(buffer, 0, read);
                copied.more(read);
            }
            channel.force(true);
        }
        // Unlike when it is read as a stream, nothing has checked it.
        if (size != entry.getSize() || checksum.getValue() != entry.getCrc()) {
            throw new ZipException("Damaged file: " + entry.getName());
        }
        if (entry.getLastModifiedTime() != null) {
            Files.setLastModifiedTime(file, entry.getLastModifiedTime());
        }
    }
}
