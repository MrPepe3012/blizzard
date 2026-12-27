package dev.blizzard.app.ui;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javafx.application.Platform;

/** Reads and changes files one at a time, and never makes the window wait. */
final class FileWork {
    private final ExecutorService thread = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("Files").factory());

    /** The result is handled in the thread of the window. The returned future is done after that. */
    <T> Future<?> run(Callable<T> action, Consumer<T> onDone, Consumer<Exception> onError) {
        CompletableFuture<Void> handled = new CompletableFuture<>();
        thread.execute(() -> {
            Runnable result;
            try {
                T value = action.call();
                result = () -> onDone.accept(value);
            } catch (Exception e) {
                result = () -> onError.accept(e);
            } catch (Error e) {
                result = () -> onError.accept(new IllegalStateException(e));
            }
            Runnable handler = result;
            Platform.runLater(() -> {
                try {
                    handler.run();
                    handled.complete(null);
                } catch (RuntimeException | Error e) {
                    handled.completeExceptionally(e);
                    throw e;
                }
            });
        });
        return handled;
    }

    /** Finishes what was already asked for, unless a disk does not answer. */
    void close() {
        thread.shutdown();
        try {
            thread.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
