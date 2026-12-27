package dev.blizzard.app.background;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SingleWindowTest {
    @TempDir
    private Path temp;

    /** On Windows, another program may have the file open. */
    @Test
    void keepsListeningAfterAFailure() throws Exception {
        CountDownLatch asked = new CountDownLatch(2);
        try (SingleWindow first = new SingleWindow(temp.resolve("app"))) {
            assertTrue(first.isFirst(asked::countDown));
            Path busy = temp.resolve("app/show");
            Files.createDirectories(temp.resolve("busy/x"));
            Files.move(temp.resolve("busy"), busy);
            assertFalse(asked.await(1, TimeUnit.SECONDS));
            Files.delete(busy.resolve("x"));
            Files.delete(busy);
            first.askToShow();
            assertTrue(asked.await(20, TimeUnit.SECONDS));
        }
    }

    @Test
    void theSecondOneAsksTheFirstOne() throws Exception {
        CountDownLatch asked = new CountDownLatch(2);
        try (SingleWindow first = new SingleWindow(temp.resolve("app")); SingleWindow second =
                new SingleWindow(temp.resolve("app"))) {
            assertTrue(first.isFirst(asked::countDown));
            assertFalse(second.isFirst(() -> { }));
            second.askToShow();
            assertFalse(asked.await(1, TimeUnit.SECONDS));
            second.askToShow();
            assertTrue(asked.await(20, TimeUnit.SECONDS));
        }
        try (SingleWindow next = new SingleWindow(temp.resolve("app"))) {
            assertTrue(next.isFirst(() -> { }));
        }
    }
}
