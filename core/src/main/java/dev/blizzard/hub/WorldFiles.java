package dev.blizzard.hub;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Moves, copies and deletes worlds. It never follows a link, as what is there belongs to someone else. */
class WorldFiles {
    /** That of the game, which creates it again when it needs it. On Windows, nobody can read it meanwhile. */
    static final String SESSION_LOCK = "session.lock";
    /** Those that make a folder a world in the list of the game. */
    static final List<String> LEVEL = List.of("level.dat", "level.dat_old");
    private static final int BUFFER = 1 << 20;
    private static final int ATTEMPTS = 20;
    private static final long RETRY_MS = 50;

    /** One file or folder of a world. */
    record Item(Path path, boolean isFolder, long size, FileTime changed) {
    }

    /** Told how many bytes have just been copied. */
    interface Copied {
        void more(long bytes) throws IOException;
    }

    // What changes the disk, one step at a time.

    /** In one step, or not at all if it is in another disk. */
    void move(Path from, Path to) throws IOException {
        HubFolder.move(from, to);
        force(to.getParent());
    }

    void write(Path file, String text) throws IOException {
        HubFolder.write(file, text);
    }

    void createDirectory(Path folder) throws IOException {
        Files.createDirectories(folder);
    }

    /** Copies a file until it is on the disk, and returns the digest of what it has read. */
    byte[] copyFile(Path from, Path to, Copied copied) throws IOException {
        MessageDigest digest = digest();
        try (FileChannel in = FileChannel.open(from, StandardOpenOption.READ);
                FileChannel out = FileChannel.open(to, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            ByteBuffer buffer = ByteBuffer.allocate(BUFFER);
            while (in.read(buffer) >= 0) {
                buffer.flip();
                digest.update(buffer.duplicate());
                int bytes = buffer.remaining();
                while (buffer.hasRemaining()) {
                    out.write(buffer);
                }
                buffer.clear();
                copied.more(bytes);
            }
            out.force(true);
        }
        return digest.digest();
    }

    /** Copies a world to a single file. Fails if the world changes meanwhile. */
    void zip(Path world, Path file, Progress progress) throws IOException {
        List<Item> items = items(world);
        WorldBackups.write(file, world.getFileName().toString(), items, world, progress);
        if (!items(world).equals(items)) {
            throw new IOException("It has changed while it was being copied: " + world);
        }
    }

    void extractFile(ZipFile zip, ZipEntry entry, Path file, Copied copied) throws IOException {
        WorldBackups.extract(zip, entry, file, copied);
    }

    /** Also an empty folder. */
    void deleteFile(Path file) throws IOException {
        for (int attempt = 1; ; attempt++) {
            try {
                tryDelete(file);
                return;
            } catch (FileSystemException e) {
                // On Windows it fails while another program, such as an antivirus, has the file open.
                if (attempt == ATTEMPTS) {
                    throw e;
                }
                HubFolder.pause(RETRY_MS, file);
            }
        }
    }

    private static void tryDelete(Path file) throws IOException {
        try {
            Files.deleteIfExists(file);
        } catch (AccessDeniedException e) {
            try {
                // Windows does not delete those that cannot be changed.
                Files.setAttribute(file, "dos:readonly", false, LinkOption.NOFOLLOW_LINKS);
            } catch (IOException | UnsupportedOperationException other) {
                throw e;
            }
            Files.deleteIfExists(file);
        }
    }

    long free(Path folder) throws IOException {
        return Files.getFileStore(folder).getUsableSpace();
    }

    // What is made of those steps.

    /** The size of a world. Fails with {@link HasLinks} if some of its files are elsewhere. */
    long size(Path world) throws IOException {
        return items(world).stream().mapToLong(Item::size).sum();
    }

    /** Everything in a world but the lock of the game, each folder before its content. */
    private static List<Item> items(Path world) throws IOException {
        List<Item> items = new ArrayList<>();
        Files.walkFileTree(world, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path folder, BasicFileAttributes attributes) throws IOException {
                if (isLink(attributes)) {
                    throw new HasLinks(folder);
                }
                items.add(new Item(world.relativize(folder), true, 0, null));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                if (isLink(attributes)) {
                    throw new HasLinks(file);
                }
                Path path = world.relativize(file);
                if (!path.toString().equals(SESSION_LOCK)) {
                    items.add(new Item(path, false, attributes.size(), attributes.lastModifiedTime()));
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return items;
    }

    /** On Windows there are links that Java shows as a folder that is also something else. */
    private static boolean isLink(BasicFileAttributes attributes) {
        return attributes.isSymbolicLink() || attributes.isOther();
    }

    /** The space that a folder takes, whatever it has. */
    long measure(Path folder) throws IOException {
        long[] size = new long[1];
        walk(folder, file -> size[0] += Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) ? Files.size(file) : 0);
        return size[0];
    }

    private interface Visit {
        void at(Path file) throws IOException;
    }

    /** Visits what a folder has, and then the folder. */
    private static void walk(Path folder, Visit visit) throws IOException {
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path inner, BasicFileAttributes attributes) throws IOException {
                if (isLink(attributes)) {
                    visit.at(inner);
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                visit.at(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path inner, IOException error) throws IOException {
                if (error != null) {
                    throw error;
                }
                visit.at(inner);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** Fails with {@link NoSpace} if a folder, which may not exist yet, has no room for something. */
    void needSpace(Path folder, long size) throws IOException {
        Path existing = folder.toAbsolutePath();
        while (!Files.exists(existing)) {
            existing = existing.getParent();
        }
        long free = free(existing);
        if (free < size) {
            throw new NoSpace(folder, size - free);
        }
    }

    /**
     * Copies a world to a folder that does not exist, and checks the copy. Fails if the world changes meanwhile, and
     * then whoever called this deletes what there is.
     */
    void copy(Path world, Path target, Progress progress) throws IOException {
        List<Item> items = items(world);
        long total = items.stream().mapToLong(Item::size).sum();
        long[] done = new long[1];
        Map<Path, byte[]> digests = new HashMap<>();
        for (Item item : items) {
            Path to = target.resolve(item.path().toString());
            if (item.isFolder()) {
                createDirectory(to);
                continue;
            }
            digests.put(to, copyFile(world.resolve(item.path().toString()), to, bytes -> {
                done[0] += bytes;
                progress.at(Math.min(done[0], total), total);
            }));
            Files.setLastModifiedTime(to, item.changed());
        }
        if (!items(world).equals(items)) {
            throw new IOException("It has changed while it was being copied: " + world);
        }
        for (Item item : items) {
            Path to = target.resolve(item.path().toString());
            if (item.isFolder()) {
                force(to);
            } else if (Files.size(to) != item.size() || !MessageDigest.isEqual(digests.get(to), digestOf(to))) {
                throw new IOException("The copy is not the same: " + to);
            }
        }
    }

    /** Copies a file, and fails if the copy is not the same. */
    void copyChecked(Path from, Path to, Copied copied) throws IOException {
        if (!MessageDigest.isEqual(copyFile(from, to, copied), digestOf(to))) {
            throw new IOException("The copy is not the same: " + to);
        }
    }

    private static byte[] digestOf(Path file) throws IOException {
        MessageDigest digest = digest();
        try (FileChannel in = FileChannel.open(file, StandardOpenOption.READ)) {
            ByteBuffer buffer = ByteBuffer.allocate(BUFFER);
            while (in.read(buffer) >= 0) {
                digest.update(buffer.flip());
                buffer.clear();
            }
        }
        return digest.digest();
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** So that a power cut does not undo the names of its files. Windows does not have this, nor does it need it. */
    private static void force(Path folder) {
        try (FileChannel channel = FileChannel.open(folder, StandardOpenOption.READ)) {
            channel.force(true);
        } catch (IOException e) {
            // Not possible here.
        }
    }

    /** Deletes a folder, if it is there. */
    void delete(Path folder) throws IOException {
        if (Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) {
            walk(folder, this::deleteFile);
        }
    }

    /**
     * Takes the lock that the game has while it plays a world, so that it cannot be opened, or fails with
     * {@link InUse}. The owner of that is empty, as the game does not say who it is.
     */
    AutoLock lockSession(Path world) throws IOException {
        Path file = world.resolve(SESSION_LOCK);
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return () -> { };
        }
        FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE);
        FileLock lock = null;
        try {
            lock = channel.tryLock();
        } catch (OverlappingFileLockException e) {
            // It is this same program.
        } finally {
            if (lock == null) {
                channel.close();
            }
        }
        if (lock == null) {
            throw new InUse(world.getFileName().toString(), "");
        }
        return channel::close;
    }

    interface AutoLock extends AutoCloseable {
        @Override
        void close() throws IOException;
    }
}
