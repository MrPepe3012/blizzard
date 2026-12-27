package dev.blizzard.app.ui;

import dev.blizzard.hub.Screenshot;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.BlockingDeque;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.scene.image.Image;

/** Loads images without making the window wait. It is used from the thread of the window. */
final class Thumbnails {
    static final double WIDTH = 320;
    static final double HEIGHT = 180;
    /** Around 45 MB. */
    private static final int KEPT = 200;

    private record Request(Screenshot screenshot, double width, double height, BooleanSupplier isWanted,
            Consumer<Image> onDone) {
    }

    /** The last ones that were asked for go first, as they are the ones on the screen. */
    private final BlockingDeque<Request> requests = new LinkedBlockingDeque<>();
    private final Map<Screenshot, Image> kept = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Screenshot, Image> eldest) {
            return size() > KEPT;
        }
    };

    Thumbnails() {
        Thread.ofPlatform().daemon().name("Images").start(this::work);
    }

    /** The small image if it is ready, or null. */
    Image kept(Screenshot screenshot) {
        return kept.get(screenshot);
    }

    /** Loads the small image, unless it is no longer wanted when its turn comes. It is null if it is damaged. */
    void load(Screenshot screenshot, BooleanSupplier isWanted, Consumer<Image> onDone) {
        load(screenshot, WIDTH, HEIGHT, isWanted, image -> {
            if (image != null) {
                kept.put(screenshot, image);
            }
            onDone.accept(image);
        });
    }

    /** Loads an image to fit a size, or as it is if the size is 0. */
    void load(Screenshot screenshot, double width, double height, BooleanSupplier isWanted, Consumer<Image> onDone) {
        requests.addFirst(new Request(screenshot, width, height, isWanted, onDone));
    }

    private void work() {
        while (true) {
            try {
                Request request = requests.take();
                if (request.isWanted().getAsBoolean()) {
                    Image image = read(request);
                    Platform.runLater(() -> {
                        if (request.isWanted().getAsBoolean()) {
                            request.onDone().accept(image);
                        }
                    });
                }
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static Image read(Request request) {
        try (InputStream file = Files.newInputStream(request.screenshot().file())) {
            Image image = new Image(file, request.width(), request.height(), true, true);
            return image.isError() ? null : image;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            // Some mods take huge ones. They can still be opened with another program.
            return null;
        }
    }
}
