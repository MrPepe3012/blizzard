package dev.blizzard.app.background;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;

/** Keeps the app from being open twice: the second one asks the first one to show its window. */
public final class SingleWindow implements AutoCloseable {
    private static final String REQUEST = "show";

    private final Path folder;
    private final FileChannel channel;
    private final WatchService watch;
    private FileLock lock;

    /** The folder is only for this. */
    public SingleWindow(Path folder) throws IOException {
        this.folder = Files.createDirectories(folder);
        channel = FileChannel.open(folder.resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        watch = folder.getFileSystem().newWatchService();
    }

    /** Whether no other one is open. If so, this one runs {@code show} whenever another one asks for it. */
    public boolean isFirst(Runnable show) throws IOException {
        try {
            lock = channel.tryLock();
        } catch (OverlappingFileLockException e) {
            return false;
        }
        if (lock == null) {
            return false;
        }
        Files.deleteIfExists(folder.resolve(REQUEST));
        folder.register(watch, StandardWatchEventKinds.ENTRY_CREATE);
        Thread.ofPlatform().daemon().name("Single window").start(() -> waitForRequests(show));
        return true;
    }

    private void waitForRequests(Runnable show) {
        try {
            while (true) {
                WatchKey key = watch.take();
                key.pollEvents();
                try {
                    if (Files.deleteIfExists(folder.resolve(REQUEST))) {
                        show.run();
                    }
                } catch (IOException e) {
                    // Another program has it open. Windows says so, but it is a request anyway.
                    show.run();
                }
                key.reset();
            }
        } catch (InterruptedException | ClosedWatchServiceException e) {
            // The window can still be opened from its icon.
        }
    }

    public void askToShow() throws IOException {
        Files.write(folder.resolve(REQUEST), new byte[0]);
    }

    @Override
    public void close() throws IOException {
        watch.close();
        channel.close();
    }
}
