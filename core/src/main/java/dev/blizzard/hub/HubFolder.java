package dev.blizzard.hub;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/** The folder shared by every instance on this computer. */
public record HubFolder(Path root) {
    @FunctionalInterface
    public interface Action<T> {
        T run() throws IOException;
    }

    private static final long LOCK_TIMEOUT_MS = 5000;
    private static final long LOCK_RETRY_MS = 20;
    private static final int REPLACE_ATTEMPTS = 20;
    private static final long REPLACE_RETRY_MS = 50;
    /** File locks belong to the whole process, so its threads need their own. */
    private static final ReentrantLock THREADS = new ReentrantLock();

    /** Finds the folder: BLIZZARD_HOME, else the path in location.txt in the default folder, else that folder. */
    public static HubFolder locate(Map<String, String> env, String osName, Path home) throws IOException {
        String override = env.get("BLIZZARD_HOME");
        if (override != null && !override.isBlank()) {
            return new HubFolder(Path.of(override));
        }
        String appData = env.get("APPDATA");
        Path folder = osName.toLowerCase(Locale.ROOT).startsWith("windows") && appData != null
                ? Path.of(appData, "Blizzard")
                : home.resolve(".local/share/blizzard");
        Path location = folder.resolve("location.txt");
        if (Files.exists(location)) {
            String path = Files.readString(location).strip();
            if (!path.isEmpty()) {
                try {
                    return new HubFolder(Path.of(path));
                } catch (InvalidPathException e) {
                    throw new IOException("Invalid path in " + location, e);
                }
            }
        }
        return new HubFolder(folder);
    }

    Path options() {
        return root.resolve("options");
    }

    Path deletedOptions() {
        return root.resolve("trash/options");
    }

    Path screenshots() {
        return root.resolve("screenshots");
    }

    Path deletedScreenshots() {
        return root.resolve("trash/screenshots");
    }

    Path servers() {
        return root.resolve("servers");
    }

    Path packs() {
        return root.resolve("resourcepacks");
    }

    Path deletedPacks() {
        return root.resolve("trash/resourcepacks");
    }

    public Path worlds() {
        return root.resolve("worlds");
    }

    Path deletedWorlds() {
        return root.resolve("trash/worlds");
    }

    Path worldBackups() {
        return root.resolve("backups/worlds");
    }

    Path instances() {
        return root.resolve("instances");
    }

    /** Replaces a file in one step: whatever happens, it is there, with either the old text or the new one. */
    public static void write(Path file, String text) throws IOException {
        write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    public static void write(Path file, byte[] content) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(file.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE)) {
                ByteBuffer bytes = ByteBuffer.wrap(content);
                while (bytes.hasRemaining()) {
                    channel.write(bytes);
                }
                // Otherwise a power cut could leave an empty file with the final name.
                channel.force(true);
            }
            replace(temp, file);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static void move(Path file, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        replace(file, target);
    }

    private static void replace(Path temp, Path file) throws IOException {
        for (int attempt = 1; ; attempt++) {
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE);
                return;
            } catch (AtomicMoveNotSupportedException e) {
                throw e;
            } catch (FileSystemException e) {
                // On Windows it fails while another program, such as an antivirus, has the file open.
                if (attempt == REPLACE_ATTEMPTS) {
                    throw e;
                }
                pause(REPLACE_RETRY_MS, file);
            }
        }
    }

    private static void pause(long milliseconds, Path waitingFor) throws IOException {
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for " + waitingFor, e);
        }
    }

    /** Runs something while no other thread or game is changing the folder. */
    public <T> T locked(Action<T> action) throws IOException {
        try {
            if (!THREADS.tryLock(LOCK_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                throw new IOException("Timed out waiting for " + root);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for " + root, e);
        }
        try {
            if (THREADS.getHoldCount() > 1) {
                return action.run();
            }
            Files.createDirectories(root);
            try (FileChannel channel = FileChannel.open(root.resolve(".lock"), StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE); FileLock ignored = lock(channel)) {
                return action.run();
            }
        } finally {
            THREADS.unlock();
        }
    }

    private FileLock lock(FileChannel channel) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(LOCK_TIMEOUT_MS);
        while (true) {
            FileLock lock = channel.tryLock();
            if (lock != null) {
                return lock;
            }
            if (System.nanoTime() > deadline) {
                throw new IOException("Timed out waiting for another program to release " + root);
            }
            pause(LOCK_RETRY_MS, root);
        }
    }
}
