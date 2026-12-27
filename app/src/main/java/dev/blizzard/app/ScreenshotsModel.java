package dev.blizzard.app;

import dev.blizzard.hub.HubFolder;
import dev.blizzard.hub.Screenshot;
import dev.blizzard.hub.Screenshots;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** What the screenshots section shows and does. */
public final class ScreenshotsModel {
    private static final Duration IN_THE_TRASH = Duration.ofDays(30);

    private final Screenshots screenshots;

    public ScreenshotsModel(HubFolder hub) {
        screenshots = new Screenshots(hub);
    }

    /** Every screenshot, latest first. */
    public List<Screenshot> read() throws IOException {
        return screenshots.list();
    }

    public void delete(Screenshot screenshot) throws IOException {
        screenshots.delete(screenshot);
    }

    public void restore(Screenshot screenshot) throws IOException {
        screenshots.restore(screenshot);
    }

    /** Deletes for good those that have been in the trash for a month. */
    public void emptyTrash() throws IOException {
        screenshots.emptyTrash(Instant.now().minus(IN_THE_TRASH));
    }
}
