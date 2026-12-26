package dev.blizzard.hub;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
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

    Path instances() {
        return root.resolve("instances");
    }

    /** Replaces a file in one step, so that nobody can read half of it. */
    public static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(file.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            Files.writeString(temp, text);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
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
            try {
                Thread.sleep(LOCK_RETRY_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while waiting for " + root, e);
            }
        }
    }
}
