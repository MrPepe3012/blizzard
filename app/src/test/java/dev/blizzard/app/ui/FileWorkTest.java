package dev.blizzard.app.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class FileWorkTest extends ViewTest {
    @Override
    void update() {
    }

    /** Otherwise, nothing would ever be read again. */
    @Test
    void evenAnErrorIsAResult() throws Exception {
        AtomicReference<Exception> shown = new AtomicReference<>();
        new FileWork().run(() -> {
            throw new NoClassDefFoundError("x");
        }, done -> { }, shown::set).get(10, TimeUnit.SECONDS);
        assertEquals("java.lang.NoClassDefFoundError: x", shown.get().getMessage());
    }

    @Test
    void showingAResultMayFailToo() {
        Future<?> showing = new FileWork().run(() -> 1, done -> {
            throw new OutOfMemoryError("only a test");
        }, e -> { });
        assertThrows(ExecutionException.class, () -> showing.get(10, TimeUnit.SECONDS));
    }

    @Test
    void finishesWhatItIsDoingBeforeClosing() {
        FileWork files = new FileWork();
        AtomicReference<String> written = new AtomicReference<>("");
        files.run(() -> {
            Thread.sleep(300);
            written.set("all");
            return null;
        }, done -> { }, e -> { });
        files.close();
        assertEquals("all", written.get());
    }
}
