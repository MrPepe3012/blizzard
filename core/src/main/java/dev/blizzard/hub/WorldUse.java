package dev.blizzard.hub;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * A world that this program is using. No other one can use it until it is closed, or until this program ends in any
 * way. It does not depend on the lock of the game, which releases it for a moment while it converts a world.
 */
public final class WorldUse implements AutoCloseable {
    /** After the content of any file: on Windows, nobody else could read what is locked. */
    private static final long POSITION = Long.MAX_VALUE - 1;
    /** Someone may be asking whether it is in use, which takes an instant. */
    private static final long TIMEOUT_MS = 1000;
    private static final long RETRY_MS = 10;
    private static final int MAX_NAME = 1024;
    /**
     * The owner of each lock that this program has. On Linux, closing the file again anywhere in the program would
     * release it, so those files must not even be opened.
     */
    private static final Map<Path, String> HELD = new HashMap<>();

    private World world;
    private final Path file;
    private final FileChannel channel;
    private boolean closed;

    private WorldUse(Path file, FileChannel channel) {
        this.file = file;
        this.channel = channel;
    }

    /** The world as it was when this program began to use it, or null if it was not there yet. */
    public World world() {
        return world;
    }

    /** Its folder may have changed since the caller read it. */
    void update(World now) {
        world = now;
    }

    /** {@code name} is that of the world. */
    static WorldUse take(String name, Path lock, String owner) throws IOException {
        Path file = lock.toAbsolutePath().normalize();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS);
        while (true) {
            FileChannel channel = tryTake(name, file, owner);
            if (channel != null) {
                return new WorldUse(file, channel);
            }
            if (System.nanoTime() > deadline) {
                throw new InUse(name, readOwner(file));
            }
            try {
                Thread.sleep(RETRY_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while waiting for " + file, e);
            }
        }
    }

    /** Null if another program has it. */
    private static FileChannel tryTake(String world, Path file, String owner) throws IOException {
        synchronized (HELD) {
            if (HELD.containsKey(file)) {
                throw new InUse(world, HELD.get(file));
            }
            FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.READ,
                    StandardOpenOption.WRITE);
            boolean taken = false;
            try {
                FileLock lock = channel.tryLock(POSITION, 1, false);
                if (lock == null) {
                    return null;
                }
                ByteBuffer content = StandardCharsets.UTF_8.encode(owner);
                channel.truncate(0);
                while (content.hasRemaining()) {
                    channel.write(content);
                }
                HELD.put(file, owner);
                taken = true;
                return channel;
            } finally {
                if (!taken) {
                    channel.close();
                }
            }
        }
    }

    /** Who is using a world. */
    static Optional<String> owner(Path lock) throws IOException {
        Path file = lock.toAbsolutePath().normalize();
        synchronized (HELD) {
            if (HELD.containsKey(file)) {
                return Optional.of(HELD.get(file));
            }
            if (!Files.exists(file)) {
                return Optional.empty();
            }
            // Shared, so that two that ask at once do not take each other for someone who is using it.
            try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ);
                    FileLock free = channel.tryLock(POSITION, 1, true)) {
                return free != null ? Optional.empty() : Optional.of(readOwner(channel));
            } catch (NoSuchFileException e) {
                return Optional.empty();
            }
        }
    }

    private static String readOwner(Path file) throws IOException {
        synchronized (HELD) {
            if (HELD.containsKey(file)) {
                return HELD.get(file);
            }
            try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
                return readOwner(channel);
            }
        }
    }

    private static String readOwner(FileChannel channel) throws IOException {
        ByteBuffer name = ByteBuffer.allocate(MAX_NAME);
        while (name.hasRemaining() && channel.read(name, name.position()) >= 0) {
            // The rest.
        }
        return StandardCharsets.UTF_8.decode(name.flip()).toString();
    }

    @Override
    public void close() throws IOException {
        synchronized (HELD) {
            if (!closed) {
                closed = true;
                HELD.remove(file);
                channel.close();
            }
        }
    }
}
