package dev.blizzard.app.ui;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.BlockingDeque;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.scene.image.Image;

/** Loads images without making the window wait. It is used from the thread of the window. */
final class Thumbnails<K> {
    @FunctionalInterface
    interface Opener<K> {
        InputStream open(K key) throws IOException;
    }

    static final double WIDTH = 320;
    static final double HEIGHT = 180;
    /** Around 45 MB. */
    private static final int KEPT = 200;

    private record Request<K>(K key, double width, double height, BooleanSupplier isWanted,
            Consumer<Image> onDone) {
    }

    /** The last ones that were asked for go first, as they are the ones on the screen. */
    private final BlockingDeque<Request<K>> requests = new LinkedBlockingDeque<>();
    private final Map<K, Image> kept = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<K, Image> eldest) {
            return size() > KEPT;
        }
    };

    private final Opener<K> opener;

    Thumbnails(Opener<K> opener) {
        this.opener = opener;
        Thread.ofPlatform().daemon().name("Images").start(this::work);
    }

    /** The small image if it is ready, or null. */
    Image kept(K key) {
        return kept.get(key);
    }

    /** Loads the small image, unless it is no longer wanted when its turn comes. It is null if it is damaged. */
    void load(K key, BooleanSupplier isWanted, Consumer<Image> onDone) {
        load(key, WIDTH, HEIGHT, isWanted, image -> {
            if (image != null) {
                kept.put(key, image);
            }
            onDone.accept(image);
        });
    }

    /** Loads an image to fit a size, or as it is if the size is 0. */
    void load(K key, double width, double height, BooleanSupplier isWanted, Consumer<Image> onDone) {
        requests.addFirst(new Request<>(key, width, height, isWanted, onDone));
    }

    private void work() {
        while (true) {
            try {
                Request<K> request = requests.take();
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

    private Image read(Request<K> request) {
        try (InputStream file = opener.open(request.key())) {
            Image image = new Image(file, request.width(), request.height(), true, true);
            return image.isError() ? null : image;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            // Some mods take huge ones. They can still be opened with another program.
            return null;
        }
    }
}
