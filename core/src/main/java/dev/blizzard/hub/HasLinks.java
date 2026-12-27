package dev.blizzard.hub;

import java.io.IOException;
import java.nio.file.Path;

/** A world that is a link, or that contains one, has files elsewhere that others may be using. */
public final class HasLinks extends IOException {
    private static final long serialVersionUID = 1;

    HasLinks(Path link) {
        super("It is a link: " + link);
    }
}
