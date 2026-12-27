package dev.blizzard.app;

import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.Screenshot;
import dev.blizzard.hub.Screenshots;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** What the screenshots section shows and does. */
public final class ScreenshotsModel {
    private static final Duration IN_THE_TRASH = Duration.ofDays(30);

    /** The program that shows files. */
    @FunctionalInterface
    public interface Explorer {
        void show(Path file) throws IOException;
    }

    private final Screenshots screenshots;

    private final Explorer explorer;

    public ScreenshotsModel(HubFolder hub) {
        this(hub, FileExplorer::show);
    }

    public ScreenshotsModel(HubFolder hub, Explorer explorer) {
        screenshots = new Screenshots(hub);
        this.explorer = explorer;
    }

    /** Every screenshot, latest first. */
    public List<Screenshot> read() throws IOException {
        return screenshots.list();
    }

    /** Moves a screenshot to the trash, and says where it is there. */
    public Path delete(Screenshot screenshot) throws IOException {
        return screenshots.delete(screenshot);
    }

    public void restore(Screenshot screenshot, Path deleted) throws IOException {
        screenshots.restore(screenshot, deleted);
    }

    public void showInFolder(Screenshot screenshot) throws IOException {
        if (!Files.exists(screenshot.file())) {
            throw new NoSuchFileException(screenshot.file().toString());
        }
        explorer.show(screenshot.file());
    }

    /** Deletes for good those that have been in the trash for a month. */
    public void emptyTrash() throws IOException {
        screenshots.emptyTrash(Instant.now().minus(IN_THE_TRASH));
    }
}
